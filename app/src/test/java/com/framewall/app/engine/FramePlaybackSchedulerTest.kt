package com.framewall.app.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FramePlaybackSchedulerTest {

    @Test
    fun `schedules remaining delay when visible before interval elapses`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 60, initialNowMs = 1_000L)

        val action = scheduler.onVisibilityChanged(visible = true, nowMs = 11_000L)
        assertEquals(PlaybackAction.ScheduleNext(delayMs = 50_000L), action)
        assertTrue(scheduler.isVisible)
        assertFalse(scheduler.isTransitionRunning)
        assertEquals(60_000L, scheduler.intervalMs)
    }

    @Test
    fun `pauses while hidden and fires zero wakeups while invisible`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 30, initialNowMs = 0L)

        assertEquals(PlaybackAction.ScheduleNext(30_000L), scheduler.onVisibilityChanged(true, 0L))
        assertEquals(PlaybackAction.Pause, scheduler.onVisibilityChanged(false, 10_000L))
        assertFalse(scheduler.isVisible)

        // Timer firing while hidden must never trigger an advance or reschedule.
        assertEquals(PlaybackAction.Pause, scheduler.onTimerFired(30_000L))
        assertEquals(PlaybackAction.Pause, scheduler.onTimerFired(90_000L))
        assertFalse(scheduler.isTransitionRunning)

        // Interval updates while hidden also stay paused.
        assertEquals(PlaybackAction.Pause, scheduler.onIntervalUpdated(5, 95_000L))
        assertEquals(5_000L, scheduler.intervalMs)
    }

    @Test
    fun `advances immediately when returning visible after interval elapsed while away`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 60, initialNowMs = 10_000L)
        assertEquals(PlaybackAction.ScheduleNext(60_000L), scheduler.onVisibilityChanged(true, 10_000L))

        assertEquals(PlaybackAction.Pause, scheduler.onVisibilityChanged(false, 20_000L))
        // Screen locked for 90s; elapsed is 80s >= 60s.
        val returnAction = scheduler.onVisibilityChanged(true, 90_000L)
        assertEquals(PlaybackAction.AdvanceImmediately, returnAction)
        assertTrue(scheduler.isTransitionRunning)

        val completedAction = scheduler.onTransitionCompleted(90_900L)
        assertEquals(PlaybackAction.ScheduleNext(60_000L), completedAction)
        assertFalse(scheduler.isTransitionRunning)
        assertEquals(90_900L, scheduler.lastAdvanceTimeMs)
    }

    @Test
    fun `timer fire reschedules if early and advances cleanly on due time`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 20, initialNowMs = 0L)
        assertEquals(PlaybackAction.ScheduleNext(20_000L), scheduler.onVisibilityChanged(true, 0L))

        // Early wake-up by 2 seconds -> schedules remaining 2_000ms.
        assertEquals(PlaybackAction.ScheduleNext(2_000L), scheduler.onTimerFired(18_000L))
        assertFalse(scheduler.isTransitionRunning)

        // Exact due time -> advances and prevents double trigger during transition.
        assertEquals(PlaybackAction.AdvanceImmediately, scheduler.onTimerFired(20_000L))
        assertTrue(scheduler.isTransitionRunning)
        assertEquals(PlaybackAction.Pause, scheduler.onTimerFired(20_100L))

        // Completing transition schedules full interval from completion timestamp.
        assertEquals(PlaybackAction.ScheduleNext(20_000L), scheduler.onTransitionCompleted(20_900L))
        assertEquals(20_900L, scheduler.lastAdvanceTimeMs)
    }

    @Test
    fun `live interval update clamps bounds and advances or reschedules immediately`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 60, initialNowMs = 0L)
        assertEquals(PlaybackAction.ScheduleNext(60_000L), scheduler.onVisibilityChanged(true, 0L))

        // Shorten interval to 15s at t = 10s -> remaining is 5s.
        assertEquals(PlaybackAction.ScheduleNext(5_000L), scheduler.onIntervalUpdated(15, 10_000L))
        assertEquals(15_000L, scheduler.intervalMs)

        // Shorten below elapsed (clamp 1s -> 5s minimum; elapsed 10s >= 5s) -> advance immediately.
        assertEquals(PlaybackAction.AdvanceImmediately, scheduler.onIntervalUpdated(1, 10_000L))
        assertEquals(5_000L, scheduler.intervalMs)
        assertTrue(scheduler.isTransitionRunning)
    }

    @Test
    fun `hiding mid-transition cancels active transition flag without advancing lastAdvanceTimeMs`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 30, initialNowMs = 0L)
        scheduler.onVisibilityChanged(true, 0L)
        assertEquals(PlaybackAction.AdvanceImmediately, scheduler.onTimerFired(30_000L))
        assertTrue(scheduler.isTransitionRunning)

        // Hidden mid-fade -> resets transition running, keeps lastAdvanceTimeMs = 0.
        assertEquals(PlaybackAction.Pause, scheduler.onVisibilityChanged(false, 30_300L))
        assertFalse(scheduler.isTransitionRunning)
        assertEquals(0L, scheduler.lastAdvanceTimeMs)

        // Returning visible immediately replays the advance cleanly.
        assertEquals(PlaybackAction.AdvanceImmediately, scheduler.onVisibilityChanged(true, 35_000L))
    }

    @Test
    fun `manual skip resets timer and grants full interval after transition completes`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 60, initialNowMs = 0L)
        assertEquals(PlaybackAction.ScheduleNext(60_000L), scheduler.onVisibilityChanged(true, 0L))

        // Manual tap skip at t = 15s cancels pending auto-advance timer.
        assertEquals(PlaybackAction.Pause, scheduler.onManualSkipStarted(15_000L))
        assertTrue(scheduler.isTransitionRunning)
        assertEquals(15_000L, scheduler.lastAdvanceTimeMs)

        // Old scheduled timer firing mid-transition is ignored cleanly.
        assertEquals(PlaybackAction.Pause, scheduler.onTimerFired(60_000L))

        // Completing manual transition schedules a full 60s interval from completion time.
        assertEquals(PlaybackAction.ScheduleNext(60_000L), scheduler.onTransitionCompleted(15_900L))
        assertFalse(scheduler.isTransitionRunning)
        assertEquals(15_900L, scheduler.lastAdvanceTimeMs)
    }

    @Test
    fun `pause halts auto-advancing across hide-show transitions and unpause resumes cleanly`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 30, initialNowMs = 0L)
        assertEquals(PlaybackAction.ScheduleNext(30_000L), scheduler.onVisibilityChanged(true, 0L))

        // Pausing cancels timer immediately.
        assertEquals(PlaybackAction.Pause, scheduler.setPaused(true, 5_000L))
        assertTrue(scheduler.isPaused)
        assertEquals(PlaybackAction.Pause, scheduler.onTimerFired(40_000L))
        assertEquals(PlaybackAction.Pause, scheduler.onIntervalUpdated(10, 41_000L))

        // Hiding and returning after interval elapsed must remain paused (no catch-up advance).
        assertEquals(PlaybackAction.Pause, scheduler.onVisibilityChanged(false, 42_000L))
        assertEquals(PlaybackAction.Pause, scheduler.onVisibilityChanged(true, 100_000L))
        assertFalse(scheduler.isTransitionRunning)

        // Manual skip works while paused and keeps auto-loop paused after completion.
        assertEquals(PlaybackAction.Pause, scheduler.onManualSkipStarted(101_000L))
        assertTrue(scheduler.isTransitionRunning)
        assertEquals(PlaybackAction.Pause, scheduler.onTransitionCompleted(101_900L))
        assertFalse(scheduler.isTransitionRunning)

        // Unpausing while visible resumes scheduling a fresh interval from nowMs.
        assertEquals(PlaybackAction.ScheduleNext(10_000L), scheduler.setPaused(false, 105_000L))
        assertFalse(scheduler.isPaused)
        assertEquals(105_000L, scheduler.lastAdvanceTimeMs)
    }

    @Test
    fun `settling interrupted transition before hiding never strands isTransitionRunning true`() {
        val scheduler = FramePlaybackScheduler(initialIntervalSeconds = 60, initialNowMs = 0L)
        assertEquals(PlaybackAction.ScheduleNext(60_000L), scheduler.onVisibilityChanged(true, 0L))

        // Start transition on schedule.
        assertEquals(PlaybackAction.AdvanceImmediately, scheduler.onTimerFired(60_000L))
        assertTrue(scheduler.isTransitionRunning)

        // Caller settles interrupted transition BEFORE calling onVisibilityChanged(false, nowMs).
        assertEquals(PlaybackAction.ScheduleNext(60_000L), scheduler.onTransitionCompleted(60_500L))
        assertFalse(scheduler.isTransitionRunning)
        assertEquals(PlaybackAction.Pause, scheduler.onVisibilityChanged(false, 60_500L))

        // Returning before interval elapses schedules remaining delay and keeps isTransitionRunning false.
        val returnEarly = scheduler.onVisibilityChanged(true, 70_500L)
        assertEquals(PlaybackAction.ScheduleNext(50_000L), returnEarly)
        assertFalse(scheduler.isTransitionRunning)

        // Returning after interval elapses advances cleanly.
        assertEquals(PlaybackAction.Pause, scheduler.onVisibilityChanged(false, 71_000L))
        assertEquals(PlaybackAction.AdvanceImmediately, scheduler.onVisibilityChanged(true, 130_500L))
        assertTrue(scheduler.isTransitionRunning)
    }
}
