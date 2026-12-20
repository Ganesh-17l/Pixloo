package com.framewall.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.core.model.TransitionPreset
import com.framewall.app.data.media.UriAccessManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsSerializationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `photo uri codec round-trips order and special characters verbatim`() {
        val uris = listOf(
            "content://com.android.providers.media.documents/document/image%3A1000012345?size=full&v=2#crop",
            "content://media/external/images/media/42?name=Summer \"2026\" [1,2]\\raw\nline2\t!",
            "file:///storage/emulated/0/Pictures/Moon & Stars (100%).jpg",
            "content://authority/a,b;c=d/äöü_🌙.png",
        )

        val encoded = PhotoUriListCodec.encode(uris)
        val decoded = PhotoUriListCodec.decode(encoded)

        assertEquals(uris, decoded)
        assertEquals(emptyList(), PhotoUriListCodec.decode(PhotoUriListCodec.encode(emptyList())))
        assertEquals(emptyList(), PhotoUriListCodec.decode(null))
        assertEquals(emptyList(), PhotoUriListCodec.decode("not valid json"))
    }

    @Test
    fun `repository preserves ordered photoUris across add, reorder, and remove`() = runTest {
        val repository = createRepository()

        val initial = listOf(
            "content://com.android.providers.media.documents/document/image%3A300?tag=z#1",
            "content://com.android.providers.media.documents/document/image%3A100?tag=a,b#2",
            "content://com.android.providers.media.documents/document/image%3A200?tag=\"m\"\\n#3",
        )
        repository.addPhotoUris(initial)
        assertEquals(initial, repository.settingsFlow.first().photoUris)

        // Appending preserves existing order and ignores duplicates.
        val fourth = "content://media/external/images/media/999?x=1&y=2"
        repository.addPhotoUris(listOf(initial[1], fourth))
        assertEquals(initial + fourth, repository.settingsFlow.first().photoUris)

        // Active index tracks the active photo URI across reorder.
        repository.updateActivePhotoIndex(1)
        val activeUriBeforeReorder = initial[1]
        val reordered = listOf(fourth, initial[2], activeUriBeforeReorder, initial[0])
        repository.reorderPhotoUris(reordered)

        val afterReorder = repository.settingsFlow.first()
        assertEquals(reordered, afterReorder.photoUris)
        assertEquals(2, afterReorder.activePhotoIndex)
        assertEquals(activeUriBeforeReorder, afterReorder.photoUris[afterReorder.activePhotoIndex])

        // Removing an earlier item adjusts activePhotoIndex without losing active item.
        repository.removePhotoUri(fourth)
        val afterRemove = repository.settingsFlow.first()
        assertEquals(listOf(initial[2], activeUriBeforeReorder, initial[0]), afterRemove.photoUris)
        assertEquals(1, afterRemove.activePhotoIndex)
    }

    @Test
    fun `interval and transition duration clamp to valid bounds`() = runTest {
        val repository = createRepository()

        repository.updateIntervalSeconds(1)
        assertEquals(FrameSettings.MIN_INTERVAL_SECONDS, repository.settingsFlow.first().intervalSeconds)

        repository.updateIntervalSeconds(5)
        assertEquals(5, repository.settingsFlow.first().intervalSeconds)

        repository.updateIntervalSeconds(100_000)
        assertEquals(FrameSettings.MAX_INTERVAL_SECONDS, repository.settingsFlow.first().intervalSeconds)

        repository.updateTransitionDurationMs(100)
        assertEquals(
            FrameSettings.MIN_TRANSITION_DURATION_MS,
            repository.settingsFlow.first().transitionDurationMs,
        )

        repository.updateTransitionDurationMs(350)
        assertEquals(350, repository.settingsFlow.first().transitionDurationMs)

        repository.updateTransitionDurationMs(5_000)
        assertEquals(
            FrameSettings.MAX_TRANSITION_DURATION_MS,
            repository.settingsFlow.first().transitionDurationMs,
        )
    }

    @Test
    fun `other settings clamp and persist accurately`() = runTest {
        val repository = createRepository()

        val defaults = repository.settingsFlow.first()
        assertEquals(FrameSettings(), defaults)
        assertEquals(0f, defaults.cornerRadiusDp)
        assertFalse(defaults.showSoftShadow)
        assertFalse(defaults.showSubtleBorder)
        assertEquals(0, defaults.widthDeltaPx)
        assertEquals(0, defaults.heightDeltaPx)
        assertTrue(defaults.tapToSkipEnabled)

        repository.updateBackgroundWallpaperUri("content://media/external/images/media/bg%201.jpg")
        repository.updateKenBurnsEnabled(false)
        repository.setTapToSkipEnabled(false)
        repository.updateShowSubtleBorder(true)
        repository.updateShowSoftShadow(true)
        repository.updateCornerRadiusDp(99f)
        repository.updateOffsets(offsetXpx = -150, offsetYpx = 150)
        repository.setWidthDeltaPx(-150)
        repository.setHeightDeltaPx(150)

        for (preset in TransitionPreset.entries) {
            repository.updateTransitionPreset(preset)
            assertEquals(preset, repository.settingsFlow.first().transitionPreset)
        }

        val updated = repository.settingsFlow.first()
        assertEquals("content://media/external/images/media/bg%201.jpg", updated.backgroundWallpaperUri)
        assertFalse(updated.kenBurnsEnabled)
        assertFalse(updated.tapToSkipEnabled)
        assertTrue(updated.showSubtleBorder)
        assertTrue(updated.showSoftShadow)
        assertEquals(FrameSettings.MAX_CORNER_RADIUS_DP, updated.cornerRadiusDp)
        assertEquals(FrameSettings.MIN_OFFSET_PX, updated.offsetXpx)
        assertEquals(FrameSettings.MAX_OFFSET_PX, updated.offsetYpx)
        assertEquals(FrameSettings.MIN_SIZE_DELTA_PX, updated.widthDeltaPx)
        assertEquals(FrameSettings.MAX_SIZE_DELTA_PX, updated.heightDeltaPx)

        repository.applySeamlessEmbeddedStyle()
        val seamless = repository.settingsFlow.first()
        assertEquals(0f, seamless.cornerRadiusDp)
        assertFalse(seamless.showSoftShadow)
        assertFalse(seamless.showSubtleBorder)

        repository.resetAlignment()
        val realigned = repository.settingsFlow.first()
        assertEquals(0, realigned.offsetXpx)
        assertEquals(0, realigned.offsetYpx)
        assertEquals(0, realigned.widthDeltaPx)
        assertEquals(0, realigned.heightDeltaPx)

        repository.updateCornerRadiusDp(-5f)
        assertEquals(FrameSettings.MIN_CORNER_RADIUS_DP, repository.settingsFlow.first().cornerRadiusDp)

        repository.updateCornerRadiusDp(Float.NaN)
        assertEquals(FrameSettings.DEFAULT_CORNER_RADIUS_DP, repository.settingsFlow.first().cornerRadiusDp)

        repository.updateBackgroundWallpaperUri(null)
        assertNull(repository.settingsFlow.first().backgroundWallpaperUri)

        repository.updateManifestUrl("  http://192.168.1.50:8080/version.json  ")
        assertEquals(
            "http://192.168.1.50:8080/version.json",
            repository.settingsFlow.first().updateManifestUrl,
        )

        repository.resetToDefaults()
        assertEquals(FrameSettings(), repository.settingsFlow.first())
    }

    @Test
    fun `corrupt file and io exception fall back to default settings`() = runTest {
        val file = File(tempFolder.newFolder(), "corrupt.preferences_pb")
        file.writeBytes(byteArrayOf(0x7F, 0x01, 0x02, 0x03, 0x10))

        val dataStore = PreferenceDataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = { file.toOkioPath() },
            ),
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = backgroundScope,
        )
        val repository = SettingsRepository(dataStore)
        assertEquals(FrameSettings(), repository.settingsFlow.first())

        val failingDataStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                throw IOException("Simulated disk read error")
            }

            override suspend fun updateData(
                transform: suspend (t: Preferences) -> Preferences,
            ): Preferences = emptyPreferences()
        }
        val failingRepository = SettingsRepository(failingDataStore)
        val recovered = failingRepository.settingsFlow.first()
        assertEquals(FrameSettings(), recovered)
        assertTrue(recovered.photoUris.isEmpty())
    }

    @Test
    fun `frame photo item codec round-trips items including customCrop, rotationDegrees, and legacy json`() {
        val items = listOf(
            FramePhotoItem(
                uri = "content://media/external/images/1?name=\"Summer\"\n🌙",
                enabled = true,
                cropAnchor = CropAnchor.TOP,
                customCrop = com.framewall.app.core.model.NormalizedCropRect(
                    left = 0.12f,
                    top = 0.08f,
                    right = 0.78f,
                    bottom = 0.72f,
                ),
                rotationDegrees = 90,
            ),
            FramePhotoItem(
                uri = "file:///data/user/0/framewall_media/abc.img",
                enabled = false,
                cropAnchor = CropAnchor.BOTTOM,
                customCrop = null,
                rotationDegrees = 270,
            ),
        )

        val encoded = FramePhotoListCodec.encode(items)
        val decoded = FramePhotoListCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals(items[0].uri, decoded[0].uri)
        assertEquals(items[0].enabled, decoded[0].enabled)
        assertEquals(items[0].cropAnchor, decoded[0].cropAnchor)
        assertEquals(0.12f, decoded[0].customCrop!!.left, 0.0001f)
        assertEquals(0.08f, decoded[0].customCrop!!.top, 0.0001f)
        assertEquals(0.78f, decoded[0].customCrop!!.right, 0.0001f)
        assertEquals(0.72f, decoded[0].customCrop!!.bottom, 0.0001f)
        assertEquals(90, decoded[0].rotationDegrees)
        assertEquals(items[1], decoded[1])

        // Legacy v1.0.x JSON missing "customCrop" and "rotationDegrees" defaults cleanly.
        val legacyJson = """[{"uri":"file:///legacy.img","enabled":true,"cropAnchor":"TOP"}]"""
        assertEquals(
            listOf(
                FramePhotoItem(
                    uri = "file:///legacy.img",
                    enabled = true,
                    cropAnchor = CropAnchor.TOP,
                    customCrop = null,
                    rotationDegrees = 0,
                ),
            ),
            FramePhotoListCodec.decode(legacyJson),
        )

        // Invalid rotation degrees normalize strictly onto 0/90/180/270.
        assertEquals(270, FramePhotoItem.normalizeRotationDegrees(-90))
        assertEquals(90, FramePhotoItem.normalizeRotationDegrees(450))
        assertEquals(180, FramePhotoItem.normalizeRotationDegrees(175))
        assertEquals(0, FramePhotoItem.normalizeRotationDegrees(360))

        assertEquals(emptyList(), FramePhotoListCodec.decode(null))
        assertEquals(emptyList(), FramePhotoListCodec.decode("invalid json"))
    }

    @Test
    fun `migrates legacy photo_uris key seamlessly on OTA upgrade`() = runTest {
        val file = File(tempFolder.newFolder(), "legacy_ota.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = { file.toOkioPath() },
            ),
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = backgroundScope,
        )

        val legacyUris = listOf("content://legacy/1", "content://legacy/2")
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("photo_uris")] = PhotoUriListCodec.encode(legacyUris)
        }

        val repository = SettingsRepository(dataStore)
        val migrated = repository.settingsFlow.first()
        assertEquals(
            listOf(
                FramePhotoItem("content://legacy/1", enabled = true, cropAnchor = CropAnchor.CENTER),
                FramePhotoItem("content://legacy/2", enabled = true, cropAnchor = CropAnchor.CENTER),
            ),
            migrated.photos,
        )
        assertEquals(legacyUris, migrated.photoUris)
    }

    @Test
    fun `photo collection toggles, anchors, move, jump, flags, and orphan cleanup persist cleanly`() = runTest {
        val cleanedSets = mutableListOf<Set<String>>()
        val fakeUriManager = object : UriAccessManager {
            override suspend fun persistReadAccess(uriString: String): String = uriString
            override suspend fun cleanupOrphanedFiles(activeUris: Set<String>) {
                cleanedSets += activeUris
            }
        }
        val repository = createRepository(fakeUriManager)

        repository.updateBackgroundWallpaperUri("content://bg")
        repository.addPhotoUris(listOf("u1", "u2", "u3"))

        // Toggle u2 disabled, then verify activePhotos excludes u2.
        repository.togglePhotoEnabled("u2")
        val afterDisable = repository.settingsFlow.first()
        assertEquals(listOf("u1", "u3"), afterDisable.activePhotos.map { it.uri })
        assertFalse(afterDisable.photos[1].enabled)

        // Cycle CropAnchor on u1: CENTER -> TOP -> BOTTOM -> CENTER.
        repository.cyclePhotoCropAnchor("u1")
        assertEquals(CropAnchor.TOP, repository.settingsFlow.first().photos[0].cropAnchor)
        repository.cyclePhotoCropAnchor("u1")
        assertEquals(CropAnchor.BOTTOM, repository.settingsFlow.first().photos[0].cropAnchor)
        repository.cyclePhotoCropAnchor("u1")
        assertEquals(CropAnchor.CENTER, repository.settingsFlow.first().photos[0].cropAnchor)

        // Jump to disabled u2 -> re-enables u2 and points activePhotoIndex to u2 in activePhotos.
        repository.jumpToPhoto("u2")
        val afterJump = repository.settingsFlow.first()
        assertTrue(afterJump.photos[1].enabled)
        assertEquals("u2", afterJump.activePhotos[afterJump.activePhotoIndex].uri)

        // Move u1 (index 0) -> index 2; u2 shifts to active index 0.
        repository.movePhoto(0, 2)
        val afterMove = repository.settingsFlow.first()
        assertEquals(listOf("u2", "u3", "u1"), afterMove.photoUris)
        assertEquals("u2", afterMove.activePhotos[afterMove.activePhotoIndex].uri)

        // Disable all, then enable u2, remove disabled (u3, u1), and check orphan cleanup.
        repository.setAllPhotosEnabled(false)
        assertTrue(repository.settingsFlow.first().activePhotos.isEmpty())
        repository.togglePhotoEnabled("u2")
        repository.removeDisabledPhotos()
        assertEquals(listOf("u2"), repository.settingsFlow.first().photoUris)
        assertEquals(setOf("content://bg", "u2"), cleanedSets.last())

        // Flags persist cleanly.
        repository.setShuffleEnabled(true)
        repository.setAutoLoopPaused(true)
        val flagged = repository.settingsFlow.first()
        assertTrue(flagged.shuffleEnabled)
        assertTrue(flagged.autoLoopPaused)

        // Clear background and all photos triggers cleanup with accurate remaining sets.
        repository.clearBackgroundWallpaper()
        assertNull(repository.settingsFlow.first().backgroundWallpaperUri)
        assertEquals(setOf("u2"), cleanedSets.last())

        repository.clearAllPhotos()
        assertTrue(repository.settingsFlow.first().photos.isEmpty())
        assertEquals(emptySet(), cleanedSets.last())
    }

    private fun TestScope.createRepository(uriAccessManager: UriAccessManager? = null): SettingsRepository {
        val file = File(tempFolder.newFolder(), "frame_wall_test.preferences_pb")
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
