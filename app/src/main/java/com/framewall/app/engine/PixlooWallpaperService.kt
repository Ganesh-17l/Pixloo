package com.framewall.app.engine

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.ViewConfiguration
import com.framewall.app.core.geometry.FrameBounds
import com.framewall.app.core.geometry.FrameGeometryCalculator
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.data.media.FrameBitmapPreloader
import com.framewall.app.data.settings.SettingsRepository
import com.framewall.app.engine.animation.KenBurnsMotionCalculator
import com.framewall.app.engine.animation.KenBurnsTransform
import com.framewall.app.engine.animation.TransitionDrawState
import com.framewall.app.engine.animation.TransitionDrawerRegistry
import com.framewall.app.engine.interaction.FrameTapGestureRecognizer
import com.framewall.app.engine.interaction.TapFeedbackAnimator
import com.framewall.app.engine.interaction.TapSkipEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hardware-accelerated live wallpaper engine rendering a static full-screen background
 * plus one isolated, pixel-locked rounded photo frame on a single home-screen page.
 */
class PixlooWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = PixlooEngine()

    private inner class PixlooEngine : Engine() {

        private val mainHandler = Handler(Looper.getMainLooper())
        private lateinit var choreographer: Choreographer
        private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private var hardwareRenderer: HardwareRenderer? = null
        private var rootRenderNode: RenderNode? = null
        private var needsSurfaceRebind: Boolean = true

        private lateinit var settingsRepository: SettingsRepository
        private lateinit var preloader: FrameBitmapPreloader
        private val drawerRegistry = TransitionDrawerRegistry()
        private val transitionDrawState = TransitionDrawState()
        private val tapRecognizer = FrameTapGestureRecognizer()
        private val tapFeedbackAnimator = TapFeedbackAnimator()

        private var playbackScheduler = FramePlaybackScheduler(
            initialIntervalSeconds = FrameSettings.DEFAULT_INTERVAL_SECONDS,
            initialNowMs = SystemClock.elapsedRealtime(),
        )

        // Pre-allocated GPU draw objects for zero per-frame allocations.
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(18, 22, 30)
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.argb(60, 255, 255, 255)
        }
        private val fallbackBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glintShader = RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(
                Color.WHITE,
                Color.argb(145, 255, 255, 255),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = glintShader
        }
        private val frameRect = RectF()
        private val borderRect = RectF()
        private val frameClipPath = Path()
        private val backgroundMatrix = Matrix()
        private val glintMatrix = Matrix()

        private var fallbackBgWidth = 0
        private var fallbackBgHeight = 0

        private var currentSettings: FrameSettings = FrameSettings()
        private var surfaceWidth: Int = 0
        private var surfaceHeight: Int = 0
        private var cachedBounds: FrameBounds? = null
        private var isVisibleEngine: Boolean = false
        private var touchSlopPx: Float = 24f

        private var powerManager: PowerManager? = null
        private var isPowerSaveMode: Boolean = false
        private var isPowerSaveReceiverRegistered: Boolean = false
        private var lastRenderedFrameNanos: Long = 0L
        private var currentSurfaceFrameRateMode: FramePacingMode? = null

        private val powerSaveReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) return
                val nextPowerSave = powerManager?.isPowerSaveMode == true
                if (nextPowerSave == isPowerSaveMode) return
                isPowerSaveMode = nextPowerSave
                val nowMs = SystemClock.elapsedRealtime()
                lastRenderedFrameNanos = 0L
                Log.d(TAG, "power_save_changed enabled=$isPowerSaveMode")
                if (!isPowerSaveMode && currentSettings.kenBurnsEnabled && !isTransitionActive) {
                    currentPhotoStartMs = nowMs
                }
                if (isVisibleEngine && !isTransitionActive) {
                    drawFrameIfPossible(nowMs)
                }
                syncChoreographerState(nowMs)
            }
        }

        private var isChoreographerScheduled: Boolean = false
        private var isTransitionActive: Boolean = false
        private var transitionStartTimeMs: Long = 0L
        private var transitionProgress: Float = 0f
        private var pendingAdvanceWhenReady: Boolean = false
        private var pendingManualSkip: TapSkipEvent? = null
        private var scheduledAdvanceAtMs: Long = 0L

        @Volatile
        private var lastDecodeFailedLogMs: Long = -1L

        @Volatile
        private var lastDecodeFailedUri: String? = null
        private var lastDeferredSkipLogMs: Long = -1L

        private var activeOriginNormX: Float = 0.5f
        private var activeOriginNormY: Float = 0.5f

        private var currentPhotoIndexTracked: Int? = null
        private var currentPhotoStartMs: Long = SystemClock.elapsedRealtime()
        private var incomingPhotoStartMs: Long = SystemClock.elapsedRealtime()
        private var outgoingFrozenKenBurns: KenBurnsTransform = KenBurnsTransform.IDENTITY

        private val advanceRunnable = Runnable {
            val nowMs = SystemClock.elapsedRealtime()
            checkTransitionWatchdog(nowMs)
            if (!isVisibleEngine || currentSettings.activePhotos.size <= 1) return@Runnable
            handlePlaybackAction(playbackScheduler.onTimerFired(nowMs))
        }

        private val transitionFallbackRunnable = Runnable {
            if (!isVisibleEngine || !isTransitionActive) return@Runnable
            advanceActiveTransitionFrame(SystemClock.elapsedRealtime())
        }

        private val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                isChoreographerScheduled = false
                if (!isVisibleEngine || surfaceWidth <= 0 || surfaceHeight <= 0) {
                    syncSurfaceFrameRate(FramePacingMode.STOP)
                    return
                }

                val nowMs = SystemClock.elapsedRealtime()
                checkTransitionWatchdog(nowMs)

                val decision = FramePacingPolicy.evaluateFrame(
                    isVisible = isVisibleEngine,
                    isTransitionRunning = isTransitionActive,
                    isTapFeedbackActive = tapFeedbackAnimator.isActive(nowMs),
                    kenBurnsEnabled = shouldRunIdleKenBurns(),
                    isPowerSaveMode = isPowerSaveMode,
                    frameTimeNanos = frameTimeNanos,
                    lastRenderedNanos = lastRenderedFrameNanos,
                )

                if (decision.mode == FramePacingMode.STOP) {
                    syncSurfaceFrameRate(FramePacingMode.STOP)
                    return
                }

                syncSurfaceFrameRate(decision.mode)

                if (isTransitionActive) {
                    advanceActiveTransitionFrame(nowMs, frameTimeNanos)
                    return
                }

                if (decision.shouldRenderNow) {
                    drawFrameIfPossible(nowMs, frameTimeNanos)
                    if (currentSettings.activePhotos.size > 1 &&
                        !currentSettings.autoLoopPaused &&
                        scheduledAdvanceAtMs > 0L &&
                        nowMs >= scheduledAdvanceAtMs
                    ) {
                        checkTransitionWatchdog(nowMs)
                        handlePlaybackAction(playbackScheduler.onTimerFired(nowMs))
                    }
                }

                syncChoreographerState(nowMs)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            choreographer = Choreographer.getInstance()
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(false)

            powerManager = applicationContext.getSystemService(PowerManager::class.java)
            isPowerSaveMode = powerManager?.isPowerSaveMode == true
            val powerSaveFilter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                applicationContext.registerReceiver(
                    powerSaveReceiver,
                    powerSaveFilter,
                    Context.RECEIVER_NOT_EXPORTED,
                )
            } else {
                @Suppress("DEPRECATION")
                applicationContext.registerReceiver(powerSaveReceiver, powerSaveFilter)
            }
            isPowerSaveReceiverRegistered = true

            settingsRepository = SettingsRepository(applicationContext)
            preloader = FrameBitmapPreloader(
                context = applicationContext,
                onDecodeFailed = ::logDecodeFailedThrottled,
            )
            touchSlopPx = ViewConfiguration.get(this@PixlooWallpaperService).scaledTouchSlop.toFloat()

            val density = resources.displayMetrics.density
            shadowPaint.setShadowLayer(14f * density, 0f, 6f * density, Color.argb(120, 0, 0, 0))
            borderPaint.strokeWidth = 1f * density

            engineScope.launch {
                settingsRepository.settingsFlow.collect { newSettings ->
                    val previousInterval = currentSettings.intervalSeconds
                    val previousKenBurns = currentSettings.kenBurnsEnabled
                    val previousTapToSkip = currentSettings.tapToSkipEnabled
                    val previousPaused = currentSettings.autoLoopPaused
                    val previousActiveCount = currentSettings.activePhotos.size
                    currentSettings = newSettings

                    if (previousTapToSkip && !newSettings.tapToSkipEnabled) {
                        pendingManualSkip = null
                        tapRecognizer.reset()
                        tapFeedbackAnimator.reset()
                    }

                    if (surfaceWidth > 0 && surfaceHeight > 0) {
                        cachedBounds = preloader.configure(surfaceWidth, surfaceHeight, newSettings)
                    }

                    val nowMs = SystemClock.elapsedRealtime()
                    if (!previousKenBurns && newSettings.kenBurnsEnabled) {
                        currentPhotoStartMs = nowMs
                    }

                    if (previousPaused != newSettings.autoLoopPaused) {
                        val pauseAction = playbackScheduler.setPaused(newSettings.autoLoopPaused, nowMs)
                        if (newSettings.activePhotos.size > 1) {
                            handlePlaybackAction(pauseAction)
                        } else {
                            scheduledAdvanceAtMs = 0L
                            mainHandler.removeCallbacks(advanceRunnable)
                        }
                    }

                    if (previousInterval != newSettings.intervalSeconds) {
                        val action = playbackScheduler.onIntervalUpdated(
                            newIntervalSeconds = newSettings.intervalSeconds,
                            nowMs = nowMs,
                        )
                        if (newSettings.activePhotos.size > 1) {
                            handlePlaybackAction(action)
                        } else {
                            scheduledAdvanceAtMs = 0L
                            mainHandler.removeCallbacks(advanceRunnable)
                        }
                    } else if (newSettings.activePhotos.size <= 1) {
                        scheduledAdvanceAtMs = 0L
                        pendingAdvanceWhenReady = false
                        mainHandler.removeCallbacks(advanceRunnable)
                    } else if (previousActiveCount <= 1 && isVisibleEngine && !newSettings.autoLoopPaused) {
                        handlePlaybackAction(
                            playbackScheduler.onIntervalUpdated(newSettings.intervalSeconds, nowMs),
                        )
                    }

                    drawFrameIfPossible(nowMs)
                    syncChoreographerState(nowMs)
                }
            }

            engineScope.launch {
                preloader.snapshot.collect { snapshot ->
                    val nowMs = SystemClock.elapsedRealtime()
                    checkTransitionWatchdog(nowMs)

                    val loadedIndex = snapshot.currentFrame?.index
                    if (loadedIndex == null) {
                        currentPhotoIndexTracked = null
                    } else if (currentPhotoIndexTracked != loadedIndex) {
                        currentPhotoIndexTracked = loadedIndex
                        currentPhotoStartMs = nowMs
                    }

                    val deferredTap = pendingManualSkip
                    if (deferredTap != null) {
                        val ageMs = nowMs - deferredTap.timestampMs
                        if (ageMs < 0L ||
                            ageMs > MANUAL_SKIP_PENDING_TIMEOUT_MS ||
                            currentSettings.activePhotos.size <= 1
                        ) {
                            pendingManualSkip = null
                        } else if (isVisibleEngine &&
                            !isTransitionActive &&
                            canStartTransition(snapshot.currentFrame?.asset, snapshot.nextFrame?.asset)
                        ) {
                            pendingManualSkip = null
                            executeManualSkip(deferredTap, nowMs)
                            return@collect
                        }
                    }

                    drawFrameIfPossible(nowMs)

                    if (pendingAdvanceWhenReady) {
                        if (canStartTransition(snapshot.currentFrame?.asset, snapshot.nextFrame?.asset)) {
                            pendingAdvanceWhenReady = false
                            activeOriginNormX = 0.5f
                            activeOriginNormY = 0.5f
                            startTransitionAnimation(nowMs)
                        } else if (currentSettings.activePhotos.size <= 1 ||
                            currentSettings.autoLoopPaused ||
                            !isVisibleEngine
                        ) {
                            pendingAdvanceWhenReady = false
                            if (!isTransitionActive && playbackScheduler.isTransitionRunning) {
                                playbackScheduler.onTransitionCompleted(nowMs)
                            }
                        }
                    }
                    syncChoreographerState(nowMs)
                }
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            Log.d(TAG, "engine_surface_created valid=${holder.surface?.isValid == true}")
            currentSurfaceFrameRateMode = null
            lastRenderedFrameNanos = 0L
            needsSurfaceRebind = true
            attachRendererSurface(holder, forceRebind = true)
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int,
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            Log.d(TAG, "engine_surface_changed ${width}x$height valid=${holder.surface?.isValid == true}")
            surfaceWidth = width
            surfaceHeight = height
            if (width > 0 && height > 0) {
                needsSurfaceRebind = true
                attachRendererSurface(holder, forceRebind = true)
                cachedBounds = preloader.configure(width, height, currentSettings)
                val nowMs = SystemClock.elapsedRealtime()
                drawFrameIfPossible(nowMs)
                syncChoreographerState(nowMs)
            } else {
                cancelChoreographer()
            }
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            needsSurfaceRebind = true
            attachRendererSurface(holder, forceRebind = true)
            drawFrameIfPossible(SystemClock.elapsedRealtime())
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            isVisibleEngine = visible
            val nowMs = SystemClock.elapsedRealtime()
            Log.d(TAG, "engine_visibility_changed visible=$visible surface=${surfaceWidth}x$surfaceHeight")

            if (!visible) {
                scheduledAdvanceAtMs = 0L
                mainHandler.removeCallbacks(advanceRunnable)
                mainHandler.removeCallbacks(transitionFallbackRunnable)
                pendingAdvanceWhenReady = false
                pendingManualSkip = null
                if (isTransitionActive || playbackScheduler.isTransitionRunning) {
                    settleInterruptedTransition(nowMs, REASON_VISIBILITY_HIDDEN)
                }
                cancelChoreographer()
                syncSurfaceFrameRate(FramePacingMode.STOP)
                hardwareRenderer?.stop()
                tapRecognizer.reset()
                tapFeedbackAnimator.reset()
                playbackScheduler.onVisibilityChanged(false, nowMs)
            } else {
                surfaceHolder?.let { attachRendererSurface(it, forceRebind = true) }
                checkTransitionWatchdog(nowMs)
                if (currentSettings.activePhotos.size > 1 && preloader.currentSnapshot.nextFrame == null) {
                    preloader.ensureNextFrameLoaded()
                }
                drawFrameIfPossible(nowMs)
                if (currentSettings.activePhotos.size > 1) {
                    handlePlaybackAction(playbackScheduler.onVisibilityChanged(true, nowMs))
                }
                syncChoreographerState(nowMs)
            }
        }

        override fun onTouchEvent(event: MotionEvent) {
            super.onTouchEvent(event)
            if (!isVisibleEngine || !currentSettings.tapToSkipEnabled) return
            val bounds = currentFrameBounds() ?: return
            val nowMs = SystemClock.elapsedRealtime()

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val pointerId = event.getPointerId(0)
                    val accepted = tapRecognizer.onActionDown(
                        x = event.x,
                        y = event.y,
                        bounds = bounds,
                        nowMs = nowMs,
                        pointerId = pointerId,
                    )
                    Log.d(
                        TAP_LOG_TAG,
                        "DOWN x=${event.x.roundToInt()} y=${event.y.roundToInt()} " +
                            "accepted=$accepted reason=${tapRecognizer.lastRejectionReason ?: "armed"}",
                    )
                    if (accepted) {
                        tapFeedbackAnimator.onPressStart(nowMs)
                        drawFrameIfPossible(nowMs)
                        syncChoreographerState(nowMs)
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    val activeId = tapRecognizer.currentActivePointerId
                    val pointerIndex = if (activeId >= 0) event.findPointerIndex(activeId) else -1
                    if (pointerIndex >= 0) {
                        val stayedArmed = tapRecognizer.onActionMove(
                            x = event.getX(pointerIndex),
                            y = event.getY(pointerIndex),
                            touchSlopPx = touchSlopPx,
                            pointerId = activeId,
                            nowMs = nowMs,
                        )
                        if (!stayedArmed) {
                            if (tapRecognizer.lastRejectionReason != null) {
                                Log.d(TAP_LOG_TAG, "MOVE reject=${tapRecognizer.lastRejectionReason}")
                            }
                            tapFeedbackAnimator.onPressRelease(nowMs)
                            syncChoreographerState(nowMs)
                        }
                    }
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    tapRecognizer.onSecondaryPointerDown(nowMs = nowMs)
                    Log.d(TAP_LOG_TAG, "POINTER_DOWN reject=${tapRecognizer.lastRejectionReason}")
                    tapFeedbackAnimator.onPressRelease(nowMs)
                    syncChoreographerState(nowMs)
                }

                MotionEvent.ACTION_CANCEL -> {
                    tapFeedbackAnimator.onPressRelease(nowMs)
                    val skipEvent = tapRecognizer.onActionCancel(
                        x = event.x,
                        y = event.y,
                        bounds = bounds,
                        touchSlopPx = touchSlopPx,
                        nowMs = nowMs,
                    )
                    Log.d(
                        TAP_LOG_TAG,
                        "CANCEL x=${event.x.roundToInt()} y=${event.y.roundToInt()} " +
                            "emitted=${skipEvent != null} visible=$isVisibleEngine " +
                            "reason=${tapRecognizer.lastRejectionReason ?: "tap_confirmed"}",
                    )
                    if (skipEvent != null && isVisibleEngine) {
                        triggerManualSkip(skipEvent)
                    } else {
                        drawFrameIfPossible(nowMs)
                        syncChoreographerState(nowMs)
                    }
                }

                MotionEvent.ACTION_UP -> {
                    tapFeedbackAnimator.onPressRelease(nowMs)
                    val skipEvent = tapRecognizer.onActionUp(
                        x = event.x,
                        y = event.y,
                        bounds = bounds,
                        touchSlopPx = touchSlopPx,
                        nowMs = nowMs,
                    )
                    Log.d(
                        TAP_LOG_TAG,
                        "UP x=${event.x.roundToInt()} y=${event.y.roundToInt()} " +
                            "emitted=${skipEvent != null} " +
                            "reason=${tapRecognizer.lastRejectionReason ?: "tap_confirmed"}",
                    )
                    if (skipEvent != null) {
                        triggerManualSkip(skipEvent)
                    } else {
                        drawFrameIfPossible(nowMs)
                        syncChoreographerState(nowMs)
                    }
                }
            }
        }

        override fun onCommand(
            action: String?,
            x: Int,
            y: Int,
            z: Int,
            extras: Bundle?,
            resultRequested: Boolean,
        ): Bundle? {
            if (action == WallpaperManager.COMMAND_TAP &&
                isVisibleEngine &&
                currentSettings.tapToSkipEnabled
            ) {
                val bounds = currentFrameBounds()
                if (bounds != null) {
                    val nowMs = SystemClock.elapsedRealtime()
                    val skipEvent = tapRecognizer.onWallpaperTapCommand(
                        x = x.toFloat(),
                        y = y.toFloat(),
                        bounds = bounds,
                        nowMs = nowMs,
                    )
                    Log.d(
                        TAP_LOG_TAG,
                        "COMMAND_TAP x=$x y=$y emitted=${skipEvent != null} " +
                            "reason=${tapRecognizer.lastRejectionReason ?: "tap_confirmed"}",
                    )
                    if (skipEvent != null) {
                        triggerManualSkip(skipEvent)
                    }
                }
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int,
        ) {
            // Deliberate no-op: keep background and frame pixel-locked for single-page home screens.
        }

        override fun onZoomChanged(zoom: Float) {
            // Deliberate no-op: prevent launcher wallpaper zoom from shifting or scaling the frame.
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            Log.d(TAG, "engine_surface_destroyed")
            val nowMs = SystemClock.elapsedRealtime()
            scheduledAdvanceAtMs = 0L
            mainHandler.removeCallbacks(advanceRunnable)
            mainHandler.removeCallbacks(transitionFallbackRunnable)
            pendingAdvanceWhenReady = false
            pendingManualSkip = null
            if (isTransitionActive || playbackScheduler.isTransitionRunning) {
                settleInterruptedTransition(nowMs, REASON_SURFACE_DESTROYED)
            }
            cancelChoreographer()
            syncSurfaceFrameRate(FramePacingMode.STOP)
            currentSurfaceFrameRateMode = null
            lastRenderedFrameNanos = 0L
            detachAndDestroyRenderer()
            tapRecognizer.reset()
            tapFeedbackAnimator.reset()
            drawerRegistry.resetAll()
            surfaceWidth = 0
            surfaceHeight = 0
            playbackScheduler.onVisibilityChanged(false, nowMs)
        }

        override fun onDestroy() {
            mainHandler.removeCallbacksAndMessages(null)
            pendingAdvanceWhenReady = false
            pendingManualSkip = null
            stopTransitionAnimation()
            cancelChoreographer()
            syncSurfaceFrameRate(FramePacingMode.STOP)
            currentSurfaceFrameRateMode = null
            if (isPowerSaveReceiverRegistered) {
                isPowerSaveReceiverRegistered = false
                runCatching { applicationContext.unregisterReceiver(powerSaveReceiver) }
            }
            detachAndDestroyRenderer()
            tapRecognizer.reset()
            tapFeedbackAnimator.reset()
            drawerRegistry.resetAll()
            engineScope.cancel()
            if (::preloader.isInitialized) {
                preloader.release()
            }
            super.onDestroy()
        }

        private fun triggerManualSkip(tapEvent: TapSkipEvent) {
            val nowMs = SystemClock.elapsedRealtime()
            checkTransitionWatchdog(nowMs)
            if (currentSettings.activePhotos.size <= 1) {
                Log.d(TAP_LOG_TAG, "SKIP reject=outside_or_single_photo")
                return
            }
            if (isTransitionActive) {
                Log.d(TAP_LOG_TAG, "SKIP reject=transition_busy")
                drawFrameIfPossible(nowMs)
                syncChoreographerState(nowMs)
                return
            }

            val snap = preloader.currentSnapshot
            if (!canStartTransition(snap.currentFrame?.asset, snap.nextFrame?.asset)) {
                Log.d(
                    TAP_LOG_TAG,
                    "SKIP defer=next_null currentReady=${snap.currentFrame?.asset != null} " +
                        "nextReady=${snap.nextFrame?.asset != null}",
                )
                pendingManualSkip = tapEvent.copy(timestampMs = nowMs)
                logDeferredSkipThrottled(nowMs)
                preloader.ensureNextFrameLoaded()
                drawFrameIfPossible(nowMs)
                syncChoreographerState(nowMs)
                return
            }

            executeManualSkip(tapEvent, nowMs)
        }

        private fun executeManualSkip(tapEvent: TapSkipEvent, nowMs: Long) {
            pendingManualSkip = null
            pendingAdvanceWhenReady = false
            scheduledAdvanceAtMs = 0L
            mainHandler.removeCallbacks(advanceRunnable)
            playbackScheduler.onManualSkipStarted(nowMs)

            activeOriginNormX = tapEvent.originNormX
            activeOriginNormY = tapEvent.originNormY
            tapFeedbackAnimator.onTapConfirmed(tapEvent.originNormX, tapEvent.originNormY, nowMs)

            val snap = preloader.currentSnapshot
            Log.d(
                TAP_LOG_TAG,
                "SKIP reason=skip_fired from=${snap.currentFrame?.index} to=${snap.nextFrame?.index} " +
                    "origin=(${tapEvent.originNormX},${tapEvent.originNormY})",
            )
            Log.d(
                TAG,
                "skip_triggered from=${snap.currentFrame?.index} to=${snap.nextFrame?.index} " +
                    "origin=(${tapEvent.originNormX},${tapEvent.originNormY})",
            )
            startTransitionAnimation(nowMs)
        }

        private fun handlePlaybackAction(action: PlaybackAction) {
            val nowMs = SystemClock.elapsedRealtime()
            when (action) {
                is PlaybackAction.Pause -> {
                    scheduledAdvanceAtMs = 0L
                    mainHandler.removeCallbacks(advanceRunnable)
                }

                is PlaybackAction.ScheduleNext -> {
                    mainHandler.removeCallbacks(advanceRunnable)
                    val delay = action.delayMs.coerceAtLeast(0L)
                    if (isVisibleEngine &&
                        currentSettings.activePhotos.size > 1 &&
                        !currentSettings.autoLoopPaused
                    ) {
                        scheduledAdvanceAtMs = nowMs + delay
                        mainHandler.postDelayed(advanceRunnable, delay)
                    } else {
                        scheduledAdvanceAtMs = 0L
                    }
                }

                is PlaybackAction.AdvanceImmediately -> {
                    scheduledAdvanceAtMs = 0L
                    mainHandler.removeCallbacks(advanceRunnable)
                    val snap = preloader.currentSnapshot
                    if (canStartTransition(snap.currentFrame?.asset, snap.nextFrame?.asset)) {
                        activeOriginNormX = 0.5f
                        activeOriginNormY = 0.5f
                        startTransitionAnimation(nowMs)
                    } else if (isVisibleEngine &&
                        currentSettings.activePhotos.size > 1 &&
                        !currentSettings.autoLoopPaused
                    ) {
                        pendingAdvanceWhenReady = true
                        preloader.ensureNextFrameLoaded()
                    } else if (!isTransitionActive && playbackScheduler.isTransitionRunning) {
                        playbackScheduler.onTransitionCompleted(nowMs)
                    }
                }
            }
            syncChoreographerState(nowMs)
        }

        private fun canStartTransition(currentBitmap: Bitmap?, nextBitmap: Bitmap?): Boolean =
            isVisibleEngine &&
                surfaceWidth > 0 &&
                surfaceHeight > 0 &&
                currentBitmap != null &&
                !currentBitmap.isRecycled &&
                nextBitmap != null &&
                !nextBitmap.isRecycled

        private fun effectiveKenBurnsEnabled(): Boolean =
            currentSettings.kenBurnsEnabled && !isPowerSaveMode

        private fun shouldRunIdleKenBurns(): Boolean {
            if (!effectiveKenBurnsEnabled()) return false
            val currentAsset = preloader.currentSnapshot.currentFrame?.asset ?: return false
            return !currentAsset.isRecycled
        }

        private fun resolveDesiredPacingMode(nowMs: Long = SystemClock.elapsedRealtime()): FramePacingMode =
            FramePacingPolicy.resolveMode(
                isVisible = isVisibleEngine && surfaceWidth > 0 && surfaceHeight > 0,
                isTransitionRunning = isTransitionActive,
                isTapFeedbackActive = tapFeedbackAnimator.isActive(nowMs),
                kenBurnsEnabled = shouldRunIdleKenBurns(),
                isPowerSaveMode = isPowerSaveMode,
            )

        private fun syncSurfaceFrameRate(targetMode: FramePacingMode) {
            val want30Fps = targetMode == FramePacingMode.THROTTLED_30_FPS
            val had30Fps = currentSurfaceFrameRateMode == FramePacingMode.THROTTLED_30_FPS
            if (currentSurfaceFrameRateMode != null && want30Fps == had30Fps) {
                return
            }
            val surface = surfaceHolder?.surface ?: return
            if (!surface.isValid) return
            val targetRate = if (want30Fps) FramePacingPolicy.TARGET_IDLE_KEN_BURNS_FPS else 0f
            try {
                surface.setFrameRate(targetRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                currentSurfaceFrameRateMode = targetMode
            } catch (_: Throwable) {
                // Guard against OEM Surface HAL quirks.
            }
        }

        private fun syncChoreographerState(nowMs: Long = SystemClock.elapsedRealtime()) {
            val desiredMode = resolveDesiredPacingMode(nowMs)
            syncSurfaceFrameRate(desiredMode)
            if (desiredMode != FramePacingMode.STOP) {
                if (!isChoreographerScheduled) {
                    isChoreographerScheduled = true
                    choreographer.postFrameCallback(frameCallback)
                }
            } else {
                cancelChoreographer()
            }
        }

        private fun cancelChoreographer() {
            if (isChoreographerScheduled) {
                isChoreographerScheduled = false
                choreographer.removeFrameCallback(frameCallback)
            }
        }

        private fun currentFrameBounds(): FrameBounds? {
            if (surfaceWidth <= 0 || surfaceHeight <= 0) return null
            return cachedBounds ?: FrameGeometryCalculator.calculate(
                surfaceWidth = surfaceWidth,
                surfaceHeight = surfaceHeight,
                offsetXpx = currentSettings.offsetXpx,
                offsetYpx = currentSettings.offsetYpx,
                widthDeltaPx = currentSettings.widthDeltaPx,
                heightDeltaPx = currentSettings.heightDeltaPx,
            ).also { cachedBounds = it }
        }

        private fun startTransitionAnimation(nowMs: Long) {
            val snap = preloader.currentSnapshot
            val currentFrame = snap.currentFrame
            val bounds = currentFrameBounds() ?: return

            outgoingFrozenKenBurns = if (currentFrame != null && !currentFrame.asset.isRecycled) {
                computeKenBurnsTransform(
                    photoIndex = currentFrame.index,
                    progress = computeIdleKenBurnsProgress(nowMs),
                    bitmap = currentFrame.asset,
                    bounds = bounds,
                )
            } else {
                KenBurnsTransform.IDENTITY
            }

            incomingPhotoStartMs = nowMs
            isTransitionActive = true
            transitionProgress = 0f
            transitionStartTimeMs = nowMs
            cancelChoreographer()
            drawFrameIfPossible(nowMs)
            scheduleTransitionFallback()
            syncChoreographerState(nowMs)
        }

        private fun advanceActiveTransitionFrame(
            nowMs: Long,
            frameTimeNanos: Long = System.nanoTime(),
        ) {
            checkTransitionWatchdog(nowMs)
            if (!isTransitionActive) {
                mainHandler.removeCallbacks(transitionFallbackRunnable)
                syncChoreographerState(nowMs)
                return
            }

            val elapsedMs = (nowMs - transitionStartTimeMs).coerceAtLeast(0L)
            val durationMs = currentSettings.transitionDurationMs.coerceAtLeast(1)
            val progress = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            transitionProgress = progress

            drawFrameIfPossible(nowMs, frameTimeNanos)

            if (progress >= 1f) {
                mainHandler.removeCallbacks(transitionFallbackRunnable)
                finishTransitionAnimation(nowMs)
            } else {
                scheduleTransitionFallback()
                syncChoreographerState(nowMs)
            }
        }

        private fun scheduleTransitionFallback() {
            mainHandler.removeCallbacks(transitionFallbackRunnable)
            if (isVisibleEngine && isTransitionActive) {
                mainHandler.postDelayed(transitionFallbackRunnable, TRANSITION_FALLBACK_TICK_MS)
            }
        }

        private fun stopTransitionAnimation() {
            mainHandler.removeCallbacks(transitionFallbackRunnable)
            isTransitionActive = false
            transitionProgress = 0f
            transitionStartTimeMs = 0L
            activeOriginNormX = 0.5f
            activeOriginNormY = 0.5f
            outgoingFrozenKenBurns = KenBurnsTransform.IDENTITY
        }

        private fun settleInterruptedTransition(nowMs: Long, reason: String) {
            val wasTransitionActive = isTransitionActive
            val progressAtInterrupt = transitionProgress
            val nextFrame = preloader.currentSnapshot.nextFrame
            val shouldCommit = wasTransitionActive &&
                progressAtInterrupt >= 0.5f &&
                nextFrame != null &&
                !nextFrame.asset.isRecycled

            val promotedIndex = nextFrame?.index
            val carriedStartMs = incomingPhotoStartMs
            stopTransitionAnimation()

            var committed = false
            if (shouldCommit) {
                val committedIndex = preloader.commitTransition()
                if (committedIndex != null) {
                    committed = true
                    currentPhotoIndexTracked = promotedIndex ?: committedIndex
                    currentPhotoStartMs = carriedStartMs
                    engineScope.launch {
                        settingsRepository.updateActivePhotoIndex(committedIndex)
                    }
                }
            }

            if (wasTransitionActive) {
                if (reason == REASON_WATCHDOG) {
                    Log.d(
                        TAG,
                        "watchdog_recovered committed=$committed progress=$progressAtInterrupt " +
                            "activePhotos=${currentSettings.activePhotos.size}",
                    )
                } else {
                    Log.d(
                        TAG,
                        "transition_settled_on_hide reason=$reason committed=$committed " +
                            "progress=$progressAtInterrupt",
                    )
                }
            }

            val nextAction = playbackScheduler.onTransitionCompleted(nowMs)
            if (reason == REASON_WATCHDOG && isVisibleEngine) {
                if (currentSettings.activePhotos.size > 1) {
                    handlePlaybackAction(nextAction)
                }
                if (currentSettings.activePhotos.size > 1 && preloader.currentSnapshot.nextFrame == null) {
                    preloader.ensureNextFrameLoaded()
                }
                drawFrameIfPossible(nowMs)
                syncChoreographerState(nowMs)
            }
        }

        private fun checkTransitionWatchdog(nowMs: Long) {
            if (!isTransitionActive) return
            val snap = preloader.currentSnapshot
            val currentAsset = snap.currentFrame?.asset
            val nextAsset = snap.nextFrame?.asset
            val maxDurationMs = currentSettings.transitionDurationMs.toLong() + WATCHDOG_GRACE_MS
            val elapsedMs = nowMs - transitionStartTimeMs
            val expired = transitionStartTimeMs <= 0L ||
                elapsedMs > maxDurationMs ||
                elapsedMs < -WATCHDOG_GRACE_MS
            val missingSlots = currentAsset == null ||
                currentAsset.isRecycled ||
                nextAsset == null ||
                nextAsset.isRecycled
            if (expired || missingSlots) {
                settleInterruptedTransition(nowMs, REASON_WATCHDOG)
            }
        }

        private fun logDeferredSkipThrottled(nowMs: Long) {
            if (lastDeferredSkipLogMs < 0L || (nowMs - lastDeferredSkipLogMs) >= LOG_THROTTLE_MS) {
                lastDeferredSkipLogMs = nowMs
                Log.d(TAG, "skip_deferred_preloading activeCount=${currentSettings.activePhotos.size}")
            }
        }

        private fun logDecodeFailedThrottled(uri: String) {
            val nowMs = SystemClock.elapsedRealtime()
            if (lastDecodeFailedUri != uri ||
                lastDecodeFailedLogMs < 0L ||
                (nowMs - lastDecodeFailedLogMs) >= LOG_THROTTLE_MS
            ) {
                lastDecodeFailedUri = uri
                lastDecodeFailedLogMs = nowMs
                Log.d(TAG, "decode_failed_uri uri=$uri")
            }
        }

        private fun finishTransitionAnimation(nowMs: Long) {
            val promotedIndex = preloader.currentSnapshot.nextFrame?.index
            stopTransitionAnimation()

            if (promotedIndex != null) {
                currentPhotoIndexTracked = promotedIndex
                currentPhotoStartMs = incomingPhotoStartMs
            }

            val newIndex = preloader.commitTransition()
            Log.d(TAG, "transition_completed newIndex=$newIndex")
            drawFrameIfPossible(nowMs)

            if (newIndex != null) {
                engineScope.launch {
                    settingsRepository.updateActivePhotoIndex(newIndex)
                }
            }

            val nextAction = playbackScheduler.onTransitionCompleted(nowMs)
            if (currentSettings.activePhotos.size > 1) {
                handlePlaybackAction(nextAction)
            } else {
                syncChoreographerState(nowMs)
            }
        }

        private fun computeIdleKenBurnsProgress(nowMs: Long): Float {
            if (!effectiveKenBurnsEnabled()) return 0f
            val intervalMs = currentSettings.intervalSeconds
                .coerceAtLeast(FrameSettings.MIN_INTERVAL_SECONDS) * 1000L
            val elapsedMs = (nowMs - currentPhotoStartMs).coerceAtLeast(0L)

            return if (currentSettings.activePhotos.size <= 1) {
                val cycle = (elapsedMs % (2L * intervalMs)).toFloat() / intervalMs.toFloat()
                if (cycle <= 1f) cycle else 2f - cycle
            } else {
                (elapsedMs.toFloat() / intervalMs.toFloat()).coerceIn(0f, 1f)
            }
        }

        private fun computeIncomingKenBurnsProgress(nowMs: Long): Float {
            if (!effectiveKenBurnsEnabled()) return 0f
            val intervalMs = currentSettings.intervalSeconds
                .coerceAtLeast(FrameSettings.MIN_INTERVAL_SECONDS) * 1000L
            val elapsedMs = (nowMs - incomingPhotoStartMs).coerceAtLeast(0L)
            return (elapsedMs.toFloat() / intervalMs.toFloat()).coerceIn(0f, 1f)
        }

        private fun computeKenBurnsTransform(
            photoIndex: Int,
            progress: Float,
            bitmap: Bitmap,
            bounds: FrameBounds,
        ): KenBurnsTransform = KenBurnsMotionCalculator.computeTransform(
            photoIndex = photoIndex,
            progress = progress,
            enabled = effectiveKenBurnsEnabled(),
            bitmapWidth = bitmap.width,
            bitmapHeight = bitmap.height,
            frameWidth = bounds.width,
            frameHeight = bounds.height,
        )

        private fun attachRendererSurface(holder: SurfaceHolder, forceRebind: Boolean = false) {
            val surface = holder.surface
            if (surface == null || !surface.isValid) {
                return
            }

            var node = rootRenderNode
            if (node == null) {
                node = RenderNode("PixlooRoot").apply { setClipToBounds(false) }
                rootRenderNode = node
            }

            var renderer = hardwareRenderer
            if (renderer == null) {
                renderer = HardwareRenderer().apply {
                    setName("PixlooWallpaper")
                    isOpaque = true
                    setContentRoot(node)
                    setSurface(surface)
                    start()
                }
                hardwareRenderer = renderer
                needsSurfaceRebind = false
            } else {
                if (forceRebind || needsSurfaceRebind) {
                    renderer.setSurface(surface)
                    needsSurfaceRebind = false
                }
                renderer.start()
            }
        }

        private fun detachAndDestroyRenderer() {
            needsSurfaceRebind = true
            drawerRegistry.resetAll()
            hardwareRenderer?.let { renderer ->
                runCatching { renderer.setSurface(null) }
                runCatching { renderer.stop() }
                runCatching { renderer.destroy() }
            }
            hardwareRenderer = null
            rootRenderNode = null
        }

        private fun drawFrameIfPossible(
            nowMs: Long = SystemClock.elapsedRealtime(),
            frameTimeNanos: Long = System.nanoTime(),
        ) {
            val holder = surfaceHolder ?: return
            val width = surfaceWidth
            val height = surfaceHeight
            val surface = holder.surface
            if (width <= 0 || height <= 0 || surface == null || !surface.isValid) return

            attachRendererSurface(holder, forceRebind = false)
            var syncResult = renderHardwareFrame(width, height, nowMs)
            if (syncResult == HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND ||
                syncResult == HardwareRenderer.SYNC_CONTEXT_IS_STOPPED
            ) {
                Log.w(TAG, "renderer_rebuilt syncResult=$syncResult")
                detachAndDestroyRenderer()
                if (surface.isValid) {
                    attachRendererSurface(holder, forceRebind = true)
                    syncResult = renderHardwareFrame(width, height, nowMs)
                }
            }
            if (syncResult >= 0 &&
                syncResult != HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND &&
                syncResult != HardwareRenderer.SYNC_CONTEXT_IS_STOPPED
            ) {
                lastRenderedFrameNanos = frameTimeNanos
            }
        }

        private fun renderHardwareFrame(width: Int, height: Int, nowMs: Long): Int {
            val renderer = hardwareRenderer ?: return HardwareRenderer.SYNC_CONTEXT_IS_STOPPED
            val node = rootRenderNode ?: return HardwareRenderer.SYNC_CONTEXT_IS_STOPPED

            node.setPosition(0, 0, width, height)
            val canvas = node.beginRecording(width, height)
            try {
                drawScene(canvas, width, height, nowMs)
            } finally {
                node.endRecording()
            }

            return try {
                renderer.createRenderRequest()
                    .setVsyncTime(System.nanoTime())
                    .syncAndDraw()
            } catch (_: IllegalStateException) {
                HardwareRenderer.SYNC_CONTEXT_IS_STOPPED
            }
        }

        private fun drawScene(canvas: Canvas, width: Int, height: Int, nowMs: Long) {
            val snapshot = preloader.currentSnapshot
            val backgroundBitmap = snapshot.background?.asset

            // 1. Static full-screen background (or dark gradient fallback).
            if (backgroundBitmap != null && !backgroundBitmap.isRecycled) {
                bitmapPaint.alpha = 255
                configureCoverMatrix(backgroundBitmap, width, height)
                canvas.drawBitmap(backgroundBitmap, backgroundMatrix, bitmapPaint)
            } else {
                ensureFallbackBackgroundShader(width, height)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fallbackBgPaint)
            }

            // 2. If no active frame bitmap is available (e.g. all photos deselected), keep static background pure.
            val currentFrame = snapshot.currentFrame
            val currentBitmap = currentFrame?.asset
            if (currentFrame == null || currentBitmap == null || currentBitmap.isRecycled) {
                return
            }

            // 3. Exact pixel-locked rectangle bounds.
            val bounds = currentFrameBounds() ?: return

            val density = resources.displayMetrics.density
            val sharpCorners = currentSettings.cornerRadiusDp <= 0.5f
            val cornerRadiusPx = if (sharpCorners) 0f else currentSettings.cornerRadiusDp * density
            frameRect.set(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
            )

            // 4. Optional subtle drop shadow behind the frame (skipped when disabled).
            if (currentSettings.showSoftShadow) {
                if (sharpCorners) {
                    canvas.drawRect(frameRect, shadowPaint)
                } else {
                    canvas.drawRoundRect(frameRect, cornerRadiusPx, cornerRadiusPx, shadowPaint)
                }
            }

            // 5. Clipped frame-local photo rendering (`0f..bounds.width, 0f..bounds.height`).
            val saveCount = canvas.save()
            if (sharpCorners) {
                canvas.clipRect(frameRect)
            } else {
                frameClipPath.rewind()
                frameClipPath.addRoundRect(frameRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
                canvas.clipPath(frameClipPath)
            }
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())

            val frameW = bounds.width.toFloat()
            val frameH = bounds.height.toFloat()
            val pressScale = tapFeedbackAnimator.currentScale(nowMs)
            if (abs(pressScale - 1f) > 0.0001f) {
                canvas.scale(pressScale, pressScale, frameW * 0.5f, frameH * 0.5f)
            }

            val drawer = drawerRegistry.drawerFor(currentSettings.transitionPreset)
            val nextFrame = if (isTransitionActive) snapshot.nextFrame else null
            val nextBitmap = nextFrame?.asset
            if (isTransitionActive &&
                nextFrame != null &&
                nextBitmap != null &&
                !nextBitmap.isRecycled
            ) {
                val nextTransform = computeKenBurnsTransform(
                    photoIndex = nextFrame.index,
                    progress = computeIncomingKenBurnsProgress(nowMs),
                    bitmap = nextBitmap,
                    bounds = bounds,
                )
                transitionDrawState.update(
                    frameWidth = frameW,
                    frameHeight = frameH,
                    currentBitmap = currentBitmap,
                    nextBitmap = nextBitmap,
                    rawProgress = transitionProgress,
                    currentKenBurns = outgoingFrozenKenBurns,
                    nextKenBurns = nextTransform,
                    originNormX = activeOriginNormX,
                    originNormY = activeOriginNormY,
                    density = density,
                )
                drawer.drawTransition(canvas, transitionDrawState)
            } else {
                val idleTransform = computeKenBurnsTransform(
                    photoIndex = currentFrame.index,
                    progress = computeIdleKenBurnsProgress(nowMs),
                    bitmap = currentBitmap,
                    bounds = bounds,
                )
                drawer.drawIdle(
                    canvas = canvas,
                    frameWidth = frameW,
                    frameHeight = frameH,
                    currentBitmap = currentBitmap,
                    currentTransform = idleTransform,
                )
            }

            // Soft radial touch glint inside the clipped frame.
            val glintAlpha = tapFeedbackAnimator.glintAlpha(nowMs)
            if (glintAlpha > 0.005f) {
                val radiusPx = (tapFeedbackAnimator.glintRadiusFraction(nowMs) * frameW)
                    .coerceAtLeast(1f)
                val gx = tapFeedbackAnimator.glintOriginNormX * frameW
                val gy = tapFeedbackAnimator.glintOriginNormY * frameH
                glintMatrix.reset()
                glintMatrix.setScale(radiusPx, radiusPx)
                glintMatrix.postTranslate(gx, gy)
                glintShader.setLocalMatrix(glintMatrix)
                glintPaint.alpha = (glintAlpha * 255f).roundToInt().coerceIn(0, 255)
                canvas.drawCircle(gx, gy, radiusPx, glintPaint)
            }

            canvas.restoreToCount(saveCount)

            // 5. Optional crisp 1dp hairline border (skipped when disabled).
            if (currentSettings.showSubtleBorder) {
                val stroke = borderPaint.strokeWidth
                val inset = stroke * 0.5f
                borderRect.set(
                    frameRect.left + inset,
                    frameRect.top + inset,
                    frameRect.right - inset,
                    frameRect.bottom - inset,
                )
                if (sharpCorners) {
                    canvas.drawRect(borderRect, borderPaint)
                } else {
                    val borderRadius = (cornerRadiusPx - inset).coerceAtLeast(0f)
                    canvas.drawRoundRect(borderRect, borderRadius, borderRadius, borderPaint)
                }
            }
        }

        private fun configureCoverMatrix(bitmap: Bitmap, surfaceW: Int, surfaceH: Int) {
            val bw = bitmap.width.toFloat().coerceAtLeast(1f)
            val bh = bitmap.height.toFloat().coerceAtLeast(1f)
            val scale = max(surfaceW.toFloat() / bw, surfaceH.toFloat() / bh)
            val dx = (surfaceW - bw * scale) * 0.5f
            val dy = (surfaceH - bh * scale) * 0.5f

            backgroundMatrix.reset()
            backgroundMatrix.setScale(scale, scale)
            backgroundMatrix.postTranslate(dx, dy)
        }

        private fun ensureFallbackBackgroundShader(width: Int, height: Int) {
            if (fallbackBgWidth == width && fallbackBgHeight == height && fallbackBgPaint.shader != null) {
                return
            }
            fallbackBgWidth = width
            fallbackBgHeight = height
            fallbackBgPaint.shader = LinearGradient(
                0f,
                0f,
                0f,
                height.toFloat(),
                intArrayOf(
                    Color.rgb(11, 14, 20),
                    Color.rgb(20, 26, 38),
                    Color.rgb(13, 17, 24),
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }

    private companion object {
        const val TAG = "PixlooEngine"
        const val TAP_LOG_TAG = "PixlooTap"
        const val MANUAL_SKIP_PENDING_TIMEOUT_MS = 1_500L
        const val TRANSITION_FALLBACK_TICK_MS = 32L
        const val WATCHDOG_GRACE_MS = 1_500L
        const val LOG_THROTTLE_MS = 2_000L
        const val REASON_VISIBILITY_HIDDEN = "visibility_hidden"
        const val REASON_SURFACE_DESTROYED = "surface_destroyed"
        const val REASON_WATCHDOG = "watchdog"
    }
}
