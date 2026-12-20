package com.framewall.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.core.model.TransitionPreset
import com.framewall.app.data.media.AndroidUriAccessManager
import com.framewall.app.data.media.UriAccessManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val SETTINGS_DATASTORE_NAME = "frame_wall_settings"

val Context.frameWallDataStore: DataStore<Preferences> by preferencesDataStore(
    name = SETTINGS_DATASTORE_NAME,
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Reactive Jetpack DataStore Preferences repository for [FrameSettings].
 */
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val uriAccessManager: UriAccessManager? = null,
) {
    constructor(context: Context) : this(
        dataStore = context.applicationContext.frameWallDataStore,
        uriAccessManager = AndroidUriAccessManager(context.applicationContext),
    )

    /**
     * Emits the latest [FrameSettings] whenever persisted preferences change.
     * Falls back to default settings if an [IOException] occurs while reading DataStore.
     */
    val settingsFlow: Flow<FrameSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map(::mapPreferencesToSettings)

    suspend fun updateBackgroundWallpaperUri(uri: String?) {
        var remainingUris: Set<String> = emptySet()
        dataStore.edit { prefs ->
            val sanitized = uri?.takeIf { it.isNotBlank() }
            if (sanitized == null) {
                prefs.remove(Keys.BACKGROUND_WALLPAPER_URI)
            } else {
                prefs[Keys.BACKGROUND_WALLPAPER_URI] = sanitized
            }
            remainingUris = collectReferencedUris(prefs)
        }
        uriAccessManager?.cleanupOrphanedFiles(remainingUris)
    }

    suspend fun clearBackgroundWallpaper() {
        updateBackgroundWallpaperUri(null)
    }

    /**
     * Replaces migrated URIs (for example fragile picker URIs upgraded to durable internal files)
     * in-place while preserving exact photo ordering, enabled flags, crop anchors, and active index.
     */
    suspend fun replaceUriReferences(
        newBackgroundUri: String?,
        photoUriReplacements: Map<String, String>,
    ) {
        if (newBackgroundUri == null && photoUriReplacements.isEmpty()) return
        dataStore.edit { prefs ->
            if (!newBackgroundUri.isNullOrBlank()) {
                prefs[Keys.BACKGROUND_WALLPAPER_URI] = newBackgroundUri
            }
            if (photoUriReplacements.isNotEmpty()) {
                val existing = resolveStoredPhotos(prefs)
                var anyPhotoChanged = false
                val updated = existing.map { item ->
                    val replacement = photoUriReplacements[item.uri]
                    if (!replacement.isNullOrBlank() && replacement != item.uri) {
                        anyPhotoChanged = true
                        item.copy(uri = replacement)
                    } else {
                        item
                    }
                }
                if (anyPhotoChanged) {
                    savePhotos(prefs, updated)
                }
            }
        }
    }

    suspend fun updatePhotoUris(uris: List<String>) {
        val cleaned = uris.filter { it.isNotBlank() }.distinct()
        var remainingUris: Set<String> = emptySet()
        dataStore.edit { prefs ->
            val existingByUri = resolveStoredPhotos(prefs).associateBy { it.uri }
            val updated = cleaned.map { uri ->
                existingByUri[uri] ?: FramePhotoItem(uri = uri)
            }
            savePhotos(prefs, updated)
            val activeCount = updated.count { it.enabled }
            val currentIndex = prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(currentIndex, activeCount)
            remainingUris = collectReferencedUris(prefs)
        }
        uriAccessManager?.cleanupOrphanedFiles(remainingUris)
    }

    suspend fun addPhotoUris(newUris: List<String>) {
        val additions = newUris.filter { it.isNotBlank() }.distinct()
        if (additions.isEmpty()) return

        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            val existingSet = existing.asSequence().map { it.uri }.toSet()
            val addedItems = additions
                .filter { it !in existingSet }
                .map { FramePhotoItem(uri = it, enabled = true, cropAnchor = CropAnchor.CENTER) }
            val merged = existing + addedItems
            savePhotos(prefs, merged)
            val activeCount = merged.count { it.enabled }
            val currentIndex = prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(currentIndex, activeCount)
        }
    }

    suspend fun togglePhotoEnabled(uri: String) {
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            if (existing.none { it.uri == uri }) return@edit

            val oldActive = existing.filter { it.enabled }
            val oldActiveIndex = prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0
            val oldActiveUri = oldActive.getOrNull(oldActiveIndex)?.uri

            val updated = existing.map { item ->
                if (item.uri == uri) item.copy(enabled = !item.enabled) else item
            }
            savePhotos(prefs, updated)

            val newActive = updated.filter { it.enabled }
            val nextIndex = if (oldActiveUri != null) {
                val preserved = newActive.indexOfFirst { it.uri == oldActiveUri }
                if (preserved >= 0) preserved else oldActiveIndex
            } else {
                0
            }
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(nextIndex, newActive.size)
        }
    }

    suspend fun setAllPhotosEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            if (existing.isEmpty()) return@edit

            val oldActiveUri = existing
                .filter { it.enabled }
                .getOrNull(prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0)
                ?.uri

            val updated = existing.map { it.copy(enabled = enabled) }
            savePhotos(prefs, updated)

            val newActive = updated.filter { it.enabled }
            val nextIndex = if (enabled && oldActiveUri != null) {
                newActive.indexOfFirst { it.uri == oldActiveUri }.takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(nextIndex, newActive.size)
        }
    }

    suspend fun cyclePhotoCropAnchor(uri: String) {
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            if (existing.none { it.uri == uri }) return@edit

            val updated = existing.map { item ->
                if (item.uri == uri) {
                    val nextAnchor = when (item.cropAnchor) {
                        CropAnchor.CENTER -> CropAnchor.TOP
                        CropAnchor.TOP -> CropAnchor.BOTTOM
                        CropAnchor.BOTTOM -> CropAnchor.CENTER
                    }
                    item.copy(cropAnchor = nextAnchor)
                } else {
                    item
                }
            }
            savePhotos(prefs, updated)
        }
    }

    suspend fun removePhotoUri(uri: String) {
        var remainingUris: Set<String> = emptySet()
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            if (existing.none { it.uri == uri }) return@edit

            val oldActive = existing.filter { it.enabled }
            val oldActiveIndex = prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0
            val removedActiveIndex = oldActive.indexOfFirst { it.uri == uri }

            val updated = existing.filterNot { it.uri == uri }
            savePhotos(prefs, updated)

            val newActiveCount = updated.count { it.enabled }
            val nextIndex = when {
                newActiveCount == 0 -> 0
                removedActiveIndex in 0 until oldActiveIndex -> oldActiveIndex - 1
                else -> oldActiveIndex
            }
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(nextIndex, newActiveCount)
            remainingUris = collectReferencedUris(prefs)
        }
        uriAccessManager?.cleanupOrphanedFiles(remainingUris)
    }

    suspend fun removeDisabledPhotos() {
        var remainingUris: Set<String> = emptySet()
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            val updated = existing.filter { it.enabled }
            if (updated.size == existing.size) return@edit

            savePhotos(prefs, updated)
            val currentIndex = prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(currentIndex, updated.size)
            remainingUris = collectReferencedUris(prefs)
        }
        uriAccessManager?.cleanupOrphanedFiles(remainingUris)
    }

    suspend fun clearAllPhotos() {
        var remainingUris: Set<String> = emptySet()
        dataStore.edit { prefs ->
            savePhotos(prefs, emptyList())
            prefs[Keys.ACTIVE_PHOTO_INDEX] = 0
            remainingUris = collectReferencedUris(prefs)
        }
        uriAccessManager?.cleanupOrphanedFiles(remainingUris)
    }

    suspend fun movePhoto(fromIndex: Int, toIndex: Int) {
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs).toMutableList()
            if (fromIndex !in existing.indices || toIndex !in existing.indices || fromIndex == toIndex) {
                return@edit
            }

            val oldActiveUri = existing
                .filter { it.enabled }
                .getOrNull(prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0)
                ?.uri

            val moved = existing.removeAt(fromIndex)
            existing.add(toIndex, moved)
            savePhotos(prefs, existing)

            val newActive = existing.filter { it.enabled }
            val nextIndex = if (oldActiveUri != null) {
                newActive.indexOfFirst { it.uri == oldActiveUri }.takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(nextIndex, newActive.size)
        }
    }

    suspend fun jumpToPhoto(uri: String) {
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            if (existing.none { it.uri == uri }) return@edit

            val updated = existing.map { item ->
                if (item.uri == uri && !item.enabled) item.copy(enabled = true) else item
            }
            savePhotos(prefs, updated)

            val activeIndex = updated
                .filter { it.enabled }
                .indexOfFirst { it.uri == uri }
                .coerceAtLeast(0)
            prefs[Keys.ACTIVE_PHOTO_INDEX] = activeIndex
        }
    }

    suspend fun reorderPhotoUris(orderedUris: List<String>) {
        val cleaned = orderedUris.filter { it.isNotBlank() }.distinct()
        var remainingUris: Set<String> = emptySet()
        dataStore.edit { prefs ->
            val existing = resolveStoredPhotos(prefs)
            val existingByUri = existing.associateBy { it.uri }
            val oldActiveUri = existing
                .filter { it.enabled }
                .getOrNull(prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0)
                ?.uri

            val reordered = cleaned.map { uri ->
                existingByUri[uri] ?: FramePhotoItem(uri = uri)
            }
            savePhotos(prefs, reordered)

            val newActive = reordered.filter { it.enabled }
            val nextIndex = if (oldActiveUri != null) {
                newActive.indexOfFirst { it.uri == oldActiveUri }.takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(nextIndex, newActive.size)
            remainingUris = collectReferencedUris(prefs)
        }
        uriAccessManager?.cleanupOrphanedFiles(remainingUris)
    }

    suspend fun updateIntervalSeconds(intervalSeconds: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.INTERVAL_SECONDS] = FrameSettings.clampIntervalSeconds(intervalSeconds)
        }
    }

    suspend fun updateTransitionPreset(preset: TransitionPreset) {
        dataStore.edit { prefs ->
            prefs[Keys.TRANSITION_PRESET] = preset.name
        }
    }

    suspend fun updateTransitionDurationMs(durationMs: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.TRANSITION_DURATION_MS] =
                FrameSettings.clampTransitionDurationMs(durationMs)
        }
    }

    suspend fun updateKenBurnsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.KEN_BURNS_ENABLED] = enabled
        }
    }

    suspend fun updateCornerRadiusDp(cornerRadiusDp: Float) {
        dataStore.edit { prefs ->
            prefs[Keys.CORNER_RADIUS_DP] = FrameSettings.clampCornerRadiusDp(cornerRadiusDp)
        }
    }

    suspend fun updateShowSubtleBorder(show: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_SUBTLE_BORDER] = show
        }
    }

    suspend fun updateShowSoftShadow(show: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHOW_SOFT_SHADOW] = show
        }
    }

    suspend fun updateOffsetXpx(offsetXpx: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.OFFSET_X_PX] = FrameSettings.clampOffsetPx(offsetXpx)
        }
    }

    suspend fun updateOffsetYpx(offsetYpx: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.OFFSET_Y_PX] = FrameSettings.clampOffsetPx(offsetYpx)
        }
    }

    suspend fun updateOffsets(offsetXpx: Int, offsetYpx: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.OFFSET_X_PX] = FrameSettings.clampOffsetPx(offsetXpx)
            prefs[Keys.OFFSET_Y_PX] = FrameSettings.clampOffsetPx(offsetYpx)
        }
    }

    suspend fun setWidthDeltaPx(delta: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.WIDTH_DELTA_PX] = FrameSettings.clampSizeDeltaPx(delta)
        }
    }

    suspend fun setHeightDeltaPx(delta: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.HEIGHT_DELTA_PX] = FrameSettings.clampSizeDeltaPx(delta)
        }
    }

    suspend fun applySeamlessEmbeddedStyle() {
        dataStore.edit { prefs ->
            prefs[Keys.CORNER_RADIUS_DP] = 0f
            prefs[Keys.SHOW_SOFT_SHADOW] = false
            prefs[Keys.SHOW_SUBTLE_BORDER] = false
        }
    }

    suspend fun resetAlignment() {
        dataStore.edit { prefs ->
            prefs[Keys.OFFSET_X_PX] = FrameSettings.DEFAULT_OFFSET_PX
            prefs[Keys.OFFSET_Y_PX] = FrameSettings.DEFAULT_OFFSET_PX
            prefs[Keys.WIDTH_DELTA_PX] = FrameSettings.DEFAULT_SIZE_DELTA_PX
            prefs[Keys.HEIGHT_DELTA_PX] = FrameSettings.DEFAULT_SIZE_DELTA_PX
        }
    }

    suspend fun updateActivePhotoIndex(index: Int) {
        dataStore.edit { prefs ->
            val activeCount = resolveStoredPhotos(prefs).count { it.enabled }
            prefs[Keys.ACTIVE_PHOTO_INDEX] = FrameSettings.clampActivePhotoIndex(index, activeCount)
        }
    }

    suspend fun setTapToSkipEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.TAP_TO_SKIP_ENABLED] = enabled
        }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.SHUFFLE_ENABLED] = enabled
        }
    }

    suspend fun setAutoLoopPaused(paused: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.AUTO_LOOP_PAUSED] = paused
        }
    }

    suspend fun updateManifestUrl(url: String) {
        val cleaned = url.trim()
        dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(Keys.UPDATE_MANIFEST_URL)
            } else {
                prefs[Keys.UPDATE_MANIFEST_URL] = cleaned
            }
        }
    }

    suspend fun resetToDefaults() {
        dataStore.edit { prefs ->
            prefs.clear()
        }
        uriAccessManager?.cleanupOrphanedFiles(emptySet())
    }

    /**
     * Atomically commits the Photos tab draft (`backgroundWallpaperUri` + ordered `photos`),
     * forces `shuffleEnabled = false` and `autoLoopPaused = false`, preserves the active
     * photo index when the active URI remains enabled, and cleans up orphaned local copies.
     */
    suspend fun applyPhotosSection(
        backgroundWallpaperUri: String?,
        photos: List<FramePhotoItem>,
    ) {
        val cleanedBg = backgroundWallpaperUri?.takeIf { it.isNotBlank() }
        val cleanedPhotos = photos.filter { it.uri.isNotBlank() }.distinctBy { it.uri }
        var remainingUris: Set<String> = emptySet()

        dataStore.edit { prefs ->
            val oldActiveUri = resolveStoredPhotos(prefs)
                .filter { it.enabled }
                .getOrNull(prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0)
                ?.uri

            if (cleanedBg == null) {
                prefs.remove(Keys.BACKGROUND_WALLPAPER_URI)
            } else {
                prefs[Keys.BACKGROUND_WALLPAPER_URI] = cleanedBg
            }

            savePhotos(prefs, cleanedPhotos)
            prefs[Keys.SHUFFLE_ENABLED] = false
            prefs[Keys.AUTO_LOOP_PAUSED] = false

            val newActive = cleanedPhotos.filter { it.enabled }
            val nextIndex = if (oldActiveUri != null) {
                newActive.indexOfFirst { it.uri == oldActiveUri }.takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            prefs[Keys.ACTIVE_PHOTO_INDEX] =
                FrameSettings.clampActivePhotoIndex(nextIndex, newActive.size)
            remainingUris = collectReferencedUris(prefs)
        }
        uriAccessManager?.cleanupOrphanedFiles(remainingUris)
    }

    /**
     * Atomically commits the Frame Fit & Style tab settings in a single DataStore transaction.
     */
    suspend fun applyFrameFitSection(
        offsetXpx: Int,
        offsetYpx: Int,
        widthDeltaPx: Int,
        heightDeltaPx: Int,
        cornerRadiusDp: Float,
        showSubtleBorder: Boolean,
        showSoftShadow: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.OFFSET_X_PX] = FrameSettings.clampOffsetPx(offsetXpx)
            prefs[Keys.OFFSET_Y_PX] = FrameSettings.clampOffsetPx(offsetYpx)
            prefs[Keys.WIDTH_DELTA_PX] = FrameSettings.clampSizeDeltaPx(widthDeltaPx)
            prefs[Keys.HEIGHT_DELTA_PX] = FrameSettings.clampSizeDeltaPx(heightDeltaPx)
            prefs[Keys.CORNER_RADIUS_DP] = FrameSettings.clampCornerRadiusDp(cornerRadiusDp)
            prefs[Keys.SHOW_SUBTLE_BORDER] = showSubtleBorder
            prefs[Keys.SHOW_SOFT_SHADOW] = showSoftShadow
        }
    }

    /**
     * Atomically commits the Motion & Timing tab settings in a single DataStore transaction.
     */
    suspend fun applyMotionSection(
        transitionPreset: TransitionPreset,
        transitionDurationMs: Int,
        intervalSeconds: Int,
        kenBurnsEnabled: Boolean,
        tapToSkipEnabled: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.TRANSITION_PRESET] = transitionPreset.name
            prefs[Keys.TRANSITION_DURATION_MS] =
                FrameSettings.clampTransitionDurationMs(transitionDurationMs)
            prefs[Keys.INTERVAL_SECONDS] = FrameSettings.clampIntervalSeconds(intervalSeconds)
            prefs[Keys.KEN_BURNS_ENABLED] = kenBurnsEnabled
            prefs[Keys.TAP_TO_SKIP_ENABLED] = tapToSkipEnabled
        }
    }

    private fun resolveStoredPhotos(prefs: Preferences): List<FramePhotoItem> {
        val encodedItems = prefs[Keys.PHOTO_ITEMS]
        if (encodedItems != null) {
            return FramePhotoListCodec.decode(encodedItems)
        }
        // Seamless OTA migration from legacy `photo_uris` key.
        val legacyUris = PhotoUriListCodec.decode(prefs[Keys.PHOTO_URIS])
        return legacyUris.map { uri ->
            FramePhotoItem(uri = uri, enabled = true, cropAnchor = CropAnchor.CENTER)
        }
    }

    private fun savePhotos(prefs: androidx.datastore.preferences.core.MutablePreferences, items: List<FramePhotoItem>) {
        prefs[Keys.PHOTO_ITEMS] = FramePhotoListCodec.encode(items)
        prefs[Keys.PHOTO_URIS] = PhotoUriListCodec.encode(items.map { it.uri })
    }

    private fun collectReferencedUris(prefs: Preferences): Set<String> = buildSet {
        prefs[Keys.BACKGROUND_WALLPAPER_URI]?.takeIf { it.isNotBlank() }?.let(::add)
        resolveStoredPhotos(prefs).forEach { add(it.uri) }
    }

    private fun mapPreferencesToSettings(prefs: Preferences): FrameSettings {
        val photos = resolveStoredPhotos(prefs)
        val presetName = prefs[Keys.TRANSITION_PRESET]
        val preset = TransitionPreset.entries.firstOrNull { it.name == presetName }
            ?: TransitionPreset.SILK_CROSSFADE

        return FrameSettings(
            backgroundWallpaperUri = prefs[Keys.BACKGROUND_WALLPAPER_URI],
            photos = photos,
            intervalSeconds = prefs[Keys.INTERVAL_SECONDS]
                ?: FrameSettings.DEFAULT_INTERVAL_SECONDS,
            transitionPreset = preset,
            transitionDurationMs = prefs[Keys.TRANSITION_DURATION_MS]
                ?: FrameSettings.DEFAULT_TRANSITION_DURATION_MS,
            kenBurnsEnabled = prefs[Keys.KEN_BURNS_ENABLED] ?: true,
            cornerRadiusDp = prefs[Keys.CORNER_RADIUS_DP]
                ?: FrameSettings.DEFAULT_CORNER_RADIUS_DP,
            showSubtleBorder = prefs[Keys.SHOW_SUBTLE_BORDER] ?: false,
            showSoftShadow = prefs[Keys.SHOW_SOFT_SHADOW] ?: false,
            offsetXpx = prefs[Keys.OFFSET_X_PX] ?: FrameSettings.DEFAULT_OFFSET_PX,
            offsetYpx = prefs[Keys.OFFSET_Y_PX] ?: FrameSettings.DEFAULT_OFFSET_PX,
            widthDeltaPx = prefs[Keys.WIDTH_DELTA_PX] ?: FrameSettings.DEFAULT_SIZE_DELTA_PX,
            heightDeltaPx = prefs[Keys.HEIGHT_DELTA_PX] ?: FrameSettings.DEFAULT_SIZE_DELTA_PX,
            activePhotoIndex = prefs[Keys.ACTIVE_PHOTO_INDEX] ?: 0,
            tapToSkipEnabled = prefs[Keys.TAP_TO_SKIP_ENABLED] ?: true,
            shuffleEnabled = prefs[Keys.SHUFFLE_ENABLED] ?: false,
            autoLoopPaused = prefs[Keys.AUTO_LOOP_PAUSED] ?: false,
            updateManifestUrl = prefs[Keys.UPDATE_MANIFEST_URL] ?: "",
        ).sanitized()
    }

    private object Keys {
        val BACKGROUND_WALLPAPER_URI = stringPreferencesKey("background_wallpaper_uri")
        val PHOTO_URIS = stringPreferencesKey("photo_uris")
        val PHOTO_ITEMS = stringPreferencesKey("photo_items")
        val INTERVAL_SECONDS = intPreferencesKey("interval_seconds")
        val TRANSITION_PRESET = stringPreferencesKey("transition_preset")
        val TRANSITION_DURATION_MS = intPreferencesKey("transition_duration_ms")
        val KEN_BURNS_ENABLED = booleanPreferencesKey("ken_burns_enabled")
        val CORNER_RADIUS_DP = floatPreferencesKey("corner_radius_dp")
        val SHOW_SUBTLE_BORDER = booleanPreferencesKey("show_subtle_border")
        val SHOW_SOFT_SHADOW = booleanPreferencesKey("show_soft_shadow")
        val OFFSET_X_PX = intPreferencesKey("offset_x_px")
        val OFFSET_Y_PX = intPreferencesKey("offset_y_px")
        val WIDTH_DELTA_PX = intPreferencesKey("width_delta_px")
        val HEIGHT_DELTA_PX = intPreferencesKey("height_delta_px")
        val ACTIVE_PHOTO_INDEX = intPreferencesKey("active_photo_index")
        val TAP_TO_SKIP_ENABLED = booleanPreferencesKey("tap_to_skip_enabled")
        val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        val AUTO_LOOP_PAUSED = booleanPreferencesKey("auto_loop_paused")
        val UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
    }
}
