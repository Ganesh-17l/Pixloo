package com.framewall.app.engine.interaction

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TapFeedbackAnimatorTest {

    @Test
    fun `optical press zoom stays at least 1_0 peaking at 1_018 and returns to 1_0`() {
        val animator = TapFeedbackAnimator()
        assertFalse(animator.isActive(0L))
        assertEquals(1f, animator.currentScale(0L))

        animator.onPressStart(nowMs = 1_000L)
        assertTrue(animator.isActive(1_000L))
        assertEquals(1f, animator.currentScale(1_000L), 1e-5f)

        val midPressScale = animator.currentScale(1_045L)
        assertTrue(midPressScale >= 1.0f && midPressScale <= TapFeedbackAnimator.TARGET_PRESSED_SCALE)

        val fullPressScale = animator.currentScale(1_090L)
        assertEquals(TapFeedbackAnimator.TARGET_PRESSED_SCALE, fullPressScale, 1e-5f)
        assertTrue(fullPressScale >= 1.0f)
        // Once settled at 1.018 while held, Choreographer can pause until release.
        assertFalse(animator.isActive(1_100L))

        animator.onPressRelease(nowMs = 1_120L)
        assertTrue(animator.isActive(1_120L))
        val midReleaseScale = animator.currentScale(1_210L)
        assertTrue(midReleaseScale in 1.0f..TapFeedbackAnimator.TARGET_PRESSED_SCALE)

        assertEquals(1f, animator.currentScale(1_300L), 1e-5f)
        assertFalse(animator.isActive(1_300L))
    }

    @Test
    fun `confirmed tap glint expands and decays to zero alpha within 220ms`() {
        val animator = TapFeedbackAnimator()

        animator.onTapConfirmed(originNormX = 0.25f, originNormY = 0.75f, nowMs = 5_000L)
        assertEquals(0.25f, animator.glintOriginNormX)
        assertEquals(0.75f, animator.glintOriginNormY)
        assertTrue(animator.isActive(5_000L))

        val alphaStart = animator.glintAlpha(5_000L)
        val alphaMid = animator.glintAlpha(5_110L)
        val radiusStart = animator.glintRadiusFraction(5_000L)
        val radiusMid = animator.glintRadiusFraction(5_110L)

        assertEquals(TapFeedbackAnimator.MAX_GLINT_ALPHA, alphaStart, 1e-4f)
        assertTrue(alphaMid in 0f..alphaStart)
        assertTrue(radiusMid > radiusStart)
        assertTrue(radiusMid <= TapFeedbackAnimator.MAX_GLINT_RADIUS_FRACTION)

        assertEquals(0f, animator.glintAlpha(5_220L), 1e-6f)
        assertEquals(TapFeedbackAnimator.MAX_GLINT_RADIUS_FRACTION, animator.glintRadiusFraction(5_220L), 1e-5f)
        assertFalse(animator.isActive(5_220L))
    }

    @Test
    fun `reset clears all press and glint state immediately`() {
        val animator = TapFeedbackAnimator()
        animator.onPressStart(100L)
        animator.onTapConfirmed(0.3f, 0.4f, 150L)
        assertTrue(animator.isActive(160L))

        animator.reset()
        assertFalse(animator.isActive(160L))
        assertEquals(1f, animator.currentScale(160L))
        assertEquals(0f, animator.glintAlpha(160L))
    }
}
