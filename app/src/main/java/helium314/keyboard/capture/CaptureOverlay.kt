// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import helium314.keyboard.latin.R

@SuppressLint("ViewConstructor")
class CaptureOverlay(
    context: Context,
    val bitmap: Bitmap,
    private val onCopy: (Rect) -> Unit,
    private val onText: (Rect) -> Unit,
    private val onClose: () -> Unit
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val selection = SelectionView(context)
    private val copyButton = action(context.getString(R.string.screen_clip_action_copy))
    private val textButton = action(context.getString(R.string.screen_clip_action_text))
    private val closeButton = action(context.getString(R.string.screen_clip_action_close))
    private val busyLabel = TextView(context)

    init {
        selection.bitmap = bitmap
        addView(selection, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bar.addView(copyButton)
        bar.addView(textButton)
        bar.addView(closeButton)
        addView(
            bar,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = dp(56f) }
        )

        busyLabel.apply {
            setText(R.string.screen_clip_ocr_running)
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
            background = rounded(0xE6000000.toInt())
            visibility = View.GONE
        }
        addView(busyLabel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        selection.onChange = { usable -> setButtons(usable) }
        copyButton.setOnClickListener {
            if (selection.isUsable()) onCopy(selection.selection())
        }
        textButton.setOnClickListener {
            if (selection.isUsable()) onText(selection.selection())
        }
        closeButton.setOnClickListener {
            onClose()
        }
        setButtons(selection.isUsable())
    }

    fun setBusy(busy: Boolean) {
        busyLabel.visibility = if (busy) View.VISIBLE else View.GONE
        setButtons(!busy && selection.isUsable())
    }

    private fun setButtons(usable: Boolean) {
        copyButton.isEnabled = usable
        textButton.isEnabled = usable
        copyButton.alpha = if (usable) 1f else 0.4f
        textButton.alpha = if (usable) 1f else 0.4f
    }

    private fun action(label: String): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
            background = rounded(0xE6000000.toInt())
            isClickable = true
            isFocusable = true
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(dp(6f), 0, dp(6f), 0)
            layoutParams = params
        }
    }

    private fun rounded(color: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dpf(20f)
        }

    private fun dp(value: Float): Int = (value * density).toInt()

    private fun dpf(value: Float): Float = value * density
}
