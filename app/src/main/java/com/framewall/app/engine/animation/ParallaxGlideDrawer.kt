package com.framewall.app.engine.animation

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import com.framewall.app.engine.BaseFrameTransitionDrawer
import kotlin.math.roundToInt

/**
 * `PARALLAX_GLIDE`: Smooth `easeInOutQuint` horizontal glide where the outgoing photo recedes
 * at 35% parallax speed beneath a soft shadow veil while the incoming photo sweeps right-to-left
 * with a feathered edge seam.
 */
internal class ParallaxGlideDrawer : BaseFrameTransitionDrawer() {

    private val veilPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    }
    private val seamPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    }
    private val seamMatrix: Matrix by lazy(LazyThreadSafetyMode.NONE) { Matrix() }
    private var seamShader: LinearGradient? = null
    private var seamWidthPx: Float = 0f

    override fun drawTransition(canvas: Canvas, state: TransitionDrawState) {
        val w = state.frameWidth
        val h = state.frameHeight
        if (w <= 0f || h <= 0f) return

        val eased = EasingCurves.easeInOutQuint(state.rawProgress)

        // Outgoing photo glides left at 35% parallax speed with progressive darkening.
        if (!state.currentBitmap.isRecycled) {
            val outOffsetX = -0.35f * w * eased
            BitmapMatrixHelper.configureCoverMatrix(
                bitmap = state.currentBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.currentKenBurns,
                outMatrix = workMatrix,
            )
            workMatrix.postTranslate(outOffsetX, 0f)
            bitmapPaint.alpha = 255
            canvas.drawBitmap(state.currentBitmap, workMatrix, bitmapPaint)

            val veilAlpha = (eased * 0.35f * 255f).roundToInt().coerceIn(0, 255)
            if (veilAlpha > 0) {
                veilPaint.color = Color.argb(veilAlpha, 0, 0, 0)
                canvas.drawRect(0f, 0f, w, h, veilPaint)
            }
        }

        // Incoming photo sweeps across from right to left with a soft leading edge shadow seam.
        if (!state.nextBitmap.isRecycled) {
            val inOffsetX = w * (1f - eased)
            if (inOffsetX > 0f && inOffsetX < w) {
                ensureSeamShader(state.density)
                val sw = seamWidthPx
                seamMatrix.setTranslate(inOffsetX - sw, 0f)
                seamShader?.setLocalMatrix(seamMatrix)
                canvas.drawRect((inOffsetX - sw).coerceAtLeast(0f), 0f, inOffsetX, h, seamPaint)
            }

            BitmapMatrixHelper.configureCoverMatrix(
                bitmap = state.nextBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.nextKenBurns,
                outMatrix = workMatrix,
            )
            workMatrix.postTranslate(inOffsetX, 0f)
            bitmapPaint.alpha = 255
            canvas.drawBitmap(state.nextBitmap, workMatrix, bitmapPaint)
        }
    }

    override fun reset() {
        if (seamShader != null) {
            seamShader = null
            seamPaint.shader = null
        }
        seamWidthPx = 0f
    }

    private fun ensureSeamShader(density: Float) {
        val targetWidth = (SEAM_WIDTH_DP * density).coerceAtLeast(8f)
        if (seamShader != null && seamWidthPx == targetWidth) return

        seamWidthPx = targetWidth
        seamShader = LinearGradient(
            0f,
            0f,
            targetWidth,
            0f,
            Color.argb(0, 0, 0, 0),
            Color.argb(110, 0, 0, 0),
            Shader.TileMode.CLAMP,
        ).also { seamPaint.shader = it }
    }

    private companion object {
        const val SEAM_WIDTH_DP = 24f
    }
}
