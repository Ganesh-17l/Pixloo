package com.framewall.app.core.model

import kotlin.math.roundToInt

/**
 * Immutable crop rectangle in normalized source image coordinates (`0f..1f`, origin top-left).
 */
data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val width: Float
        get() = right - left

    val height: Float
        get() = bottom - top

    fun sanitized(): NormalizedCropRect {
        val safeLeft = if (left.isFinite()) left.coerceIn(0f, 1f - MIN_SPAN) else 0f
        val safeTop = if (top.isFinite()) top.coerceIn(0f, 1f - MIN_SPAN) else 0f
        val safeRight = if (right.isFinite()) right.coerceIn(safeLeft + MIN_SPAN, 1f) else 1f
        val safeBottom = if (bottom.isFinite()) bottom.coerceIn(safeTop + MIN_SPAN, 1f) else 1f
        return NormalizedCropRect(
            left = safeLeft,
            top = safeTop,
            right = safeRight,
            bottom = safeBottom,
        )
    }

    fun cacheKeySuffix(): String =
        "${(left * 10_000f).roundToInt()},${(top * 10_000f).roundToInt()}," +
            "${(right * 10_000f).roundToInt()},${(bottom * 10_000f).roundToInt()}"

    companion object {
        const val MIN_SPAN: Float = 0.02f
    }
}
