package com.framewall.app.engine.animation

import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import com.framewall.app.engine.BaseFrameTransitionDrawer
import kotlin.math.roundToInt

/**
 * `CARD_FLIP_3D`: Smooth 180-degree Y-axis perspective card flip using a pre-allocated
 * [Camera] (`setLocation(0f, 0f, -18f * density)`).
 */
internal class CardFlip3DDrawer : BaseFrameTransitionDrawer() {

    private val camera: Camera by lazy(LazyThreadSafetyMode.NONE) { Camera() }
    private val cameraMatrix: Matrix by lazy(LazyThreadSafetyMode.NONE) { Matrix() }
    private val shadePaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    }

    override fun drawTransition(canvas: Canvas, state: TransitionDrawState) {
        val w = state.frameWidth
        val h = state.frameHeight
        if (w <= 0f || h <= 0f) return

        val eased = EasingCurves.easeInOutCubic(state.rawProgress)
        val cx = w * 0.5f
        val cy = h * 0.5f

        canvas.drawColor(RECESS_COLOR)

        if (eased < 0.5f) {
            if (state.currentBitmap.isRecycled) return
            val halfT = (eased * 2f).coerceIn(0f, 1f)
            val angleY = 90f * halfT
            val scale = 1f - 0.06f * halfT

            buildFlipMatrix(angleY = angleY, scale = scale, cx = cx, cy = cy, density = state.density)
            BitmapMatrixHelper.configureCoverMatrix(
                bitmap = state.currentBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.currentKenBurns,
                outMatrix = workMatrix,
            )

            val saveCount = canvas.save()
            canvas.concat(cameraMatrix)
            bitmapPaint.alpha = 255
            canvas.drawBitmap(state.currentBitmap, workMatrix, bitmapPaint)
            val darkAlpha = (halfT * 115f).roundToInt().coerceIn(0, 255)
            if (darkAlpha > 0) {
                shadePaint.color = Color.argb(darkAlpha, 0, 0, 0)
                canvas.drawRect(0f, 0f, w, h, shadePaint)
            }
            canvas.restoreToCount(saveCount)
        } else {
            if (state.nextBitmap.isRecycled) return
            val halfT = ((eased - 0.5f) * 2f).coerceIn(0f, 1f)
            val angleY = -90f + 90f * halfT
            val scale = 0.94f + 0.06f * halfT

            buildFlipMatrix(angleY = angleY, scale = scale, cx = cx, cy = cy, density = state.density)
            BitmapMatrixHelper.configureCoverMatrix(
                bitmap = state.nextBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.nextKenBurns,
                outMatrix = workMatrix,
            )

            val saveCount = canvas.save()
            canvas.concat(cameraMatrix)
            bitmapPaint.alpha = 255
            canvas.drawBitmap(state.nextBitmap, workMatrix, bitmapPaint)
            val highlightAlpha = ((1f - halfT) * 52f).roundToInt().coerceIn(0, 255)
            if (highlightAlpha > 0) {
                shadePaint.color = Color.argb(highlightAlpha, 255, 255, 255)
                canvas.drawRect(0f, 0f, w, h, shadePaint)
            }
            canvas.restoreToCount(saveCount)
        }
    }

    private fun buildFlipMatrix(
        angleY: Float,
        scale: Float,
        cx: Float,
        cy: Float,
        density: Float,
    ) {
        camera.save()
        camera.setLocation(0f, 0f, -18f * density)
        camera.rotateY(angleY)
        camera.getMatrix(cameraMatrix)
        camera.restore()

        cameraMatrix.preTranslate(-cx, -cy)
        cameraMatrix.postScale(scale, scale, cx, cy)
        cameraMatrix.postTranslate(cx, cy)
    }

    private companion object {
        const val RECESS_COLOR = 0xFF0C0E12.toInt()
    }
}
