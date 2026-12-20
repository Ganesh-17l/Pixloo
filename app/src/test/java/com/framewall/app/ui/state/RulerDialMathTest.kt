package com.framewall.app.ui.state

import com.framewall.app.core.model.FrameSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RulerDialMathTest {

    @Test
    fun `clampValue clamps safely into range even if bounds are swapped`() {
        assertEquals(0, RulerDialMath.clampValue(0, -120, 120))
        assertEquals(-120, RulerDialMath.clampValue(-500, -120, 120))
        assertEquals(120, RulerDialMath.clampValue(500, -120, 120))
        assertEquals(28, RulerDialMath.clampValue(99, 0, 28))
        assertEquals(0, RulerDialMath.clampValue(-4, 28, 0))
    }

    @Test
    fun `applyDragDeltaPx maps 1-to-1 scale drag and clamps boundaries`() {
        val spacing = 22f // ~8dp on xxhdpi
        // Dragging left (negative px) moves positive ticks under center needle -> increases value.
        assertEquals(5, RulerDialMath.applyDragDeltaPx(0, -spacing * 5f, spacing, -120, 120))
        // Dragging right (positive px) moves negative ticks under center needle -> decreases value.
        assertEquals(-4, RulerDialMath.applyDragDeltaPx(0, spacing * 4f, spacing, -120, 120))
        // Sub-half step rounds cleanly without premature jump.
        assertEquals(10, RulerDialMath.applyDragDeltaPx(10, -spacing * 0.4f, spacing, -120, 120))
        assertEquals(11, RulerDialMath.applyDragDeltaPx(10, -spacing * 0.6f, spacing, -120, 120))
        // Extreme drag clamps strictly inside min..max.
        assertEquals(120, RulerDialMath.applyDragDeltaPx(100, -spacing * 200f, spacing, -120, 120))
        assertEquals(-120, RulerDialMath.applyDragDeltaPx(-100, spacing * 200f, spacing, -120, 120))
    }

    @Test
    fun `visibleTickRange and tickXPosition stay bounded and symmetric around center`() {
        val spacing = 20f
        val range = RulerDialMath.visibleTickRange(
            centerValue = 0f,
            halfWidthPx = 100f,
            stepSpacingPx = spacing,
            minValue = -120,
            maxValue = 120,
        )
        assertTrue(0 in range)
        assertTrue(-5 in range && 5 in range)
        assertTrue(range.first >= -120 && range.last <= 120)

        // Clipped cleanly at corners min=0..max=28.
        val cornerRange = RulerDialMath.visibleTickRange(
            centerValue = 0f,
            halfWidthPx = 200f,
            stepSpacingPx = spacing,
            minValue = 0,
            maxValue = 28,
        )
        assertEquals(0, cornerRange.first)
        assertTrue(cornerRange.last <= 28)

        // Center tick aligns at centerX; positive ticks sit right, negative sit left.
        assertEquals(200f, RulerDialMath.tickXPosition(0, 0f, 200f, spacing))
        assertEquals(220f, RulerDialMath.tickXPosition(1, 0f, 200f, spacing))
        assertEquals(180f, RulerDialMath.tickXPosition(-1, 0f, 200f, spacing))
    }

    @Test
    fun `isMajorTick highlights every 5th step cleanly across negative and positive ticks`() {
        assertTrue(RulerDialMath.isMajorTick(0))
        assertTrue(RulerDialMath.isMajorTick(5))
        assertTrue(RulerDialMath.isMajorTick(-15))
        assertTrue(RulerDialMath.isMajorTick(120))
        assertFalse(RulerDialMath.isMajorTick(1))
        assertFalse(RulerDialMath.isMajorTick(-7))
        assertFalse(RulerDialMath.isMajorTick(28))
    }

    @Test
    fun `FrameFitDraft clamps ruler and position changes and detects diffs cleanly`() {
        val base = FrameSettings(
            offsetXpx = 10,
            offsetYpx = -12,
            widthDeltaPx = 6,
            heightDeltaPx = -8,
            cornerRadiusDp = 12f,
            showSubtleBorder = true,
            showSoftShadow = false,
        )
        val draft = FrameFitDraft.fromSettings(base)
        assertFalse(draft.hasPendingChanges(base))

        val extreme = draft.copy(
            widthDeltaPx = 500,
            heightDeltaPx = -500,
            offsetXpx = 300,
            cornerRadiusDp = 80f,
        ).clamped()
        assertEquals(FrameSettings.MAX_SIZE_DELTA_PX, extreme.widthDeltaPx)
        assertEquals(FrameSettings.MIN_SIZE_DELTA_PX, extreme.heightDeltaPx)
        assertEquals(FrameSettings.MAX_OFFSET_PX, extreme.offsetXpx)
        assertEquals(FrameSettings.MAX_CORNER_RADIUS_DP, extreme.cornerRadiusDp)
        assertTrue(extreme.hasPendingChanges(base))

        val reset = draft.withResetAlignment()
        assertEquals(0, reset.widthDeltaPx)
        assertEquals(0, reset.heightDeltaPx)
        assertEquals(0, reset.offsetXpx)
        assertEquals(0, reset.offsetYpx)
        assertEquals(12f, reset.cornerRadiusDp)
    }
}
