package com.framewall.app.engine.animation

import com.framewall.app.data.media.ImageCropCalculator
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KenBurnsMotionCalculatorTest {

    @Test
    fun `disabled ken burns always returns exact identity transform`() {
        for (index in 0..7) {
            val transform = KenBurnsMotionCalculator.computeTransform(
                photoIndex = index,
                progress = 0.5f,
                enabled = false,
                bitmapWidth = 536,
                bitmapHeight = 523,
                frameWidth = 479,
                frameHeight = 467,
            )
            assertEquals(KenBurnsTransform.IDENTITY, transform)
        }
    }

    @Test
    fun `all six profiles stay strictly within bleed envelope with zero exposed edges`() {
        val frameW = 479
        val frameH = 467
        val bmpW = 536
        val bmpH = 523

        for (photoIndex in 0 until 6) {
            for (step in 0..50) {
                val progress = step / 50f
                val transform = KenBurnsMotionCalculator.computeTransform(
                    photoIndex = photoIndex,
                    progress = progress,
                    enabled = true,
                    bitmapWidth = bmpW,
                    bitmapHeight = bmpH,
                    frameWidth = frameW,
                    frameHeight = frameH,
                )

                assertTrue(
                    transform.scale in 1.0f..ImageCropCalculator.KEN_BURNS_BLEED_FACTOR,
                    "Scale out of bleed bounds for profile $photoIndex at t=$progress: ${transform.scale}",
                )

                val coverScale = max(frameW.toFloat() / bmpW, frameH.toFloat() / bmpH)
                val effectiveScale = coverScale * transform.scale
                val drawW = bmpW * effectiveScale
                val drawH = bmpH * effectiveScale

                val dx = (frameW - drawW) * 0.5f + transform.translateNormX * frameW
                val dy = (frameH - drawH) * 0.5f + transform.translateNormY * frameH

                assertTrue(dx <= 1e-4f, "Left edge exposed ($dx) for profile $photoIndex at t=$progress")
                assertTrue(dy <= 1e-4f, "Top edge exposed ($dy) for profile $photoIndex at t=$progress")
                assertTrue(
                    dx + drawW >= frameW - 1e-4f,
                    "Right edge exposed (${dx + drawW} < $frameW) for profile $photoIndex at t=$progress",
                )
                assertTrue(
                    dy + drawH >= frameH - 1e-4f,
                    "Bottom edge exposed (${dy + drawH} < $frameH) for profile $photoIndex at t=$progress",
                )
            }
        }
    }

    @Test
    fun `motion evolves continuously without abrupt jumps`() {
        val steps = 100
        for (photoIndex in 0 until 6) {
            var prev = KenBurnsMotionCalculator.computeTransform(
                photoIndex = photoIndex,
                progress = 0f,
                enabled = true,
                bitmapWidth = 536,
                bitmapHeight = 523,
                frameWidth = 479,
                frameHeight = 467,
            )
            for (i in 1..steps) {
                val curr = KenBurnsMotionCalculator.computeTransform(
                    photoIndex = photoIndex,
                    progress = i.toFloat() / steps.toFloat(),
                    enabled = true,
                    bitmapWidth = 536,
                    bitmapHeight = 523,
                    frameWidth = 479,
                    frameHeight = 467,
                )
                assertTrue(abs(curr.scale - prev.scale) < 0.01f)
                assertTrue(abs(curr.translateNormX - prev.translateNormX) < 0.01f)
                assertTrue(abs(curr.translateNormY - prev.translateNormY) < 0.01f)
                prev = curr
            }
        }
    }
}
