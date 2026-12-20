package com.framewall.app.data.media

import com.framewall.app.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * One-time safe migrator invoked on app launch to upgrade any fragile Photo Picker or
 * unpersisted `content://` URIs already stored in DataStore into durable app-private copies
 * without altering photo ordering, enabled states, or crop anchors.
 */
suspend fun migrateFragileUris(
    settingsRepository: SettingsRepository,
    uriAccessManager: UriAccessManager,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): Int = withContext(ioDispatcher) {
    val currentSettings = settingsRepository.settingsFlow.first()
    var migratedCount = 0

    val currentBg = currentSettings.backgroundWallpaperUri
    val newBg = if (currentBg != null && UriFragilityClassifier.isContentUri(currentBg)) {
        val durableBg = uriAccessManager.persistReadAccess(currentBg)
        if (durableBg != currentBg) {
            migratedCount++
            durableBg
        } else {
            null
        }
    } else {
        null
    }

    val photoReplacements = buildMap {
        for (item in currentSettings.photos) {
            if (UriFragilityClassifier.isContentUri(item.uri)) {
                val durable = uriAccessManager.persistReadAccess(item.uri)
                if (durable != item.uri) {
                    put(item.uri, durable)
                    migratedCount++
                }
            }
        }
    }

    if (newBg != null || photoReplacements.isNotEmpty()) {
        settingsRepository.replaceUriReferences(
            newBackgroundUri = newBg,
            photoUriReplacements = photoReplacements,
        )
    }
    migratedCount
}
