// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val amplitudes = mutableListOf<Float>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }

    private val barWidth = 6f
    private val barGap = 4f
    private var barColor = 0xFF888888.toInt()

    fun setBarColor(color: Int) {
        barColor = color
        paint.color = color
    }

    fun addAmplitude(amplitude: Float) {
        amplitudes.add(amplitude)
        val maxBars = ((width / (barWidth + barGap)) + 1).toInt()
        while (amplitudes.size > maxBars && amplitudes.size > 0) {
            amplitudes.removeAt(0)
        }
        invalidate()
    }

    fun clear() {
        amplitudes.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (amplitudes.isEmpty()) return

        paint.color = barColor
        paint.strokeWidth = barWidth

        val centerY = height / 2f
        val maxBarHeight = height * 0.8f
        val minBarHeight = height * 0.05f
        val step = barWidth + barGap

        // Draw from right to left (newest on the right)
        val startX = width - barWidth / 2f
        val count = amplitudes.size
        for (i in 0 until count) {
            val x = startX - (count - 1 - i) * step
            if (x < 0) continue
            val amp = amplitudes[i].coerceIn(0f, 1f)
            val barHeight = minBarHeight + amp * (maxBarHeight - minBarHeight)
            canvas.drawLine(x, centerY - barHeight / 2f, x, centerY + barHeight / 2f, paint)
        }
    }
}
