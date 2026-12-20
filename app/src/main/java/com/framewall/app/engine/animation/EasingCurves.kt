package com.framewall.app.engine.animation

import kotlin.math.PI
import kotlin.math.cos

/**
 * Pure Kotlin overshoot-free easing curves strictly clamped to `[0f, 1f]`.
 */
object EasingCurves {

    fun easeInOutCubic(t: Float): Float {
        val x = clampUnit(t)
        return when {
            x == 0f -> 0f
            x == 1f -> 1f
            x < 0.5f -> 4f * x * x * x
            else -> {
                val inv = -2f * x + 2f
                1f - (inv * inv * inv) * 0.5f
            }
        }
    }

    fun easeOutQuart(t: Float): Float {
        val x = clampUnit(t)
        return when {
            x == 0f -> 0f
            x == 1f -> 1f
            else -> {
                val inv = 1f - x
                1f - inv * inv * inv * inv
            }
        }
    }

    fun easeInOutSine(t: Float): Float {
        val x = clampUnit(t)
        return when {
            x == 0f -> 0f
            x == 1f -> 1f
            else -> (-(cos(PI * x) - 1.0) * 0.5).toFloat().coerceIn(0f, 1f)
        }
    }

    fun easeInOutQuint(t: Float): Float {
        val x = clampUnit(t)
        return when {
            x == 0f -> 0f
            x == 1f -> 1f
            x < 0.5f -> 16f * x * x * x * x * x
            else -> {
                val inv = -2f * x + 2f
                1f - (inv * inv * inv * inv * inv) * 0.5f
            }
        }
    }

    private fun clampUnit(t: Float): Float {
        if (t.isNaN()) return 0f
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        return t
    }
}
