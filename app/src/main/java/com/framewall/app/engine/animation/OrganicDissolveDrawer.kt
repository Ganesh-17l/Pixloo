package com.framewall.app.engine.animation

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.framewall.app.engine.BaseFrameTransitionDrawer
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * `ORGANIC_DISSOLVE`: Multi-octave AGSL procedural noise dissolve on API 33+ with subtle
 * radial origin bias and luminous frontier bloom, falling back cleanly on API 31–32.
 */
internal class OrganicDissolveDrawer : BaseFrameTransitionDrawer() {

    private val currentShaderCache = CachedBitmapShader()
    private val nextShaderCache = CachedBitmapShader()
    private val shaderPaint: Paint by lazy(LazyThreadSafetyMode.NONE) { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val clipPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }

    private var runtimeShader: RuntimeShader? = null
    private var shaderCompilationFailed: Boolean = false

    override fun drawTransition(canvas: Canvas, state: TransitionDrawState) {
        val w = state.frameWidth
        val h = state.frameHeight
        if (w <= 0f || h <= 0f) return
        if (state.currentBitmap.isRecycled && state.nextBitmap.isRecycled) return

        val eased = EasingCurves.easeInOutCubic(state.rawProgress)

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
            RuntimeShader(ORGANIC_DISSOLVE_AGSL).also { runtimeShader = it }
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

        if (!state.nextBitmap.isRecycled && eased > 0f) {
            val ox = state.originNormX * w
            val oy = state.originNormY * h
            val maxR = max(
                max(hypot(ox, oy), hypot(w - ox, oy)),
                max(hypot(ox, h - oy), hypot(w - ox, h - oy)),
            )
            val radius = maxR * (0.25f + 0.85f * eased)

            val saveCount = canvas.save()
            clipPath.rewind()
            clipPath.addCircle(ox, oy, radius, Path.Direction.CW)
            canvas.clipPath(clipPath)

            val alpha = (eased * 255f).roundToInt().coerceIn(0, 255)
            BitmapMatrixHelper.drawCoveredBitmap(
                canvas = canvas,
                bitmap = state.nextBitmap,
                frameWidth = w,
                frameHeight = h,
                transform = state.nextKenBurns,
                paint = bitmapPaint,
                matrix = workMatrix,
                alpha = alpha,
            )
            canvas.restoreToCount(saveCount)
        }
    }

    private companion object {
        const val ORGANIC_DISSOLVE_AGSL = """
            uniform shader currentImg;
            uniform shader nextImg;
            uniform float2 resolution;
            uniform float2 origin;
            uniform float progress;

            float hash21(float2 p) {
                p = fract(p * float2(123.34, 456.21));
                p += dot(p, p + 45.32);
                return fract(p.x * p.y);
            }

            float valueNoise(float2 p) {
                float2 i = floor(p);
                float2 f = fract(p);
                float2 u = f * f * (3.0 - 2.0 * f);
                float a = hash21(i);
                float b = hash21(i + float2(1.0, 0.0));
                float c = hash21(i + float2(0.0, 1.0));
                float d = hash21(i + float2(1.0, 1.0));
                return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
            }

            float fbm(float2 p) {
                float sum = 0.0;
                sum += 0.55 * valueNoise(p);
                sum += 0.30 * valueNoise(p * 2.03 + float2(13.7, 7.1));
                sum += 0.15 * valueNoise(p * 4.07 + float2(29.3, 19.9));
                return sum;
            }

            half4 main(float2 fragCoord) {
                float2 safeRes = max(resolution, float2(1.0));
                float2 uv = fragCoord / safeRes;
                float2 aspect = float2(safeRes.x / safeRes.y, 1.0);

                float noiseVal = fbm(uv * aspect * 5.2);
                float maxDist = max(length(max(origin, float2(1.0) - origin) * aspect), 0.001);
                float radialDist = clamp(length((uv - origin) * aspect) / maxDist, 0.0, 1.0);

                float field = mix(noiseVal, radialDist, 0.28);
                float edgeWidth = 0.14;
                float threshold = mix(-edgeWidth, 1.0 + edgeWidth, progress);
                float mask = 1.0 - smoothstep(threshold - edgeWidth, threshold + edgeWidth, field);

                float frontier = 4.0 * mask * (1.0 - mask);
                float envelope = smoothstep(0.0, 0.10, progress) * (1.0 - smoothstep(0.90, 1.0, progress));
                float bloom = frontier * envelope * 0.16;

                half4 c0 = currentImg.eval(fragCoord);
                half4 c1 = nextImg.eval(fragCoord);
                half4 outColor = mix(c0, c1, half(mask));
                outColor.rgb += half3(bloom, bloom * 0.92, bloom * 0.78) * outColor.a;
                return outColor;
            }
        """
    }
}
