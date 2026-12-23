// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

@SuppressLint("ViewConstructor")
class SelectionView(context: Context) : View(context) {

    var bitmap: Bitmap? = null

    /** Called with true when the current rectangle is big enough to act on. */
    var onChange: ((Boolean) -> Unit)? = null

    private val rect = RectF()
    private val viewRect = RectF()
    private val base = RectF()
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val down = PointF()
    private val density = resources.displayMetrics.density

    private val activeColor = CapturePrefs.dragColor(context)
    private var fit = Fit(1f, 0f, 0f)
    private var minSize = 24f
    private var zone = Zone.NONE
    private var moved = false
    private var dragging = false

    fun selection(): Rect {
        val bitmap = bitmap ?: return Rect()
        val out = Rect()
        rect.roundOut(out)
        if (!out.intersect(0, 0, bitmap.width, bitmap.height)) out.setEmpty()
        return out
    }

    fun isUsable(): Boolean {
        val r = selection()
        return r.width() >= 8 && r.height() >= 8
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val bitmap = bitmap ?: return
        fit = RectMath.fit(bitmap.width, bitmap.height, w, h)
        matrix.setScale(fit.scale, fit.scale)
        matrix.postTranslate(fit.dx, fit.dy)
        minSize = 12f * density / fit.scale.coerceAtLeast(0.0001f)
        if (rect.isEmpty) {
            val start = RectMath.initialBox(
                bitmap.width.toFloat(),
                bitmap.height.toFloat(),
                START_WIDTH_FRACTION,
                START_HEIGHT_FRACTION
            )
            rect.set(start.left, start.top, start.right, start.bottom)
        }
        invalidate()
        notifyChange()
    }

    override fun onDraw(canvas: Canvas) {
        val bitmap = bitmap ?: return
        canvas.drawBitmap(bitmap, matrix, paint)

        updateViewRect()

        paint.style = Paint.Style.FILL
        paint.color = 0xB0000000.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), viewRect.top, paint)
        canvas.drawRect(0f, viewRect.bottom, width.toFloat(), height.toFloat(), paint)
        canvas.drawRect(0f, viewRect.top, viewRect.left, viewRect.bottom, paint)
        canvas.drawRect(viewRect.right, viewRect.top, width.toFloat(), viewRect.bottom, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * density
        paint.color = if (dragging) activeColor else Color.WHITE
        canvas.drawRect(viewRect, paint)

        paint.style = Paint.Style.FILL
        paint.color = if (dragging) activeColor else Color.WHITE
        val corner = 7f * density
        canvas.drawCircle(viewRect.left, viewRect.top, corner, paint)
        canvas.drawCircle(viewRect.right, viewRect.top, corner, paint)
        canvas.drawCircle(viewRect.left, viewRect.bottom, corner, paint)
        canvas.drawCircle(viewRect.right, viewRect.bottom, corner, paint)

        val grip = 4f * density
        canvas.drawCircle(viewRect.centerX(), viewRect.top, grip, paint)
        canvas.drawCircle(viewRect.centerX(), viewRect.bottom, grip, paint)
        canvas.drawCircle(viewRect.left, viewRect.centerY(), grip, paint)
        canvas.drawCircle(viewRect.right, viewRect.centerY(), grip, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        updateViewRect()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down.set(event.x, event.y)
                base.set(rect)
                zone = RectMath.zoneAt(
                    event.x,
                    event.y,
                    Box(viewRect.left, viewRect.top, viewRect.right, viewRect.bottom),
                    HIT_RADIUS_DP * density
                )
                moved = false
            }

            MotionEvent.ACTION_MOVE -> {
                if (zone == Zone.NONE) return true
                if (abs(event.x - down.x) > 4f * density || abs(event.y - down.y) > 4f * density) {
                    moved = true
                    dragging = true
                }
                val dx = (event.x - down.x) / fit.scale
                val dy = (event.y - down.y) / fit.scale
                val next = RectF(base)
                when (zone) {
                    Zone.MOVE -> next.offset(dx, dy)
                    Zone.LEFT -> next.left = base.left + dx
                    Zone.RIGHT -> next.right = base.right + dx
                    Zone.TOP -> next.top = base.top + dy
                    Zone.BOTTOM -> next.bottom = base.bottom + dy
                    Zone.TOP_LEFT -> {
                        next.left = base.left + dx
                        next.top = base.top + dy
                    }
                    Zone.TOP_RIGHT -> {
                        next.right = base.right + dx
                        next.top = base.top + dy
                    }
                    Zone.BOTTOM_LEFT -> {
                        next.left = base.left + dx
                        next.bottom = base.bottom + dy
                    }
                    Zone.BOTTOM_RIGHT -> {
                        next.right = base.right + dx
                        next.bottom = base.bottom + dy
                    }
                    Zone.NEW -> {
                        val from = RectMath.viewToBitmap(down.x, down.y, fit)
                        val to = RectMath.viewToBitmap(event.x, event.y, fit)
                        next.set(from.first, from.second, to.first, to.second)
                    }
                    Zone.NONE -> return true
                }
                apply(next, zone != Zone.MOVE)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (zone == Zone.NEW && !moved) {
                    rect.set(base)
                    performClick()
                }
                zone = Zone.NONE
                dragging = false
                invalidate()
                notifyChange()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun apply(next: RectF, keepMinimum: Boolean) {
        val bitmap = bitmap ?: return
        val bounded = RectMath.constrain(
            Box(next.left, next.top, next.right, next.bottom),
            bitmap.width.toFloat(),
            bitmap.height.toFloat(),
            minSize,
            keepMinimum
        )
        rect.set(bounded.left, bounded.top, bounded.right, bounded.bottom)
        invalidate()
        notifyChange()
    }

    private fun updateViewRect() {
        val (left, top) = RectMath.bitmapToView(rect.left, rect.top, fit)
        val (right, bottom) = RectMath.bitmapToView(rect.right, rect.bottom, fit)
        viewRect.set(left, top, right, bottom)
    }

    private fun notifyChange() {
        onChange?.invoke(isUsable())
    }

    companion object {
        private const val START_WIDTH_FRACTION = 0.55f
        private const val START_HEIGHT_FRACTION = 0.25f
        private const val HIT_RADIUS_DP = 32f
    }
}
