package com.framewall.app.core.geometry

/**
 * Immutable pixel bounds of the isolated photo frame in surface coordinates.
 */
data class FrameBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val width: Int,
    val height: Int,
) {
    val aspectRatio: Float
        get() = if (height != 0) width.toFloat() / height.toFloat() else 0f

    val centerX: Float
        get() = left + width / 2f

    val centerY: Float
        get() = top + height / 2f

    /**
     * Returns true when [x], [y] falls inside `[left, right) x [top, bottom)`.
     */
    fun contains(x: Float, y: Float): Boolean =
        width > 0 && height > 0 && x >= left && x < right && y >= top && y < bottom
}
