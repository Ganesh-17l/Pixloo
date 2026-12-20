package com.framewall.app.engine.interaction

import com.framewall.app.core.geometry.FrameGeometryCalculator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FrameTapGestureRecognizerTest {

    private val bounds = FrameGeometryCalculator.calculate(1080, 2340) // 278, 1074, 776, 1560
    private val touchSlopPx = 24f

    @Test
    fun `valid quick single tap inside frame emits TapSkipEvent with clamped normalized origin`() {
        val recognizer = FrameTapGestureRecognizer()

        // Tap near center of frame (278 + 498/2 = 527.0, 1074 + 486/2 = 1317.0).
        assertTrue(recognizer.onActionDown(527f, 1317f, bounds, nowMs = 1_000L))
        assertTrue(recognizer.onActionMove(528.5f, 1318.5f, touchSlopPx))

        val event = recognizer.onActionUp(527f, 1317f, bounds, touchSlopPx, nowMs = 1_080L)
        assertNotNull(event)
        assertEquals(0.5f, event.originNormX, 0.01f)
        assertEquals(0.5f, event.originNormY, 0.01f)
        assertEquals(1_080L, event.timestampMs)

        // Tap right on the top-left edge (278, 1074) after cooldown -> clamped to [0.06f, 0.94f].
        assertTrue(recognizer.onActionDown(278f, 1074f, bounds, nowMs = 2_000L))
        val edgeEvent = recognizer.onActionUp(278f, 1074f, bounds, touchSlopPx, nowMs = 2_050L)
        assertNotNull(edgeEvent)
        assertEquals(0.06f, edgeEvent.originNormX, 1e-5f)
        assertEquals(0.06f, edgeEvent.originNormY, 1e-5f)
    }

    @Test
    fun `taps outside frame bounds do not engage press or emit skip`() {
        val recognizer = FrameTapGestureRecognizer()
        val outsidePoints = listOf(
            200f to 1300f,  // left
            800f to 1300f,  // right
            500f to 900f,   // above
            500f to 1700f,  // below
        )

        var time = 1_000L
        for ((x, y) in outsidePoints) {
            assertFalse(recognizer.onActionDown(x, y, bounds, nowMs = time))
            assertNull(recognizer.onActionUp(x, y, bounds, touchSlopPx, nowMs = time + 40L))
            assertNull(recognizer.onWallpaperTapCommand(x, y, bounds, nowMs = time + 500L))
            time += 1_000L
        }
    }

    @Test
    fun `movement exceeding effective slop cancels while small thumb roll succeeds`() {
        val recognizer = FrameTapGestureRecognizer()

        // Slight 30px thumb roll fits inside effectiveSlopPx = max(24 * 1.6, 40) = 40px.
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 500L, pointerId = 0))
        assertTrue(recognizer.onActionMove(530f, 1300f, touchSlopPx, pointerId = 0))
        assertNotNull(recognizer.onActionUp(530f, 1300f, bounds, touchSlopPx, nowMs = 590L))

        // Swipes >= 60px exceed effective slop and cancel immediately.
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 1_000L, pointerId = 0))
        assertFalse(recognizer.onActionMove(560f, 1300f, touchSlopPx, pointerId = 0))
        assertEquals(FrameTapGestureRecognizer.REJECT_MOVED, recognizer.lastRejectionReason)
        assertNull(recognizer.onActionUp(500f, 1300f, bounds, touchSlopPx, nowMs = 1_080L))

        // Direct up displacement exceeding slop without prior move event also cancels.
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 2_000L, pointerId = 0))
        assertNull(recognizer.onActionUp(560f, 1300f, bounds, touchSlopPx, nowMs = 2_060L))
        assertEquals(FrameTapGestureRecognizer.REJECT_MOVED, recognizer.lastRejectionReason)
    }

    @Test
    fun `default duration accepts 350ms thumb tap and rejects 450ms long press`() {
        val defaultRecognizer = FrameTapGestureRecognizer()

        assertTrue(defaultRecognizer.onActionDown(500f, 1300f, bounds, nowMs = 1_000L))
        assertNotNull(defaultRecognizer.onActionUp(500f, 1300f, bounds, touchSlopPx, nowMs = 1_350L))

        assertTrue(defaultRecognizer.onActionDown(500f, 1300f, bounds, nowMs = 2_000L))
        assertNull(defaultRecognizer.onActionUp(500f, 1300f, bounds, touchSlopPx, nowMs = 2_450L))
        assertEquals(FrameTapGestureRecognizer.REJECT_DURATION, defaultRecognizer.lastRejectionReason)
    }

    @Test
    fun `miui stationary short ACTION_CANCEL emits TapSkipEvent from down coordinates and deduplicates COMMAND_TAP`() {
        val recognizer = FrameTapGestureRecognizer()

        // Tap inside bottom-right of frame; slight 4px jitter during press.
        assertTrue(recognizer.onActionDown(680f, 1460f, bounds, nowMs = 1_000L, pointerId = 0))
        assertTrue(recognizer.onActionMove(683f, 1462.6f, touchSlopPx, pointerId = 0)) // ~4px displacement

        // MIUI intercepts release and delivers ACTION_CANCEL at t=80ms (synthetic 0,0 coords too).
        val cancelTap = recognizer.onActionCancel(
            x = 0f,
            y = 0f,
            bounds = bounds,
            touchSlopPx = touchSlopPx,
            nowMs = 1_080L,
        )
        assertNotNull(cancelTap)
        assertEquals(((680f - bounds.left) / bounds.width.toFloat()), cancelTap.originNormX, 1e-4f)
        assertEquals(((1460f - bounds.top) / bounds.height.toFloat()), cancelTap.originNormY, 1e-4f)
        assertEquals(1_080L, cancelTap.timestampMs)

        // Follow-up COMMAND_TAP within 300ms dedup window is ignored (no double skip).
        assertNull(recognizer.onWallpaperTapCommand(680f, 1460f, bounds, nowMs = 1_260L))
        assertEquals(FrameTapGestureRecognizer.REJECT_DEDUP, recognizer.lastRejectionReason)

        // Instant 5ms cancel also counts cleanly when stationary (`0..maxTapDurationMs`).
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 2_000L))
        assertNotNull(recognizer.onActionCancel(500f, 1300f, bounds, touchSlopPx, nowMs = 2_005L))
    }

    @Test
    fun `swipe, long-press, and multitouch ending in ACTION_CANCEL never trigger skip`() {
        val recognizer = FrameTapGestureRecognizer()

        // 1. Swipe up +60px -> ACTION_CANCEL (app drawer / notification gesture) -> must NOT skip.
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 1_000L, pointerId = 0))
        assertFalse(recognizer.onActionMove(500f, 1240f, touchSlopPx, pointerId = 0))
        assertNull(recognizer.onActionCancel(500f, 1240f, bounds, touchSlopPx, nowMs = 1_090L))

        // 2. Long press 500ms -> ACTION_CANCEL (MIUI launcher edit menu) -> must NOT skip.
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 2_000L, pointerId = 0))
        assertNull(recognizer.onActionCancel(500f, 1300f, bounds, touchSlopPx, nowMs = 2_500L))
        assertEquals(FrameTapGestureRecognizer.REJECT_DURATION, recognizer.lastRejectionReason)

        // 3. Multi-touch pinch -> ACTION_POINTER_DOWN -> ACTION_CANCEL -> must NOT skip.
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 3_000L, pointerId = 0))
        recognizer.onSecondaryPointerDown()
        assertNull(recognizer.onActionCancel(500f, 1300f, bounds, touchSlopPx, nowMs = 3_070L))
    }

    @Test
    fun `long press exceeding maxTapDurationMs returns null`() {
        val recognizer = FrameTapGestureRecognizer(maxTapDurationMs = 260L)

        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 1_000L))
        assertNull(recognizer.onActionUp(500f, 1300f, bounds, touchSlopPx, nowMs = 1_261L))
    }

    @Test
    fun `secondary pointer down and action cancel invalidate pending tap`() {
        val recognizer = FrameTapGestureRecognizer()

        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 1_000L))
        recognizer.onSecondaryPointerDown()
        assertNull(recognizer.onActionUp(500f, 1300f, bounds, touchSlopPx, nowMs = 1_050L))

        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 2_000L))
        recognizer.onActionCancel()
        assertNull(recognizer.onActionUp(500f, 1300f, bounds, touchSlopPx, nowMs = 2_050L))
    }

    @Test
    fun `command tap works alone and deduplicates after raw touch within window`() {
        val recognizer = FrameTapGestureRecognizer(
            commandTapDedupWindowMs = 250L,
            skipCooldownMs = 300L,
        )

        // Launcher sends only COMMAND_TAP (no raw touch events) -> accepted.
        val commandOnly = recognizer.onWallpaperTapCommand(524.5f, 1313.5f, bounds, nowMs = 1_000L)
        assertNotNull(commandOnly)

        // Raw touch tap after cooldown -> accepted.
        assertTrue(recognizer.onActionDown(400f, 1200f, bounds, nowMs = 2_000L))
        val rawEvent = recognizer.onActionUp(400f, 1200f, bounds, touchSlopPx, nowMs = 2_050L)
        assertNotNull(rawEvent)

        // MIUI/HyperOS sends duplicate COMMAND_TAP 40ms later -> deduplicated.
        assertNull(recognizer.onWallpaperTapCommand(400f, 1200f, bounds, nowMs = 2_090L))

        // Rapid multi-tap inside 300ms cooldown -> debounced.
        assertTrue(recognizer.onActionDown(400f, 1200f, bounds, nowMs = 2_150L))
        assertNull(recognizer.onActionUp(400f, 1200f, bounds, touchSlopPx, nowMs = 2_200L))

        // After cooldown + dedup window expires -> accepted again.
        assertNotNull(recognizer.onWallpaperTapCommand(600f, 1400f, bounds, nowMs = 2_400L))
    }

    @Test
    fun `monotonic timestamps remain responsive and deduplicated after multi-hour deep sleep jump`() {
        val recognizer = FrameTapGestureRecognizer()

        // Tap before sleep.
        assertTrue(recognizer.onActionDown(500f, 1300f, bounds, nowMs = 5_000L))
        assertNotNull(recognizer.onActionUp(500f, 1300f, bounds, touchSlopPx, nowMs = 5_060L))

        // Device sleeps for 6 hours; single monotonic elapsedRealtime jumps by 21_600_000 ms.
        val postSleepMs = 5_060L + 21_600_000L
        assertTrue(recognizer.onActionDown(520f, 1310f, bounds, nowMs = postSleepMs))
        val tapAfterSleep = recognizer.onActionUp(
            x = 520f,
            y = 1310f,
            bounds = bounds,
            touchSlopPx = touchSlopPx,
            nowMs = postSleepMs + 75L,
        )
        assertNotNull(tapAfterSleep)

        // Launcher COMMAND_TAP arriving right after must still be cleanly deduplicated.
        assertNull(
            recognizer.onWallpaperTapCommand(
                x = 520f,
                y = 1310f,
                bounds = bounds,
                nowMs = postSleepMs + 120L,
            ),
        )
    }

    @Test
    fun `replays real captured Redmi sequences including COMMAND_TAP before UP and swipe suppression`() {
        val recognizer = FrameTapGestureRecognizer()

        // Replay 1: Captured 19:13:07.512 sequence (`DOWN` -> `COMMAND_TAP` -> `UP`) triggers once only.
        assertTrue(recognizer.onActionDown(412f, 1340f, bounds, nowMs = 10_000L, pointerId = 0))
        val cmdFirst = recognizer.onWallpaperTapCommand(412f, 1340f, bounds, nowMs = 10_057L)
        assertNotNull(cmdFirst)
        assertNull(recognizer.onActionUp(412f, 1340f, bounds, touchSlopPx, nowMs = 10_060L))
        assertEquals(FrameTapGestureRecognizer.REJECT_COOLDOWN, recognizer.lastRejectionReason)

        // Replay 2: Captured 19:08:08.951 sequence (`DOWN` -> `UP` -> `COMMAND_TAP`) triggers once only.
        assertTrue(recognizer.onActionDown(578f, 1313f, bounds, nowMs = 11_000L, pointerId = 0))
        val upFirst = recognizer.onActionUp(578f, 1313f, bounds, touchSlopPx, nowMs = 11_081L)
        assertNotNull(upFirst)
        assertNull(recognizer.onWallpaperTapCommand(578f, 1313f, bounds, nowMs = 11_083L))
        assertEquals(FrameTapGestureRecognizer.REJECT_DEDUP, recognizer.lastRejectionReason)

        // Replay 3: Captured 19:11:20.852 Redmi app-drawer swipe (`DOWN` -> `MOVE` reject -> rogue `COMMAND_TAP` -> `UP`).
        assertTrue(recognizer.onActionDown(751f, 1554f, bounds, nowMs = 12_000L, pointerId = 0))
        assertFalse(recognizer.onActionMove(751f, 1200f, touchSlopPx, pointerId = 0, nowMs = 12_025L))
        assertEquals(FrameTapGestureRecognizer.REJECT_MOVED, recognizer.lastRejectionReason)
        assertNull(recognizer.onWallpaperTapCommand(743f, 1507f, bounds, nowMs = 12_047L))
        assertEquals(FrameTapGestureRecognizer.REJECT_MOVED, recognizer.lastRejectionReason)
        assertNull(recognizer.onActionUp(771f, 1078f, bounds, touchSlopPx, nowMs = 12_089L))
        assertEquals(FrameTapGestureRecognizer.REJECT_MOVED, recognizer.lastRejectionReason)
    }
}
