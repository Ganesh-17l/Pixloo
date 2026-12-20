package com.framewall.app.engine.animation

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.framewall.app.engine.BaseFrameTransitionDrawer
import kotlin.math.roundToInt

/**
 * `SILK_CROSSFADE`: Smooth `easeInOutCubic` crossfade where the outgoing photo gently
 * zooms forward (`1.00 -> 1.018`) with subtle warm dimming while the incoming photo settles
 * (`1.035 -> 1.00`) into crisp focus so all 4 edges stay 100% sealed.
 */
internal class SilkCrossfadeDrawer : BaseFrameTransitionDrawer() {

    private val warmScrimPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    }

    override fun drawTransition(canvas: Canvas, state: TransitionDrawState) {
        val w = state.frameWidth
        val h = state.frameHeight
        if (w <= 0f || h <= 0f) return

        val eased = EasingCurves.easeInOutCubic(state.rawProgress)
        val cx = w * 0.5f
        val cy = h * 0.5f

        // Outgoing photo stays >= 1.0f with subtle optical zoom-in and warm dimming.
        if (!state.currentBitmap.isRecycled) {
            val outScale = 1.0f + 0.018f * eased
            BitmapMatrixHelper.configureCoverMatrix(
                bitmap = state.currentBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.currentKenBurns,
                outMatrix = workMatrix,
            )
            workMatrix.postScale(outScale, outScale, cx, cy)
            bitmapPaint.alpha = 255
            canvas.drawBitmap(state.currentBitmap, workMatrix, bitmapPaint)

            val warmAlpha = (eased * 48f).roundToInt().coerceIn(0, 255)
            if (warmAlpha > 0) {
                warmScrimPaint.color = Color.argb(warmAlpha, 22, 14, 8)
                canvas.drawRect(0f, 0f, w, h, warmScrimPaint)
            }
        } else {
            canvas.drawColor(BACKDROP_COLOR)
        }

        // Incoming photo settles cleanly into focus.
        if (!state.nextBitmap.isRecycled && eased > 0f) {
            val inAlpha = (eased * 255f).roundToInt().coerceIn(0, 255)
            if (inAlpha > 0) {
                val inScale = 1.035f - 0.035f * eased
                BitmapMatrixHelper.configureCoverMatrix(
                    bitmap = state.nextBitmap,
                    frameWidth = w,
                    frameHeight = h,
                    transform = state.nextKenBurns,
                    outMatrix = workMatrix,
                )
                workMatrix.postScale(inScale, inScale, cx, cy)
                bitmapPaint.alpha = inAlpha
                canvas.drawBitmap(state.nextBitmap, workMatrix, bitmapPaint)
                bitmapPaint.alpha = 255
            }
        }
    }

    private companion object {
        const val BACKDROP_COLOR = 0xFF0C0E12.toInt()
    }
}
