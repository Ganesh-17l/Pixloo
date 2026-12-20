package com.framewall.app.data.media

import com.framewall.app.core.geometry.FrameBounds
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.core.model.NormalizedCropRect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Generic media decoder contract used by [TwoSlotMediaPipeline] so JVM tests
 * can run deterministically without Android framework dependencies.
 */
fun interface MediaDecoder<T> {
    suspend fun decode(
        uri: String,
        targetWidth: Int,
        targetHeight: Int,
        cropAnchor: CropAnchor,
        customCrop: NormalizedCropRect?,
        rotationDegrees: Int,
    ): T?
}

/**
 * Decoded media asset bound to its source URI.
 */
data class LoadedMedia<T>(
    val uri: String,
    val asset: T,
)

/**
 * Decoded slideshow frame asset bound to its active playlist index and source URI.
 */
data class LoadedFrame<T>(
    val index: Int,
    val uri: String,
    val asset: T,
)

/**
 * Immutable 2-slot + static background snapshot consumed lock-free by the renderer.
 */
data class MediaSnapshot<T>(
    val background: LoadedMedia<T>? = null,
    val currentFrame: LoadedFrame<T>? = null,
    val nextFrame: LoadedFrame<T>? = null,
)

private data class BackgroundCacheKey(
    val uri: String,
    val targetWidth: Int,
    val targetHeight: Int,
)

private data class FrameCacheKey(
    val uri: String,
    val cropAnchor: CropAnchor,
    val customCrop: NormalizedCropRect?,
    val rotationDegrees: Int,
    val targetWidth: Int,
    val targetHeight: Int,
)

/**
 * Thread-safe, coroutine-driven 2-slot + static background preloader state machine.
 *
 * Keeps at most one static background asset, one `currentFrame`, and one preloaded
 * `nextFrame` simultaneously so transitions can blend both bitmaps without re-decoding
 * on render frames or recycling bitmaps prematurely.
 */
class TwoSlotMediaPipeline<T>(
    private val decoder: MediaDecoder<T>,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val loopOrderStrategy: LoopOrderStrategy = LoopOrderStrategy(),
    private val onDecodeFailed: ((uri: String) -> Unit)? = null,
) {
    private val stateLock = Any()

    private val _snapshot = MutableStateFlow(MediaSnapshot<T>())
    val snapshot: StateFlow<MediaSnapshot<T>> = _snapshot.asStateFlow()

    /**
     * Lock-free latest snapshot for zero-allocation reads on the render thread.
     */
    val currentSnapshot: MediaSnapshot<T>
        get() = _snapshot.value

    private var backgroundJob: Job? = null
    private var frameJob: Job? = null
    private var backgroundGeneration: Long = 0L
    private var frameGeneration: Long = 0L
    private var isReleased: Boolean = false

    private var activeBackgroundKey: BackgroundCacheKey? = null
    private var activePhotos: List<FramePhotoItem> = emptyList()
    private var activeFrameTargetSize: PixelSize? = null
    private var activeShuffleEnabled: Boolean = false
    private var lastConfiguredActiveIndex: Int? = null

    private var currentSlotKey: FrameCacheKey? = null
    private var nextSlotKey: FrameCacheKey? = null

    /**
     * Reconciles pipeline cache keys against [surfaceWidth], [surfaceHeight], [bounds],
     * and [settings]. Non-decoding settings changes and DataStore echoes never trigger
     * re-decodes or cancel in-flight preloads.
     */
    fun configure(
        surfaceWidth: Int,
        surfaceHeight: Int,
        bounds: FrameBounds,
        settings: FrameSettings,
    ) {
        require(surfaceWidth > 0) { "surfaceWidth must be positive, was $surfaceWidth" }
        require(surfaceHeight > 0) { "surfaceHeight must be positive, was $surfaceHeight" }

        val sanitizedBgUri = settings.backgroundWallpaperUri?.takeIf { it.isNotBlank() }
        val desiredBgKey = sanitizedBgUri?.let {
            BackgroundCacheKey(uri = it, targetWidth = surfaceWidth, targetHeight = surfaceHeight)
        }
        val desiredActivePhotos = settings.activePhotos.filter { it.uri.isNotBlank() }
        val desiredFrameSize = ImageCropCalculator.computeFrameTargetSize(
            bounds = bounds,
            kenBurnsEnabled = settings.kenBurnsEnabled,
        )

        synchronized(stateLock) {
            if (isReleased) return

            reconcileBackgroundLocked(desiredBgKey)
            reconcileFramesLocked(
                desiredActivePhotos = desiredActivePhotos,
                desiredFrameSize = desiredFrameSize,
                configuredActiveIndexRaw = settings.activePhotoIndex,
                desiredShuffle = settings.shuffleEnabled,
            )
        }
    }

    /**
     * Atomically promotes [MediaSnapshot.nextFrame] into [MediaSnapshot.currentFrame] after
     * a transition completes, returns the new active photo index, and begins preloading the
     * subsequent valid circular or shuffled photo on [ioDispatcher].
     *
     * Returns `null` if no preloaded `nextFrame` is ready or the pipeline has been released.
     */
    fun commitTransition(): Int? {
        synchronized(stateLock) {
            if (isReleased) return null

            val snapshotBefore = _snapshot.value
            val promoted = snapshotBefore.nextFrame ?: return null
            val promotedKey = nextSlotKey

            frameJob?.cancel()
            val generation = ++frameGeneration

            currentSlotKey = promotedKey
            nextSlotKey = null
            _snapshot.value = snapshotBefore.copy(
                currentFrame = promoted,
                nextFrame = null,
            )

            val photos = activePhotos
            val targetSize = activeFrameTargetSize
            if (photos.size > 1 && targetSize != null) {
                launchNextFramePreloadLocked(
                    photos = photos,
                    currentIndex = promoted.index,
                    targetSize = targetSize,
                    shuffleEnabled = activeShuffleEnabled,
                    generation = generation,
                )
            }
            return promoted.index
        }
    }

    /**
     * Self-healing preload trigger: if multiple active photos exist, `nextFrame` is missing,
     * and no frame preload job is currently active, launches a background preload on [ioDispatcher].
     */
    fun ensureNextFrameLoaded() {
        synchronized(stateLock) {
            if (isReleased) return
            val photos = activePhotos
            val targetSize = activeFrameTargetSize ?: return
            if (photos.size <= 1) return

            val snap = _snapshot.value
            if (snap.nextFrame != null) return
            if (frameJob?.isActive == true) return

            val generation = ++frameGeneration
            val loadedCurrent = snap.currentFrame
            if (loadedCurrent == null) {
                val startIndex = FrameSettings.clampActivePhotoIndex(
                    index = lastConfiguredActiveIndex ?: 0,
                    activePhotoCount = photos.size,
                )
                launchFullFrameLoadLocked(
                    photos = photos,
                    startCurrentIndex = startIndex,
                    targetSize = targetSize,
                    shuffleEnabled = activeShuffleEnabled,
                    generation = generation,
                    preservedNextFrame = null,
                    preservedNextKey = null,
                )
            } else {
                nextSlotKey = null
                launchNextFramePreloadLocked(
                    photos = photos,
                    currentIndex = loadedCurrent.index,
                    targetSize = targetSize,
                    shuffleEnabled = activeShuffleEnabled,
                    generation = generation,
                )
            }
        }
    }

    /**
     * Cancels all active decode/preload jobs and releases cached snapshot references.
     */
    fun release() {
        synchronized(stateLock) {
            isReleased = true
            backgroundGeneration++
            frameGeneration++
            backgroundJob?.cancel()
            frameJob?.cancel()
            backgroundJob = null
            frameJob = null
            activeBackgroundKey = null
            activePhotos = emptyList()
            activeFrameTargetSize = null
            activeShuffleEnabled = false
            lastConfiguredActiveIndex = null
            currentSlotKey = null
            nextSlotKey = null
            loopOrderStrategy.reset()
            _snapshot.value = MediaSnapshot()
        }
    }

    private fun reconcileBackgroundLocked(desiredBgKey: BackgroundCacheKey?) {
        if (desiredBgKey == activeBackgroundKey) return

        backgroundJob?.cancel()
        val generation = ++backgroundGeneration
        activeBackgroundKey = desiredBgKey

        if (desiredBgKey == null) {
            backgroundJob = null
            _snapshot.value = _snapshot.value.copy(background = null)
            return
        }

        backgroundJob = scope.launch(ioDispatcher) {
            val asset = decodeSafely(
                uri = desiredBgKey.uri,
                targetWidth = desiredBgKey.targetWidth,
                targetHeight = desiredBgKey.targetHeight,
                cropAnchor = CropAnchor.CENTER,
                customCrop = null,
                rotationDegrees = 0,
            )
            var shouldNotifyFailure = false
            synchronized(stateLock) {
                if (!isReleased && backgroundGeneration == generation) {
                    if (asset == null) {
                        shouldNotifyFailure = true
                    }
                    _snapshot.value = _snapshot.value.copy(
                        background = asset?.let { LoadedMedia(uri = desiredBgKey.uri, asset = it) },
                    )
                }
            }
            if (shouldNotifyFailure) {
                onDecodeFailed?.invoke(desiredBgKey.uri)
            }
        }
    }

    private fun reconcileFramesLocked(
        desiredActivePhotos: List<FramePhotoItem>,
        desiredFrameSize: PixelSize,
        configuredActiveIndexRaw: Int,
        desiredShuffle: Boolean,
    ) {
        val loadedCurrent = _snapshot.value.currentFrame
        val loadedNext = _snapshot.value.nextFrame
        val clampedConfigured = FrameSettings.clampActivePhotoIndex(
            index = configuredActiveIndexRaw,
            activePhotoCount = desiredActivePhotos.size,
        )

        if (desiredActivePhotos.isEmpty()) {
            lastConfiguredActiveIndex = configuredActiveIndexRaw
            val hadContent = activePhotos.isNotEmpty() ||
                loadedCurrent != null ||
                loadedNext != null ||
                frameJob?.isActive == true
            if (hadContent) {
                frameJob?.cancel()
                frameGeneration++
                frameJob = null
                currentSlotKey = null
                nextSlotKey = null
                _snapshot.value = _snapshot.value.copy(currentFrame = null, nextFrame = null)
            }
            activePhotos = emptyList()
            activeFrameTargetSize = desiredFrameSize
            activeShuffleEnabled = desiredShuffle
            loopOrderStrategy.reset()
            return
        }

        // DataStore echo guard: after commitTransition() persists activePhotoIndex, SettingsRepository
        // echoes the updated FrameSettings back while effective media & index already match loadedCurrent.
        // Never cancel the in-flight nextFrame preload job or clear loaded slots on an echo.
        val echoedCurrentKey = cacheKeyFor(desiredActivePhotos[clampedConfigured], desiredFrameSize)
        val isDataStoreEcho = loadedCurrent != null &&
            desiredActivePhotos == activePhotos &&
            desiredFrameSize == activeFrameTargetSize &&
            desiredShuffle == activeShuffleEnabled &&
            clampedConfigured == loadedCurrent.index &&
            currentSlotKey == echoedCurrentKey
        if (isDataStoreEcho) {
            lastConfiguredActiveIndex = configuredActiveIndexRaw
            if (desiredActivePhotos.size > 1 && loadedNext == null && frameJob?.isActive != true) {
                val generation = ++frameGeneration
                nextSlotKey = null
                launchNextFramePreloadLocked(
                    photos = desiredActivePhotos,
                    currentIndex = loadedCurrent.index,
                    targetSize = desiredFrameSize,
                    shuffleEnabled = desiredShuffle,
                    generation = generation,
                )
            }
            return
        }

        val explicitIndexJump = lastConfiguredActiveIndex != null &&
            configuredActiveIndexRaw != lastConfiguredActiveIndex &&
            (loadedCurrent == null ||
                clampedConfigured != loadedCurrent.index ||
                desiredActivePhotos.getOrNull(clampedConfigured)?.uri != loadedCurrent.uri)

        val shuffleChanged = desiredShuffle != activeShuffleEnabled
        lastConfiguredActiveIndex = configuredActiveIndexRaw

        val targetCurrentIndex = when {
            explicitIndexJump -> clampedConfigured
            currentSlotKey != null -> {
                val preservedIndex = desiredActivePhotos.indexOfFirst { it.uri == currentSlotKey!!.uri }
                if (preservedIndex >= 0) {
                    preservedIndex
                } else {
                    FrameSettings.clampActivePhotoIndex(
                        loadedCurrent?.index ?: clampedConfigured,
                        desiredActivePhotos.size,
                    )
                }
            }
            else -> clampedConfigured
        }

        val desiredCurrentItem = desiredActivePhotos[targetCurrentIndex]
        val desiredCurrentKey = cacheKeyFor(desiredCurrentItem, desiredFrameSize)

        val currentHit = loadedCurrent != null && currentSlotKey == desiredCurrentKey
        if (currentHit) {
            reconcileWithCurrentCacheHitLocked(
                desiredActivePhotos = desiredActivePhotos,
                desiredFrameSize = desiredFrameSize,
                desiredShuffle = desiredShuffle,
                shuffleChanged = shuffleChanged,
                targetCurrentIndex = targetCurrentIndex,
                loadedCurrent = loadedCurrent!!,
                loadedNext = loadedNext,
            )
            return
        }

        // Current slot needs update. Check if the already-preloaded nextFrame satisfies it!
        if (loadedNext != null && nextSlotKey == desiredCurrentKey) {
            val promotedCurrent = loadedNext.copy(index = targetCurrentIndex)
            frameJob?.cancel()
            val generation = ++frameGeneration

            activePhotos = desiredActivePhotos
            activeFrameTargetSize = desiredFrameSize
            activeShuffleEnabled = desiredShuffle
            currentSlotKey = desiredCurrentKey
            nextSlotKey = null
            _snapshot.value = _snapshot.value.copy(currentFrame = promotedCurrent, nextFrame = null)

            if (desiredActivePhotos.size > 1) {
                launchNextFramePreloadLocked(
                    photos = desiredActivePhotos,
                    currentIndex = targetCurrentIndex,
                    targetSize = desiredFrameSize,
                    shuffleEnabled = desiredShuffle,
                    generation = generation,
                )
            }
            return
        }

        // Full current-first decode, preserving any unaffected cached next slot if valid.
        val preservedNextFrame = loadedNext
        val preservedNextKey = nextSlotKey
        val photosChanged = desiredActivePhotos != activePhotos

        frameJob?.cancel()
        val generation = ++frameGeneration
        activePhotos = desiredActivePhotos
        activeFrameTargetSize = desiredFrameSize
        activeShuffleEnabled = desiredShuffle
        currentSlotKey = null
        nextSlotKey = null

        if (photosChanged || shuffleChanged) {
            loopOrderStrategy.reset()
        }

        launchFullFrameLoadLocked(
            photos = desiredActivePhotos,
            startCurrentIndex = targetCurrentIndex,
            targetSize = desiredFrameSize,
            shuffleEnabled = desiredShuffle,
            generation = generation,
            preservedNextFrame = preservedNextFrame,
            preservedNextKey = preservedNextKey,
        )
    }

    private fun launchFullFrameLoadLocked(
        photos: List<FramePhotoItem>,
        startCurrentIndex: Int,
        targetSize: PixelSize,
        shuffleEnabled: Boolean,
        generation: Long,
        preservedNextFrame: LoadedFrame<T>?,
        preservedNextKey: FrameCacheKey?,
    ) {
        frameJob = scope.launch(ioDispatcher) {
            val resolvedCurrent = resolveFrameCircular(
                photos = photos,
                startIndex = startCurrentIndex,
                targetSize = targetSize,
                maxAttempts = photos.size,
                excludedIndex = null,
                generation = generation,
            )

            synchronized(stateLock) {
                if (isReleased || frameGeneration != generation) return@launch
                currentSlotKey = resolvedCurrent?.let {
                    cacheKeyFor(photos[it.index], targetSize)
                }
                nextSlotKey = null
                _snapshot.value = _snapshot.value.copy(
                    currentFrame = resolvedCurrent?.frame,
                    nextFrame = null,
                )
            }

            if (resolvedCurrent == null || photos.size <= 1) return@launch

            val nextStartIndex = synchronized(stateLock) {
                if (isReleased || frameGeneration != generation) return@launch
                loopOrderStrategy.nextIndex(
                    activeCount = photos.size,
                    currentIndex = resolvedCurrent.index,
                    shuffleEnabled = shuffleEnabled,
                )
            } ?: return@launch

            // Reuse preserved nextFrame if its item/anchor/size is unaffected and matches nextStartIndex.
            val expectedNextItem = photos[nextStartIndex]
            val expectedNextKey = cacheKeyFor(expectedNextItem, targetSize)
            if (preservedNextFrame != null && preservedNextKey == expectedNextKey) {
                synchronized(stateLock) {
                    if (!isReleased && frameGeneration == generation) {
                        nextSlotKey = expectedNextKey
                        _snapshot.value = _snapshot.value.copy(
                            nextFrame = preservedNextFrame.copy(index = nextStartIndex),
                        )
                    }
                }
                return@launch
            }

            val resolvedNext = resolveFrameCircular(
                photos = photos,
                startIndex = nextStartIndex,
                targetSize = targetSize,
                maxAttempts = photos.size - 1,
                excludedIndex = resolvedCurrent.index,
                generation = generation,
            )
            synchronized(stateLock) {
                if (!isReleased && frameGeneration == generation) {
                    nextSlotKey = resolvedNext?.let {
                        cacheKeyFor(photos[it.index], targetSize)
                    }
                    _snapshot.value = _snapshot.value.copy(nextFrame = resolvedNext?.frame)
                }
            }
        }
    }

    private fun reconcileWithCurrentCacheHitLocked(
        desiredActivePhotos: List<FramePhotoItem>,
        desiredFrameSize: PixelSize,
        desiredShuffle: Boolean,
        shuffleChanged: Boolean,
        targetCurrentIndex: Int,
        loadedCurrent: LoadedFrame<T>,
        loadedNext: LoadedFrame<T>?,
    ) {
        val previousActivePhotos = activePhotos
        val previousTargetSize = activeFrameTargetSize
        val updatedCurrent = loadedCurrent.copy(index = targetCurrentIndex)
        activePhotos = desiredActivePhotos
        activeFrameTargetSize = desiredFrameSize
        activeShuffleEnabled = desiredShuffle

        if (desiredActivePhotos.size <= 1) {
            if (frameJob?.isActive == true || loadedNext != null || nextSlotKey != null) {
                frameJob?.cancel()
                frameGeneration++
                frameJob = null
                nextSlotKey = null
            }
            _snapshot.value = _snapshot.value.copy(currentFrame = updatedCurrent, nextFrame = null)
            return
        }

        // If nextFrame is actively decoding right now and only non-decoding settings changed, keep it!
        if (!shuffleChanged &&
            loadedNext == null &&
            frameJob?.isActive == true &&
            desiredActivePhotos == previousActivePhotos &&
            desiredFrameSize == previousTargetSize
        ) {
            _snapshot.value = _snapshot.value.copy(currentFrame = updatedCurrent)
            return
        }

        // Check if existing nextFrame is still valid.
        val existingNextKey = nextSlotKey
        if (!shuffleChanged && loadedNext != null && existingNextKey != null) {
            val nextStillValid = if (!desiredShuffle) {
                val expectedIdx = (targetCurrentIndex + 1) % desiredActivePhotos.size
                cacheKeyFor(desiredActivePhotos[expectedIdx], desiredFrameSize) == existingNextKey
            } else {
                desiredActivePhotos.withIndex().any { (idx, item) ->
                    idx != targetCurrentIndex && cacheKeyFor(item, desiredFrameSize) == existingNextKey
                }
            }

            if (nextStillValid) {
                val newNextIndex = if (!desiredShuffle) {
                    (targetCurrentIndex + 1) % desiredActivePhotos.size
                } else {
                    desiredActivePhotos.indexOfFirst { item ->
                        cacheKeyFor(item, desiredFrameSize) == existingNextKey
                    }
                }
                _snapshot.value = _snapshot.value.copy(
                    currentFrame = updatedCurrent,
                    nextFrame = loadedNext.copy(index = newNextIndex),
                )
                return
            }
        }

        if (shuffleChanged) {
            loopOrderStrategy.reset()
        }

        frameJob?.cancel()
        val generation = ++frameGeneration
        nextSlotKey = null
        _snapshot.value = _snapshot.value.copy(currentFrame = updatedCurrent, nextFrame = null)

        launchNextFramePreloadLocked(
            photos = desiredActivePhotos,
            currentIndex = targetCurrentIndex,
            targetSize = desiredFrameSize,
            shuffleEnabled = desiredShuffle,
            generation = generation,
        )
    }

    private fun launchNextFramePreloadLocked(
        photos: List<FramePhotoItem>,
        currentIndex: Int,
        targetSize: PixelSize,
        shuffleEnabled: Boolean,
        generation: Long,
    ) {
        val nextStartIndex = loopOrderStrategy.nextIndex(
            activeCount = photos.size,
            currentIndex = currentIndex,
            shuffleEnabled = shuffleEnabled,
        ) ?: return

        frameJob = scope.launch(ioDispatcher) {
            val resolvedNext = resolveFrameCircular(
                photos = photos,
                startIndex = nextStartIndex,
                targetSize = targetSize,
                maxAttempts = photos.size - 1,
                excludedIndex = currentIndex,
                generation = generation,
            )
            synchronized(stateLock) {
                if (!isReleased && frameGeneration == generation) {
                    nextSlotKey = resolvedNext?.let {
                        cacheKeyFor(photos[it.index], targetSize)
                    }
                    _snapshot.value = _snapshot.value.copy(nextFrame = resolvedNext?.frame)
                }
            }
        }
    }

    private data class ResolvedFrame<T>(
        val index: Int,
        val frame: LoadedFrame<T>,
    )

    private suspend fun resolveFrameCircular(
        photos: List<FramePhotoItem>,
        startIndex: Int,
        targetSize: PixelSize,
        maxAttempts: Int,
        excludedIndex: Int?,
        generation: Long,
    ): ResolvedFrame<T>? {
        val count = photos.size
        if (count == 0 || maxAttempts <= 0) return null

        var attempts = 0
        for (offset in 0 until count) {
            if (attempts >= maxAttempts || !isFrameGenerationActive(generation)) return null
            val index = ((startIndex + offset) % count + count) % count
            if (excludedIndex != null && index == excludedIndex) continue
            attempts++

            val item = photos[index]
            val asset = decodeSafely(
                uri = item.uri,
                targetWidth = targetSize.width,
                targetHeight = targetSize.height,
                cropAnchor = item.cropAnchor,
                customCrop = item.customCrop,
                rotationDegrees = FramePhotoItem.normalizeRotationDegrees(item.rotationDegrees),
            )
            if (!isFrameGenerationActive(generation)) return null

            if (asset != null) {
                return ResolvedFrame(
                    index = index,
                    frame = LoadedFrame(index = index, uri = item.uri, asset = asset),
                )
            } else {
                onDecodeFailed?.invoke(item.uri)
            }
        }
        return null
    }

    private suspend fun decodeSafely(
        uri: String,
        targetWidth: Int,
        targetHeight: Int,
        cropAnchor: CropAnchor,
        customCrop: NormalizedCropRect?,
        rotationDegrees: Int,
    ): T? = try {
        decoder.decode(uri, targetWidth, targetHeight, cropAnchor, customCrop, rotationDegrees)
    } catch (cancel: CancellationException) {
        throw cancel
    }

    private fun isFrameGenerationActive(generation: Long): Boolean =
        synchronized(stateLock) { !isReleased && frameGeneration == generation }

    private fun cacheKeyFor(item: FramePhotoItem, size: PixelSize): FrameCacheKey =
        FrameCacheKey(
            uri = item.uri,
            cropAnchor = item.cropAnchor,
            customCrop = item.customCrop?.sanitized(),
            rotationDegrees = FramePhotoItem.normalizeRotationDegrees(item.rotationDegrees),
            targetWidth = size.width,
            targetHeight = size.height,
        )
}
