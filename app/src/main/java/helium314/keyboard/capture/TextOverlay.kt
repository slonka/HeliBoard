// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import helium314.keyboard.latin.R

@SuppressLint("ViewConstructor")
class TextOverlay(
    context: Context,
    private val bitmap: Bitmap,
    private val text: String,
    private val onCopy: (String) -> Unit,
    private val onClose: () -> Unit
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val body = TextView(context)

    init {
        val shot = ImageView(context).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        addView(shot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        addView(
            FrameLayout(context).apply { setBackgroundColor(0x99000000.toInt()) },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xF21C1C1E.toInt())
                cornerRadii = floatArrayOf(dpf(20f), dpf(20f), dpf(20f), dpf(20f), 0f, 0f, 0f, 0f)
            }
            setPadding(dp(20f), dp(16f), dp(20f), dp(12f))
        }

        sheet.addView(TextView(context).apply {
            text = resources.getQuantityString(R.plurals.screen_clip_text_title_count, text.length, text.length)
            setTextColor(0xFFBBBBBB.toInt())
            textSize = 13f
            setPadding(0, 0, 0, dp(8f))
        })

        body.apply {
            setText(text)
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(context).apply { addView(body) }
        sheet.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8f), 0, 0)
        }
        row.addView(button(context.getString(R.string.screen_clip_action_copy)) {
            val start = body.selectionStart
            val end = body.selectionEnd
            val value = if (start >= 0 && end > start) text.substring(start, end) else text
            onCopy(value)
        })
        row.addView(button(context.getString(R.string.screen_clip_action_close)) { onClose() })
        sheet.addView(row)

        val sheetParams = LayoutParams(
            LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.55f).toInt(),
            Gravity.BOTTOM
        )
        addView(sheet, sheetParams)
    }

    private fun button(label: String, action: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(0xFF4FC3F7.toInt())
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
    }

    private fun dp(value: Float): Int = (value * density).toInt()

    private fun dpf(value: Float): Float = value * density
}
