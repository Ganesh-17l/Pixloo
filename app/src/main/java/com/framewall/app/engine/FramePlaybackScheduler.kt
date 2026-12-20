package com.framewall.app.engine

import com.framewall.app.core.model.FrameSettings

/**
 * Scheduling directive emitted by [FramePlaybackScheduler] for the live wallpaper engine.
 */
sealed interface PlaybackAction {
    data object AdvanceImmediately : PlaybackAction
    data class ScheduleNext(val delayMs: Long) : PlaybackAction
    data object Pause : PlaybackAction
}

/**
 * Pure Kotlin monotonic-time playback scheduler for the single-page wallpaper frame.
 *
 * Enforces battery discipline: never schedules timers or animations while hidden or paused,
 * and catches up immediately with [PlaybackAction.AdvanceImmediately] if the interval elapsed
 * while away and not paused.
 */
class FramePlaybackScheduler(
    initialIntervalSeconds: Int = FrameSettings.DEFAULT_INTERVAL_SECONDS,
    initialNowMs: Long = 0L,
    initialPaused: Boolean = false,
) {
    var intervalMs: Long = secondsToIntervalMs(initialIntervalSeconds)
        private set

    var lastAdvanceTimeMs: Long = initialNowMs
        private set

    var isVisible: Boolean = false
        private set

    var isTransitionRunning: Boolean = false
        private set

    var isPaused: Boolean = initialPaused
        private set

    fun setPaused(paused: Boolean, nowMs: Long): PlaybackAction {
        if (isPaused == paused) {
            return if (isPaused || !isVisible || isTransitionRunning) {
                PlaybackAction.Pause
            } else {
                evaluateScheduleOrAdvance(nowMs)
            }
        }
        isPaused = paused
        if (paused) {
            return PlaybackAction.Pause
        }
        lastAdvanceTimeMs = nowMs
        if (!isVisible || isTransitionRunning) {
            return PlaybackAction.Pause
        }
        return PlaybackAction.ScheduleNext(intervalMs)
    }

    fun onVisibilityChanged(visible: Boolean, nowMs: Long): PlaybackAction {
        if (!visible) {
            isVisible = false
            isTransitionRunning = false
            return PlaybackAction.Pause
        }

        val wasVisible = isVisible
        isVisible = true
        if (isPaused || (wasVisible && isTransitionRunning)) {
            return PlaybackAction.Pause
        }

        isTransitionRunning = false
        return evaluateScheduleOrAdvance(nowMs)
    }

    fun onTimerFired(nowMs: Long): PlaybackAction {
        if (!isVisible || isTransitionRunning || isPaused) {
            return PlaybackAction.Pause
        }
        return evaluateScheduleOrAdvance(nowMs)
    }

    fun onTransitionCompleted(nowMs: Long): PlaybackAction {
        isTransitionRunning = false
        lastAdvanceTimeMs = nowMs
        if (!isVisible || isPaused) {
            return PlaybackAction.Pause
        }
        return PlaybackAction.ScheduleNext(intervalMs)
    }

    fun onIntervalUpdated(newIntervalSeconds: Int, nowMs: Long): PlaybackAction {
        intervalMs = secondsToIntervalMs(newIntervalSeconds)
        if (!isVisible || isTransitionRunning || isPaused) {
            return PlaybackAction.Pause
        }
        return evaluateScheduleOrAdvance(nowMs)
    }

    /**
     * Marks a manual single-tap skip transition as active and resets [lastAdvanceTimeMs],
     * returning [PlaybackAction.Pause] so any pending auto-advance timer is cancelled and the
     * skipped photo gets a full fresh interval after completion (unless paused).
     */
    fun onManualSkipStarted(nowMs: Long): PlaybackAction {
        isTransitionRunning = true
        lastAdvanceTimeMs = nowMs
        return PlaybackAction.Pause
    }

    private fun evaluateScheduleOrAdvance(nowMs: Long): PlaybackAction {
        val elapsedMs = (nowMs - lastAdvanceTimeMs).coerceAtLeast(0L)
        return if (elapsedMs >= intervalMs) {
            isTransitionRunning = true
            PlaybackAction.AdvanceImmediately
        } else {
            PlaybackAction.ScheduleNext(delayMs = intervalMs - elapsedMs)
        }
    }

    private companion object {
        fun secondsToIntervalMs(seconds: Int): Long =
            FrameSettings.clampIntervalSeconds(seconds) * 1000L
    }
}
