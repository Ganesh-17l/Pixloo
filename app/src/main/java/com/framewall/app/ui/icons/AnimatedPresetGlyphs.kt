package com.framewall.app.ui.icons

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.framewall.app.core.model.TransitionPreset
import com.framewall.app.ui.theme.PixlooTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 36dp expressive dual-tone preset mini-icon that animates smoothly while its preset is selected.
 */
@Composable
fun AnimatedPresetGlyph(
    preset: TransitionPreset,
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier.size(36.dp),
    strokeWidth: Dp = 1.85.dp,
    animating: Boolean = selected,
) {
    val accentFill = PixlooTheme.colors.softApricot.copy(alpha = if (selected) 0.28f else 0.14f)
    val density = LocalDensity.current.density
    val runAnimation = selected && animating

    val phase = if (runAnimation) {
        val transition = rememberInfiniteTransition(label = "PresetGlyph_${preset.name}")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2_200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "PresetPhase_${preset.name}",
        )
        value
    } else {
        0f
    }

    val wave = (0.5f - 0.5f * cos(phase * 2f * PI.toFloat()))
    val flipAngleY = if (runAnimation && preset == TransitionPreset.CARD_FLIP_3D) {
        sin(phase * 2f * PI.toFloat()) * 26f
    } else {
        0f
    }

    Canvas(
        modifier = modifier.graphicsLayer {
            if (flipAngleY != 0f) {
                rotationY = flipAngleY
                cameraDistance = 10f * density
            }
        },
    ) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height

        when (preset) {
            TransitionPreset.SILK_CROSSFADE -> {
                val outAlpha = if (runAnimation) 0.35f + 0.55f * (1f - wave) else 0.55f
                val inAlpha = if (runAnimation) 0.40f + 0.60f * wave else 1f
                drawRoundRect(
                    color = accentFill.copy(alpha = outAlpha * 0.65f),
                    topLeft = Offset(w * 0.14f, h * 0.22f),
                    size = Size(w * 0.48f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                )
                drawRoundRect(
                    color = color.copy(alpha = outAlpha),
                    topLeft = Offset(w * 0.14f, h * 0.22f),
                    size = Size(w * 0.48f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawRoundRect(
                    color = accentFill.copy(alpha = inAlpha * 0.85f),
                    topLeft = Offset(w * 0.38f, h * 0.28f),
                    size = Size(w * 0.48f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                )
                drawRoundRect(
                    color = color.copy(alpha = inAlpha),
                    topLeft = Offset(w * 0.38f, h * 0.28f),
                    size = Size(w * 0.48f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            TransitionPreset.PARALLAX_GLIDE -> {
                val bgShift = if (runAnimation) (wave - 0.5f) * w * 0.08f else 0f
                val fgShift = if (runAnimation) -(wave - 0.5f) * w * 0.16f else 0f
                drawRoundRect(
                    color = color.copy(alpha = 0.52f),
                    topLeft = Offset(w * 0.14f + bgShift, h * 0.26f),
                    size = Size(w * 0.44f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                    style = Stroke(width = stroke * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawRoundRect(
                    color = accentFill,
                    topLeft = Offset(w * 0.40f + fgShift, h * 0.20f),
                    size = Size(w * 0.46f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.11f, w * 0.11f),
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.40f + fgShift, h * 0.20f),
                    size = Size(w * 0.46f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.11f, w * 0.11f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            TransitionPreset.CARD_FLIP_3D -> {
                val card = Path().apply {
                    moveTo(w * 0.24f, h * 0.18f)
                    lineTo(w * 0.76f, h * 0.27f)
                    lineTo(w * 0.76f, h * 0.73f)
                    lineTo(w * 0.24f, h * 0.82f)
                    close()
                }
                drawPath(path = card, color = accentFill)
                drawPath(
                    path = card,
                    color = color,
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawLine(
                    color = color.copy(alpha = 0.48f),
                    start = Offset(w * 0.50f, h * 0.12f),
                    end = Offset(w * 0.50f, h * 0.88f),
                    strokeWidth = stroke * 0.78f,
                    cap = StrokeCap.Round,
                )
            }

            TransitionPreset.ORGANIC_DISSOLVE -> {
                val drift = if (runAnimation) wave * w * 0.06f else 0f
                drawRoundRect(
                    color = color.copy(alpha = 0.38f),
                    topLeft = Offset(w * 0.20f, h * 0.22f),
                    size = Size(w * 0.56f, h * 0.56f),
                    cornerRadius = CornerRadius(w * 0.13f, w * 0.13f),
                    style = Stroke(width = stroke * 0.85f),
                )
                val petals = listOf(
                    Triple(Offset(w * 0.36f - drift, h * 0.37f - drift * 0.5f), w * 0.095f, 1f),
                    Triple(Offset(w * 0.61f + drift, h * 0.34f - drift * 0.3f), w * 0.075f, 0.75f),
                    Triple(Offset(w * 0.56f + drift * 0.6f, h * 0.58f + drift * 0.5f), w * 0.105f, 1f),
                    Triple(Offset(w * 0.31f - drift * 0.5f, h * 0.64f + drift * 0.4f), w * 0.065f, 0.65f),
                    Triple(Offset(w * 0.72f + drift, h * 0.68f), w * 0.055f, 0.55f),
                )
                petals.forEach { (center, radius, alpha) ->
                    val r = radius * (if (runAnimation) 0.90f + 0.18f * wave else 1f)
                    drawCircle(color = accentFill.copy(alpha = alpha * 0.5f), radius = r, center = center)
                    drawCircle(
                        color = color.copy(alpha = alpha),
                        radius = r,
                        center = center,
                        style = Stroke(width = stroke * 0.88f),
                    )
                }
            }

            TransitionPreset.LIQUID_GLASS_RIPPLE -> {
                val center = Offset(w * 0.50f, h * 0.50f)
                val outerScale = if (runAnimation) 0.88f + 0.16f * wave else 1f
                val midScale = if (runAnimation) 0.92f + 0.12f * (1f - wave) else 1f
                drawCircle(color = accentFill, radius = w * 0.23f * midScale, center = center)
                drawCircle(color = color, radius = w * 0.075f, center = center)
                drawCircle(
                    color = color,
                    radius = w * 0.22f * midScale,
                    center = center,
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    color = color.copy(alpha = if (runAnimation) 0.35f + 0.45f * (1f - wave) else 0.55f),
                    radius = w * 0.36f * outerScale,
                    center = center,
                    style = Stroke(width = stroke * 0.82f),
                )
            }

            TransitionPreset.SOFT_BLUR_MORPH -> {
                val breathe = if (runAnimation) 0.88f + 0.18f * wave else 1f
                scale(scale = breathe, pivot = Offset(w * 0.5f, h * 0.5f)) {
                    drawCircle(
                        color = accentFill,
                        radius = w * 0.30f,
                        center = Offset(w * 0.48f, h * 0.50f),
                    )
                    drawCircle(
                        color = color.copy(alpha = 0.46f),
                        radius = w * 0.30f,
                        center = Offset(w * 0.47f, h * 0.51f),
                        style = Stroke(width = stroke * 1.45f),
                    )
                    drawCircle(
                        color = color,
                        radius = w * 0.17f,
                        center = Offset(w * 0.54f, h * 0.47f),
                        style = Stroke(width = stroke),
                    )
                }
            }
        }
    }
}
