package com.framewall.app.engine.animation

import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import com.framewall.app.engine.BaseFrameTransitionDrawer
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * `SOFT_BLUR_MORPH`: Hardware-accelerated [RenderNode] + [RenderEffect.createBlurEffect]
 * morph peaking around `22dp` blur radius at midpoint on API 31+, with safe zero-radius
 * guarding and graceful fallback when not hardware accelerated.
 */
internal class SoftBlurMorphDrawer(
    private val softwareFallback: SilkCrossfadeDrawer = SilkCrossfadeDrawer(),
) : BaseFrameTransitionDrawer() {

    private val outgoingNodeLazy = lazy(LazyThreadSafetyMode.NONE) {
        RenderNode("pixloo_blur_outgoing")
    }
    private val incomingNodeLazy = lazy(LazyThreadSafetyMode.NONE) {
        RenderNode("pixloo_blur_incoming")
    }
    private val outgoingNode: RenderNode by outgoingNodeLazy
    private val incomingNode: RenderNode by incomingNodeLazy

    override fun drawTransition(canvas: Canvas, state: TransitionDrawState) {
        val w = state.frameWidth
        val h = state.frameHeight
        if (w <= 0f || h <= 0f) return

        if (!canvas.isHardwareAccelerated) {
            softwareFallback.drawTransition(canvas, state)
            return
        }

        val wInt = w.roundToInt().coerceAtLeast(1)
        val hInt = h.roundToInt().coerceAtLeast(1)
        val eased = EasingCurves.easeInOutCubic(state.rawProgress)
        val bell = sin(eased * PI).toFloat().coerceIn(0f, 1f)
        val blurRadius = bell * (PEAK_BLUR_DP * state.density)

        // Critical API 31-33 guard: never pass blur radius <= 0.5f into createBlurEffect.
        val blurEffect: RenderEffect? = if (blurRadius <= MIN_BLUR_RADIUS_PX) {
            null
        } else {
            RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP)
        }

        if (!state.currentBitmap.isRecycled) {
            outgoingNode.setPosition(0, 0, wInt, hInt)
            outgoingNode.alpha = 1f
            outgoingNode.setRenderEffect(blurEffect)
            val outCanvas = outgoingNode.beginRecording(wInt, hInt)
            try {
                BitmapMatrixHelper.drawCoveredBitmap(
                    canvas = outCanvas,
                    bitmap = state.currentBitmap,
                    frameWidth = w,
                    frameHeight = h,
                    transform = state.currentKenBurns,
                    paint = bitmapPaint,
                    matrix = workMatrix,
                    alpha = 255,
                )
            } finally {
                outgoingNode.endRecording()
            }
            canvas.drawRenderNode(outgoingNode)
        }

        if (!state.nextBitmap.isRecycled && eased > 0f) {
            incomingNode.setPosition(0, 0, wInt, hInt)
            incomingNode.alpha = eased
            incomingNode.setRenderEffect(blurEffect)
            val inCanvas = incomingNode.beginRecording(wInt, hInt)
            try {
                BitmapMatrixHelper.drawCoveredBitmap(
                    canvas = inCanvas,
                    bitmap = state.nextBitmap,
                    frameWidth = w,
                    frameHeight = h,
                    transform = state.nextKenBurns,
                    paint = bitmapPaint,
                    matrix = workMatrix,
                    alpha = 255,
                )
            } finally {
                incomingNode.endRecording()
            }
            canvas.drawRenderNode(incomingNode)
        }
    }

    override fun reset() {
        if (outgoingNodeLazy.isInitialized()) {
            outgoingNode.setRenderEffect(null)
            outgoingNode.discardDisplayList()
        }
        if (incomingNodeLazy.isInitialized()) {
            incomingNode.setRenderEffect(null)
            incomingNode.discardDisplayList()
        }
        softwareFallback.reset()
    }

    private companion object {
        const val PEAK_BLUR_DP = 22f
        const val MIN_BLUR_RADIUS_PX = 0.5f
    }
}
