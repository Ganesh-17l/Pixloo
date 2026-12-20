package com.framewall.app.ui.state

import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.core.model.NormalizedCropRect
import com.framewall.app.core.model.TransitionPreset
import kotlin.math.abs

/**
 * Pure Kotlin local draft models and dirty-checking helpers for each Pixloo Studio section.
 */
data class PhotosDraft(
    val backgroundWallpaperUri: String? = null,
    val photos: List<FramePhotoItem> = emptyList(),
) {
    val activeCount: Int
        get() = photos.count { it.enabled }

    fun normalized(): PhotosDraft = copy(
        backgroundWallpaperUri = backgroundWallpaperUri?.takeIf { it.isNotBlank() },
        photos = photos
            .filter { it.uri.isNotBlank() }
            .distinctBy { it.uri }
            .map { it.sanitized() },
    )

    fun hasPendingChanges(persisted: FrameSettings): Boolean {
        val current = normalized()
        val persistedBg = persisted.backgroundWallpaperUri?.takeIf { it.isNotBlank() }
        val persistedPhotos = persisted.photos.map { it.sanitized() }
        return current.backgroundWallpaperUri != persistedBg || current.photos != persistedPhotos
    }

    fun addPhotoUris(newUris: List<String>): PhotosDraft {
        val cleaned = newUris.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) return this
        val existingSet = photos.asSequence().map { it.uri }.toSet()
        val added = cleaned
            .filter { it !in existingSet }
            .map { FramePhotoItem(uri = it, enabled = true) }
        return copy(photos = photos + added)
    }

    fun togglePhotoEnabled(uri: String): PhotosDraft = copy(
        photos = photos.map { item ->
            if (item.uri == uri) item.copy(enabled = !item.enabled) else item
        },
    )

    fun updatePhotoCrop(uri: String, customCrop: NormalizedCropRect?): PhotosDraft {
        val sanitizedCrop = customCrop?.sanitized()
        return copy(
            photos = photos.map { item ->
                if (item.uri == uri) item.copy(customCrop = sanitizedCrop) else item
            },
        )
    }

    fun updatePhotoTransform(
        uri: String,
        customCrop: NormalizedCropRect?,
        rotationDegrees: Int,
    ): PhotosDraft {
        val sanitizedCrop = customCrop?.sanitized()
        val sanitizedRot = FramePhotoItem.normalizeRotationDegrees(rotationDegrees)
        return copy(
            photos = photos.map { item ->
                if (item.uri == uri) {
                    item.copy(customCrop = sanitizedCrop, rotationDegrees = sanitizedRot)
                } else {
                    item
                }
            },
        )
    }

    fun removePhoto(uri: String): PhotosDraft = copy(
        photos = photos.filterNot { it.uri == uri },
    )

    fun setAllEnabled(enabled: Boolean): PhotosDraft = copy(
        photos = photos.map { it.copy(enabled = enabled) },
    )

    companion object {
        fun fromSettings(settings: FrameSettings): PhotosDraft = PhotosDraft(
            backgroundWallpaperUri = settings.backgroundWallpaperUri?.takeIf { it.isNotBlank() },
            photos = settings.photos,
        )
    }
}

data class FrameFitDraft(
    val offsetXpx: Int = FrameSettings.DEFAULT_OFFSET_PX,
    val offsetYpx: Int = FrameSettings.DEFAULT_OFFSET_PX,
    val widthDeltaPx: Int = FrameSettings.DEFAULT_SIZE_DELTA_PX,
    val heightDeltaPx: Int = FrameSettings.DEFAULT_SIZE_DELTA_PX,
    val cornerRadiusDp: Float = FrameSettings.DEFAULT_CORNER_RADIUS_DP,
    val showSubtleBorder: Boolean = false,
    val showSoftShadow: Boolean = false,
) {
    val isSeamlessFlat: Boolean
        get() = cornerRadiusDp <= 0.5f && !showSubtleBorder && !showSoftShadow

    fun clamped(): FrameFitDraft = copy(
        offsetXpx = FrameSettings.clampOffsetPx(offsetXpx),
        offsetYpx = FrameSettings.clampOffsetPx(offsetYpx),
        widthDeltaPx = FrameSettings.clampSizeDeltaPx(widthDeltaPx),
        heightDeltaPx = FrameSettings.clampSizeDeltaPx(heightDeltaPx),
        cornerRadiusDp = FrameSettings.clampCornerRadiusDp(cornerRadiusDp),
    )

    fun withSeamlessFlatStyle(): FrameFitDraft = copy(
        cornerRadiusDp = 0f,
        showSubtleBorder = false,
        showSoftShadow = false,
    )

    fun withSoftCardStyle(): FrameFitDraft = copy(
        cornerRadiusDp = SOFT_CARD_CORNER_DP,
        showSubtleBorder = true,
        showSoftShadow = true,
    )

    fun withResetAlignment(): FrameFitDraft = copy(
        offsetXpx = FrameSettings.DEFAULT_OFFSET_PX,
        offsetYpx = FrameSettings.DEFAULT_OFFSET_PX,
        widthDeltaPx = FrameSettings.DEFAULT_SIZE_DELTA_PX,
        heightDeltaPx = FrameSettings.DEFAULT_SIZE_DELTA_PX,
    )

    fun hasPendingChanges(persisted: FrameSettings): Boolean {
        val norm = clamped()
        val p = persisted.sanitized()
        return norm.offsetXpx != p.offsetXpx ||
            norm.offsetYpx != p.offsetYpx ||
            norm.widthDeltaPx != p.widthDeltaPx ||
            norm.heightDeltaPx != p.heightDeltaPx ||
            abs(norm.cornerRadiusDp - p.cornerRadiusDp) > 0.1f ||
            norm.showSubtleBorder != p.showSubtleBorder ||
            norm.showSoftShadow != p.showSoftShadow
    }

    companion object {
        const val SOFT_CARD_CORNER_DP: Float = 18f

        fun fromSettings(settings: FrameSettings): FrameFitDraft {
            val s = settings.sanitized()
            return FrameFitDraft(
                offsetXpx = s.offsetXpx,
                offsetYpx = s.offsetYpx,
                widthDeltaPx = s.widthDeltaPx,
                heightDeltaPx = s.heightDeltaPx,
                cornerRadiusDp = s.cornerRadiusDp,
                showSubtleBorder = s.showSubtleBorder,
                showSoftShadow = s.showSoftShadow,
            )
        }
    }
}

data class MotionDraft(
    val transitionPreset: TransitionPreset = TransitionPreset.SILK_CROSSFADE,
    val transitionDurationMs: Int = FrameSettings.DEFAULT_TRANSITION_DURATION_MS,
    val intervalSeconds: Int = FrameSettings.DEFAULT_INTERVAL_SECONDS,
    val kenBurnsEnabled: Boolean = true,
    val tapToSkipEnabled: Boolean = true,
) {
    fun clamped(): MotionDraft = copy(
        transitionDurationMs = FrameSettings.clampTransitionDurationMs(transitionDurationMs),
        intervalSeconds = FrameSettings.clampIntervalSeconds(intervalSeconds),
    )

    fun hasPendingChanges(persisted: FrameSettings): Boolean {
        val norm = clamped()
        val p = persisted.sanitized()
        return norm.transitionPreset != p.transitionPreset ||
            norm.transitionDurationMs != p.transitionDurationMs ||
            norm.intervalSeconds != p.intervalSeconds ||
            norm.kenBurnsEnabled != p.kenBurnsEnabled ||
            norm.tapToSkipEnabled != p.tapToSkipEnabled
    }

    companion object {
        fun fromSettings(settings: FrameSettings): MotionDraft {
            val s = settings.sanitized()
            return MotionDraft(
                transitionPreset = s.transitionPreset,
                transitionDurationMs = s.transitionDurationMs,
                intervalSeconds = s.intervalSeconds,
                kenBurnsEnabled = s.kenBurnsEnabled,
                tapToSkipEnabled = s.tapToSkipEnabled,
            )
        }
    }
}
