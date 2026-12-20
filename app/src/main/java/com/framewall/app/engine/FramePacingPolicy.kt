package com.framewall.app.engine

/**
 * Target rendering cadence for [PixlooWallpaperService].
 */
enum class FramePacingMode {
    STOP,
    THROTTLED_30_FPS,
    FULL_RATE,
}

/**
 * Frame-by-frame decision returned by [FramePacingPolicy.evaluateFrame].
 */
data class FramePacingDecision(
    val mode: FramePacingMode,
    val shouldRenderNow: Boolean,
)

/**
 * Pure Kotlin battery and frame-pacing policy for the live wallpaper render loop.
 * Zero Android dependencies so every pacing rule is unit-tested on the JVM.
 */
object FramePacingPolicy {

    const val TARGET_IDLE_KEN_BURNS_FPS: Float = 30f
    const val IDLE_FRAME_INTERVAL_NANOS: Long = 33_333_333L

    fun resolveMode(
        isVisible: Boolean,
        isTransitionRunning: Boolean,
        isTapFeedbackActive: Boolean,
        kenBurnsEnabled: Boolean,
        isPowerSaveMode: Boolean,
    ): FramePacingMode {
        if (!isVisible) return FramePacingMode.STOP
        if (isTransitionRunning || isTapFeedbackActive) return FramePacingMode.FULL_RATE
        return if (kenBurnsEnabled && !isPowerSaveMode) {
            FramePacingMode.THROTTLED_30_FPS
        } else {
            FramePacingMode.STOP
        }
    }

    fun evaluateFrame(
        isVisible: Boolean,
        isTransitionRunning: Boolean,
        isTapFeedbackActive: Boolean,
        kenBurnsEnabled: Boolean,
        isPowerSaveMode: Boolean,
        frameTimeNanos: Long,
        lastRenderedNanos: Long,
    ): FramePacingDecision {
        val mode = resolveMode(
            isVisible = isVisible,
            isTransitionRunning = isTransitionRunning,
            isTapFeedbackActive = isTapFeedbackActive,
            kenBurnsEnabled = kenBurnsEnabled,
            isPowerSaveMode = isPowerSaveMode,
        )
        val shouldRenderNow = when (mode) {
            FramePacingMode.STOP -> false
            FramePacingMode.FULL_RATE -> true
            FramePacingMode.THROTTLED_30_FPS ->
                lastRenderedNanos <= 0L ||
                    frameTimeNanos < lastRenderedNanos ||
                    (frameTimeNanos - lastRenderedNanos) >= IDLE_FRAME_INTERVAL_NANOS
        }
        return FramePacingDecision(
            mode = mode,
            shouldRenderNow = shouldRenderNow,
        )
    }
}
