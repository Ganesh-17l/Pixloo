package com.framewall.app.data.media

import com.framewall.app.core.geometry.FrameBounds
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.NormalizedCropRect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin dimensions in integer pixels.
 */
data class PixelSize(
    val width: Int,
    val height: Int,
) {
    init {
        require(width > 0) { "width must be positive, was $width" }
        require(height > 0) { "height must be positive, was $height" }
    }
}

/**
 * Pure Kotlin integer crop rectangle within decoded image bounds.
 */
data class CropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int
        get() = right - left

    val height: Int
        get() = bottom - top

    init {
        require(left >= 0) { "left must be non-negative, was $left" }
        require(top >= 0) { "top must be non-negative, was $top" }
        require(right > left) { "right ($right) must be greater than left ($left)" }
        require(bottom > top) { "bottom ($bottom) must be greater than top ($top)" }
    }
}

/**
 * Single-pass downsample/scale target size plus centered/anchored crop rectangle.
 */
data class DecodeCropPlan(
    val decodeWidth: Int,
    val decodeHeight: Int,
    val cropRect: CropRect,
)

/**
 * Pure Kotlin math computing memory-safe single-pass decode sizes and anchored/custom
 * crop rectangles with optional Ken Burns bleed margin.
 */
object ImageCropCalculator {
    const val KEN_BURNS_BLEED_FACTOR: Float = 1.12f
    private const val MAX_CUSTOM_CROP_UPSCALE = 4.0
    private const val MAX_CUSTOM_DECODE_DIMENSION_PX = 4096

    /**
     * Computes target pixel dimensions for the isolated photo frame, adding a 12%
     * bleed margin when [kenBurnsEnabled] is true so slow pan/zoom never exposes edges.
     */
    fun computeFrameTargetSize(
        bounds: FrameBounds,
        kenBurnsEnabled: Boolean,
    ): PixelSize {
        require(bounds.width > 0) { "bounds.width must be positive, was ${bounds.width}" }
        require(bounds.height > 0) { "bounds.height must be positive, was ${bounds.height}" }

        val factor = if (kenBurnsEnabled) KEN_BURNS_BLEED_FACTOR else 1.0f
        val targetWidth = (bounds.width * factor).roundToInt().coerceAtLeast(1)
        val targetHeight = (bounds.height * factor).roundToInt().coerceAtLeast(1)
        return PixelSize(width = targetWidth, height = targetHeight)
    }

    /**
     * Backward-compatible center/anchor crop entry point delegating to [computeCropPlan].
     */
    fun computeCenterCropPlan(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        anchor: CropAnchor = CropAnchor.CENTER,
    ): DecodeCropPlan = computeCropPlan(
        sourceWidth = sourceWidth,
        sourceHeight = sourceHeight,
        targetWidth = targetWidth,
        targetHeight = targetHeight,
        anchor = anchor,
        customCrop = null,
    )

    /**
     * Computes proportional decode dimensions and a strictly bounded pre-rotation [CropRect]
     * honoring post-rotation framing ([rotationDegrees], [customCrop], and [anchor]).
     */
    fun computeCropPlan(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        anchor: CropAnchor = CropAnchor.CENTER,
        customCrop: NormalizedCropRect? = null,
        rotationDegrees: Int = 0,
    ): DecodeCropPlan {
        require(sourceWidth > 0) { "sourceWidth must be positive, was $sourceWidth" }
        require(sourceHeight > 0) { "sourceHeight must be positive, was $sourceHeight" }
        require(targetWidth > 0) { "targetWidth must be positive, was $targetWidth" }
        require(targetHeight > 0) { "targetHeight must be positive, was $targetHeight" }

        val rot = FramePhotoItem.normalizeRotationDegrees(rotationDegrees)
        val swapAxes = rot == 90 || rot == 270
        val postSourceWidth = if (swapAxes) sourceHeight else sourceWidth
        val postSourceHeight = if (swapAxes) sourceWidth else sourceHeight

        val postPlan = if (customCrop != null) {
            computeCustomCropPlan(
                sourceWidth = postSourceWidth,
                sourceHeight = postSourceHeight,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                customCrop = customCrop.sanitized(),
            )
        } else {
            computeDefaultPlan(
                sourceWidth = postSourceWidth,
                sourceHeight = postSourceHeight,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                anchor = anchor,
            )
        }

        return mapPostRotationPlanToPreRotation(postPlan, rot)
    }

    private fun computeDefaultPlan(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        anchor: CropAnchor,
    ): DecodeCropPlan {
        val scale = max(
            targetWidth.toDouble() / sourceWidth.toDouble(),
            targetHeight.toDouble() / sourceHeight.toDouble(),
        )

        val decodeWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(targetWidth)
        val decodeHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(targetHeight)

        val maxLeft = decodeWidth - targetWidth
        val maxTop = decodeHeight - targetHeight

        val left = (maxLeft / 2).coerceIn(0, maxLeft)
        val top = when (anchor) {
            CropAnchor.TOP -> (maxTop * 0.12f).roundToInt()
            CropAnchor.CENTER -> maxTop / 2
            CropAnchor.BOTTOM -> (maxTop * 0.88f).roundToInt()
        }.coerceIn(0, maxTop)

        return DecodeCropPlan(
            decodeWidth = decodeWidth,
            decodeHeight = decodeHeight,
            cropRect = CropRect(
                left = left,
                top = top,
                right = left + targetWidth,
                bottom = top + targetHeight,
            ),
        )
    }

    private fun mapPostRotationPlanToPreRotation(
        postPlan: DecodeCropPlan,
        rotationDegrees: Int,
    ): DecodeCropPlan {
        val postW = postPlan.decodeWidth
        val postH = postPlan.decodeHeight
        val r = postPlan.cropRect

        return when (rotationDegrees) {
            0 -> postPlan
            90 -> {
                val preW = postH
                val preH = postW
                DecodeCropPlan(
                    decodeWidth = preW,
                    decodeHeight = preH,
                    cropRect = CropRect(
                        left = r.top,
                        top = preH - r.right,
                        right = r.bottom,
                        bottom = preH - r.left,
                    ),
                )
            }

            180 -> DecodeCropPlan(
                decodeWidth = postW,
                decodeHeight = postH,
                cropRect = CropRect(
                    left = postW - r.right,
                    top = postH - r.bottom,
                    right = postW - r.left,
                    bottom = postH - r.top,
                ),
            )

            270 -> {
                val preW = postH
                val preH = postW
                DecodeCropPlan(
                    decodeWidth = preW,
                    decodeHeight = preH,
                    cropRect = CropRect(
                        left = preW - r.bottom,
                        top = r.left,
                        right = preW - r.top,
                        bottom = r.right,
                    ),
                )
            }

            else -> postPlan
        }
    }

    private fun computeCustomCropPlan(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        customCrop: NormalizedCropRect,
    ): DecodeCropPlan {
        val selectedSrcW = (customCrop.width * sourceWidth.toDouble()).coerceAtLeast(1.0)
        val selectedSrcH = (customCrop.height * sourceHeight.toDouble()).coerceAtLeast(1.0)

        val minCoveringScale = max(
            targetWidth.toDouble() / sourceWidth.toDouble(),
            targetHeight.toDouble() / sourceHeight.toDouble(),
        )
        val desiredScale = max(
            targetWidth.toDouble() / selectedSrcW,
            targetHeight.toDouble() / selectedSrcH,
        )
        val maxDimScale = MAX_CUSTOM_DECODE_DIMENSION_PX.toDouble() / max(sourceWidth, sourceHeight).toDouble()
        val maxSafeScale = max(minCoveringScale, min(MAX_CUSTOM_CROP_UPSCALE, maxDimScale))
        val scale = desiredScale.coerceIn(minCoveringScale, maxSafeScale)

        val decodeWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(targetWidth)
        val decodeHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(targetHeight)

        val centerNormX = (customCrop.left + customCrop.right) * 0.5f
        val centerNormY = (customCrop.top + customCrop.bottom) * 0.5f
        val centerScaledX = centerNormX * decodeWidth.toFloat()
        val centerScaledY = centerNormY * decodeHeight.toFloat()

        val maxLeft = (decodeWidth - targetWidth).coerceAtLeast(0)
        val maxTop = (decodeHeight - targetHeight).coerceAtLeast(0)
        val left = (centerScaledX - targetWidth * 0.5f).roundToInt().coerceIn(0, maxLeft)
        val top = (centerScaledY - targetHeight * 0.5f).roundToInt().coerceIn(0, maxTop)

        return DecodeCropPlan(
            decodeWidth = decodeWidth,
            decodeHeight = decodeHeight,
            cropRect = CropRect(
                left = left,
                top = top,
                right = left + targetWidth,
                bottom = top + targetHeight,
            ),
        )
    }
}
