package com.framewall.app.core.geometry

/**
 * Exact reference display and photo-frame geometry specification.
 *
 * All normalized anchor and ratio constants are derived directly from the
 * reference `1080 x 2340` portrait specification to avoid rounding drift.
 */
object FrameGeometrySpec {
    const val REFERENCE_WIDTH: Int = 1080
    const val REFERENCE_HEIGHT: Int = 2340

    const val REFERENCE_X: Int = 278
    const val REFERENCE_Y: Int = 1074
    const val REFERENCE_FRAME_WIDTH: Int = 498
    const val REFERENCE_FRAME_HEIGHT: Int = 486
    const val REFERENCE_RIGHT: Int = REFERENCE_X + REFERENCE_FRAME_WIDTH
    const val REFERENCE_BOTTOM: Int = REFERENCE_Y + REFERENCE_FRAME_HEIGHT

    const val NORM_X: Float = REFERENCE_X.toFloat() / REFERENCE_WIDTH.toFloat()
    const val NORM_Y: Float = REFERENCE_Y.toFloat() / REFERENCE_HEIGHT.toFloat()
    const val NORM_WIDTH: Float = REFERENCE_FRAME_WIDTH.toFloat() / REFERENCE_WIDTH.toFloat()
    const val TARGET_ASPECT_RATIO: Float =
        REFERENCE_FRAME_WIDTH.toFloat() / REFERENCE_FRAME_HEIGHT.toFloat()
}
