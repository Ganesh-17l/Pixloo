package com.framewall.app.engine.animation

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.framewall.app.engine.BaseFrameTransitionDrawer
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * `LIQUID_GLASS_RIPPLE`: Expanding liquid refraction ring on API 33+ with subtle chromatic
 * micro-dispersion and specular crest sheen, falling back to an antialiased radial reveal
 * with specular ring highlight on API 31–32.
 */
internal class LiquidGlassRippleDrawer : BaseFrameTransitionDrawer() {

    private val currentShaderCache = CachedBitmapShader()
    private val nextShaderCache = CachedBitmapShader()
    private val shaderPaint: Paint by lazy(LazyThreadSafetyMode.NONE) { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val clipPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }
    private val ringPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    }

    private var runtimeShader: RuntimeShader? = null
    private var shaderCompilationFailed: Boolean = false

    override fun drawTransition(canvas: Canvas, state: TransitionDrawState) {
        val w = state.frameWidth
        val h = state.frameHeight
        if (w <= 0f || h <= 0f) return
        if (state.currentBitmap.isRecycled && state.nextBitmap.isRecycled) return

        val eased = EasingCurves.easeOutQuart(state.rawProgress)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !shaderCompilationFailed &&
            !state.currentBitmap.isRecycled &&
            !state.nextBitmap.isRecycled
        ) {
            if (drawWithRuntimeShader(canvas, state, w, h, eased)) {
                return
            }
        }

        drawFallback(canvas, state, w, h, eased)
    }

    override fun reset() {
        currentShaderCache.clear()
        nextShaderCache.clear()
        if (runtimeShader != null) {
            shaderPaint.shader = null
            runtimeShader = null
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawWithRuntimeShader(
        canvas: Canvas,
        state: TransitionDrawState,
        w: Float,
        h: Float,
        progress: Float,
    ): Boolean {
        val shader = obtainRuntimeShader() ?: return false
        return try {
            val currentBitmapShader = currentShaderCache.getUpdatedShader(
                bitmap = state.currentBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.currentKenBurns,
            )
            val nextBitmapShader = nextShaderCache.getUpdatedShader(
                bitmap = state.nextBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.nextKenBurns,
            )

            shader.setInputShader("currentImg", currentBitmapShader)
            shader.setInputShader("nextImg", nextBitmapShader)
            shader.setFloatUniform("resolution", w, h)
            shader.setFloatUniform("origin", state.originNormX, state.originNormY)
            shader.setFloatUniform("progress", progress)

            shaderPaint.shader = shader
            canvas.drawRect(0f, 0f, w, h, shaderPaint)
            true
        } catch (_: Throwable) {
            shaderCompilationFailed = true
            shaderPaint.shader = null
            runtimeShader = null
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun obtainRuntimeShader(): RuntimeShader? {
        runtimeShader?.let { return it }
        return try {
            RuntimeShader(LIQUID_GLASS_RIPPLE_AGSL).also { runtimeShader = it }
        } catch (_: Throwable) {
            shaderCompilationFailed = true
            null
        }
    }

    private fun drawFallback(
        canvas: Canvas,
        state: TransitionDrawState,
        w: Float,
        h: Float,
        eased: Float,
    ) {
        if (!state.currentBitmap.isRecycled) {
            BitmapMatrixHelper.drawCoveredBitmap(
                canvas = canvas,
                bitmap = state.currentBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.currentKenBurns,
                paint = bitmapPaint,
                matrix = workMatrix,
                alpha = 255,
            )
        }

        val ox = state.originNormX * w
        val oy = state.originNormY * h
        val maxR = max(
            max(hypot(ox, oy), hypot(w - ox, oy)),
            max(hypot(ox, h - oy), hypot(w - ox, h - oy)),
        )
        val radius = maxR * eased

        if (!state.nextBitmap.isRecycled && radius > 0.5f) {
            val saveCount = canvas.save()
            clipPath.rewind()
            clipPath.addCircle(ox, oy, radius, Path.Direction.CW)
            canvas.clipPath(clipPath)
            BitmapMatrixHelper.drawCoveredBitmap(
                canvas = canvas,
                bitmap = state.nextBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.nextKenBurns,
                paint = bitmapPaint,
                matrix = workMatrix,
                alpha = 255,
            )
            canvas.restoreToCount(saveCount)

            val sheenEnvelope = sin(eased * Math.PI).toFloat().coerceIn(0f, 1f)
            val ringAlpha = (sheenEnvelope * 115f).roundToInt().coerceIn(0, 255)
            if (ringAlpha > 0) {
                ringPaint.strokeWidth = 3f * state.density
                ringPaint.color = Color.argb(ringAlpha, 255, 255, 255)
                canvas.drawCircle(ox, oy, radius, ringPaint)
            }
        }
    }

    private companion object {
        const val LIQUID_GLASS_RIPPLE_AGSL = """
            uniform shader currentImg;
            uniform shader nextImg;
            uniform float2 resolution;
            uniform float2 origin;
            uniform float progress;

            half4 main(float2 fragCoord) {
                float2 safeRes = max(resolution, float2(2.0));
                float2 originPx = origin * safeRes;
                float maxRadius = max(length(max(originPx, safeRes - originPx)), 1.0);
                float band = max(min(safeRes.x, safeRes.y) * 0.14, 8.0);
                float waveRadius = mix(-band * 0.55, maxRadius + band * 0.55, progress);

                float2 delta = fragCoord - originPx;
                float d = length(delta);
                float2 dir = (d > 0.001) ? (delta / d) : float2(0.0, 0.0);

                float ringNorm = (d - waveRadius) / band;
                float envelope = exp(-ringNorm * ringNorm * 5.0)
                    * smoothstep(0.0, 0.08, progress)
                    * (1.0 - smoothstep(0.88, 1.0, progress));

                float waveSlope = sin(clamp(ringNorm, -1.0, 1.0) * 3.14159265);
                float2 refractPx = dir * waveSlope * (18.0 * envelope);
                float2 caPx = dir * (3.5 * envelope);

                float2 minCoord = float2(0.5);
                float2 maxCoord = safeRes - float2(0.5);

                float2 outCoord = clamp(fragCoord + refractPx * 0.45, minCoord, maxCoord);
                half4 cOut = currentImg.eval(outCoord);

                float2 inCoordR = clamp(fragCoord - refractPx + caPx, minCoord, maxCoord);
                float2 inCoordG = clamp(fragCoord - refractPx, minCoord, maxCoord);
                float2 inCoordB = clamp(fragCoord - refractPx - caPx, minCoord, maxCoord);
                half rIn = nextImg.eval(inCoordR).r;
                half4 gInSample = nextImg.eval(inCoordG);
                half bIn = nextImg.eval(inCoordB).b;
                half4 cIn = half4(rIn, gInSample.g, bIn, gInSample.a);

                float reveal = 1.0 - smoothstep(waveRadius - band * 0.42, waveRadius + band * 0.42, d);
                half4 blended = mix(cOut, cIn, half(reveal));

                float sheen = pow(envelope, 1.5) * 0.24;
                blended.rgb += half3(sheen) * blended.a;
                return blended;
            }
        """
    }
}
