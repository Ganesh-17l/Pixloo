package com.framewall.app.engine.animation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EasingCurvesTest {

    private val curves: List<Pair<String, (Float) -> Float>> = listOf(
        "easeInOutCubic" to EasingCurves::easeInOutCubic,
        "easeOutQuart" to EasingCurves::easeOutQuart,
        "easeInOutSine" to EasingCurves::easeInOutSine,
        "easeInOutQuint" to EasingCurves::easeInOutQuint,
    )

    @Test
    fun `all easing curves hit exact endpoints and clamp out-of-range inputs`() {
        for ((name, fn) in curves) {
            assertEquals(0f, fn(0f), "$name(0f) must be 0f")
            assertEquals(1f, fn(1f), "$name(1f) must be 1f")
            assertEquals(0f, fn(-0.5f), "$name(-0.5f) must clamp to 0f")
            assertEquals(1f, fn(1.5f), "$name(1.5f) must clamp to 1f")
            assertEquals(0f, fn(Float.NaN), "$name(NaN) must clamp safely to 0f")
        }
    }

    @Test
    fun `all easing curves are monotonically non-decreasing across 0 to 1`() {
        val steps = 200
        for ((name, fn) in curves) {
            var prev = fn(0f)
            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
                val current = fn(t)
                assertTrue(
                    current >= prev - 1e-6f,
                    "$name decreased at t=$t: prev=$prev, current=$current",
                )
                assertTrue(
                    current in 0f..1f,
                    "$name out of [0, 1] at t=$t: $current",
                )
                prev = current
            }
        }
    }
}
