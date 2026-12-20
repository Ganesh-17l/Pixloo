package com.framewall.app.core.geometry

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FrameGeometryCalculatorTest {

    @Test
    fun `reference 1080x2340 produces exact embedded pixel rectangle`() {
        val bounds = FrameGeometryCalculator.calculate(
            surfaceWidth = 1080,
            surfaceHeight = 2340,
        )

        assertEquals(278, bounds.left)
        assertEquals(1074, bounds.top)
        assertEquals(498, bounds.width)
        assertEquals(486, bounds.height)
        assertEquals(776, bounds.right)
        assertEquals(1560, bounds.bottom)

        assertEquals(498f / 486f, bounds.aspectRatio, 1e-6f)
        assertEquals(527f, bounds.centerX, 1e-5f)
        assertEquals(1317f, bounds.centerY, 1e-5f)
        // Intentionally offset from horizontal center (540f).
        assertNotEquals(1080f / 2f, bounds.centerX)
    }

    @Test
    fun `qhd plus 1440x3200 preserves normalized placement and target aspect ratio`() {
        val bounds = FrameGeometryCalculator.calculate(
            surfaceWidth = 1440,
            surfaceHeight = 3200,
        )

        val actualNormX = bounds.left.toFloat() / 1440f
        val actualNormY = bounds.top.toFloat() / 3200f

        assertTrue(
            abs(actualNormX - FrameGeometrySpec.NORM_X) <= 0.002f,
            "Expected normalized X near ${FrameGeometrySpec.NORM_X}, got $actualNormX",
        )
        assertTrue(
            abs(actualNormY - FrameGeometrySpec.NORM_Y) <= 0.002f,
            "Expected normalized Y near ${FrameGeometrySpec.NORM_Y}, got $actualNormY",
        )
        assertTrue(
            abs(bounds.aspectRatio - FrameGeometrySpec.TARGET_ASPECT_RATIO) <= 0.01f,
            "Expected aspectRatio within +-0.01 of ${FrameGeometrySpec.TARGET_ASPECT_RATIO}, got ${bounds.aspectRatio}",
        )
    }

    @Test
    fun `hd plus 720x1600 preserves normalized placement and target aspect ratio`() {
        val bounds = FrameGeometryCalculator.calculate(
            surfaceWidth = 720,
            surfaceHeight = 1600,
        )

        val actualNormX = bounds.left.toFloat() / 720f
        val actualNormY = bounds.top.toFloat() / 1600f

        assertTrue(
            abs(actualNormX - FrameGeometrySpec.NORM_X) <= 0.002f,
            "Expected normalized X near ${FrameGeometrySpec.NORM_X}, got $actualNormX",
        )
        assertTrue(
            abs(actualNormY - FrameGeometrySpec.NORM_Y) <= 0.002f,
            "Expected normalized Y near ${FrameGeometrySpec.NORM_Y}, got $actualNormY",
        )
        assertTrue(
            abs(bounds.aspectRatio - FrameGeometrySpec.TARGET_ASPECT_RATIO) <= 0.01f,
            "Expected aspectRatio within +-0.01 of ${FrameGeometrySpec.TARGET_ASPECT_RATIO}, got ${bounds.aspectRatio}",
        )
    }

    @Test
    fun `taller and shorter screens lock aspect ratio without stretching`() {
        val tallBounds = FrameGeometryCalculator.calculate(1080, 2600)
        val shortBounds = FrameGeometryCalculator.calculate(1080, 1920)

        assertEquals(498, tallBounds.width)
        assertEquals(486, tallBounds.height)
        assertEquals(498, shortBounds.width)
        assertEquals(486, shortBounds.height)
        assertTrue(abs(tallBounds.aspectRatio - FrameGeometrySpec.TARGET_ASPECT_RATIO) <= 0.01f)
        assertTrue(abs(shortBounds.aspectRatio - FrameGeometrySpec.TARGET_ASPECT_RATIO) <= 0.01f)
    }

    @Test
    fun `widthDeltaPx and heightDeltaPx expand shrink and clamp safely`() {
        val expanded = FrameGeometryCalculator.calculate(
            surfaceWidth = 1080,
            surfaceHeight = 2340,
            widthDeltaPx = 22,
            heightDeltaPx = -16,
        )
        assertEquals(520, expanded.width)
        assertEquals(470, expanded.height)
        assertEquals(278 + 520, expanded.right)
        assertEquals(1074 + 470, expanded.bottom)

        // Shrinking below minimum clamps cleanly at 64 px.
        val minClamped = FrameGeometryCalculator.calculate(
            surfaceWidth = 1080,
            surfaceHeight = 2340,
            widthDeltaPx = -1000,
            heightDeltaPx = -1000,
        )
        assertEquals(64, minClamped.width)
        assertEquals(64, minClamped.height)

        // Expanding beyond surface size clamps at surface bounds and pulls left/top to fit.
        val maxClamped = FrameGeometryCalculator.calculate(
            surfaceWidth = 1080,
            surfaceHeight = 2340,
            offsetXpx = 50,
            offsetYpx = 50,
            widthDeltaPx = 2000,
            heightDeltaPx = 5000,
        )
        assertEquals(1080, maxClamped.width)
        assertEquals(2340, maxClamped.height)
        assertEquals(0, maxClamped.left)
        assertEquals(0, maxClamped.top)
        assertEquals(1080, maxClamped.right)
        assertEquals(2340, maxClamped.bottom)
    }

    @Test
    fun `offsets shift position and clamp safely at all four screen edges`() {
        val shifted = FrameGeometryCalculator.calculate(
            surfaceWidth = 1080,
            surfaceHeight = 2340,
            offsetXpx = 15,
            offsetYpx = -20,
        )
        assertEquals(293, shifted.left)
        assertEquals(1054, shifted.top)
        assertEquals(791, shifted.right)
        assertEquals(1540, shifted.bottom)

        val clampedLeft = FrameGeometryCalculator.calculate(1080, 2340, offsetXpx = -1000, offsetYpx = 0)
        assertEquals(0, clampedLeft.left)
        assertEquals(498, clampedLeft.right)
        assertEquals(498, clampedLeft.width)

        val clampedRight = FrameGeometryCalculator.calculate(1080, 2340, offsetXpx = 1000, offsetYpx = 0)
        assertEquals(1080 - 498, clampedRight.left)
        assertEquals(1080, clampedRight.right)
        assertEquals(498, clampedRight.width)

        val clampedTop = FrameGeometryCalculator.calculate(1080, 2340, offsetXpx = 0, offsetYpx = -5000)
        assertEquals(0, clampedTop.top)
        assertEquals(486, clampedTop.bottom)
        assertEquals(486, clampedTop.height)

        val clampedBottom = FrameGeometryCalculator.calculate(1080, 2340, offsetXpx = 0, offsetYpx = 5000)
        assertEquals(2340 - 486, clampedBottom.top)
        assertEquals(2340, clampedBottom.bottom)
        assertEquals(486, clampedBottom.height)
    }

    @Test
    fun `contains returns true inside bounds and false outside bounds`() {
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        assertTrue(bounds.contains(278f, 1074f))
        assertTrue(bounds.contains(bounds.centerX, bounds.centerY))
        assertTrue(bounds.contains(775.99f, 1559.99f))

        assertFalse(bounds.contains(277.99f, 1200f))
        assertFalse(bounds.contains(776f, 1200f))
        assertFalse(bounds.contains(777f, 1200f))
        assertFalse(bounds.contains(500f, 1073.99f))
        assertFalse(bounds.contains(500f, 1560f))
        assertFalse(bounds.contains(500f, 1561f))
    }

    @Test
    fun `non positive surface dimensions fail fast`() {
        assertFailsWith<IllegalArgumentException> {
            FrameGeometryCalculator.calculate(0, 2340)
        }
        assertFailsWith<IllegalArgumentException> {
            FrameGeometryCalculator.calculate(1080, -1)
        }
    }
}
