package com.framewall.app.core.geometry

import kotlin.math.roundToInt

/**
 * Pure Kotlin calculator mapping wallpaper surface dimensions and optional
 * user fine-tuning position/size pixel adjustments to exact [FrameBounds].
 */
object FrameGeometryCalculator {

    private const val MIN_FRAME_SIZE_PX = 64

    /**
     * Computes exact frame bounds for a surface of size [surfaceWidth] x [surfaceHeight].
     *
     * Base width scales proportionally from [FrameGeometrySpec.NORM_WIDTH] and base height is
     * locked via [FrameGeometrySpec.TARGET_ASPECT_RATIO] so the frame does not stretch across
     * taller or shorter screens. Optional [widthDeltaPx]/[heightDeltaPx] and [offsetXpx]/[offsetYpx]
     * adjustments are clamped safely inside surface bounds.
     */
    fun calculate(
        surfaceWidth: Int,
        surfaceHeight: Int,
        offsetXpx: Int = 0,
        offsetYpx: Int = 0,
        widthDeltaPx: Int = 0,
        heightDeltaPx: Int = 0,
    ): FrameBounds {
        require(surfaceWidth > 0) { "surfaceWidth must be positive, was $surfaceWidth" }
        require(surfaceHeight > 0) { "surfaceHeight must be positive, was $surfaceHeight" }

        val baseWidth = (surfaceWidth * FrameGeometrySpec.NORM_WIDTH)
            .roundToInt()
            .coerceIn(1, surfaceWidth)

        val baseHeight = (baseWidth / FrameGeometrySpec.TARGET_ASPECT_RATIO)
            .roundToInt()
            .coerceAtLeast(1)

        val minWidth = MIN_FRAME_SIZE_PX.coerceAtMost(surfaceWidth)
        val minHeight = MIN_FRAME_SIZE_PX.coerceAtMost(surfaceHeight)

        val width = (baseWidth + widthDeltaPx).coerceIn(minWidth, surfaceWidth)
        val height = (baseHeight + heightDeltaPx).coerceIn(minHeight, surfaceHeight)

        val maxLeft = (surfaceWidth - width).coerceAtLeast(0)
        val maxTop = (surfaceHeight - height).coerceAtLeast(0)

        val rawLeft = (surfaceWidth * FrameGeometrySpec.NORM_X).roundToInt() + offsetXpx
        val rawTop = (surfaceHeight * FrameGeometrySpec.NORM_Y).roundToInt() + offsetYpx

        val left = rawLeft.coerceIn(0, maxLeft)
        val top = rawTop.coerceIn(0, maxTop)

        return FrameBounds(
            left = left,
            top = top,
            right = left + width,
            bottom = top + height,
            width = width,
            height = height,
        )
    }
}
