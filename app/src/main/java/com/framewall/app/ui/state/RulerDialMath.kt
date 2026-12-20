package com.framewall.app.ui.state

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Pure Kotlin precision math for [com.framewall.app.ui.components.PixlooRulerDial].
 * Zero Android or Compose dependencies so all clamping, snapping, and tick layout math runs on the JVM.
 */
object RulerDialMath {

    fun clampValue(value: Int, minValue: Int, maxValue: Int): Int {
        val safeMin = minOf(minValue, maxValue)
        val safeMax = maxOf(minValue, maxValue)
        return value.coerceIn(safeMin, safeMax)
    }

    /**
     * Converts a continuous horizontal drag delta in pixels into an updated integer value.
     * Dragging left (negative px) pulls positive right-side ticks under the center needle, increasing the value.
     */
    fun applyDragDeltaPx(
        startValue: Int,
        totalDragPx: Float,
        stepSpacingPx: Float,
        minValue: Int,
        maxValue: Int,
    ): Int {
        val safeSpacing = stepSpacingPx.coerceAtLeast(1f)
        val stepsDelta = (-totalDragPx / safeSpacing).roundToInt()
        return clampValue(startValue + stepsDelta, minValue, maxValue)
    }

    /**
     * Returns the visible inclusive integer tick range around [centerValue] clipped to [minValue..maxValue].
     */
    fun visibleTickRange(
        centerValue: Float,
        halfWidthPx: Float,
        stepSpacingPx: Float,
        minValue: Int,
        maxValue: Int,
    ): IntRange {
        val safeMin = minOf(minValue, maxValue)
        val safeMax = maxOf(minValue, maxValue)
        val safeSpacing = stepSpacingPx.coerceAtLeast(1f)
        val stepsHalfSpan = (halfWidthPx.coerceAtLeast(0f) / safeSpacing) + 2f
        val start = floor(centerValue - stepsHalfSpan).toInt().coerceIn(safeMin, safeMax)
        val end = ceil(centerValue + stepsHalfSpan).toInt().coerceIn(safeMin, safeMax)
        return if (start <= end) start..end else IntRange.EMPTY
    }

    fun tickXPosition(
        tickValue: Int,
        centerValue: Float,
        centerX: Float,
        stepSpacingPx: Float,
    ): Float = centerX + (tickValue - centerValue) * stepSpacingPx

    fun isMajorTick(tickValue: Int, majorEvery: Int = 5): Boolean {
        val safeEvery = majorEvery.coerceAtLeast(1)
        return abs(tickValue) % safeEvery == 0
    }
}
