package com.framewall.app.core.model

/**
 * Immutable user configuration shared between the settings UI and live wallpaper engine.
 */
data class FrameSettings(
    val backgroundWallpaperUri: String? = null,
    val photos: List<FramePhotoItem> = emptyList(),
    val intervalSeconds: Int = DEFAULT_INTERVAL_SECONDS,
    val transitionPreset: TransitionPreset = TransitionPreset.SILK_CROSSFADE,
    val transitionDurationMs: Int = DEFAULT_TRANSITION_DURATION_MS,
    val kenBurnsEnabled: Boolean = true,
    val cornerRadiusDp: Float = DEFAULT_CORNER_RADIUS_DP,
    val showSubtleBorder: Boolean = false,
    val showSoftShadow: Boolean = false,
    val offsetXpx: Int = DEFAULT_OFFSET_PX,
    val offsetYpx: Int = DEFAULT_OFFSET_PX,
    val widthDeltaPx: Int = DEFAULT_SIZE_DELTA_PX,
    val heightDeltaPx: Int = DEFAULT_SIZE_DELTA_PX,
    val activePhotoIndex: Int = 0,
    val tapToSkipEnabled: Boolean = true,
    val shuffleEnabled: Boolean = false,
    val autoLoopPaused: Boolean = false,
    val updateManifestUrl: String = "",
) {
    /**
     * Ordered subset of photos currently enabled for display in the loop.
     */
    val activePhotos: List<FramePhotoItem>
        get() = photos.filter { it.enabled }

    /**
     * Convenience view of all stored photo URIs in user order.
     */
    val photoUris: List<String>
        get() = photos.map { it.uri }

    /**
     * Returns a copy with every bounded field clamped to its valid domain range.
     */
    fun sanitized(): FrameSettings = copy(
        backgroundWallpaperUri = backgroundWallpaperUri?.takeIf { it.isNotBlank() },
        intervalSeconds = clampIntervalSeconds(intervalSeconds),
        transitionDurationMs = clampTransitionDurationMs(transitionDurationMs),
        cornerRadiusDp = clampCornerRadiusDp(cornerRadiusDp),
        offsetXpx = clampOffsetPx(offsetXpx),
        offsetYpx = clampOffsetPx(offsetYpx),
        widthDeltaPx = clampSizeDeltaPx(widthDeltaPx),
        heightDeltaPx = clampSizeDeltaPx(heightDeltaPx),
        activePhotoIndex = clampActivePhotoIndex(activePhotoIndex, activePhotos.size),
        updateManifestUrl = updateManifestUrl.trim(),
    )

    companion object {
        const val MIN_INTERVAL_SECONDS: Int = 5
        const val MAX_INTERVAL_SECONDS: Int = 86_400
        const val DEFAULT_INTERVAL_SECONDS: Int = 60

        const val MIN_TRANSITION_DURATION_MS: Int = 350
        const val MAX_TRANSITION_DURATION_MS: Int = 2_000
        const val DEFAULT_TRANSITION_DURATION_MS: Int = 900

        const val MIN_CORNER_RADIUS_DP: Float = 0f
        const val MAX_CORNER_RADIUS_DP: Float = 32f
        const val DEFAULT_CORNER_RADIUS_DP: Float = 0f

        const val MIN_OFFSET_PX: Int = -120
        const val MAX_OFFSET_PX: Int = 120
        const val DEFAULT_OFFSET_PX: Int = 0

        const val MIN_SIZE_DELTA_PX: Int = -120
        const val MAX_SIZE_DELTA_PX: Int = 120
        const val DEFAULT_SIZE_DELTA_PX: Int = 0

        fun clampIntervalSeconds(value: Int): Int =
            value.coerceIn(MIN_INTERVAL_SECONDS, MAX_INTERVAL_SECONDS)

        fun clampTransitionDurationMs(value: Int): Int =
            value.coerceIn(MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS)

        fun clampCornerRadiusDp(value: Float): Float =
            if (value.isFinite()) {
                value.coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP)
            } else {
                DEFAULT_CORNER_RADIUS_DP
            }

        fun clampOffsetPx(value: Int): Int =
            value.coerceIn(MIN_OFFSET_PX, MAX_OFFSET_PX)

        fun clampSizeDeltaPx(value: Int): Int =
            value.coerceIn(MIN_SIZE_DELTA_PX, MAX_SIZE_DELTA_PX)

        fun clampActivePhotoIndex(index: Int, activePhotoCount: Int): Int =
            if (activePhotoCount <= 0) 0 else index.coerceIn(0, activePhotoCount - 1)
    }
}
