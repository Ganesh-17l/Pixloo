package com.framewall.app.engine.interaction

import com.framewall.app.engine.animation.EasingCurves

/**
 * Zero-allocation pure Kotlin state machine driving subtle optical press-in zoom
 * (`1.0f -> 1.018f`) and a brief radial touch glint (`220ms`) inside the fixed square frame.
 */
class TapFeedbackAnimator {

    private enum class PressPhase {
        IDLE,
        PRESSING,
        RELEASING,
    }

    private var pressPhase: PressPhase = PressPhase.IDLE
    private var phaseStartMs: Long = 0L
    private var phaseStartScale: Float = 1f

    private var glintStartMs: Long = UNSET_TIMESTAMP_MS
    var glintOriginNormX: Float = 0.5f
        private set
    var glintOriginNormY: Float = 0.5f
        private set

    fun onPressStart(nowMs: Long) {
        val scaleNow = currentScale(nowMs)
        phaseStartScale = scaleNow
        phaseStartMs = nowMs
        pressPhase = PressPhase.PRESSING
    }

    fun onPressRelease(nowMs: Long) {
        if (pressPhase == PressPhase.IDLE) return
        val scaleNow = currentScale(nowMs)
        phaseStartScale = scaleNow
        phaseStartMs = nowMs
        pressPhase = PressPhase.RELEASING
    }

    fun onTapConfirmed(originNormX: Float, originNormY: Float, nowMs: Long) {
        glintOriginNormX = originNormX.coerceIn(0f, 1f)
        glintOriginNormY = originNormY.coerceIn(0f, 1f)
        glintStartMs = nowMs
    }

    fun isActive(nowMs: Long): Boolean {
        val pressAnimating = when (pressPhase) {
            PressPhase.IDLE -> false
            PressPhase.PRESSING -> {
                val elapsed = nowMs - phaseStartMs
                elapsed >= 0L && elapsed < PRESS_DURATION_MS
            }
            PressPhase.RELEASING -> {
                val elapsed = nowMs - phaseStartMs
                elapsed >= 0L && elapsed < RELEASE_DURATION_MS
            }
        }
        val glintAnimating = glintStartMs >= 0L &&
            (nowMs - glintStartMs) in 0L until GLINT_DURATION_MS
        return pressAnimating || glintAnimating
    }

    fun currentScale(nowMs: Long): Float = when (pressPhase) {
        PressPhase.IDLE -> 1f
        PressPhase.PRESSING -> {
            val t = ((nowMs - phaseStartMs).coerceAtLeast(0L).toFloat() / PRESS_DURATION_MS)
                .coerceIn(0f, 1f)
            val eased = EasingCurves.easeOutQuart(t)
            phaseStartScale + (TARGET_PRESSED_SCALE - phaseStartScale) * eased
        }
        PressPhase.RELEASING -> {
            val t = ((nowMs - phaseStartMs).coerceAtLeast(0L).toFloat() / RELEASE_DURATION_MS)
                .coerceIn(0f, 1f)
            if (t >= 1f) {
                1f
            } else {
                val eased = EasingCurves.easeOutQuart(t)
                phaseStartScale + (1f - phaseStartScale) * eased
            }
        }
    }

    fun glintAlpha(nowMs: Long): Float {
        if (glintStartMs < 0L) return 0f
        val elapsed = nowMs - glintStartMs
        if (elapsed < 0L || elapsed >= GLINT_DURATION_MS) return 0f

        val t = elapsed.toFloat() / GLINT_DURATION_MS
        return MAX_GLINT_ALPHA * (1f - EasingCurves.easeOutQuart(t))
    }

    fun glintRadiusFraction(nowMs: Long): Float {
        if (glintStartMs < 0L) return MIN_GLINT_RADIUS_FRACTION
        val elapsed = nowMs - glintStartMs
        if (elapsed <= 0L) return MIN_GLINT_RADIUS_FRACTION
        val t = (elapsed.toFloat() / GLINT_DURATION_MS).coerceIn(0f, 1f)
        val eased = EasingCurves.easeOutQuart(t)
        return MIN_GLINT_RADIUS_FRACTION +
            (MAX_GLINT_RADIUS_FRACTION - MIN_GLINT_RADIUS_FRACTION) * eased
    }

    fun reset() {
        pressPhase = PressPhase.IDLE
        phaseStartMs = 0L
        phaseStartScale = 1f
        glintStartMs = UNSET_TIMESTAMP_MS
        glintOriginNormX = 0.5f
        glintOriginNormY = 0.5f
    }

    companion object {
        const val PRESS_DURATION_MS: Long = 90L
        const val RELEASE_DURATION_MS: Long = 180L
        const val GLINT_DURATION_MS: Long = 220L
        const val TARGET_PRESSED_SCALE: Float = 1.018f
        const val MAX_GLINT_ALPHA: Float = 0.12f
        const val MIN_GLINT_RADIUS_FRACTION: Float = 0.08f
        const val MAX_GLINT_RADIUS_FRACTION: Float = 0.42f
        private const val UNSET_TIMESTAMP_MS = -1L
    }
}
