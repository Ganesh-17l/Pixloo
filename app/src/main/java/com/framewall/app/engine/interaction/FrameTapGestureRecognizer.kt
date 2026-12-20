package com.framewall.app.engine.interaction

import com.framewall.app.core.geometry.FrameBounds
import kotlin.math.hypot

/**
 * Confirmed single-tap skip event containing clamped frame-local normalized origin
 * coordinates (`[0.06f, 0.94f]`) for directional/ripple transitions.
 */
data class TapSkipEvent(
    val originNormX: Float,
    val originNormY: Float,
    val timestampMs: Long,
)

/**
 * Pure Kotlin single-tap gesture recognizer supporting raw `MotionEvent` streams
 * (including Xiaomi MIUI/HyperOS short stationary `ACTION_CANCEL` delivery) and
 * launcher `WallpaperManager.COMMAND_TAP` fallbacks with deduplication, swipe-suppression,
 * and cooldown guards.
 */
class FrameTapGestureRecognizer(
    private val maxTapDurationMs: Long = DEFAULT_MAX_TAP_DURATION_MS,
    private val commandTapDedupWindowMs: Long = DEFAULT_COMMAND_TAP_DEDUP_WINDOW_MS,
    private val skipCooldownMs: Long = DEFAULT_SKIP_COOLDOWN_MS,
) {
    private var isPressActive: Boolean = false
    private var activePointerId: Int = INVALID_POINTER_ID
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var downTimeMs: Long = 0L
    private var maxDisplacementPx: Float = 0f
    private var wasCancelledByMovementOrMultiTouch: Boolean = false

    private var lastRawTapMs: Long = UNSET_TIMESTAMP_MS
    private var lastAcceptedSkipMs: Long = UNSET_TIMESTAMP_MS
    private var lastGestureRejectMs: Long = UNSET_TIMESTAMP_MS
    private var lastGestureRejectReason: String? = null

    val currentActivePointerId: Int
        get() = activePointerId

    var lastRejectionReason: String? = null
        private set

    /**
     * Begins tracking a candidate tap only if `(x, y)` lies within [bounds].
     */
    fun onActionDown(
        x: Float,
        y: Float,
        bounds: FrameBounds,
        nowMs: Long,
        pointerId: Int = 0,
    ): Boolean {
        sanitizeMonotonicHistory(nowMs)
        if (!bounds.contains(x, y)) {
            isPressActive = false
            activePointerId = INVALID_POINTER_ID
            wasCancelledByMovementOrMultiTouch = false
            maxDisplacementPx = 0f
            lastRejectionReason = REJECT_OUTSIDE
            return false
        }
        isPressActive = true
        activePointerId = pointerId
        downX = x
        downY = y
        downTimeMs = nowMs
        maxDisplacementPx = 0f
        wasCancelledByMovementOrMultiTouch = false
        lastRejectionReason = null
        return true
    }

    /**
     * Updates maximum primary-pointer displacement and cancels the pending tap if
     * movement exceeds relaxed thumb tolerance (`max(touchSlopPx * 1.6f, 40f)`).
     */
    fun onActionMove(
        x: Float,
        y: Float,
        touchSlopPx: Float,
        pointerId: Int = activePointerId,
        nowMs: Long = downTimeMs,
    ): Boolean {
        if (!isPressActive) return false
        if (activePointerId != INVALID_POINTER_ID && pointerId != activePointerId) {
            return true
        }
        val distance = hypot(x - downX, y - downY)
        if (distance > maxDisplacementPx) {
            maxDisplacementPx = distance
        }
        if (maxDisplacementPx > effectiveTouchSlopPx(touchSlopPx)) {
            isPressActive = false
            activePointerId = INVALID_POINTER_ID
            wasCancelledByMovementOrMultiTouch = true
            lastGestureRejectMs = nowMs
            lastGestureRejectReason = REJECT_MOVED
            lastRejectionReason = REJECT_MOVED
            return false
        }
        return true
    }

    /**
     * Cancels any active tap immediately on secondary pointer / multi-touch pinch.
     */
    fun onSecondaryPointerDown(nowMs: Long = downTimeMs) {
        isPressActive = false
        activePointerId = INVALID_POINTER_ID
        wasCancelledByMovementOrMultiTouch = true
        lastGestureRejectMs = nowMs
        lastGestureRejectReason = REJECT_MULTITOUCH
        lastRejectionReason = REJECT_MULTITOUCH
    }

    /**
     * Handles `ACTION_CANCEL`. When MIUI/HyperOS intercepts release of a stationary short
     * single-finger tap with `ACTION_CANCEL` (`0..maxTapDurationMs`, max displacement within
     * effective slop, no multi-touch/move cancellation, outside cooldown), confirms and emits a
     * [TapSkipEvent] anchored at `(downX, downY)`. Calling with defaults resets cleanly.
     */
    fun onActionCancel(
        x: Float = downX,
        y: Float = downY,
        bounds: FrameBounds? = null,
        touchSlopPx: Float = 0f,
        nowMs: Long = downTimeMs,
    ): TapSkipEvent? {
        val wasActive = isPressActive
        val priorRejection = wasCancelledByMovementOrMultiTouch
        isPressActive = false
        activePointerId = INVALID_POINTER_ID
        wasCancelledByMovementOrMultiTouch = false
        sanitizeMonotonicHistory(nowMs)

        if (!wasActive || priorRejection || bounds == null) {
            lastRejectionReason = when {
                priorRejection -> lastGestureRejectReason ?: REJECT_MOVED
                lastRejectionReason != null && lastRejectionReason != REJECT_OUTSIDE -> lastRejectionReason
                else -> REJECT_CANCELLED
            }
            return null
        }

        val duration = nowMs - downTimeMs
        if (duration < 0L || duration > maxTapDurationMs) {
            lastRejectionReason = REJECT_DURATION
            return null
        }
        if (maxDisplacementPx > effectiveTouchSlopPx(touchSlopPx)) {
            lastRejectionReason = REJECT_MOVED
            return null
        }
        if (!bounds.contains(downX, downY)) {
            lastRejectionReason = REJECT_OUTSIDE
            return null
        }
        if (isWithinWindow(nowMs, lastAcceptedSkipMs, skipCooldownMs)) {
            lastRejectionReason = REJECT_COOLDOWN
            return null
        }

        lastRawTapMs = nowMs
        lastAcceptedSkipMs = nowMs
        lastRejectionReason = null
        return createSkipEvent(downX, downY, bounds, nowMs)
    }

    /**
     * Confirms a single tap if the press remained active, stayed within [maxTapDurationMs],
     * did not exceed effective slop, landed inside [bounds], and cleared [skipCooldownMs].
     */
    fun onActionUp(
        x: Float,
        y: Float,
        bounds: FrameBounds,
        touchSlopPx: Float,
        nowMs: Long,
    ): TapSkipEvent? {
        val wasActive = isPressActive
        val priorRejection = wasCancelledByMovementOrMultiTouch
        isPressActive = false
        activePointerId = INVALID_POINTER_ID
        wasCancelledByMovementOrMultiTouch = false
        sanitizeMonotonicHistory(nowMs)

        if (!wasActive || priorRejection) {
            if (priorRejection) {
                lastRejectionReason = lastGestureRejectReason ?: REJECT_MOVED
            } else if (lastRejectionReason == null) {
                lastRejectionReason = if (isWithinWindow(nowMs, lastAcceptedSkipMs, skipCooldownMs)) {
                    REJECT_COOLDOWN
                } else {
                    REJECT_CANCELLED
                }
            }
            return null
        }
        val duration = nowMs - downTimeMs
        if (duration < 0L || duration > maxTapDurationMs) {
            lastRejectionReason = REJECT_DURATION
            return null
        }
        val releaseDistance = hypot(x - downX, y - downY)
        if (releaseDistance > maxDisplacementPx) {
            maxDisplacementPx = releaseDistance
        }
        if (maxDisplacementPx > effectiveTouchSlopPx(touchSlopPx)) {
            lastRejectionReason = REJECT_MOVED
            return null
        }
        if (!bounds.contains(x, y)) {
            lastRejectionReason = REJECT_OUTSIDE
            return null
        }
        if (isWithinWindow(nowMs, lastAcceptedSkipMs, skipCooldownMs)) {
            lastRejectionReason = REJECT_COOLDOWN
            return null
        }

        lastRawTapMs = nowMs
        lastAcceptedSkipMs = nowMs
        lastRejectionReason = null
        return createSkipEvent(x, y, bounds, nowMs)
    }

    /**
     * Fallback tap handler for launchers delivering `WallpaperManager.COMMAND_TAP`,
     * deduplicating when a raw touch tap already fired or was rejected for movement/multi-touch
     * inside [commandTapDedupWindowMs].
     */
    fun onWallpaperTapCommand(
        x: Float,
        y: Float,
        bounds: FrameBounds,
        nowMs: Long,
    ): TapSkipEvent? {
        sanitizeMonotonicHistory(nowMs)
        if (!bounds.contains(x, y)) {
            lastRejectionReason = REJECT_OUTSIDE
            return null
        }
        if (isWithinWindow(nowMs, lastGestureRejectMs, commandTapDedupWindowMs)) {
            lastRejectionReason = lastGestureRejectReason ?: REJECT_MOVED
            return null
        }
        if (isWithinWindow(nowMs, lastRawTapMs, commandTapDedupWindowMs)) {
            lastRejectionReason = REJECT_DEDUP
            return null
        }
        if (isWithinWindow(nowMs, lastAcceptedSkipMs, skipCooldownMs)) {
            lastRejectionReason = REJECT_COOLDOWN
            return null
        }

        lastAcceptedSkipMs = nowMs
        lastRejectionReason = null
        return createSkipEvent(x, y, bounds, nowMs)
    }

    fun reset() {
        isPressActive = false
        activePointerId = INVALID_POINTER_ID
        downX = 0f
        downY = 0f
        downTimeMs = 0L
        maxDisplacementPx = 0f
        wasCancelledByMovementOrMultiTouch = false
        lastRawTapMs = UNSET_TIMESTAMP_MS
        lastAcceptedSkipMs = UNSET_TIMESTAMP_MS
        lastGestureRejectMs = UNSET_TIMESTAMP_MS
        lastGestureRejectReason = null
        lastRejectionReason = null
    }

    private fun sanitizeMonotonicHistory(nowMs: Long) {
        if (lastAcceptedSkipMs > 0L && nowMs < lastAcceptedSkipMs) {
            lastAcceptedSkipMs = 0L
        }
        if (lastRawTapMs >= 0L && nowMs < lastRawTapMs) {
            lastRawTapMs = UNSET_TIMESTAMP_MS
        }
        if (lastGestureRejectMs >= 0L && nowMs < lastGestureRejectMs) {
            lastGestureRejectMs = UNSET_TIMESTAMP_MS
            lastGestureRejectReason = null
        }
    }

    private fun effectiveTouchSlopPx(touchSlopPx: Float): Float =
        maxOf(touchSlopPx.coerceAtLeast(0f) * SLOP_MULTIPLIER, MIN_EFFECTIVE_SLOP_PX)

    private fun isWithinWindow(nowMs: Long, previousMs: Long, windowMs: Long): Boolean {
        if (previousMs < 0L || windowMs <= 0L) return false
        val elapsed = nowMs - previousMs
        return elapsed >= 0L && elapsed < windowMs
    }

    private fun createSkipEvent(
        x: Float,
        y: Float,
        bounds: FrameBounds,
        nowMs: Long,
    ): TapSkipEvent {
        val normX = ((x - bounds.left) / bounds.width.toFloat()).coerceIn(MIN_ORIGIN_NORM, MAX_ORIGIN_NORM)
        val normY = ((y - bounds.top) / bounds.height.toFloat()).coerceIn(MIN_ORIGIN_NORM, MAX_ORIGIN_NORM)
        return TapSkipEvent(
            originNormX = normX,
            originNormY = normY,
            timestampMs = nowMs,
        )
    }

    companion object {
        const val DEFAULT_MAX_TAP_DURATION_MS: Long = 400L
        const val DEFAULT_COMMAND_TAP_DEDUP_WINDOW_MS: Long = 300L
        const val DEFAULT_SKIP_COOLDOWN_MS: Long = 300L

        private const val SLOP_MULTIPLIER = 1.6f
        private const val MIN_EFFECTIVE_SLOP_PX = 40f
        private const val MIN_ORIGIN_NORM = 0.06f
        private const val MAX_ORIGIN_NORM = 0.94f
        private const val INVALID_POINTER_ID = -1
        private const val UNSET_TIMESTAMP_MS = -1L

        const val REJECT_OUTSIDE = "outside"
        const val REJECT_MOVED = "moved"
        const val REJECT_MULTITOUCH = "multitouch"
        const val REJECT_DURATION = "duration"
        const val REJECT_COOLDOWN = "cooldown"
        const val REJECT_DEDUP = "dedup"
        const val REJECT_CANCELLED = "cancelled"
    }
}
