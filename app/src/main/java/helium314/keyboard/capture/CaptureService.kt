// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings.Secure
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.FileProvider
import helium314.keyboard.latin.R
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.utils.ChecksumCalculator
import helium314.keyboard.latin.utils.prefs
import java.io.File
import kotlin.math.abs

/**
 * Accessibility service that shows the right edge handle and captures a screen region to the
 * clipboard, as a PNG file or as OCR text.
 *
 * The captures are stored in the keyboard's clipboard history, not in a history of their own.
 */
class CaptureService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private lateinit var clipboardManager: ClipboardManager
    private val handler = Handler(Looper.getMainLooper())
    private val density by lazy { resources.displayMetrics.density }

    private var handle: HandleView? = null
    private var captureView: CaptureOverlay? = null
    private var textView: TextOverlay? = null
    private var panel: HistoryPanel? = null
    private var textBitmap: Bitmap? = null
    private var busy = false

    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            handle?.refreshColors()
        }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        clipboardManager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        prefs().registerOnSharedPreferenceChangeListener(prefsListener)
        showHandle()
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        prefs().unregisterOnSharedPreferenceChangeListener(prefsListener)
        removeOverlays()
        removeHandle()
        super.onDestroy()
    }

    private fun showHandle() {
        if (handle != null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP_MR1) {
            toast(R.string.screen_clip_needs_android_11)
            return
        }
        val width = dp(12f)
        val height = dp(96f)
        val tab = HandleView(this)

        val params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 0
        }

        var downX = 0f
        var downY = 0f
        var baseY = 0
        var dragging = false
        var handled = false

        val armDrag = Runnable {
            dragging = true
            tab.active = true
        }

        tab.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    baseY = params.y
                    dragging = false
                    handled = false
                    handler.postDelayed(armDrag, CapturePrefs.dragHoldMs(this).toLong())
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = downX - event.rawX
                    val dy = event.rawY - downY
                    if (!dragging && !handled && dx > dp(24f) && dx > 2 * abs(dy)) {
                        handled = true
                        handler.removeCallbacks(armDrag)
                        openPanel()
                    } else if (dragging) {
                        val limit =
                            ((resources.displayMetrics.heightPixels - height) / 2).coerceAtLeast(0)
                        params.y = (baseY + dy).toInt().coerceIn(-limit, limit)
                        windowManager.updateViewLayout(view, params)
                    }
                }

                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(armDrag)
                    if (!dragging && !handled) {
                        tab.performClick()
                        openPanel()
                    }
                    dragging = false
                    tab.active = false
                }

                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(armDrag)
                    dragging = false
                    tab.active = false
                }
            }
            true
        }

        try {
            windowManager.addView(tab, params)
            handle = tab
        } catch (t: Throwable) {
            toast(R.string.screen_clip_handle_failed)
        }
    }

    private fun removeHandle() {
        handle?.let { runCatching { windowManager.removeView(it) } }
        handle = null
    }

    private fun setHandleVisible(visible: Boolean) {
        handle?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun openPanel() {
        if (panel != null) {
            closePanel()
            return
        }
        val view = HistoryPanel(
            this,
            onCapture = {
                closePanel()
                capture()
            },
            onClose = { closePanel() }
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.TOP
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        try {
            windowManager.addView(view, params)
            panel = view
            setHandleVisible(false)
        } catch (t: Throwable) {
            toast(R.string.screen_clip_panel_failed)
        }
    }

    private fun closePanel() {
        panel?.let { runCatching { windowManager.removeViewImmediate(it) } }
        panel = null
        setHandleVisible(true)
    }

    private fun capture() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            toast(R.string.screen_clip_needs_android_11)
            return
        }
        if (busy || captureView != null || textView != null) return
        busy = true
        setHandleVisible(false)
        handler.postDelayed({ takeShot(0) }, 150)
    }

    private fun takeShot(attempt: Int) {
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val buffer = result.hardwareBuffer
                val bitmap = try {
                    Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                } finally {
                    buffer.close()
                }
                if (bitmap == null) fail(R.string.screen_clip_read_failed) else showCapture(bitmap)
            }

            override fun onFailure(errorCode: Int) {
                if (errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT && attempt < 2) {
                    handler.postDelayed({ takeShot(attempt + 1) }, 500)
                } else {
                    fail(screenshotError(errorCode))
                }
            }
        })
    }

    private fun screenshotError(code: Int): Int = when (code) {
        ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> R.string.screen_clip_secure_window
        ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> R.string.screen_clip_slow_down
        ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> R.string.screen_clip_access_lost
        ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> R.string.screen_clip_invalid_display
        else -> R.string.screen_clip_screenshot_failed
    }

    private fun showCapture(bitmap: Bitmap) {
        if (captureView != null) {
            bitmap.recycle()
            return
        }
        val overlay = CaptureOverlay(
            this,
            bitmap,
            onCopy = { rect -> runCatching { copyRegion(bitmap, rect) }.onFailure { fail(R.string.screen_clip_copy_failed) } },
            onText = { rect -> runCatching { extractText(bitmap, rect) }.onFailure { fail(R.string.screen_clip_text_failed) } },
            onClose = { closeCapture() }
        )
        try {
            windowManager.addView(overlay, overlayParams())
            captureView = overlay
        } catch (t: Throwable) {
            bitmap.recycle()
            fail(R.string.screen_clip_selection_failed)
        }
    }

    private fun copyRegion(bitmap: Bitmap, rect: Rect) {
        val crop = crop(bitmap, rect)
        if (crop == null) {
            toast(R.string.screen_clip_selection_too_small)
            return
        }
        val width = crop.width
        val height = crop.height
        val dao = ClipboardDao.getInstance(this)
        if (dao == null) {
            crop.recycle()
            closeCapture()
            toast(R.string.screen_clip_save_failed)
            return
        }
        val temp = File(ClipboardDao.clipFilesDir, "capture-${System.currentTimeMillis()}.png")
        val saved = try {
            temp.outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (t: Throwable) {
            false
        }
        crop.recycle()
        closeCapture()
        if (!saved) {
            toast(R.string.screen_clip_save_failed)
            return
        }
        addCaptureFileToHistory(dao, temp)
        val ok = setImageClip(temp)
        temp.delete()
        toast(if (ok) getString(R.string.screen_clip_copied, width, height) else getString(R.string.screen_clip_copy_failed))
    }

    private fun addCaptureFileToHistory(dao: ClipboardDao, file: File) {
        val authority = getString(R.string.clipboard_provider_authority)
        val uri = runCatching { FileProvider.getUriForFile(this, authority, file) }.getOrNull() ?: return
        val description = ClipDescription("Screen clip", arrayOf("image/png"))
        dao.addClipUri(System.currentTimeMillis(), false, uri, description, this)
    }

    private fun setImageClip(file: File): Boolean {
        val checksum = ChecksumCalculator.checksum(file) ?: return false
        val stored = File(ClipboardDao.clipFilesDir, "$checksum.png")
        if (!stored.exists()) return false
        val authority = getString(R.string.clipboard_provider_authority)
        val uri = runCatching { FileProvider.getUriForFile(this, authority, stored) }.getOrNull() ?: return false
        return runCatching { clipboardManager.setPrimaryClip(ClipData.newUri(contentResolver, "Screen clip", uri)) }.isSuccess
    }

    private fun extractText(bitmap: Bitmap, rect: Rect) {
        val crop = crop(bitmap, rect)
        if (crop == null) {
            toast(R.string.screen_clip_selection_too_small)
            return
        }
        captureView?.setBusy(true)
        Thread {
            val text = try {
                Ocr.recognize(this, crop)
            } catch (t: Throwable) {
                ""
            }
            crop.recycle()
            handler.post {
                detachCapture()
                if (text.isBlank()) {
                    bitmap.recycle()
                    setHandleVisible(true)
                    busy = false
                    toast(R.string.screen_clip_no_text)
                } else {
                    showText(bitmap, text)
                }
            }
        }.start()
    }

    private fun crop(bitmap: Bitmap, rect: Rect): Bitmap? {
        val area = Rect(rect)
        if (!area.intersect(0, 0, bitmap.width, bitmap.height)) return null
        if (area.width() < 8 || area.height() < 8) return null
        return try {
            Bitmap.createBitmap(bitmap, area.left, area.top, area.width(), area.height())
        } catch (t: Throwable) {
            null
        }
    }

    private fun showText(bitmap: Bitmap, text: String) {
        val overlay = TextOverlay(
            this,
            bitmap,
            text,
            onCopy = { value -> runCatching { copyText(value) }.onFailure { fail(R.string.screen_clip_copy_failed) } },
            onClose = { closeText() }
        )
        try {
            windowManager.addView(overlay, overlayParams())
            textView = overlay
            textBitmap = bitmap
        } catch (t: Throwable) {
            fail(R.string.screen_clip_text_show_failed)
        }
    }

    private fun copyText(value: String) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            toast(R.string.screen_clip_nothing_to_copy)
            return
        }
        ClipboardDao.getInstance(this)?.addClip(System.currentTimeMillis(), false, trimmed)
        val ok = runCatching {
            clipboardManager.setPrimaryClip(ClipData.newPlainText("Screen clip", trimmed))
        }.isSuccess
        closeText()
        toast(if (ok) R.string.screen_clip_text_copied else R.string.screen_clip_copy_failed)
    }

    private fun closeCapture() {
        captureView?.let {
            runCatching { windowManager.removeViewImmediate(it) }
            it.bitmap.recycle()
        }
        captureView = null
        setHandleVisible(true)
        busy = false
    }

    private fun detachCapture() {
        captureView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        captureView = null
    }

    private fun closeText() {
        textView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        textView = null
        textBitmap?.recycle()
        textBitmap = null
        setHandleVisible(true)
        busy = false
    }

    private fun removeOverlays() {
        captureView?.let {
            runCatching { windowManager.removeViewImmediate(it) }
            it.bitmap.recycle()
        }
        captureView = null
        textView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        textView = null
        textBitmap?.recycle()
        textBitmap = null
        panel?.let { runCatching { windowManager.removeViewImmediate(it) } }
        panel = null
        busy = false
    }

    private fun fail(message: Int) {
        removeOverlays()
        setHandleVisible(true)
        toast(message)
    }

    private fun overlayParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun toast(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Float): Int = (value * density).toInt()

    /** A hairline at the right edge of the touchable window. */
    @SuppressLint("ViewConstructor")
    private class HandleView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        var active = false
            set(value) {
                field = value
                invalidate()
            }

        private var idleColor = CapturePrefs.handleColor(context)
        private var activeColor = CapturePrefs.dragColor(context)

        fun refreshColors() {
            idleColor = CapturePrefs.handleColor(context)
            activeColor = CapturePrefs.dragColor(context)
            invalidate()
        }

        private val rect = RectF()
        private val radii = FloatArray(8)
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val bar = CapturePrefs.handleWidthPx(context).toFloat().coerceAtMost(this.width.toFloat())
            val right = this.width.toFloat()
            val left = (right - bar).coerceAtLeast(0f)
            val top = 0f
            val bottom = height.toFloat()
            val radius = (right - left) / 2f
            radii[0] = radius
            radii[1] = radius
            radii[2] = 0f
            radii[3] = 0f
            radii[4] = 0f
            radii[5] = 0f
            radii[6] = radius
            radii[7] = radius

            val fill = when {
                active -> activeColor
                idleColor == CapturePrefs.NO_HANDLE_COLOR -> 0xEEFFFFFF.toInt()
                else -> idleColor
            }

            rect.set(left, top, right, bottom)
            path.reset()
            path.addRoundRect(rect, radii, Path.Direction.CW)
            paint.style = Paint.Style.FILL
            paint.color = fill
            canvas.drawPath(path, paint)

            if (right - left >= 3f) {
                val inset = 0.5f
                rect.set(left + inset, top + inset, right - inset, bottom - inset)
                path.reset()
                path.addRoundRect(rect, radii, Path.Direction.CW)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f
                paint.color = shadeOf(fill)
                canvas.drawPath(path, paint)
            }
        }

        /** A border that is the fill itself, a step darker or lighter. */
        private fun shadeOf(color: Int): Int {
            val r = Color.red(color)
            val g = Color.green(color)
            val b = Color.blue(color)
            val luma = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            return if (luma > 0.5) {
                Color.argb(0xFF, (r * 0.65).toInt(), (g * 0.65).toInt(), (b * 0.65).toInt())
            } else {
                Color.argb(
                    0xFF,
                    r + ((255 - r) * 0.4).toInt(),
                    g + ((255 - g) * 0.4).toInt(),
                    b + ((255 - b) * 0.4).toInt()
                )
            }
        }
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val enabled = Secure.getString(
                context.contentResolver,
                Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val expected = ComponentName(context, CaptureService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }
    }
}
