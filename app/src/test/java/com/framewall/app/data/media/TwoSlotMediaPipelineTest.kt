package com.framewall.app.data.media

import com.framewall.app.core.geometry.FrameGeometryCalculator
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.core.model.NormalizedCropRect
import com.framewall.app.core.model.TransitionPreset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TwoSlotMediaPipelineTest {

    private data class DecodeCall(
        val uri: String,
        val targetWidth: Int,
        val targetHeight: Int,
        val cropAnchor: CropAnchor,
        val customCrop: NormalizedCropRect? = null,
        val rotationDegrees: Int = 0,
    )

    private data class FakeAsset(
        val uri: String,
        val width: Int,
        val height: Int,
        val cropAnchor: CropAnchor,
        val customCrop: NormalizedCropRect? = null,
        val rotationDegrees: Int = 0,
    )

    private class RecordingFakeDecoder(
        private val brokenUris: Set<String> = emptySet(),
        private val gates: Map<String, CompletableDeferred<Unit>> = emptyMap(),
    ) : MediaDecoder<FakeAsset> {
        val calls = mutableListOf<DecodeCall>()

        override suspend fun decode(
            uri: String,
            targetWidth: Int,
            targetHeight: Int,
            cropAnchor: CropAnchor,
            customCrop: NormalizedCropRect?,
            rotationDegrees: Int,
        ): FakeAsset? {
            calls += DecodeCall(uri, targetWidth, targetHeight, cropAnchor, customCrop, rotationDegrees)
            gates[uri]?.await()
            if (uri in brokenUris) return null
            return FakeAsset(
                uri = uri,
                width = targetWidth,
                height = targetHeight,
                cropAnchor = cropAnchor,
                customCrop = customCrop,
                rotationDegrees = rotationDegrees,
            )
        }
    }

    private fun items(vararg uris: String): List<FramePhotoItem> =
        uris.map { FramePhotoItem(uri = it) }

    @Test
    fun `loads background, currentFrame, and nextFrame then commits circular transitions`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val settings = FrameSettings(
            backgroundWallpaperUri = "content://bg",
            photos = items("content://p0", "content://p1", "content://p2"),
            kenBurnsEnabled = true,
            activePhotoIndex = 0,
        )

        pipeline.configure(1080, 2340, bounds, settings)
        advanceUntilIdle()

        val snap0 = pipeline.currentSnapshot
        assertEquals(FakeAsset("content://bg", 1080, 2340, CropAnchor.CENTER), snap0.background?.asset)
        assertEquals(0, snap0.currentFrame?.index)
        assertEquals(FakeAsset("content://p0", 558, 544, CropAnchor.CENTER), snap0.currentFrame?.asset)
        assertEquals(1, snap0.nextFrame?.index)
        assertEquals(FakeAsset("content://p1", 558, 544, CropAnchor.CENTER), snap0.nextFrame?.asset)
        assertEquals(3, decoder.calls.size)

        // Commit 0 -> 1: promotes p1 synchronously, queues preload for p2 without re-decoding bg or p1.
        decoder.calls.clear()
        val newActive1 = pipeline.commitTransition()
        assertEquals(1, newActive1)
        assertEquals(1, pipeline.currentSnapshot.currentFrame?.index)
        assertNull(pipeline.currentSnapshot.nextFrame)
        advanceUntilIdle()

        assertEquals(listOf(DecodeCall("content://p2", 558, 544, CropAnchor.CENTER)), decoder.calls)
        assertEquals(2, pipeline.currentSnapshot.nextFrame?.index)

        // Commit 1 -> 2: promotes p2 and wraps nextFrame preload cleanly to index 0 (p0).
        decoder.calls.clear()
        val newActive2 = pipeline.commitTransition()
        assertEquals(2, newActive2)
        advanceUntilIdle()

        assertEquals(listOf(DecodeCall("content://p0", 558, 544, CropAnchor.CENTER)), decoder.calls)
        assertEquals(2, pipeline.currentSnapshot.currentFrame?.index)
        assertEquals(0, pipeline.currentSnapshot.nextFrame?.index)
    }

    @Test
    fun `non-decoding settings and autoLoopPaused trigger zero decodes while size or kenBurns updates re-decode frames only`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val settings = FrameSettings(
            backgroundWallpaperUri = "content://bg",
            photos = items("content://p0", "content://p1"),
            kenBurnsEnabled = true,
            activePhotoIndex = 0,
        )

        pipeline.configure(1080, 2340, bounds, settings)
        advanceUntilIdle()
        assertEquals(3, decoder.calls.size)

        // Non-decoding tweaks must emit ZERO decode calls.
        decoder.calls.clear()
        val updatedBounds = FrameGeometryCalculator.calculate(1080, 2340, offsetXpx = 15, offsetYpx = -12)
        pipeline.configure(
            1080,
            2340,
            updatedBounds,
            settings.copy(
                intervalSeconds = 180,
                transitionPreset = TransitionPreset.LIQUID_GLASS_RIPPLE,
                transitionDurationMs = 1200,
                cornerRadiusDp = 24f,
                showSubtleBorder = false,
                showSoftShadow = false,
                offsetXpx = 15,
                offsetYpx = -12,
                tapToSkipEnabled = false,
                autoLoopPaused = true,
            ),
        )
        advanceUntilIdle()
        assertTrue(decoder.calls.isEmpty())

        // Advancing activePhotoIndex via configure promotes already-cached nextFrame (p1) if matching, or updates.
        pipeline.configure(
            1080,
            2340,
            updatedBounds,
            settings.copy(activePhotoIndex = 1, kenBurnsEnabled = false),
        )
        advanceUntilIdle()
        // Background was NOT re-decoded; only frames decoded at exact 498x486 size.
        assertEquals(
            listOf(
                DecodeCall("content://p1", 498, 486, CropAnchor.CENTER),
                DecodeCall("content://p0", 498, 486, CropAnchor.CENTER),
            ),
            decoder.calls,
        )
        assertEquals(1, pipeline.currentSnapshot.currentFrame?.index)
        assertEquals(FakeAsset("content://p1", 498, 486, CropAnchor.CENTER), pipeline.currentSnapshot.currentFrame?.asset)
        assertEquals(0, pipeline.currentSnapshot.nextFrame?.index)
        assertEquals(FakeAsset("content://p0", 498, 486, CropAnchor.CENTER), pipeline.currentSnapshot.nextFrame?.asset)

        // Adjusting widthDeltaPx / heightDeltaPx changes bounds.width/height and triggers frame-only re-decode.
        decoder.calls.clear()
        val resizedBounds = FrameGeometryCalculator.calculate(
            1080,
            2340,
            widthDeltaPx = 12,
            heightDeltaPx = -8,
        )
        pipeline.configure(
            1080,
            2340,
            resizedBounds,
            settings.copy(kenBurnsEnabled = false, widthDeltaPx = 12, heightDeltaPx = -8, activePhotoIndex = 1),
        )
        advanceUntilIdle()
        assertEquals(
            listOf(
                DecodeCall("content://p1", 510, 478, CropAnchor.CENTER),
                DecodeCall("content://p0", 510, 478, CropAnchor.CENTER),
            ),
            decoder.calls,
        )
    }

    @Test
    fun `skips disabled photos cleanly and settles to null when all photos are deselected`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val settings = FrameSettings(
            backgroundWallpaperUri = "content://bg",
            photos = listOf(
                FramePhotoItem("content://p0", enabled = false),
                FramePhotoItem("content://p1", enabled = true, cropAnchor = CropAnchor.TOP),
                FramePhotoItem("content://p2", enabled = false),
                FramePhotoItem("content://p3", enabled = true, cropAnchor = CropAnchor.BOTTOM),
            ),
            kenBurnsEnabled = false,
            activePhotoIndex = 0,
        )

        pipeline.configure(1080, 2340, bounds, settings)
        advanceUntilIdle()

        // Active items are [p1 (0), p3 (1)]. Disabled p0 & p2 were never decoded!
        assertEquals(
            listOf(
                DecodeCall("content://bg", 1080, 2340, CropAnchor.CENTER),
                DecodeCall("content://p1", 498, 486, CropAnchor.TOP),
                DecodeCall("content://p3", 498, 486, CropAnchor.BOTTOM),
            ),
            decoder.calls,
        )
        assertEquals("content://p1", pipeline.currentSnapshot.currentFrame?.uri)
        assertEquals("content://p3", pipeline.currentSnapshot.nextFrame?.uri)

        // Single enabled photo -> current loaded, nextFrame = null cleanly.
        decoder.calls.clear()
        pipeline.configure(
            1080,
            2340,
            bounds,
            settings.copy(
                photos = listOf(
                    FramePhotoItem("content://p0", enabled = false),
                    FramePhotoItem("content://p1", enabled = true, cropAnchor = CropAnchor.TOP),
                ),
            ),
        )
        advanceUntilIdle()
        assertTrue(decoder.calls.isEmpty()) // p1 cache key already matched currentFrame!
        assertEquals("content://p1", pipeline.currentSnapshot.currentFrame?.uri)
        assertNull(pipeline.currentSnapshot.nextFrame)

        // All deselected -> clears both frame slots safely while keeping background.
        decoder.calls.clear()
        pipeline.configure(
            1080,
            2340,
            bounds,
            settings.copy(
                photos = listOf(
                    FramePhotoItem("content://p0", enabled = false),
                    FramePhotoItem("content://p1", enabled = false),
                ),
            ),
        )
        advanceUntilIdle()
        assertTrue(decoder.calls.isEmpty())
        assertNotNull(pipeline.currentSnapshot.background)
        assertNull(pipeline.currentSnapshot.currentFrame)
        assertNull(pipeline.currentSnapshot.nextFrame)
    }

    @Test
    fun `changing crop anchor on one photo re-decodes only the affected slot`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val initial = FrameSettings(
            backgroundWallpaperUri = "content://bg",
            photos = listOf(
                FramePhotoItem("content://p0", enabled = true, cropAnchor = CropAnchor.CENTER),
                FramePhotoItem("content://p1", enabled = true, cropAnchor = CropAnchor.CENTER),
            ),
            kenBurnsEnabled = false,
            activePhotoIndex = 0,
        )
        pipeline.configure(1080, 2340, bounds, initial)
        advanceUntilIdle()
        assertEquals(3, decoder.calls.size)

        // Change cropAnchor on p1 (nextFrame) ONLY -> p0 (currentFrame) & bg must NOT re-decode.
        decoder.calls.clear()
        val updatedNextAnchor = initial.copy(
            photos = listOf(
                FramePhotoItem("content://p0", enabled = true, cropAnchor = CropAnchor.CENTER),
                FramePhotoItem("content://p1", enabled = true, cropAnchor = CropAnchor.TOP),
            ),
        )
        pipeline.configure(1080, 2340, bounds, updatedNextAnchor)
        advanceUntilIdle()
        assertEquals(listOf(DecodeCall("content://p1", 498, 486, CropAnchor.TOP)), decoder.calls)
        assertEquals(CropAnchor.CENTER, pipeline.currentSnapshot.currentFrame?.asset?.cropAnchor)
        assertEquals(CropAnchor.TOP, pipeline.currentSnapshot.nextFrame?.asset?.cropAnchor)

        // Change cropAnchor on p0 (currentFrame) ONLY -> p1 (nextFrame) must NOT re-decode.
        decoder.calls.clear()
        val updatedCurrentAnchor = updatedNextAnchor.copy(
            photos = listOf(
                FramePhotoItem("content://p0", enabled = true, cropAnchor = CropAnchor.BOTTOM),
                FramePhotoItem("content://p1", enabled = true, cropAnchor = CropAnchor.TOP),
            ),
        )
        pipeline.configure(1080, 2340, bounds, updatedCurrentAnchor)
        advanceUntilIdle()
        assertEquals(listOf(DecodeCall("content://p0", 498, 486, CropAnchor.BOTTOM)), decoder.calls)
        assertEquals(CropAnchor.BOTTOM, pipeline.currentSnapshot.currentFrame?.asset?.cropAnchor)
        assertEquals(CropAnchor.TOP, pipeline.currentSnapshot.nextFrame?.asset?.cropAnchor)
    }

    @Test
    fun `toggling shuffle preserves currentFrame without re-decoding it and updates nextFrame via shuffle strategy`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val strategy = LoopOrderStrategy(Random(42))
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher, strategy)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val settings = FrameSettings(
            photos = items("content://p0", "content://p1", "content://p2", "content://p3"),
            kenBurnsEnabled = false,
            shuffleEnabled = false,
            activePhotoIndex = 0,
        )
        pipeline.configure(1080, 2340, bounds, settings)
        advanceUntilIdle()
        assertEquals(0, pipeline.currentSnapshot.currentFrame?.index)
        assertEquals(1, pipeline.currentSnapshot.nextFrame?.index)

        decoder.calls.clear()
        pipeline.configure(1080, 2340, bounds, settings.copy(shuffleEnabled = true))
        advanceUntilIdle()

        // Current slot stays p0 (not re-decoded); only next slot is chosen by shuffle (max 1 decode if != 1).
        assertEquals("content://p0", pipeline.currentSnapshot.currentFrame?.uri)
        assertTrue(decoder.calls.none { it.uri == "content://p0" })
        assertNotNull(pipeline.currentSnapshot.nextFrame)
        assertTrue(pipeline.currentSnapshot.nextFrame!!.index in 1..3)
    }

    @Test
    fun `skips broken uris circularly and settles cleanly when all uris are broken`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder(
            brokenUris = setOf("content://broken_0", "content://broken_2"),
        )
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)

        val bounds = FrameGeometryCalculator.calculate(1080, 2340)
        val partialBrokenSettings = FrameSettings(
            photos = items(
                "content://broken_0",
                "content://ok_1",
                "content://broken_2",
                "content://ok_3",
            ),
            kenBurnsEnabled = false,
            activePhotoIndex = 0,
        )

        pipeline.configure(1080, 2340, bounds, partialBrokenSettings)
        advanceUntilIdle()

        val snap = pipeline.currentSnapshot
        assertEquals(1, snap.currentFrame?.index)
        assertEquals("content://ok_1", snap.currentFrame?.uri)
        assertEquals(3, snap.nextFrame?.index)
        assertEquals("content://ok_3", snap.nextFrame?.uri)

        // Now all URIs broken -> tries each once without infinite looping and settles to null.
        decoder.calls.clear()
        val allBrokenDecoder = RecordingFakeDecoder(
            brokenUris = setOf("b0", "b1", "b2"),
        )
        val allBrokenPipeline = TwoSlotMediaPipeline(allBrokenDecoder, this, dispatcher)
        allBrokenPipeline.configure(
            1080,
            2340,
            bounds,
            FrameSettings(photos = items("b0", "b1", "b2"), kenBurnsEnabled = false),
        )
        advanceUntilIdle()

        assertEquals(3, allBrokenDecoder.calls.size)
        assertNull(allBrokenPipeline.currentSnapshot.currentFrame)
        assertNull(allBrokenPipeline.currentSnapshot.nextFrame)
        assertNull(allBrokenPipeline.commitTransition())
    }

    @Test
    fun `single photo list and empty list handle nextFrame cleanly without duplicate decodes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        pipeline.configure(
            1080,
            2340,
            bounds,
            FrameSettings(photos = items("content://only_one"), kenBurnsEnabled = false),
        )
        advanceUntilIdle()

        assertEquals(1, decoder.calls.size)
        assertNotNull(pipeline.currentSnapshot.currentFrame)
        assertEquals("content://only_one", pipeline.currentSnapshot.currentFrame?.uri)
        assertNull(pipeline.currentSnapshot.nextFrame)
        assertNull(pipeline.commitTransition())

        // Empty collection clears both slots cleanly.
        pipeline.configure(
            1080,
            2340,
            bounds,
            FrameSettings(photos = emptyList()),
        )
        advanceUntilIdle()

        assertNull(pipeline.currentSnapshot.currentFrame)
        assertNull(pipeline.currentSnapshot.nextFrame)
    }

    @Test
    fun `release cancels in-flight decodes and clears snapshot`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gate = CompletableDeferred<Unit>()
        val decoder = RecordingFakeDecoder(gates = mapOf("content://slow" to gate))
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        pipeline.configure(
            1080,
            2340,
            bounds,
            FrameSettings(
                backgroundWallpaperUri = "content://bg",
                photos = items("content://slow"),
                kenBurnsEnabled = false,
            ),
        )
        // Run background decode while frame decode suspends on gate.
        testScheduler.runCurrent()

        pipeline.release()
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(pipeline.currentSnapshot == MediaSnapshot<FakeAsset>())
        assertNull(pipeline.commitTransition())
    }

    @Test
    fun `DataStore echo after commitTransition does not cancel or lose in-flight nextFrame preload`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val p2Gate = CompletableDeferred<Unit>()
        val decoder = RecordingFakeDecoder(gates = mapOf("content://p2" to p2Gate))
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val settings = FrameSettings(
            photos = items("content://p0", "content://p1", "content://p2"),
            kenBurnsEnabled = false,
            activePhotoIndex = 0,
        )

        pipeline.configure(1080, 2340, bounds, settings)
        advanceUntilIdle()
        assertEquals(0, pipeline.currentSnapshot.currentFrame?.index)
        assertEquals(1, pipeline.currentSnapshot.nextFrame?.index)

        // Advance 0 -> 1; p2 preload is now actively suspended on p2Gate.
        val promoted = pipeline.commitTransition()
        assertEquals(1, promoted)
        testScheduler.runCurrent()
        assertNull(pipeline.currentSnapshot.nextFrame)

        // DataStore persists activePhotoIndex = 1 and echoes settings back into configure().
        decoder.calls.clear()
        pipeline.configure(1080, 2340, bounds, settings.copy(activePhotoIndex = 1))
        testScheduler.runCurrent()

        // Complete the in-flight preload; echo MUST NOT have cancelled it or lost nextFrame.
        p2Gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, pipeline.currentSnapshot.currentFrame?.index)
        assertEquals("content://p1", pipeline.currentSnapshot.currentFrame?.uri)
        assertEquals(2, pipeline.currentSnapshot.nextFrame?.index)
        assertEquals("content://p2", pipeline.currentSnapshot.nextFrame?.uri)
        // Ensure p2 wasn't decoded twice due to cancelling and restarting.
        assertTrue(decoder.calls.isEmpty())

        // A second configure echo when nextFrame is already loaded also triggers zero decodes.
        pipeline.configure(1080, 2340, bounds, settings.copy(activePhotoIndex = 1))
        advanceUntilIdle()
        assertTrue(decoder.calls.isEmpty())
        assertEquals(2, pipeline.currentSnapshot.nextFrame?.index)
    }

    @Test
    fun `ensureNextFrameLoaded self-heals after a transient decode failure`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var failP1Once = true
        val failedUris = mutableListOf<String>()
        val flakyDecoder = MediaDecoder<FakeAsset> { uri, targetWidth, targetHeight, cropAnchor, customCrop, rotationDegrees ->
            if (uri == "content://p1" && failP1Once) {
                failP1Once = false
                null
            } else {
                FakeAsset(uri, targetWidth, targetHeight, cropAnchor, customCrop, rotationDegrees)
            }
        }
        val pipeline = TwoSlotMediaPipeline(
            decoder = flakyDecoder,
            scope = this,
            ioDispatcher = dispatcher,
            onDecodeFailed = { failedUris += it },
        )
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        pipeline.configure(
            1080,
            2340,
            bounds,
            FrameSettings(
                photos = items("content://p0", "content://p1"),
                kenBurnsEnabled = false,
                activePhotoIndex = 0,
            ),
        )
        advanceUntilIdle()

        // First decode of p1 failed transiently, leaving currentFrame=p0 and nextFrame=null.
        assertEquals("content://p0", pipeline.currentSnapshot.currentFrame?.uri)
        assertNull(pipeline.currentSnapshot.nextFrame)
        assertEquals(listOf("content://p1"), failedUris)

        // Self-healing ensureNextFrameLoaded recovers p1 cleanly.
        pipeline.ensureNextFrameLoaded()
        advanceUntilIdle()

        assertEquals("content://p0", pipeline.currentSnapshot.currentFrame?.uri)
        assertNotNull(pipeline.currentSnapshot.nextFrame)
        assertEquals(1, pipeline.currentSnapshot.nextFrame?.index)
        assertEquals("content://p1", pipeline.currentSnapshot.nextFrame?.uri)
    }

    @Test
    fun `circular nextFrame lookup does not skip candidate when wrapping past excluded current index`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder(brokenUris = setOf("content://broken_2"))
        // Fixed Random whose shuffle places broken_2 (index 2) before ok_1 (index 1) while current=0.
        val pipeline = TwoSlotMediaPipeline(
            decoder = decoder,
            scope = this,
            ioDispatcher = dispatcher,
            loopOrderStrategy = LoopOrderStrategy(Random(2)),
        )
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        pipeline.configure(
            1080,
            2340,
            bounds,
            FrameSettings(
                photos = items("content://ok_0", "content://ok_1", "content://broken_2"),
                kenBurnsEnabled = false,
                shuffleEnabled = true,
                activePhotoIndex = 0,
            ),
        )
        advanceUntilIdle()

        assertEquals(0, pipeline.currentSnapshot.currentFrame?.index)
        assertEquals(1, pipeline.currentSnapshot.nextFrame?.index)
        assertEquals("content://ok_1", pipeline.currentSnapshot.nextFrame?.uri)
    }

    @Test
    fun `changing customCrop invalidates and re-decodes only the modified photo`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val initial = FrameSettings(
            backgroundWallpaperUri = "content://bg",
            photos = listOf(
                FramePhotoItem("content://p0"),
                FramePhotoItem("content://p1"),
            ),
            kenBurnsEnabled = false,
            activePhotoIndex = 0,
        )

        pipeline.configure(1080, 2340, bounds, initial)
        advanceUntilIdle()
        decoder.calls.clear()

        val custom = NormalizedCropRect(0.1f, 0.2f, 0.7f, 0.8f)
        val updated = initial.copy(
            photos = listOf(
                FramePhotoItem("content://p0"),
                FramePhotoItem("content://p1", customCrop = custom),
            ),
        )
        pipeline.configure(1080, 2340, bounds, updated)
        advanceUntilIdle()

        assertEquals(
            listOf(DecodeCall("content://p1", 498, 486, CropAnchor.CENTER, custom)),
            decoder.calls,
        )
        assertEquals(custom, pipeline.currentSnapshot.nextFrame?.asset?.customCrop)
    }

    @Test
    fun `changing rotationDegrees invalidates and re-decodes only the rotated photo`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val decoder = RecordingFakeDecoder()
        val pipeline = TwoSlotMediaPipeline(decoder, this, dispatcher)
        val bounds = FrameGeometryCalculator.calculate(1080, 2340)

        val initial = FrameSettings(
            backgroundWallpaperUri = "content://bg",
            photos = listOf(
                FramePhotoItem("content://p0"),
                FramePhotoItem("content://p1"),
            ),
            kenBurnsEnabled = false,
            activePhotoIndex = 0,
        )

        pipeline.configure(1080, 2340, bounds, initial)
        advanceUntilIdle()
        decoder.calls.clear()

        val rotated = initial.copy(
            photos = listOf(
                FramePhotoItem("content://p0"),
                FramePhotoItem("content://p1", rotationDegrees = 90),
            ),
        )
        pipeline.configure(1080, 2340, bounds, rotated)
        advanceUntilIdle()

        assertEquals(
            listOf(DecodeCall("content://p1", 498, 486, CropAnchor.CENTER, null, 90)),
            decoder.calls,
        )
        assertEquals(90, pipeline.currentSnapshot.nextFrame?.asset?.rotationDegrees)
    }
}
