package com.framewall.app.engine.animation

import android.graphics.Bitmap

/**
 * Reusable draw-state payload passed to [com.framewall.app.engine.FrameTransitionDrawer.drawTransition]
 * in frame-local coordinates `(0f..frameWidth, 0f..frameHeight)`.
 *
 * Pre-allocated and mutated in-place by the wallpaper engine to avoid per-frame allocations.
 */
class TransitionDrawState() {
    var frameWidth: Float = 0f
    var frameHeight: Float = 0f
    lateinit var currentBitmap: Bitmap
    lateinit var nextBitmap: Bitmap
    var rawProgress: Float = 0f
    var currentKenBurns: KenBurnsTransform = KenBurnsTransform.IDENTITY
    var nextKenBurns: KenBurnsTransform = KenBurnsTransform.IDENTITY
    var originNormX: Float = 0.5f
    var originNormY: Float = 0.5f
    var density: Float = 1f

    constructor(
        frameWidth: Float,
        frameHeight: Float,
        currentBitmap: Bitmap,
        nextBitmap: Bitmap,
        rawProgress: Float,
        currentKenBurns: KenBurnsTransform = KenBurnsTransform.IDENTITY,
        nextKenBurns: KenBurnsTransform = KenBurnsTransform.IDENTITY,
        originNormX: Float = 0.5f,
        originNormY: Float = 0.5f,
        density: Float = 1f,
    ) : this() {
        update(
            frameWidth = frameWidth,
            frameHeight = frameHeight,
            currentBitmap = currentBitmap,
            nextBitmap = nextBitmap,
            rawProgress = rawProgress,
            currentKenBurns = currentKenBurns,
            nextKenBurns = nextKenBurns,
            originNormX = originNormX,
            originNormY = originNormY,
            density = density,
        )
    }

    fun update(
        frameWidth: Float,
        frameHeight: Float,
        currentBitmap: Bitmap,
        nextBitmap: Bitmap,
        rawProgress: Float,
        currentKenBurns: KenBurnsTransform,
        nextKenBurns: KenBurnsTransform,
        originNormX: Float = 0.5f,
        originNormY: Float = 0.5f,
        density: Float = 1f,
    ) {
        this.frameWidth = frameWidth
        this.frameHeight = frameHeight
        this.currentBitmap = currentBitmap
        this.nextBitmap = nextBitmap
        this.rawProgress = rawProgress
        this.currentKenBurns = currentKenBurns
        this.nextKenBurns = nextKenBurns
        this.originNormX = originNormX.coerceIn(0f, 1f)
        this.originNormY = originNormY.coerceIn(0f, 1f)
        this.density = density.coerceAtLeast(0.5f)
    }
}
