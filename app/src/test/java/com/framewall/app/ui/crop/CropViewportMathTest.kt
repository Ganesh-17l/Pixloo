package com.framewall.app.ui.crop

import com.framewall.app.core.model.CropAnchor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CropViewportMathTest {

    @Test
    fun `portrait landscape ultrawide and square photos scale uniformly across all rotations with zero uncovered edges`() {
        val sources = listOf(
            1080 to 1920, // portrait 9:16
            1920 to 1080, // landscape 16:9
            2400 to 800,  // ultra-wide 3:1
            1000 to 1000, // square 1:1
        )
        val rotations = listOf(0, 90, 180, 270)
        val viewportW = 498f
        val viewportH = 486f

        for ((srcW, srcH) in sources) {
            for (rot in rotations) {
                for (zoom in listOf(1f, 1.85f, 4f)) {
                    val m = CropViewportMath.computeMetrics(
                        srcWidth = srcW,
                        srcHeight = srcH,
                        rotationDegrees = rot,
                        viewportWidth = viewportW,
                        viewportHeight = viewportH,
                        userZoom = zoom,
                        panX = 10_000f,
                        panY = -10_000f,
                    )

                    // Strictly uniform scale across X and Y (mathematically stretch-free)
                    assertEquals(m.totalScale, m.scaleX, 0.00001f)
                    assertEquals(m.totalScale, m.scaleY, 0.00001f)

                    // Post-rotation effective image completely covers viewport with zero uncovered edges
                    assertTrue(m.displayedWidth + 0.01f >= viewportW)
                    assertTrue(m.displayedHeight + 0.01f >= viewportH)
                    assertEquals(m.maxPanX, m.clampedPanX, 0.001f)
                    assertEquals(-m.maxPanY, m.clampedPanY, 0.001f)

                    val norm = CropViewportMath.toNormalizedCropRect(
                        srcWidth = srcW,
                        srcHeight = srcH,
                        rotationDegrees = rot,
                        viewportWidth = viewportW,
                        viewportHeight = viewportH,
                        userZoom = zoom,
                        panX = m.clampedPanX,
                        panY = m.clampedPanY,
                    )
                    assertTrue(norm.left >= 0f && norm.top >= 0f && norm.right <= 1f && norm.bottom <= 1f)
                    assertTrue(norm.right > norm.left && norm.bottom > norm.top)

                    // Exact round-trip NormalizedCropRect <-> (userZoom, panX, panY)
                    val restored = CropViewportMath.fromNormalizedCropRect(
                        crop = norm,
                        fallbackAnchor = CropAnchor.CENTER,
                        srcWidth = srcW,
                        srcHeight = srcH,
                        rotationDegrees = rot,
                        viewportWidth = viewportW,
                        viewportHeight = viewportH,
                    )
                    assertEquals(zoom, restored.userZoom, 0.02f)
                    assertEquals(m.clampedPanX, restored.panX, 0.8f)
                    assertEquals(m.clampedPanY, restored.panY, 0.8f)
                }
            }
        }
    }

    @Test
    fun `default cover state maps landscape photo to centered horizontal crop`() {
        val state = CropTransformState(userZoom = 1f, panX = 0f, panY = 0f)
        val norm = CropViewportMath.toNormalizedCropRect(
            srcWidth = 4000,
            srcHeight = 3000,
            rotationDegrees = 0,
            viewportWidth = 500f,
            viewportHeight = 500f,
            userZoom = state.userZoom,
            panX = state.panX,
            panY = state.panY,
        )
        assertEquals(0.125f, norm.left, 0.001f)
        assertEquals(0f, norm.top, 0.001f)
        assertEquals(0.875f, norm.right, 0.001f)
        assertEquals(1f, norm.bottom, 0.001f)
    }

    @Test
    fun `gesture clamping and 90-degree rotation clamping keep bounds covered`() {
        val zoomed = CropViewportMath.applyGesture(
            current = CropTransformState(),
            centroidRelX = -100f,
            centroidRelY = -100f,
            panDeltaX = 5000f,
            panDeltaY = 5000f,
            zoomChange = 2f,
            srcWidth = 4000,
            srcHeight = 3000,
            rotationDegrees = 0,
            viewportWidth = 500f,
            viewportHeight = 500f,
        )

        val norm = CropViewportMath.toNormalizedCropRect(
            srcWidth = 4000,
            srcHeight = 3000,
            rotationDegrees = 0,
            viewportWidth = 500f,
            viewportHeight = 500f,
            userZoom = zoomed.userZoom,
            panX = zoomed.panX,
            panY = zoomed.panY,
        )
        assertEquals(0f, norm.left, 0.001f)
        assertEquals(0f, norm.top, 0.001f)
        assertTrue(norm.right in 0.374f..0.376f)
        assertTrue(norm.bottom in 0.499f..0.501f)

        val rotatedState = CropViewportMath.rotateAndClampTransform(
            current = zoomed,
            clockwise = true,
            srcWidth = 4000,
            srcHeight = 3000,
            nextRotationDegrees = 90,
            viewportWidth = 498f,
            viewportHeight = 486f,
        )
        val rotNorm = CropViewportMath.toNormalizedCropRect(
            srcWidth = 4000,
            srcHeight = 3000,
            rotationDegrees = 90,
            viewportWidth = 498f,
            viewportHeight = 486f,
            userZoom = rotatedState.userZoom,
            panX = rotatedState.panX,
            panY = rotatedState.panY,
        )
        assertTrue(rotNorm.left >= 0f && rotNorm.top >= 0f && rotNorm.right <= 1f && rotNorm.bottom <= 1f)
    }
}
