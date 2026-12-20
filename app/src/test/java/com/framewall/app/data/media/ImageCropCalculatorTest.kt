package com.framewall.app.data.media

import com.framewall.app.core.geometry.FrameGeometryCalculator
import com.framewall.app.core.model.CropAnchor
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ImageCropCalculatorTest {

    @Test
    fun `computeFrameTargetSize applies 1_12 bleed factor when Ken Burns is enabled`() {
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val bleedSize = ImageCropCalculator.computeFrameTargetSize(bounds, kenBurnsEnabled = true)
        assertEquals(558, bleedSize.width)
        assertEquals(544, bleedSize.height)

        val exactSize = ImageCropCalculator.computeFrameTargetSize(bounds, kenBurnsEnabled = false)
        assertEquals(498, exactSize.width)
        assertEquals(486, exactSize.height)
    }

    @Test
    fun `center crop plan covers target and stays inside decode bounds for all orientations`() {
        val cases = listOf(
            4000 to 3000, // Landscape
            3000 to 4000, // Portrait
            2000 to 2000, // Square
            6000 to 1200, // Ultra-wide panorama
            1200 to 6000, // Ultra-tall panorama
            300 to 200,   // Smaller than target
        )
        val targets = listOf(
            479 to 467,
            536 to 523,
            1080 to 2340,
        )

        for ((targetW, targetH) in targets) {
            for ((srcW, srcH) in cases) {
                val plan = ImageCropCalculator.computeCenterCropPlan(
                    sourceWidth = srcW,
                    sourceHeight = srcH,
                    targetWidth = targetW,
                    targetHeight = targetH,
                )

                assertTrue(plan.decodeWidth >= targetW)
                assertTrue(plan.decodeHeight >= targetH)
                assertEquals(targetW, plan.cropRect.width)
                assertEquals(targetH, plan.cropRect.height)
                assertTrue(plan.cropRect.left >= 0)
                assertTrue(plan.cropRect.top >= 0)
                assertTrue(plan.cropRect.right <= plan.decodeWidth)
                assertTrue(plan.cropRect.bottom <= plan.decodeHeight)

                // Verify centered alignment within 1px integer rounding tolerance.
                val leftMargin = plan.cropRect.left
                val rightMargin = plan.decodeWidth - plan.cropRect.right
                val topMargin = plan.cropRect.top
                val bottomMargin = plan.decodeHeight - plan.cropRect.bottom
                assertTrue(abs(leftMargin - rightMargin) <= 1)
                assertTrue(abs(topMargin - bottomMargin) <= 1)
            }
        }
    }

    @Test
    fun `downscales large sources without redundant upscaling`() {
        // 4000x3000 into 479x467: height is the limiting axis (467/3000), decodeHeight == 467.
        val landscapePlan = ImageCropCalculator.computeCenterCropPlan(4000, 3000, 479, 467)
        assertEquals(623, landscapePlan.decodeWidth)
        assertEquals(467, landscapePlan.decodeHeight)
        assertEquals(0, landscapePlan.cropRect.top)
        assertEquals(467, landscapePlan.cropRect.bottom)

        // 6000x1200 ultra-wide into 1080x2340 background: height scales to 2340, width to 11700.
        val panoBackground = ImageCropCalculator.computeCenterCropPlan(6000, 1200, 1080, 2340)
        assertEquals(11700, panoBackground.decodeWidth)
        assertEquals(2340, panoBackground.decodeHeight)
        assertEquals(1080, panoBackground.cropRect.width)
        assertEquals(2340, panoBackground.cropRect.height)
    }

    @Test
    fun `invalid or non positive dimensions fail fast`() {
        val validBounds = FrameGeometryCalculator.calculate(1080, 2340)
        assertFailsWith<IllegalArgumentException> {
            ImageCropCalculator.computeFrameTargetSize(validBounds.copy(width = 0), kenBurnsEnabled = true)
        }
        assertFailsWith<IllegalArgumentException> {
            ImageCropCalculator.computeFrameTargetSize(validBounds.copy(height = -5), kenBurnsEnabled = false)
        }

        assertFailsWith<IllegalArgumentException> {
            ImageCropCalculator.computeCenterCropPlan(0, 1000, 479, 467)
        }
        assertFailsWith<IllegalArgumentException> {
            ImageCropCalculator.computeCenterCropPlan(1000, -1, 479, 467)
        }
        assertFailsWith<IllegalArgumentException> {
            ImageCropCalculator.computeCenterCropPlan(1000, 1000, 0, 467)
        }
        assertFailsWith<IllegalArgumentException> {
            ImageCropCalculator.computeCenterCropPlan(1000, 1000, 479, 0)
        }
    }

    @Test
    fun `crop anchor shifts vertical slice for portrait photos and keeps horizontal centered`() {
        // Portrait 3000x4000 into 498x486 -> decode 498x664, vertical slack = 178px.
        val topPlan = ImageCropCalculator.computeCenterCropPlan(3000, 4000, 498, 486, CropAnchor.TOP)
        val centerPlan = ImageCropCalculator.computeCenterCropPlan(3000, 4000, 498, 486, CropAnchor.CENTER)
        val bottomPlan = ImageCropCalculator.computeCenterCropPlan(3000, 4000, 498, 486, CropAnchor.BOTTOM)

        assertTrue(topPlan.cropRect.top < centerPlan.cropRect.top)
        assertTrue(centerPlan.cropRect.top < bottomPlan.cropRect.top)

        listOf(topPlan, centerPlan, bottomPlan).forEach { plan ->
            assertEquals(498, plan.cropRect.width)
            assertEquals(486, plan.cropRect.height)
            assertEquals(0, plan.cropRect.left)
            assertTrue(plan.cropRect.top >= 0)
            assertTrue(plan.cropRect.right <= plan.decodeWidth)
            assertTrue(plan.cropRect.bottom <= plan.decodeHeight)
        }

        // Landscape 4000x3000 into 498x486 -> horizontal slack stays centered regardless of anchor.
        val landTop = ImageCropCalculator.computeCenterCropPlan(4000, 3000, 498, 486, CropAnchor.TOP)
        val landCenter = ImageCropCalculator.computeCenterCropPlan(4000, 3000, 498, 486, CropAnchor.CENTER)
        val landBottom = ImageCropCalculator.computeCenterCropPlan(4000, 3000, 498, 486, CropAnchor.BOTTOM)

        assertEquals(landCenter.cropRect, landTop.cropRect)
        assertEquals(landCenter.cropRect, landBottom.cropRect)
        assertEquals(75, landCenter.cropRect.left)
        assertEquals(0, landCenter.cropRect.top)
        assertEquals(498, landCenter.cropRect.width)
        assertEquals(486, landCenter.cropRect.height)
    }

    @Test
    fun `computeCropPlan with customCrop frames upper-left face crop cleanly without gaps`() {
        // 4000x3000 source with user zooming into upper-left square-ish region [0.05..0.45, 0.08..0.60]
        val custom = com.framewall.app.core.model.NormalizedCropRect(
            left = 0.05f,
            top = 0.08f,
            right = 0.45f,
            bottom = 0.60f,
        )
        val plan = ImageCropCalculator.computeCropPlan(
            sourceWidth = 4000,
            sourceHeight = 3000,
            targetWidth = 498,
            targetHeight = 486,
            anchor = CropAnchor.CENTER,
            customCrop = custom,
        )

        assertTrue(plan.decodeWidth >= 498)
        assertTrue(plan.decodeHeight >= 486)
        assertEquals(498, plan.cropRect.width)
        assertEquals(486, plan.cropRect.height)
        assertTrue(plan.cropRect.left >= 0)
        assertTrue(plan.cropRect.top >= 0)
        assertTrue(plan.cropRect.right <= plan.decodeWidth)
        assertTrue(plan.cropRect.bottom <= plan.decodeHeight)
        // Upper-left origin should keep crop near top-left of decoded scaled image.
        assertTrue(plan.cropRect.left < plan.decodeWidth / 3)
        assertTrue(plan.cropRect.top < plan.decodeHeight / 3)
    }

    @Test
    fun `computeCropPlan with customCrop respects Ken Burns 1_12x bleed and edge clamping`() {
        // Edge-hugging bottom-right custom crop on 2000x3000 portrait photo
        val edgeCrop = com.framewall.app.core.model.NormalizedCropRect(
            left = 0.50f,
            top = 0.65f,
            right = 1.0f,
            bottom = 1.0f,
        )
        val bleedSize = ImageCropCalculator.computeFrameTargetSize(
            com.framewall.app.core.geometry.FrameBounds(0, 0, 498, 486, 498, 486),
            kenBurnsEnabled = true,
        )
        val plan = ImageCropCalculator.computeCropPlan(
            sourceWidth = 2000,
            sourceHeight = 3000,
            targetWidth = bleedSize.width,
            targetHeight = bleedSize.height,
            customCrop = edgeCrop,
        )

        assertEquals(bleedSize.width, plan.cropRect.width)
        assertEquals(bleedSize.height, plan.cropRect.height)
        assertTrue(plan.cropRect.left >= 0)
        assertTrue(plan.cropRect.top >= 0)
        assertTrue(plan.cropRect.right <= plan.decodeWidth)
        assertTrue(plan.cropRect.bottom <= plan.decodeHeight)
    }

    @Test
    fun `computeCropPlan handles 90 and 270 degree rotations with swapped axes and customCrop`() {
        val custom = com.framewall.app.core.model.NormalizedCropRect(
            left = 0.05f,
            top = 0.10f,
            right = 0.65f,
            bottom = 0.70f,
        )

        // Pre-rotation 4000x3000 becomes post-rotation 3000x4000 under 90° and 270° turns.
        val plan90 = ImageCropCalculator.computeCropPlan(
            sourceWidth = 4000,
            sourceHeight = 3000,
            targetWidth = 498,
            targetHeight = 486,
            customCrop = custom,
            rotationDegrees = 90,
        )
        // After 90° rotation, pre-rotation crop width x height becomes 486 x 498 -> 498 x 486!
        assertEquals(486, plan90.cropRect.width)
        assertEquals(498, plan90.cropRect.height)
        assertTrue(plan90.decodeWidth > plan90.decodeHeight)
        assertTrue(plan90.cropRect.right <= plan90.decodeWidth)
        assertTrue(plan90.cropRect.bottom <= plan90.decodeHeight)

        val plan270 = ImageCropCalculator.computeCropPlan(
            sourceWidth = 4000,
            sourceHeight = 3000,
            targetWidth = 498,
            targetHeight = 486,
            customCrop = custom,
            rotationDegrees = 270,
        )
        assertEquals(486, plan270.cropRect.width)
        assertEquals(498, plan270.cropRect.height)
        assertEquals(plan90.decodeWidth, plan270.decodeWidth)
        assertEquals(plan90.decodeHeight, plan270.decodeHeight)
        assertTrue(plan270.cropRect.left >= 0)
        assertTrue(plan270.cropRect.top >= 0)
        assertTrue(plan270.cropRect.right <= plan270.decodeWidth)
        assertTrue(plan270.cropRect.bottom <= plan270.decodeHeight)

        // Center-aligned 180° rotation keeps target dimensions intact and in bounds.
        val plan180 = ImageCropCalculator.computeCropPlan(
            sourceWidth = 4000,
            sourceHeight = 3000,
            targetWidth = 498,
            targetHeight = 486,
            customCrop = custom,
            rotationDegrees = 180,
        )
        assertEquals(498, plan180.cropRect.width)
        assertEquals(486, plan180.cropRect.height)
        assertTrue(plan180.cropRect.right <= plan180.decodeWidth)
        assertTrue(plan180.cropRect.bottom <= plan180.decodeHeight)
    }
}
