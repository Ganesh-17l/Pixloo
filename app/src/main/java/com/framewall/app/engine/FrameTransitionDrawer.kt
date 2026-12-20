package com.framewall.app.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.framewall.app.engine.animation.BitmapMatrixHelper
import com.framewall.app.engine.animation.KenBurnsTransform
import com.framewall.app.engine.animation.TransitionDrawState

/**
 * Unified frame-local transition and idle renderer contract.
 *
 * Callers translate the [Canvas] to `(frameBounds.left, frameBounds.top)` inside the rounded
 * frame clip so all implementations render strictly in `(0f..frameWidth, 0f..frameHeight)`.
 */
interface FrameTransitionDrawer {
    fun drawIdle(
        canvas: Canvas,
        frameWidth: Float,
        frameHeight: Float,
        currentBitmap: Bitmap,
        currentTransform: KenBurnsTransform,
    )

    fun drawTransition(
        canvas: Canvas,
        state: TransitionDrawState,
    )

    fun reset() {}
}

/**
 * Shared base drawer providing pre-allocated [bitmapPaint], [workMatrix], and idle drawing.
 */
internal abstract class BaseFrameTransitionDrawer : FrameTransitionDrawer {
    protected val bitmapPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    protected val workMatrix: Matrix by lazy(LazyThreadSafetyMode.NONE) { Matrix() }

    override fun drawIdle(
        canvas: Canvas,
        frameWidth: Float,
        frameHeight: Float,
        currentBitmap: Bitmap,
        currentTransform: KenBurnsTransform,
    ) {
        BitmapMatrixHelper.drawCoveredBitmap(
            canvas = canvas,
            bitmap = currentBitmap,
            frameWidth = frameWidth,
            frameHeight = frameHeight,
            transform = currentTransform,
            paint = bitmapPaint,
            matrix = workMatrix,
            alpha = 255,
        )
    }
}
