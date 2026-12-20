package com.framewall.app.data.media

import android.content.Context
import android.graphics.Bitmap
import com.framewall.app.core.geometry.FrameBounds
import com.framewall.app.core.geometry.FrameGeometryCalculator
import com.framewall.app.core.model.FrameSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow

/**
 * Android [Bitmap] facade coordinating [FrameGeometryCalculator],
 * [ImageDecoderBitmapDecoder], and [TwoSlotMediaPipeline].
 */
class FrameBitmapPreloader(
    context: Context,
    decoder: BitmapDecoder = ImageDecoderBitmapDecoder(context),
    externalScope: CoroutineScope? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onDecodeFailed: ((uri: String) -> Unit)? = null,
) {
    private val ownsScope: Boolean = externalScope == null
    private val scope: CoroutineScope =
        externalScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val pipeline = TwoSlotMediaPipeline(
        decoder = decoder,
        scope = scope,
        ioDispatcher = ioDispatcher,
        onDecodeFailed = onDecodeFailed,
    )

    val snapshot: StateFlow<MediaSnapshot<Bitmap>>
        get() = pipeline.snapshot

    val currentSnapshot: MediaSnapshot<Bitmap>
        get() = pipeline.currentSnapshot

    @Volatile
    var currentBounds: FrameBounds? = null
        private set

    /**
     * Calculates exact [FrameBounds] from [surfaceWidth], [surfaceHeight], and [settings]
     * offsets, configures the 2-slot media pipeline, and returns the computed [FrameBounds].
     */
    fun configure(
        surfaceWidth: Int,
        surfaceHeight: Int,
        settings: FrameSettings,
    ): FrameBounds {
        val bounds = FrameGeometryCalculator.calculate(
            surfaceWidth = surfaceWidth,
            surfaceHeight = surfaceHeight,
            offsetXpx = settings.offsetXpx,
            offsetYpx = settings.offsetYpx,
            widthDeltaPx = settings.widthDeltaPx,
            heightDeltaPx = settings.heightDeltaPx,
        )
        configure(
            surfaceWidth = surfaceWidth,
            surfaceHeight = surfaceHeight,
            bounds = bounds,
            settings = settings,
        )
        return bounds
    }

    /**
     * Configures the 2-slot media pipeline using precomputed [bounds].
     */
    fun configure(
        surfaceWidth: Int,
        surfaceHeight: Int,
        bounds: FrameBounds,
        settings: FrameSettings,
    ) {
        currentBounds = bounds
        pipeline.configure(
            surfaceWidth = surfaceWidth,
            surfaceHeight = surfaceHeight,
            bounds = bounds,
            settings = settings,
        )
    }

    /**
     * Promotes the preloaded `nextFrame` to `currentFrame` after a transition completes and
     * starts preloading the subsequent frame in the background.
     */
    fun commitTransition(): Int? = pipeline.commitTransition()

    /**
     * Self-heals a missing `nextFrame` when multiple active photos are configured.
     */
    fun ensureNextFrameLoaded() = pipeline.ensureNextFrameLoaded()

    /**
     * Cancels active decode jobs and releases cached bitmap references.
     */
    fun release() {
        pipeline.release()
        currentBounds = null
        if (ownsScope) {
            scope.cancel()
        }
    }
}
