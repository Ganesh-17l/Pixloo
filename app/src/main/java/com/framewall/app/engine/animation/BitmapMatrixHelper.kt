package com.framewall.app.engine.animation

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import kotlin.math.max

/**
 * Zero-allocation helpers mapping bitmaps into frame-local `(0f..frameWidth, 0f..frameHeight)`
 * coordinates using cover scaling plus bleed-safe [KenBurnsTransform] offsets.
 */
object BitmapMatrixHelper {

    fun configureCoverMatrix(
        bitmap: Bitmap,
        frameWidth: Float,
        frameHeight: Float,
        transform: KenBurnsTransform,
        outMatrix: Matrix,
    ) {
        if (frameWidth <= 0f || frameHeight <= 0f) {
            outMatrix.reset()
            return
        }

        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        val coverScale = max(frameWidth / bw, frameHeight / bh)
        val effectiveScale = coverScale * transform.scale.coerceAtLeast(1f)

        val drawWidth = bw * effectiveScale
        val drawHeight = bh * effectiveScale

        val maxOffsetX = ((drawWidth - frameWidth) * 0.5f).coerceAtLeast(0f)
        val maxOffsetY = ((drawHeight - frameHeight) * 0.5f).coerceAtLeast(0f)

        val tx = (transform.translateNormX * frameWidth).coerceIn(-maxOffsetX, maxOffsetX)
        val ty = (transform.translateNormY * frameHeight).coerceIn(-maxOffsetY, maxOffsetY)

        val dx = (frameWidth - drawWidth) * 0.5f + tx
        val dy = (frameHeight - drawHeight) * 0.5f + ty

        outMatrix.reset()
        outMatrix.setScale(effectiveScale, effectiveScale)
        outMatrix.postTranslate(dx, dy)
    }

    fun drawCoveredBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        frameWidth: Float,
        frameHeight: Float,
        transform: KenBurnsTransform,
        paint: Paint,
        matrix: Matrix,
        alpha: Int = 255,
    ) {
        if (bitmap.isRecycled || frameWidth <= 0f || frameHeight <= 0f) return
        val clampedAlpha = alpha.coerceIn(0, 255)
        if (clampedAlpha == 0) return

        configureCoverMatrix(bitmap, frameWidth, frameHeight, transform, matrix)
        paint.alpha = clampedAlpha
        canvas.drawBitmap(bitmap, matrix, paint)
        paint.alpha = 255
    }
}

/**
 * Identity-keyed [BitmapShader] cache ensuring shaders are created only when the backing
 * [Bitmap] instance changes rather than every animation frame.
 */
internal class CachedBitmapShader {
    private var cachedBitmap: Bitmap? = null
    private var cachedShader: BitmapShader? = null
    private val localMatrix: Matrix by lazy(LazyThreadSafetyMode.NONE) { Matrix() }

    fun getUpdatedShader(
        bitmap: Bitmap,
        frameWidth: Float,
        frameHeight: Float,
        transform: KenBurnsTransform,
    ): BitmapShader {
        val shader = if (cachedBitmap === bitmap && cachedShader != null) {
            cachedShader!!
        } else {
            BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                cachedBitmap = bitmap
                cachedShader = it
            }
        }
        BitmapMatrixHelper.configureCoverMatrix(bitmap, frameWidth, frameHeight, transform, localMatrix)
        shader.setLocalMatrix(localMatrix)
        return shader
    }

    fun clear() {
        cachedBitmap = null
        cachedShader = null
    }
}
