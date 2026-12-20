package com.framewall.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framewall.app.ui.StudioTab
import com.framewall.app.ui.icons.CheckDrawIcon
import com.framewall.app.ui.icons.NavFrameFitIcon
import com.framewall.app.ui.icons.NavMotionIcon
import com.framewall.app.ui.icons.NavPhotosIcon
import com.framewall.app.ui.icons.StepperMinusIcon
import com.framewall.app.ui.icons.StepperPlusIcon
import com.framewall.app.ui.icons.UndoResetIcon
import com.framewall.app.ui.state.RulerDialMath
import com.framewall.app.ui.theme.PixlooFontFamily
import com.framewall.app.ui.theme.PixlooTabularNumberStyle
import com.framewall.app.ui.theme.PixlooTheme
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Elevated Warm Porcelain studio surface card with 24dp corners, 1dp warm inner rim,
 * and warm coral-tinted ambient shadow.
 */
@Composable
fun PixlooStudioCard(
    modifier: Modifier = Modifier,
    containerColor: Color = PixlooTheme.colors.surfaceElevated,
    shape: Shape = RoundedCornerShape(24.dp),
    elevation: Dp = 10.dp,
    borderColor: Color = PixlooTheme.colors.hairlineBorder,
    content: @Composable () -> Unit,
) {
    val colors = PixlooTheme.colors
    Surface(
        modifier = modifier.shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = colors.shadowAmbient,
            spotColor = colors.shadowSpot,
        ),
        color = containerColor,
        shape = shape,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, borderColor),
        content = content,
    )
}

/**
 * Refined 44x26dp studio capsule switch with #E6DBD5 OFF track, #E86A4A ON fill,
 * 20dp pure-white thumb with subtle shadow, and crisp spring motion.
 */
@Composable
fun PixlooMiniSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = PixlooTheme.colors
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "PixlooMiniSwitchThumb",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color(0xFFE86A4A) else Color(0xFFE6DBD5),
        animationSpec = tween(160),
        label = "PixlooMiniSwitchTrack",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (pressed && enabled) 23.dp else 20.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "PixlooMiniSwitchPress",
    )

    val trackWidth = 44.dp
    val trackHeight = 26.dp
    val inset = 3.dp
    val maxTravel = trackWidth - thumbWidth - inset * 2
    val thumbOffsetX = inset + maxTravel * thumbProgress.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .size(width = trackWidth, height = trackHeight)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffsetX)
                .size(width = thumbWidth, height = 20.dp)
                .shadow(
                    elevation = 3.dp,
                    shape = CircleShape,
                    ambientColor = colors.shadowAmbient,
                    spotColor = Color(0x281E1715),
                )
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/**
 * Apple Photos / Lightroom-grade 52dp horizontal Vernier ruler dial with:
 * - Centered tappable value readout pill above the needle (snaps back to [defaultValue])
 * - Crisp ticks every 8dp (major every 5th in #C9B9B2, minor in #E3D7D1) with horizontal fade-out
 * - Fixed 2.5dp x 26dp Sunset Coral (#E86A4A) center needle with soft glow
 * - Smooth 1:1 horizontal drag + per-step haptics (with stronger detent at [defaultValue])
 * - Delicate 32dp (− / +) steppers on left/right ends for 1-unit micro-nudging
 */
@Composable
fun PixlooRulerDial(
    value: Int,
    minValue: Int,
    maxValue: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    defaultValue: Int = 0,
    unitSuffix: String = "px",
    defaultLabel: String = "Default",
    signedPositive: Boolean = true,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val stepSpacingPx = with(density) { 8.dp.toPx() }
    val clampedValue = RulerDialMath.clampValue(value, minValue, maxValue)
    val isModified = clampedValue != defaultValue

    var isDragging by remember { mutableStateOf(false) }
    var continuousDragValue by remember { mutableFloatStateOf(clampedValue.toFloat()) }
    var dragStartValue by remember { mutableIntStateOf(clampedValue) }
    var totalDragPx by remember { mutableFloatStateOf(0f) }

    val animatedSettledValue by animateFloatAsState(
        targetValue = clampedValue.toFloat(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "RulerSettledFloat",
    )
    val centerFloat = if (isDragging) continuousDragValue else animatedSettledValue

    val currentValue by rememberUpdatedState(clampedValue)
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    val valuePillText = remember(clampedValue, defaultValue, unitSuffix, defaultLabel, signedPositive) {
        when {
            clampedValue == defaultValue -> defaultLabel
            clampedValue > 0 && signedPositive -> "+$clampedValue $unitSuffix"
            else -> "$clampedValue $unitSuffix"
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Centered tabular readout pill directly above the center needle
        Surface(
            shape = CircleShape,
            color = if (isModified) Color(0xFFFFF0EA) else Color(0xFFF6EEE9),
            border = BorderStroke(
                width = 1.dp,
                color = if (isModified) Color(0xFFE86A4A).copy(alpha = 0.28f) else Color(0xFFEAE0DA),
            ),
            modifier = Modifier
                .clip(CircleShape)
                .clickable(enabled = enabled && isModified) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnValueChange(defaultValue)
                },
        ) {
            Text(
                text = valuePillText,
                style = PixlooTabularNumberStyle.copy(
                    fontSize = 12.5.sp,
                    fontWeight = if (isModified) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = if (isModified) Color(0xFFE86A4A) else Color(0xFF8E7F79),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }

        // Left (−) Stepper + 52dp Ruler Canvas + Right (+) Stepper
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .alpha(if (enabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RulerCircleStepper(
                isPlus = false,
                enabled = enabled && clampedValue > minValue,
                onClick = {
                    val next = RulerDialMath.clampValue(currentValue - 1, minValue, maxValue)
                    haptics.performHapticFeedback(
                        if (next == defaultValue) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
                    )
                    currentOnValueChange(next)
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .pointerInput(enabled, minValue, maxValue, defaultValue, stepSpacingPx) {
                        if (!enabled) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = {
                                isDragging = true
                                dragStartValue = currentValue
                                continuousDragValue = currentValue.toFloat()
                                totalDragPx = 0f
                            },
                            onDragEnd = {
                                isDragging = false
                            },
                            onDragCancel = {
                                isDragging = false
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDragPx += dragAmount
                                val rawFloat = (dragStartValue - totalDragPx / stepSpacingPx)
                                    .coerceIn(minValue.toFloat(), maxValue.toFloat())
                                continuousDragValue = rawFloat
                                val nextInt = RulerDialMath.clampValue(
                                    rawFloat.roundToInt(),
                                    minValue,
                                    maxValue,
                                )
                                if (nextInt != currentValue) {
                                    haptics.performHapticFeedback(
                                        if (nextInt == defaultValue) {
                                            HapticFeedbackType.LongPress
                                        } else {
                                            HapticFeedbackType.TextHandleMove
                                        },
                                    )
                                    currentOnValueChange(nextInt)
                                }
                            },
                        )
                    },
            ) {
                // Masked scrolling tick scale
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.00f to Color.Transparent,
                                    0.18f to Color.Black,
                                    0.82f to Color.Black,
                                    1.00f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) {
                    val centerX = size.width * 0.5f
                    val centerY = size.height * 0.5f
                    val majorHeight = 18.dp.toPx()
                    val minorHeight = 10.dp.toPx()
                    val majorStroke = 1.4.dp.toPx()
                    val minorStroke = 1.0.dp.toPx()
                    val majorColor = Color(0xFFC9B9B2)
                    val minorColor = Color(0xFFE3D7D1)
                    val defaultTickColor = Color(0xFFE86A4A).copy(alpha = 0.55f)

                    val visibleRange = RulerDialMath.visibleTickRange(
                        centerValue = centerFloat,
                        halfWidthPx = centerX,
                        stepSpacingPx = stepSpacingPx,
                        minValue = minValue,
                        maxValue = maxValue,
                    )

                    for (tick in visibleRange) {
                        val x = RulerDialMath.tickXPosition(
                            tickValue = tick,
                            centerValue = centerFloat,
                            centerX = centerX,
                            stepSpacingPx = stepSpacingPx,
                        )
                        if (x < -4f || x > size.width + 4f) continue
                        val isMajor = RulerDialMath.isMajorTick(tick)
                        val tickH = if (isMajor) majorHeight else minorHeight
                        val tickColor = when {
                            tick == defaultValue -> defaultTickColor
                            isMajor -> majorColor
                            else -> minorColor
                        }
                        drawLine(
                            color = tickColor,
                            start = Offset(x, centerY - tickH * 0.5f),
                            end = Offset(x, centerY + tickH * 0.5f),
                            strokeWidth = if (isMajor) majorStroke else minorStroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Fixed crisp 2.5dp x 26dp Sunset Coral center needle + soft glow
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerX = size.width * 0.5f
                    val centerY = size.height * 0.5f
                    val needleH = 26.dp.toPx()
                    val needleW = 2.5.dp.toPx()
                    val glowW = 7.dp.toPx()
                    val topY = centerY - needleH * 0.5f
                    val botY = centerY + needleH * 0.5f

                    drawLine(
                        color = Color(0xFFE86A4A).copy(alpha = 0.18f),
                        start = Offset(centerX, topY),
                        end = Offset(centerX, botY),
                        strokeWidth = glowW,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = Color(0xFFE86A4A),
                        start = Offset(centerX, topY),
                        end = Offset(centerX, botY),
                        strokeWidth = needleW,
                        cap = StrokeCap.Round,
                    )
                }
            }

            RulerCircleStepper(
                isPlus = true,
                enabled = enabled && clampedValue < maxValue,
                onClick = {
                    val next = RulerDialMath.clampValue(currentValue + 1, minValue, maxValue)
                    haptics.performHapticFeedback(
                        if (next == defaultValue) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
                    )
                    currentOnValueChange(next)
                },
            )
        }
    }
}

@Composable
private fun RulerCircleStepper(
    isPlus: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "RulerStepperScale",
    )

    Surface(
        shape = CircleShape,
        color = Color(0xFFF6EEE9),
        border = BorderStroke(1.dp, Color(0xFF231B1A).copy(alpha = 0.18f)),
        modifier = Modifier
            .size(32.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = if (isPlus) "Increase by 1" else "Decrease by 1"
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isPlus) {
                StepperPlusIcon(
                    color = Color(0xFF231B1A),
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.65.dp,
                )
            } else {
                StepperMinusIcon(
                    color = Color(0xFF231B1A),
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.65.dp,
                )
            }
        }
    }
}

/**
 * Ultra-sleek 4dp hairline studio slider with Sunset Coral active gradient,
 * 22dp ceramic white circular thumb (1.5dp #E86A4A ring + soft shadow, subtle 1.15x scale on drag),
 * optional detent haptic, and crisp captions underneath.
 */
@Composable
fun PixlooHairlineSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    valueLabel: String? = null,
    detentValue: Float? = null,
    detentThresholdFraction: Float = 0.015f,
    leftCaption: String? = null,
    rightCaption: String? = null,
    enabled: Boolean = true,
) {
    val colors = PixlooTheme.colors
    val haptics = LocalHapticFeedback.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var wasAtDetent by remember {
        mutableStateOf(
            detentValue != null && abs((clamped - detentValue) / span) <= detentThresholdFraction,
        )
    }

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging && enabled) 1.15f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "HairlineThumbScale",
    )

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentDetent by rememberUpdatedState(detentValue)

    fun dispatchPositionX(px: Float) {
        val w = trackWidthPx.toFloat().coerceAtLeast(1f)
        val frac = (px / w).coerceIn(0f, 1f)
        var raw = valueRange.start + frac * span
        val detent = currentDetent
        if (detent != null) {
            val distFrac = abs((raw - detent) / span)
            val atDetent = distFrac <= detentThresholdFraction
            if (atDetent) {
                raw = detent
                if (!wasAtDetent) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            wasAtDetent = atDetent
        }
        currentOnValueChange(raw.coerceIn(valueRange.start, valueRange.endInclusive))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (label != null || valueLabel != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary,
                )
                if (valueLabel != null) {
                    Surface(
                        color = colors.softHighlight,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.coralAccent.copy(alpha = 0.22f)),
                    ) {
                        Text(
                            text = valueLabel,
                            style = PixlooTabularNumberStyle,
                            color = colors.coralEnd,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        val thumbDiameter = 22.dp
        val density = LocalDensity.current
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(enabled, valueRange) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        isDragging = true
                        dispatchPositionX(down.position.x)
                        try {
                            horizontalDrag(down.id) { change ->
                                change.consume()
                                dispatchPositionX(change.position.x)
                            }
                        } finally {
                            isDragging = false
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val usableTrackWidth = (maxWidth - thumbDiameter).coerceAtLeast(0.dp)
            val thumbCenterOffset = usableTrackWidth * fraction + thumbDiameter * 0.5f
            val activeFraction = with(density) {
                val totalPx = maxWidth.toPx().coerceAtLeast(1f)
                (thumbCenterOffset.toPx() / totalPx).coerceIn(0f, 1f)
            }

            // Inactive 4dp track (#EBE0DA)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEBE0DA)),
            ) {
                // Active Sunset Coral gradient track
                Box(
                    modifier = Modifier
                        .fillMaxWidth(activeFraction.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(colors.coralGradient),
                )
            }

            // 22dp Pure-White Ceramic Thumb with 1.5dp #E86A4A Ring
            Box(
                modifier = Modifier
                    .offset(x = usableTrackWidth * fraction)
                    .size(thumbDiameter)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .shadow(
                        elevation = 5.dp,
                        shape = CircleShape,
                        ambientColor = colors.shadowAmbient,
                        spotColor = Color(0x2A1E1715),
                    )
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.5.dp, Color(0xFFE86A4A), CircleShape),
            )
        }

        if (leftCaption != null || rightCaption != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = leftCaption.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                )
                Text(
                    text = rightCaption.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

data class PixlooSegmentOption<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
)

/**
 * Smooth gliding pure-white capsule indicator sliding inside a warm #F2E7E1 pill well.
 */
@Composable
fun <T> PixlooSegmentedPill(
    options: List<PixlooSegmentOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
    if (options.isEmpty()) return
    val colors = PixlooTheme.colors
    val haptics = LocalHapticFeedback.current
    val selectedIdx = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFFF2E7E1),
        border = BorderStroke(1.dp, colors.hairlineBorder),
        tonalElevation = 0.dp,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.5.dp)
                .height(height),
        ) {
            val slotWidth = maxWidth / options.size
            val indicatorOffset by animateDpAsState(
                targetValue = slotWidth * selectedIdx,
                animationSpec = spring(
                    dampingRatio = 0.84f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "SegmentedIndicatorOffset",
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 4.dp,
                        shape = RoundedCornerShape(13.dp),
                        ambientColor = colors.shadowAmbient,
                        spotColor = colors.shadowSpot,
                    )
                    .clip(RoundedCornerShape(13.dp))
                    .background(Color.White)
                    .border(1.dp, colors.hairlineBorder, RoundedCornerShape(13.dp)),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                options.forEach { option ->
                    val selected = option.value == selectedValue
                    val titleColor by animateColorAsState(
                        targetValue = if (selected) colors.coralEnd else colors.inkPrimary,
                        animationSpec = tween(180),
                        label = "SegmentLabelColor",
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(13.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (!selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(option.value)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = option.label,
                            style = if (option.subtitle == null) {
                                MaterialTheme.typography.labelMedium
                            } else {
                                MaterialTheme.typography.titleSmall
                            },
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (option.subtitle != null) {
                            Text(
                                text = option.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sunset-coral gradient primary CTA capsule with specular highlight line, spring press scale,
 * warm glow shadow, and optional animated sage-green confirmation morph.
 */
@Composable
fun PixlooGradientCta(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showConfirmedState: Boolean = false,
    confirmedText: String = "Applied",
    shape: Shape = CircleShape,
) {
    val colors = PixlooTheme.colors
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled && !showConfirmedState) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "GradientCtaScale",
    )

    val boxModifier = modifier
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .then(
            if (enabled || showConfirmedState) {
                Modifier.shadow(
                    elevation = 10.dp,
                    shape = shape,
                    ambientColor = colors.shadowAmbient,
                    spotColor = colors.shadowSpot,
                )
            } else {
                Modifier
            },
        )
        .clip(shape)
        .background(
            brush = when {
                showConfirmedState -> Brush.linearGradient(
                    listOf(colors.appliedContainer, colors.appliedContainer),
                )
                enabled -> colors.coralGradient
                else -> Brush.linearGradient(
                    listOf(colors.surfaceRoseMist, colors.surfaceRoseMist),
                )
            },
        )
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled && !showConfirmedState,
        ) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }

    Box(
        modifier = boxModifier,
        contentAlignment = Alignment.Center,
    ) {
        if (enabled && !showConfirmedState) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.76f)
                    .padding(top = 2.dp)
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.30f)),
            )
        }

        AnimatedContent(
            targetState = showConfirmedState,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(initialScale = 0.92f))
                    .togetherWith(fadeOut(tween(160)))
            },
            label = "CtaMorph",
        ) { confirmed ->
            if (confirmed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    CheckDrawIcon(
                        visible = true,
                        color = colors.appliedContent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = confirmedText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.appliedContent,
                        maxLines = 1,
                    )
                }
            } else {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) Color.White else colors.inkSecondary.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}

/**
 * Tactile spring-scaled soft tonal pill button.
 */
@Composable
fun PixlooTonalPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = PixlooTheme.colors.softHighlight,
    contentColor: Color = PixlooTheme.colors.coralEnd,
    borderColor: Color = PixlooTheme.colors.hairlineBorder,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "PixlooTonalPillScale",
    )

    Surface(
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                leadingIcon()
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

/**
 * Compact 40dp floating Apply pill centered above the bottom nav dock.
 * Morphs smoothly between the Undo + Deep Espresso Apply duo and a single-checkmark
 * "Applied" sage confirmation pill for 1.15s without ever stretching full-width.
 */
@Composable
fun PixlooFloatingApplyPill(
    applyLabel: String,
    hasPendingChanges: Boolean,
    onApply: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var confirmCounter by remember { mutableIntStateOf(0) }
    var showAppliedConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(hasPendingChanges) {
        if (hasPendingChanges && showAppliedConfirmation) {
            showAppliedConfirmation = false
        }
    }

    LaunchedEffect(confirmCounter) {
        if (confirmCounter > 0) {
            showAppliedConfirmation = true
            delay(1_150L)
            showAppliedConfirmation = false
        }
    }

    val visible = hasPendingChanges || showAppliedConfirmation
    val dropShadowColor = Color(0x241E1715)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) +
            slideInVertically(animationSpec = tween(200)) { it / 2 } +
            scaleIn(initialScale = 0.92f, animationSpec = tween(200)),
        exit = fadeOut(tween(160)) +
            slideOutVertically(animationSpec = tween(160)) { it / 2 } +
            scaleOut(targetScale = 0.92f, animationSpec = tween(160)),
        modifier = modifier,
    ) {
        AnimatedContent(
            targetState = showAppliedConfirmation && !hasPendingChanges,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.94f))
                    .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.94f))
            },
            label = "FloatingApplyMorph",
        ) { confirmed ->
            if (confirmed) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFE6F5ED),
                    border = BorderStroke(1.dp, Color(0xFFBCE3CE)),
                    modifier = Modifier
                        .height(40.dp)
                        .wrapContentWidth()
                        .shadow(
                            elevation = 10.dp,
                            shape = CircleShape,
                            ambientColor = dropShadowColor,
                            spotColor = dropShadowColor,
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        CheckDrawIcon(
                            visible = true,
                            color = Color(0xFF177346),
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = "Applied",
                            fontFamily = PixlooFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF177346),
                            maxLines = 1,
                        )
                    }
                }
            } else {
                val pulseTransition = rememberInfiniteTransition(label = "ApplyPulseDot")
                val dotAlpha by pulseTransition.animateFloat(
                    initialValue = 0.55f,
                    targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 850, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "ApplyPulseAlpha",
                )

                val applyInteraction = remember { MutableInteractionSource() }
                val applyPressed by applyInteraction.collectIsPressedAsState()
                val applyScale by animateFloatAsState(
                    targetValue = if (applyPressed) 0.95f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                    label = "FloatingApplyScale",
                )

                Row(
                    modifier = Modifier.wrapContentWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        border = BorderStroke(1.dp, Color(0xFFEADED8)),
                        modifier = Modifier
                            .size(40.dp)
                            .shadow(
                                elevation = 10.dp,
                                shape = CircleShape,
                                ambientColor = dropShadowColor,
                                spotColor = dropShadowColor,
                            )
                            .clip(CircleShape)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onReset()
                            }
                            .semantics { contentDescription = "Undo" },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            UndoResetIcon(
                                color = Color(0xFF1E1715),
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 1.7.dp,
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF1E1715),
                        modifier = Modifier
                            .height(40.dp)
                            .wrapContentWidth()
                            .graphicsLayer {
                                scaleX = applyScale
                                scaleY = applyScale
                            }
                            .shadow(
                                elevation = 10.dp,
                                shape = CircleShape,
                                ambientColor = dropShadowColor,
                                spotColor = dropShadowColor,
                            )
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = applyInteraction,
                                indication = null,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onApply()
                                confirmCounter++
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE86A4A).copy(alpha = dotAlpha)),
                            )
                            Text(
                                text = applyLabel,
                                fontFamily = PixlooFontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating frosted-white capsule navigation dock (58dp tall, 29dp radius) with spring-gliding
 * #FFEAE2 active highlight, delicate 1.65dp icons, and 12sp labels.
 */
@Composable
fun PixlooFloatingNavDock(
    selectedTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val dockShape = RoundedCornerShape(29.dp)
    val dockShadowColor = Color(0x181E1715)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 0.dp)
            .padding(bottom = 10.dp)
            .height(58.dp)
            .shadow(
                elevation = 14.dp,
                shape = dockShape,
                ambientColor = dockShadowColor,
                spotColor = dockShadowColor,
            ),
        color = Color(0xF5FFFFFF),
        shape = dockShape,
        border = BorderStroke(1.dp, Color(0xFFEFE4DD)),
        tonalElevation = 0.dp,
    ) {
        val tabs = StudioTab.entries
        val selectedIdx = tabs.indexOf(selectedTab).coerceAtLeast(0)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val tabWidth = maxWidth / tabs.size
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedIdx,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "FloatingDockIndicatorOffset",
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(25.dp))
                    .background(Color(0xFFFFEAE2)),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val selected = tab == selectedTab
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) Color(0xFFE05A3A) else Color(0xFF8E7F79),
                        animationSpec = tween(200),
                        label = "FloatingDockTint_${tab.name}",
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(25.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTab(tab)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        when (tab) {
                            StudioTab.PHOTOS -> NavPhotosIcon(
                                selected = selected,
                                color = contentColor,
                                modifier = Modifier.size(19.dp),
                                strokeWidth = 1.65.dp,
                            )

                            StudioTab.FRAME_FIT -> NavFrameFitIcon(
                                selected = selected,
                                color = contentColor,
                                modifier = Modifier.size(19.dp),
                                strokeWidth = 1.65.dp,
                            )

                            StudioTab.MOTION -> NavMotionIcon(
                                selected = selected,
                                color = contentColor,
                                modifier = Modifier.size(19.dp),
                                strokeWidth = 1.65.dp,
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            fontFamily = PixlooFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
