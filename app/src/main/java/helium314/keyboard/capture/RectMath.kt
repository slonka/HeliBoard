// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.capture

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Axis-aligned box in bitmap pixels. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** Which part of the selection a press landed on. */
enum class Zone { NONE, NEW, MOVE, LEFT, TOP, RIGHT, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/** How a bitmap is scaled and offset to fill a view. */
data class Fit(val scale: Float, val dx: Float, val dy: Float)

/**
 * Geometry of the selection rectangle, kept free of android.graphics so it can be unit tested.
 */
object RectMath {

    /**
     * Normalises a dragged rectangle and keeps it inside the bounds.
     * A rectangle smaller than [minSize] is grown to it when [keepMinimum] is set, except where the
     * bounds themselves are smaller than [minSize].
     */
    fun constrain(
        box: Box,
        boundsWidth: Float,
        boundsHeight: Float,
        minSize: Float,
        keepMinimum: Boolean
    ): Box {
        val rawLeft = min(box.left, box.right)
        val rawTop = min(box.top, box.bottom)
        val floor = if (keepMinimum) minSize else 0f

        val width = min(max(max(box.left, box.right) - rawLeft, floor), boundsWidth)
        val height = min(max(max(box.top, box.bottom) - rawTop, floor), boundsHeight)

        val left = rawLeft.coerceIn(0f, max(0f, boundsWidth - width))
        val top = rawTop.coerceIn(0f, max(0f, boundsHeight - height))
        return Box(left, top, left + width, top + height)
    }

    /** Starting selection: a small box in the middle of the screen. */
    fun initialBox(boundsWidth: Float, boundsHeight: Float, widthFraction: Float, heightFraction: Float): Box {
        val width = boundsWidth * widthFraction
        val height = boundsHeight * heightFraction
        val left = (boundsWidth - width) / 2f
        val top = (boundsHeight - height) / 2f
        return Box(left, top, left + width, top + height)
    }

    /**
     * Corners win over edges, edges win over the interior, so a press on an edge inside a small
     * selection still resizes it instead of moving it.
     */
    fun zoneAt(x: Float, y: Float, box: Box, tolerance: Float): Zone {
        val toleranceX = min(tolerance, max(box.width / 3f, 1f))
        val toleranceY = min(tolerance, max(box.height / 3f, 1f))
        val nearLeft = abs(x - box.left) <= toleranceX
        val nearRight = abs(x - box.right) <= toleranceX
        val nearTop = abs(y - box.top) <= toleranceY
        val nearBottom = abs(y - box.bottom) <= toleranceY
        val spansX = x >= box.left - toleranceX && x <= box.right + toleranceX
        val spansY = y >= box.top - toleranceY && y <= box.bottom + toleranceY

        if (nearLeft && nearTop) return Zone.TOP_LEFT
        if (nearRight && nearTop) return Zone.TOP_RIGHT
        if (nearLeft && nearBottom) return Zone.BOTTOM_LEFT
        if (nearRight && nearBottom) return Zone.BOTTOM_RIGHT
        if (nearLeft && spansY) return Zone.LEFT
        if (nearRight && spansY) return Zone.RIGHT
        if (nearTop && spansX) return Zone.TOP
        if (nearBottom && spansX) return Zone.BOTTOM
        if (x > box.left && x < box.right && y > box.top && y < box.bottom) return Zone.MOVE
        return Zone.NEW
    }

    fun fit(bitmapWidth: Int, bitmapHeight: Int, viewWidth: Int, viewHeight: Int): Fit {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || viewWidth <= 0 || viewHeight <= 0) {
            return Fit(1f, 0f, 0f)
        }
        val scale = min(viewWidth.toFloat() / bitmapWidth, viewHeight.toFloat() / bitmapHeight)
        val dx = (viewWidth - bitmapWidth * scale) / 2f
        val dy = (viewHeight - bitmapHeight * scale) / 2f
        return Fit(scale, dx, dy)
    }

    fun viewToBitmap(viewX: Float, viewY: Float, fit: Fit): Pair<Float, Float> =
        Pair((viewX - fit.dx) / fit.scale, (viewY - fit.dy) / fit.scale)

    fun bitmapToView(bitmapX: Float, bitmapY: Float, fit: Fit): Pair<Float, Float> =
        Pair(bitmapX * fit.scale + fit.dx, bitmapY * fit.scale + fit.dy)
}
