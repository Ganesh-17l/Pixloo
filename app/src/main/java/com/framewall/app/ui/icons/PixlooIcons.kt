package com.framewall.app.ui.icons

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.framewall.app.ui.theme.PixlooTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Twin overlapping Polaroid frames that fan apart smoothly when selected.
 */
@Composable
fun NavPhotosIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    val secondaryFill = PixlooTheme.colors.softHighlight
    val fanProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "NavPhotosFan",
    )

    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val backTilt = -10f * fanProgress
        val frontTilt = 8f * fanProgress
        val spread = w * 0.06f * fanProgress

        // Back Polaroid card
        rotate(degrees = backTilt, pivot = Offset(w * 0.42f, h * 0.65f)) {
            drawRoundRect(
                color = color.copy(alpha = 0.20f * fanProgress),
                topLeft = Offset(w * 0.16f - spread, h * 0.16f),
                size = Size(w * 0.56f, h * 0.62f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            )
            drawRoundRect(
                color = color.copy(alpha = 0.65f + 0.35f * fanProgress),
                topLeft = Offset(w * 0.16f - spread, h * 0.16f),
                size = Size(w * 0.56f, h * 0.62f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // Front Polaroid card
        rotate(degrees = frontTilt, pivot = Offset(w * 0.58f, h * 0.65f)) {
            drawRoundRect(
                color = if (selected) secondaryFill else Color.White.copy(alpha = 0.85f),
                topLeft = Offset(w * 0.28f + spread, h * 0.24f),
                size = Size(w * 0.56f, h * 0.62f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.28f + spread, h * 0.24f),
                size = Size(w * 0.56f, h * 0.62f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            // Inner landscape line inside front Polaroid
            val mountain = Path().apply {
                moveTo(w * 0.36f + spread, h * 0.64f)
                lineTo(w * 0.49f + spread, h * 0.50f)
                lineTo(w * 0.59f + spread, h * 0.59f)
                lineTo(w * 0.68f + spread, h * 0.52f)
                lineTo(w * 0.76f + spread, h * 0.64f)
            }
            drawPath(
                path = mountain,
                color = color,
                style = Stroke(width = stroke * 0.82f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/**
 * Precision 4-corner frame viewfinder with inner square that gently pulses inward when active.
 */
@Composable
fun NavFrameFitIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    val activeFill = PixlooTheme.colors.softApricot.copy(alpha = 0.28f)
    val pulse by animateFloatAsState(
        targetValue = if (selected) 0.84f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "NavFrameFitPulse",
    )

    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val pad = w * 0.15f
        val arm = w * 0.20f

        val corners = Path().apply {
            moveTo(pad, pad + arm); lineTo(pad, pad); lineTo(pad + arm, pad)
            moveTo(w - pad - arm, pad); lineTo(w - pad, pad); lineTo(w - pad, pad + arm)
            moveTo(w - pad, h - pad - arm); lineTo(w - pad, h - pad); lineTo(w - pad - arm, h - pad)
            moveTo(pad + arm, h - pad); lineTo(pad, h - pad); lineTo(pad, h - pad - arm)
        }
        drawPath(
            path = corners,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val innerSide = w * 0.36f * pulse
        val innerOrigin = (w - innerSide) * 0.5f
        if (selected) {
            drawRoundRect(
                color = activeFill,
                topLeft = Offset(innerOrigin, innerOrigin),
                size = Size(innerSide, innerSide),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            )
        }
        drawRoundRect(
            color = color,
            topLeft = Offset(innerOrigin, innerOrigin),
            size = Size(innerSide, innerSide),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * Flowing motion ribbon + twin 4-point sparkles rotating/popping when selected.
 */
@Composable
fun NavMotionIcon(
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    val activeFill = PixlooTheme.colors.coralStart.copy(alpha = 0.25f)
    val animProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "NavMotionPop",
    )

    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height

        // Flowing S-curve kinetic ribbon
        val ribbon = Path().apply {
            moveTo(w * 0.14f, h * 0.66f)
            cubicTo(
                w * 0.30f, h * 0.44f,
                w * 0.46f, h * 0.80f,
                w * 0.66f, h * 0.56f,
            )
        }
        drawPath(
            path = ribbon,
            color = color.copy(alpha = 0.85f),
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Primary 4-point sparkle top-right
        val bigCx = w * 0.66f
        val bigCy = h * 0.34f
        val bigRadius = w * (0.21f + 0.04f * animProgress)
        rotate(degrees = 22f * animProgress, pivot = Offset(bigCx, bigCy)) {
            val star = fourPointSparklePath(bigCx, bigCy, bigRadius)
            if (selected) {
                drawPath(path = star, color = activeFill)
            }
            drawPath(
                path = star,
                color = color,
                style = Stroke(width = stroke * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // Accent secondary sparkle bottom-right
        val smallCx = w * 0.79f
        val smallCy = h * 0.68f
        val smallRadius = w * (0.10f + 0.025f * animProgress)
        rotate(degrees = -18f * animProgress, pivot = Offset(smallCx, smallCy)) {
            val mini = fourPointSparklePath(smallCx, smallCy, smallRadius)
            drawPath(path = mini, color = color)
        }
    }
}

@Composable
fun WallpaperApplyIcon(
    color: Color,
    modifier: Modifier = Modifier,
    accentFill: Color = color.copy(alpha = 0.18f),
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = accentFill,
            topLeft = Offset(w * 0.25f, h * 0.12f),
            size = Size(w * 0.50f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.25f, h * 0.12f),
            size = Size(w * 0.50f, h * 0.76f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.35f, h * 0.34f),
            size = Size(w * 0.30f, h * 0.30f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f),
            style = Stroke(width = stroke * 0.85f),
        )
        drawCircle(
            color = color,
            radius = w * 0.03f,
            center = Offset(w * 0.50f, h * 0.21f),
        )
    }
}

@Composable
fun SettingsGearIcon(
    color: Color,
    modifier: Modifier = Modifier,
    accentFill: Color = Color.Transparent,
    strokeWidth: Dp = 1.6.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val innerR = size.minDimension * 0.145f
        val ringR = size.minDimension * 0.285f
        val toothOuter = size.minDimension * 0.39f

        if (accentFill.alpha > 0f) {
            drawCircle(color = accentFill, radius = ringR, center = Offset(cx, cy))
        }
        drawCircle(
            color = color,
            radius = innerR,
            center = Offset(cx, cy),
            style = Stroke(width = stroke),
        )
        drawCircle(
            color = color,
            radius = ringR,
            center = Offset(cx, cy),
            style = Stroke(width = stroke),
        )
        for (i in 0 until 8) {
            val angle = (i * 45.0) * PI / 180.0
            val sx = cx + (ringR * 0.96f * cos(angle)).toFloat()
            val sy = cy + (ringR * 0.96f * sin(angle)).toFloat()
            val ex = cx + (toothOuter * cos(angle)).toFloat()
            val ey = cy + (toothOuter * sin(angle)).toFloat()
            drawLine(
                color = color,
                start = Offset(sx, sy),
                end = Offset(ex, ey),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun StepperMinusIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.65.dp,
) {
    Canvas(modifier = modifier) {
        val pad = size.minDimension * 0.25f
        val cy = size.height * 0.5f
        drawLine(
            color = color,
            start = Offset(pad, cy),
            end = Offset(size.width - pad, cy),
            strokeWidth = strokeWidth.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun StepperPlusIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.65.dp,
) {
    Canvas(modifier = modifier) {
        val pad = size.minDimension * 0.25f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val stroke = strokeWidth.toPx()
        drawLine(color, Offset(pad, cy), Offset(size.width - pad, cy), stroke, StrokeCap.Round)
        drawLine(color, Offset(cx, pad), Offset(cx, size.height - pad), stroke, StrokeCap.Round)
    }
}

@Composable
fun PlusAddIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp,
) {
    Canvas(modifier = modifier) {
        val pad = size.minDimension * 0.22f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val stroke = strokeWidth.toPx()
        drawLine(color, Offset(pad, cy), Offset(size.width - pad, cy), stroke, StrokeCap.Round)
        drawLine(color, Offset(cx, pad), Offset(cx, size.height - pad), stroke, StrokeCap.Round)
    }
}

@Composable
fun CropRotateIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val low = w * 0.14f
        val innerLow = w * 0.30f
        val innerHigh = w * 0.70f
        val high = w * 0.86f

        val armA = Path().apply {
            moveTo(innerLow, low)
            lineTo(innerLow, innerHigh)
            lineTo(high, innerHigh)
        }
        drawPath(
            path = armA,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val armB = Path().apply {
            moveTo(low, innerLow)
            lineTo(innerHigh, innerLow)
            lineTo(innerHigh, high)
        }
        drawPath(
            path = armB,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun RotateLeftIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val pad = w * 0.18f
        drawArc(
            color = color,
            startAngle = -140f,
            sweepAngle = 265f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val arrow = Path().apply {
            moveTo(w * 0.14f, h * 0.24f)
            lineTo(w * 0.27f, h * 0.40f)
            lineTo(w * 0.41f, h * 0.22f)
        }
        drawPath(
            path = arrow,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun RotateRightIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val pad = w * 0.18f
        drawArc(
            color = color,
            startAngle = -40f,
            sweepAngle = -265f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val arrow = Path().apply {
            moveTo(w * 0.86f, h * 0.24f)
            lineTo(w * 0.73f, h * 0.40f)
            lineTo(w * 0.59f, h * 0.22f)
        }
        drawPath(
            path = arrow,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun ZoomExpandIcon(
    zoomed: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val r = w * 0.27f
        val cx = w * 0.43f
        val cy = h * 0.43f

        drawCircle(
            color = color.copy(alpha = 0.15f),
            radius = r,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = color,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = stroke),
        )
        // Handle
        drawLine(
            color = color,
            start = Offset(cx + r * 0.72f, cy + r * 0.72f),
            end = Offset(w * 0.86f, h * 0.86f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        // Horizontal minus/plus inside lens
        val innerHalf = r * 0.45f
        drawLine(
            color = color,
            start = Offset(cx - innerHalf, cy),
            end = Offset(cx + innerHalf, cy),
            strokeWidth = stroke * 0.85f,
            cap = StrokeCap.Round,
        )
        if (!zoomed) {
            drawLine(
                color = color,
                start = Offset(cx, cy - innerHalf),
                end = Offset(cx, cy + innerHalf),
                strokeWidth = stroke * 0.85f,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun TrashBinIcon(
    color: Color,
    modifier: Modifier = Modifier,
    accentFill: Color = color.copy(alpha = 0.16f),
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val binFill = Path().apply {
            moveTo(w * 0.27f, h * 0.28f)
            lineTo(w * 0.32f, h * 0.82f)
            lineTo(w * 0.68f, h * 0.82f)
            lineTo(w * 0.73f, h * 0.28f)
            close()
        }
        drawPath(path = binFill, color = accentFill)

        drawLine(
            color = color,
            start = Offset(w * 0.20f, h * 0.28f),
            end = Offset(w * 0.80f, h * 0.28f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        val handle = Path().apply {
            moveTo(w * 0.38f, h * 0.28f)
            lineTo(w * 0.41f, h * 0.17f)
            lineTo(w * 0.59f, h * 0.17f)
            lineTo(w * 0.62f, h * 0.28f)
        }
        drawPath(
            path = handle,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val binStroke = Path().apply {
            moveTo(w * 0.27f, h * 0.28f)
            lineTo(w * 0.32f, h * 0.82f)
            lineTo(w * 0.68f, h * 0.82f)
            lineTo(w * 0.73f, h * 0.28f)
        }
        drawPath(
            path = binStroke,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(
            color = color,
            start = Offset(w * 0.43f, h * 0.44f),
            end = Offset(w * 0.44f, h * 0.68f),
            strokeWidth = stroke * 0.85f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(w * 0.57f, h * 0.44f),
            end = Offset(w * 0.56f, h * 0.68f),
            strokeWidth = stroke * 0.85f,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Animated path-trim stroke checkmark.
 */
@Composable
fun CheckDrawIcon(
    visible: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp,
) {
    val drawProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "CheckDrawTrim",
    )
    val fullPath = remember { Path() }
    val trimmedPath = remember { Path() }
    val measure = remember { PathMeasure() }

    Canvas(modifier = modifier) {
        if (drawProgress <= 0.01f) return@Canvas
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height

        fullPath.reset()
        fullPath.moveTo(w * 0.22f, h * 0.52f)
        fullPath.lineTo(w * 0.42f, h * 0.72f)
        fullPath.lineTo(w * 0.78f, h * 0.30f)

        measure.setPath(fullPath, false)
        trimmedPath.reset()
        measure.getSegment(0f, measure.length * drawProgress.coerceIn(0f, 1f), trimmedPath, true)

        drawPath(
            path = trimmedPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun UndoResetIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val pad = w * 0.20f
        drawArc(
            color = color,
            startAngle = -140f,
            sweepAngle = 285f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        val head = Path().apply {
            moveTo(w * 0.16f, h * 0.24f)
            lineTo(w * 0.28f, h * 0.38f)
            lineTo(w * 0.38f, h * 0.20f)
        }
        drawPath(
            path = head,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun ChevronFoldIcon(
    expanded: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    val angle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "ChevronRotation",
    )
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        rotate(degrees = angle, pivot = Offset(w * 0.5f, h * 0.5f)) {
            val chevron = Path().apply {
                moveTo(w * 0.24f, h * 0.38f)
                lineTo(w * 0.50f, h * 0.64f)
                lineTo(w * 0.76f, h * 0.38f)
            }
            drawPath(
                path = chevron,
                color = color,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
fun SparkleBadgeIcon(
    color: Color,
    modifier: Modifier = Modifier,
    accentFill: Color = color.copy(alpha = 0.22f),
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val mainStar = fourPointSparklePath(w * 0.45f, h * 0.52f, w * 0.32f)
        drawPath(path = mainStar, color = accentFill)
        drawPath(
            path = mainStar,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val dotStar = fourPointSparklePath(w * 0.78f, h * 0.24f, w * 0.13f)
        drawPath(path = dotStar, color = color)
    }
}

@Composable
fun CloseCrossIcon(
    color: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.85.dp,
) {
    Canvas(modifier = modifier) {
        val pad = size.minDimension * 0.27f
        val stroke = strokeWidth.toPx()
        drawLine(
            color = color,
            start = Offset(pad, pad),
            end = Offset(size.width - pad, size.height - pad),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(size.width - pad, pad),
            end = Offset(pad, size.height - pad),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

internal fun fourPointSparklePath(cx: Float, cy: Float, r: Float): Path {
    val curve = r * 0.24f
    return Path().apply {
        moveTo(cx, cy - r)
        quadraticTo(cx + curve, cy - curve, cx + r, cy)
        quadraticTo(cx + curve, cy + curve, cx, cy + r)
        quadraticTo(cx - curve, cy + curve, cx - r, cy)
        quadraticTo(cx - curve, cy - curve, cx, cy - r)
        close()
    }
}
