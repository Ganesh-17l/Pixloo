package com.framewall.app.engine.animation

import com.framewall.app.data.media.ImageCropCalculator
import kotlin.math.max

/**
 * Normalized Ken Burns zoom and translation relative to cover-fitted frame dimensions.
 *
 * `scale >= 1f` multiplies the cover scale; `translateNormX` / `translateNormY` represent
 * fractions of `frameWidth` / `frameHeight` clamped strictly inside available bleed margin.
 */
data class KenBurnsTransform(
    val scale: Float = 1f,
    val translateNormX: Float = 0f,
    val translateNormY: Float = 0f,
) {
    companion object {
        val IDENTITY = KenBurnsTransform(scale = 1f, translateNormX = 0f, translateNormY = 0f)
    }
}

/**
 * Deterministic, bleed-safe Ken Burns motion calculator cycling across 6 subtle cinematic
 * profiles keyed by `photoIndex`.
 */
object KenBurnsMotionCalculator {

    private const val MAX_KEN_BURNS_SCALE = 1.08f
    private const val PROFILE_COUNT = 6

    private data class MotionProfile(
        val startScale: Float,
        val endScale: Float,
        val startBiasX: Float,
        val endBiasX: Float,
        val startBiasY: Float,
        val endBiasY: Float,
    )

    private val profiles = listOf(
        // 0: Slow push-in toward upper-left
        MotionProfile(startScale = 1.00f, endScale = 1.08f, startBiasX = 0f, endBiasX = -0.9f, startBiasY = 0f, endBiasY = -0.9f),
        // 1: Slow pull-out from lower-right
        MotionProfile(startScale = 1.08f, endScale = 1.00f, startBiasX = 0.9f, endBiasX = 0f, startBiasY = 0.9f, endBiasY = 0f),
        // 2: Gentle left-to-right drift with subtle zoom
        MotionProfile(startScale = 1.04f, endScale = 1.08f, startBiasX = -0.9f, endBiasX = 0.9f, startBiasY = -0.25f, endBiasY = -0.25f),
        // 3: Gentle right-to-left drift
        MotionProfile(startScale = 1.08f, endScale = 1.04f, startBiasX = 0.9f, endBiasX = -0.9f, startBiasY = 0.25f, endBiasY = 0.25f),
        // 4: Gentle vertical tilt-up
        MotionProfile(startScale = 1.04f, endScale = 1.08f, startBiasX = 0f, endBiasX = 0f, startBiasY = 0.9f, endBiasY = -0.9f),
        // 5: Subtle center breathe
        MotionProfile(startScale = 1.00f, endScale = 1.06f, startBiasX = 0f, endBiasX = 0f, startBiasY = 0f, endBiasY = 0f),
    )

    fun computeTransform(
        photoIndex: Int,
        progress: Float,
        enabled: Boolean,
        bitmapWidth: Int,
        bitmapHeight: Int,
        frameWidth: Int,
        frameHeight: Int,
    ): KenBurnsTransform {
        if (!enabled || bitmapWidth <= 0 || bitmapHeight <= 0 || frameWidth <= 0 || frameHeight <= 0) {
            return KenBurnsTransform.IDENTITY
        }

        val profileIndex = ((photoIndex % PROFILE_COUNT) + PROFILE_COUNT) % PROFILE_COUNT
        val profile = profiles[profileIndex]
        val eased = EasingCurves.easeInOutSine(progress)

        val maxAllowedScale = minOf(MAX_KEN_BURNS_SCALE, ImageCropCalculator.KEN_BURNS_BLEED_FACTOR)
        val rawScale = lerp(profile.startScale, profile.endScale, eased)
        val scale = rawScale.coerceIn(1.0f, maxAllowedScale)

        val bw = bitmapWidth.toFloat()
        val bh = bitmapHeight.toFloat()
        val fw = frameWidth.toFloat()
        val fh = frameHeight.toFloat()

        val coverScale = max(fw / bw, fh / bh)
        val drawWidth = bw * coverScale * scale
        val drawHeight = bh * coverScale * scale

        val maxNormX = ((drawWidth - fw) * 0.5f).coerceAtLeast(0f) / fw
        val maxNormY = ((drawHeight - fh) * 0.5f).coerceAtLeast(0f) / fh

        val biasX = lerp(profile.startBiasX, profile.endBiasX, eased)
        val biasY = lerp(profile.startBiasY, profile.endBiasY, eased)

        val tx = (biasX * maxNormX).coerceIn(-maxNormX, maxNormX)
        val ty = (biasY * maxNormY).coerceIn(-maxNormY, maxNormY)

        return KenBurnsTransform(
            scale = scale,
            translateNormX = tx,
            translateNormY = ty,
        )
    }

    private fun lerp(start: Float, end: Float, t: Float): Float =
        start + (end - start) * t
}
