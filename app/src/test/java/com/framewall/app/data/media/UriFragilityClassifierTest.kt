package com.framewall.app.data.media

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.emptyPreferences
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.data.settings.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class UriFragilityClassifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `classifies Android Photo Picker URIs as fragile and preserves internal media files`() {
        val fragileUris = listOf(
            "content://media/picker/0/com.android.providers.media.photopicker/media/123",
            "content://media/picker_get_content/0/com.android.providers.media.photopicker/media/456",
            "content://com.android.providers.media.photopicker/media/external/images/media/789",
            "content://media/picker/0/local/media/12?size=full",
        )
        fragileUris.forEach { uri ->
            assertTrue(UriFragilityClassifier.isFragilePickerUri(uri), "Expected fragile picker URI: $uri")
            assertTrue(UriFragilityClassifier.isContentUri(uri))
            assertFalse(UriFragilityClassifier.isInternalMediaFileUri(uri))
        }

        val durableFileUri = "file:///data/user/0/com.framewall.app/files/framewall_media/abc123.img"
        assertFalse(UriFragilityClassifier.isFragilePickerUri(durableFileUri))
        assertFalse(UriFragilityClassifier.isContentUri(durableFileUri))
        assertTrue(UriFragilityClassifier.isInternalMediaFileUri(durableFileUri))

        val safDocumentUri = "content://com.android.providers.media.documents/document/image%3A1001"
        assertFalse(UriFragilityClassifier.isFragilePickerUri(safDocumentUri))
        assertTrue(UriFragilityClassifier.isContentUri(safDocumentUri))
        assertFalse(UriFragilityClassifier.isInternalMediaFileUri(safDocumentUri))
    }

    @Test
    fun `migrateFragileUris upgrades fragile URIs in-place preserving order, enabled flags, and anchors`() = runTest {
        val file = File(tempFolder.newFolder(), "migrate_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = { file.toOkioPath() },
            ),
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = backgroundScope,
        )

        val cleanedSets = mutableListOf<Set<String>>()
        val fakeUriManager = object : UriAccessManager {
            override suspend fun persistReadAccess(uriString: String): String =
                if (UriFragilityClassifier.isFragilePickerUri(uriString)) {
                    val slug = uriString.substringAfterLast('/')
                    "file:///data/user/0/com.framewall.app/files/framewall_media/$slug.img"
                } else {
                    uriString
                }

            override suspend fun cleanupOrphanedFiles(activeUris: Set<String>) {
                cleanedSets += activeUris
            }
        }

        val repository = SettingsRepository(dataStore, fakeUriManager)
        val pickerBg = "content://media/picker/0/com.android.providers.media.photopicker/media/bg1"
        val picker1 = "content://media/picker/0/com.android.providers.media.photopicker/media/101"
        val picker2 = "content://media/picker_get_content/0/com.android.providers.media.photopicker/media/202"
        val safDoc = "content://com.android.providers.media.documents/document/image%3A303"

        repository.updateBackgroundWallpaperUri(pickerBg)
        repository.addPhotoUris(listOf(picker1, picker2, safDoc))
        repository.togglePhotoEnabled(picker2) // disable middle item
        repository.cyclePhotoCropAnchor(picker1) // TOP
        repository.cyclePhotoCropAnchor(picker2)
        repository.cyclePhotoCropAnchor(picker2) // BOTTOM
        repository.jumpToPhoto(safDoc) // active points at safDoc (active index 1)

        val dispatcher = StandardTestDispatcher(testScheduler)
        val migratedCount = migrateFragileUris(repository, fakeUriManager, dispatcher)
        assertEquals(3, migratedCount)

        val updated = repository.settingsFlow.first()
        assertEquals(
            "file:///data/user/0/com.framewall.app/files/framewall_media/bg1.img",
            updated.backgroundWallpaperUri,
        )
        assertEquals(
            listOf(
                FramePhotoItem(
                    uri = "file:///data/user/0/com.framewall.app/files/framewall_media/101.img",
                    enabled = true,
                    cropAnchor = CropAnchor.TOP,
                ),
                FramePhotoItem(
                    uri = "file:///data/user/0/com.framewall.app/files/framewall_media/202.img",
                    enabled = false,
                    cropAnchor = CropAnchor.BOTTOM,
                ),
                FramePhotoItem(
                    uri = safDoc,
                    enabled = true,
                    cropAnchor = CropAnchor.CENTER,
                ),
            ),
            updated.photos,
        )
        assertEquals(1, updated.activePhotoIndex)

        // Subsequent launch migration skips durable file:// and persisted SAF URIs cleanly.
        assertEquals(0, migrateFragileUris(repository, fakeUriManager, dispatcher))

        // Removing an unrelated photo must preserve disabled photo internal file in cleanup active set.
        repository.removePhotoUri(safDoc)
        assertEquals(
            setOf(
                "file:///data/user/0/com.framewall.app/files/framewall_media/bg1.img",
                "file:///data/user/0/com.framewall.app/files/framewall_media/101.img",
                "file:///data/user/0/com.framewall.app/files/framewall_media/202.img",
            ),
            cleanedSets.last(),
        )
    }
}
