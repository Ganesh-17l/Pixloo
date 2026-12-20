package com.framewall.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FramePacingPolicyTest {

    @Test
    fun `hidden engine always resolves to STOP regardless of transitions or Ken Burns`() {
        val decisions = listOf(
            FramePacingPolicy.evaluateFrame(
                isVisible = false,
                isTransitionRunning = false,
                isTapFeedbackActive = false,
                kenBurnsEnabled = true,
                isPowerSaveMode = false,
                frameTimeNanos = 100_000_000L,
                lastRenderedNanos = 0L,
            ),
            FramePacingPolicy.evaluateFrame(
                isVisible = false,
                isTransitionRunning = true,
                isTapFeedbackActive = true,
                kenBurnsEnabled = true,
                isPowerSaveMode = false,
                frameTimeNanos = 100_000_000L,
                lastRenderedNanos = 0L,
            ),
        )
        decisions.forEach { decision ->
            assertEquals(FramePacingMode.STOP, decision.mode)
            assertFalse(decision.shouldRenderNow)
        }
    }

    @Test
    fun `visible static frame with Ken Burns off resolves to STOP`() {
        val decision = FramePacingPolicy.evaluateFrame(
            isVisible = true,
            isTransitionRunning = false,
            isTapFeedbackActive = false,
            kenBurnsEnabled = false,
            isPowerSaveMode = false,
            frameTimeNanos = 100_000_000L,
            lastRenderedNanos = 0L,
        )
        assertEquals(FramePacingMode.STOP, decision.mode)
        assertFalse(decision.shouldRenderNow)
    }

    @Test
    fun `visible Ken Burns ON with Battery Saver ON resolves to STOP`() {
        val decision = FramePacingPolicy.evaluateFrame(
            isVisible = true,
            isTransitionRunning = false,
            isTapFeedbackActive = false,
            kenBurnsEnabled = true,
            isPowerSaveMode = true,
            frameTimeNanos = 100_000_000L,
            lastRenderedNanos = 0L,
        )
        assertEquals(FramePacingMode.STOP, decision.mode)
        assertFalse(decision.shouldRenderNow)
    }

    @Test
    fun `visible Ken Burns ON without Battery Saver throttles to 30 FPS dropping 60Hz and 120Hz intermediate ticks`() {
        val firstStart = 1_000_000_000L
        // First frame renders immediately when lastRenderedNanos == 0.
        val d0 = FramePacingPolicy.evaluateFrame(
            isVisible = true,
            isTransitionRunning = false,
            isTapFeedbackActive = false,
            kenBurnsEnabled = true,
            isPowerSaveMode = false,
            frameTimeNanos = firstStart,
            lastRenderedNanos = 0L,
        )
        assertEquals(FramePacingMode.THROTTLED_30_FPS, d0.mode)
        assertTrue(d0.shouldRenderNow)

        // 120Hz ticks (+8.33ms, +16.66ms, +25.00ms) skip rendering cleanly.
        for (step in 1..3) {
            val tick = firstStart + step * 8_333_333L
            val d = FramePacingPolicy.evaluateFrame(
                isVisible = true,
                isTransitionRunning = false,
                isTapFeedbackActive = false,
                kenBurnsEnabled = true,
                isPowerSaveMode = false,
                frameTimeNanos = tick,
                lastRenderedNanos = firstStart,
            )
            assertEquals(FramePacingMode.THROTTLED_30_FPS, d.mode)
            assertFalse(d.shouldRenderNow, "120Hz sub-tick $step should skip render")
        }

        // Exact 33.33ms (4x 120Hz or 2x 60Hz) renders cleanly.
        val dRender = FramePacingPolicy.evaluateFrame(
            isVisible = true,
            isTransitionRunning = false,
            isTapFeedbackActive = false,
            kenBurnsEnabled = true,
            isPowerSaveMode = false,
            frameTimeNanos = firstStart + FramePacingPolicy.IDLE_FRAME_INTERVAL_NANOS,
            lastRenderedNanos = firstStart,
        )
        assertEquals(FramePacingMode.THROTTLED_30_FPS, dRender.mode)
        assertTrue(dRender.shouldRenderNow)

        // 60Hz intermediate tick (+16.67ms after rendered frame) skips cleanly.
        val nextBase = firstStart + FramePacingPolicy.IDLE_FRAME_INTERVAL_NANOS
        val d60Mid = FramePacingPolicy.evaluateFrame(
            isVisible = true,
            isTransitionRunning = false,
            isTapFeedbackActive = false,
            kenBurnsEnabled = true,
            isPowerSaveMode = false,
            frameTimeNanos = nextBase + 16_666_667L,
            lastRenderedNanos = nextBase,
        )
        assertEquals(FramePacingMode.THROTTLED_30_FPS, d60Mid.mode)
        assertFalse(d60Mid.shouldRenderNow)
    }

    @Test
    fun `active transition or tap feedback runs at FULL_RATE on every vsync even in Battery Saver mode`() {
        val base = 2_000_000_000L

        val transitionDecision = FramePacingPolicy.evaluateFrame(
            isVisible = true,
            isTransitionRunning = true,
            isTapFeedbackActive = false,
            kenBurnsEnabled = false,
            isPowerSaveMode = true,
            frameTimeNanos = base + 8_333_333L,
            lastRenderedNanos = base,
        )
        assertEquals(FramePacingMode.FULL_RATE, transitionDecision.mode)
        assertTrue(transitionDecision.shouldRenderNow)

        val tapDecision = FramePacingPolicy.evaluateFrame(
            isVisible = true,
            isTransitionRunning = false,
            isTapFeedbackActive = true,
            kenBurnsEnabled = false,
            isPowerSaveMode = true,
            frameTimeNanos = base + 4_000_000L,
            lastRenderedNanos = base,
        )
        assertEquals(FramePacingMode.FULL_RATE, tapDecision.mode)
        assertTrue(tapDecision.shouldRenderNow)
    }
}
