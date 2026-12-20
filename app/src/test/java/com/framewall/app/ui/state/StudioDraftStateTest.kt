package com.framewall.app.ui.state

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.emptyPreferences
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.core.model.NormalizedCropRect
import com.framewall.app.core.model.TransitionPreset
import com.framewall.app.data.media.UriAccessManager
import com.framewall.app.data.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StudioDraftStateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `PhotosDraft detects pending changes accurately and isolates unrelated edits`() {
        val persisted = FrameSettings(
            backgroundWallpaperUri = "file:///bg.img",
            photos = listOf(
                FramePhotoItem("file:///p1.img", enabled = true),
                FramePhotoItem("file:///p2.img", enabled = false),
            ),
            offsetXpx = 12,
            transitionPreset = TransitionPreset.LIQUID_GLASS_RIPPLE,
        )

        val cleanDraft = PhotosDraft.fromSettings(persisted)
        assertFalse(cleanDraft.hasPendingChanges(persisted))

        // Changing Frame Fit or Motion in persisted settings does NOT mark Photos clean draft dirty.
        assertFalse(cleanDraft.hasPendingChanges(persisted.copy(offsetXpx = -20, kenBurnsEnabled = false)))

        // Toggling a photo, removing, adding, or changing background marks ONLY Photos dirty.
        val toggled = cleanDraft.togglePhotoEnabled("file:///p2.img")
        assertTrue(toggled.hasPendingChanges(persisted))
        assertEquals(2, toggled.activeCount)

        val removed = cleanDraft.removePhoto("file:///p1.img")
        assertTrue(removed.hasPendingChanges(persisted))

        val added = cleanDraft.addPhotoUris(listOf("file:///p3.img", "file:///p1.img"))
        assertTrue(added.hasPendingChanges(persisted))
        assertEquals(3, added.photos.size)

        val clearedBg = cleanDraft.copy(backgroundWallpaperUri = "")
        assertTrue(clearedBg.hasPendingChanges(persisted))

        val cropped = cleanDraft.updatePhotoCrop(
            uri = "file:///p1.img",
            customCrop = NormalizedCropRect(0.1f, 0.1f, 0.8f, 0.8f),
        )
        assertTrue(cropped.hasPendingChanges(persisted))

        val rotated = cleanDraft.updatePhotoTransform(
            uri = "file:///p1.img",
            customCrop = null,
            rotationDegrees = 90,
        )
        assertTrue(rotated.hasPendingChanges(persisted))
        assertEquals(90, rotated.photos.first().rotationDegrees)
    }

    @Test
    fun `FrameFitDraft detects pending changes and style presets accurately`() {
        val persisted = FrameSettings(
            offsetXpx = 4,
            offsetYpx = -6,
            widthDeltaPx = 10,
            heightDeltaPx = -4,
            cornerRadiusDp = 0f,
            showSubtleBorder = false,
            showSoftShadow = false,
        )

        val draft = FrameFitDraft.fromSettings(persisted)
        assertFalse(draft.hasPendingChanges(persisted))
        assertTrue(draft.isSeamlessFlat)

        // Tiny sub-0.1dp float noise does not count as unsaved edit.
        assertFalse(draft.copy(cornerRadiusDp = 0.05f).hasPendingChanges(persisted))

        // Offset / size changes mark dirty.
        assertTrue(draft.copy(offsetXpx = 5).hasPendingChanges(persisted))
        assertTrue(draft.copy(offsetYpx = 0).hasPendingChanges(persisted))
        assertTrue(draft.copy(widthDeltaPx = 12).hasPendingChanges(persisted))
        assertTrue(draft.copy(heightDeltaPx = 0).hasPendingChanges(persisted))

        // Soft Card vs Seamless Flat helper transitions.
        val softCard = draft.withSoftCardStyle()
        assertFalse(softCard.isSeamlessFlat)
        assertTrue(softCard.showSubtleBorder)
        assertTrue(softCard.showSoftShadow)
        assertEquals(FrameFitDraft.SOFT_CARD_CORNER_DP, softCard.cornerRadiusDp)
        assertTrue(softCard.hasPendingChanges(persisted))

        val backToFlat = softCard.withSeamlessFlatStyle()
        assertTrue(backToFlat.isSeamlessFlat)
        assertFalse(backToFlat.hasPendingChanges(persisted))

        val reset = draft.withResetAlignment()
        assertEquals(0, reset.offsetXpx)
        assertEquals(0, reset.offsetYpx)
        assertEquals(0, reset.widthDeltaPx)
        assertEquals(0, reset.heightDeltaPx)
        assertTrue(reset.hasPendingChanges(persisted))
    }

    @Test
    fun `MotionDraft detects pending changes strictly on timing and animation fields`() {
        val persisted = FrameSettings(
            transitionPreset = TransitionPreset.CARD_FLIP_3D,
            transitionDurationMs = 900,
            intervalSeconds = 60,
            kenBurnsEnabled = true,
            tapToSkipEnabled = true,
        )

        val draft = MotionDraft.fromSettings(persisted)
        assertFalse(draft.hasPendingChanges(persisted))

        // Changing photos/offsets externally doesn't dirty Motion.
        assertFalse(draft.hasPendingChanges(persisted.copy(offsetXpx = 25, cornerRadiusDp = 18f)))

        assertTrue(draft.copy(transitionPreset = TransitionPreset.ORGANIC_DISSOLVE).hasPendingChanges(persisted))
        assertTrue(draft.copy(transitionDurationMs = 1200).hasPendingChanges(persisted))
        assertTrue(draft.copy(intervalSeconds = 300).hasPendingChanges(persisted))
        assertTrue(draft.copy(kenBurnsEnabled = false).hasPendingChanges(persisted))
        assertTrue(draft.copy(tapToSkipEnabled = false).hasPendingChanges(persisted))
    }

    @Test
    fun `repository section apply commits independently and applyPhotosSection clears shuffle and pause`() = runTest {
        val cleanedSets = mutableListOf<Set<String>>()
        val fakeUriManager = object : UriAccessManager {
            override suspend fun persistReadAccess(uriString: String): String = uriString
            override suspend fun cleanupOrphanedFiles(activeUris: Set<String>) {
                cleanedSets += activeUris
            }
        }
        val repository = createRepository(fakeUriManager)

        // Pre-populate legacy shuffle/pause flags = true.
        repository.setShuffleEnabled(true)
        repository.setAutoLoopPaused(true)
        repository.addPhotoUris(listOf("file:///p1.img", "file:///p2.img", "file:///p3.img"))
        repository.jumpToPhoto("file:///p2.img") // activeIndex = 1

        // Apply Photos removes p1, keeps p2 active (now index 0), forces shuffle=false & paused=false, cleans orphans.
        repository.applyPhotosSection(
            backgroundWallpaperUri = "file:///bg.img",
            photos = listOf(
                FramePhotoItem("file:///p2.img", enabled = true, cropAnchor = CropAnchor.CENTER),
                FramePhotoItem("file:///p3.img", enabled = false, cropAnchor = CropAnchor.TOP),
            ),
        )
        val afterPhotos = repository.settingsFlow.first()
        assertEquals("file:///bg.img", afterPhotos.backgroundWallpaperUri)
        assertEquals(listOf("file:///p2.img", "file:///p3.img"), afterPhotos.photoUris)
        assertEquals(0, afterPhotos.activePhotoIndex)
        assertFalse(afterPhotos.shuffleEnabled)
        assertFalse(afterPhotos.autoLoopPaused)
        assertEquals(setOf("file:///bg.img", "file:///p2.img", "file:///p3.img"), cleanedSets.last())

        // Apply Frame Fit updates geometry/style without clobbering Photos or Motion.
        repository.applyFrameFitSection(
            offsetXpx = -14,
            offsetYpx = 22,
            widthDeltaPx = 8,
            heightDeltaPx = -6,
            cornerRadiusDp = 16f,
            showSubtleBorder = true,
            showSoftShadow = true,
        )
        val afterFit = repository.settingsFlow.first()
        assertEquals(-14, afterFit.offsetXpx)
        assertEquals(22, afterFit.offsetYpx)
        assertEquals(8, afterFit.widthDeltaPx)
        assertEquals(-6, afterFit.heightDeltaPx)
        assertEquals(16f, afterFit.cornerRadiusDp)
        assertTrue(afterFit.showSubtleBorder)
        assertTrue(afterFit.showSoftShadow)
        assertEquals("file:///bg.img", afterFit.backgroundWallpaperUri)

        // Apply Motion updates preset/timing without clobbering Frame Fit or Photos.
        repository.applyMotionSection(
            transitionPreset = TransitionPreset.LIQUID_GLASS_RIPPLE,
            transitionDurationMs = 1150,
            intervalSeconds = 300,
            kenBurnsEnabled = false,
            tapToSkipEnabled = false,
        )
        val afterMotion = repository.settingsFlow.first()
        assertEquals(TransitionPreset.LIQUID_GLASS_RIPPLE, afterMotion.transitionPreset)
        assertEquals(1150, afterMotion.transitionDurationMs)
        assertEquals(300, afterMotion.intervalSeconds)
        assertFalse(afterMotion.kenBurnsEnabled)
        assertFalse(afterMotion.tapToSkipEnabled)
        assertEquals(-14, afterMotion.offsetXpx)
        assertEquals(listOf("file:///p2.img", "file:///p3.img"), afterMotion.photoUris)
    }

    private fun TestScope.createRepository(uriAccessManager: UriAccessManager? = null): SettingsRepository {
        val file = File(tempFolder.newFolder(), "studio_draft_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = { file.toOkioPath() },
            ),
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = backgroundScope,
        )
        return SettingsRepository(dataStore, uriAccessManager)
    }
}
