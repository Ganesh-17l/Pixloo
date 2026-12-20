package com.framewall.app.ui.tabs

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framewall.app.core.geometry.FrameGeometryCalculator
import com.framewall.app.core.geometry.FrameGeometrySpec
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.data.media.ThumbnailLoader
import com.framewall.app.ui.components.PixlooMiniSwitch
import com.framewall.app.ui.components.PixlooRulerDial
import com.framewall.app.ui.components.PixlooSegmentOption
import com.framewall.app.ui.components.PixlooSegmentedPill
import com.framewall.app.ui.icons.ZoomExpandIcon
import com.framewall.app.ui.state.FrameFitDraft
import com.framewall.app.ui.theme.PixlooFontFamily
import com.framewall.app.ui.theme.PixlooTabularNumberStyle
import com.framewall.app.ui.theme.PixlooTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class FrameFitTool(val label: String) {
    WIDTH("Width"),
    HEIGHT("Height"),
    POSITION("Position"),
    CORNERS("Corners"),
    STYLE("Style"),
}

/**
 * Zero-scroll Pro Studio:
 * - Top 54% pinned live 6:13 phone mockup with drag-to-align + crisp 1x/2x zoom pill.
 * - Bottom 46% porcelain white control deck with 5 mode selector pills and a focused active tool area.
 */
@Composable
fun FrameFitTab(
    settings: FrameSettings,
    draft: FrameFitDraft,
    onDraftChange: (FrameFitDraft) -> Unit,
    thumbnailLoader: ThumbnailLoader,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val density = LocalDensity.current

    var activeTool by rememberSaveable { mutableStateOf(FrameFitTool.WIDTH) }
    var isZoomed2x by rememberSaveable { mutableStateOf(false) }
    var trayVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(35L)
        trayVisible = true
    }
    val trayEnterProgress by animateFloatAsState(
        targetValue = if (trayVisible) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "FitDeckReveal",
    )

    val deviceResolution = remember(context) {
        val metrics = context.resources.displayMetrics
        val w = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(360)
        val h = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(780)
        w to h
    }

    val bgUri = settings.backgroundWallpaperUri
    val activePhoto = settings.activePhotos.getOrNull(settings.activePhotoIndex)
        ?: settings.activePhotos.firstOrNull()

    val bgBitmap by produceState<Bitmap?>(initialValue = null, key1 = bgUri) {
        value = bgUri?.let {
            thumbnailLoader.loadPreviewBitmap(it, targetWidth = 432, targetHeight = 936)
        }
    }
    val photoBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = activePhoto?.uri,
        key2 = activePhoto?.customCrop,
        key3 = activePhoto?.rotationDegrees,
    ) {
        value = activePhoto?.let {
            thumbnailLoader.loadPreviewBitmap(
                uri = it.uri,
                targetWidth = 380,
                targetHeight = 380,
                cropAnchor = it.cropAnchor,
                customCrop = it.customCrop,
                rotationDegrees = it.rotationDegrees,
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 1. Top Pinned Live Mockup Stage (54%)
        PinnedFrameFitStage(
            deviceWidthPx = deviceResolution.first,
            deviceHeightPx = deviceResolution.second,
            draft = draft,
            backgroundBitmap = bgBitmap,
            frameBitmap = photoBitmap,
            isZoomed2x = isZoomed2x,
            onToggleZoom = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                isZoomed2x = !isZoomed2x
            },
            onOffsetDragged = { nextX, nextY ->
                onDraftChange(
                    draft.copy(
                        offsetXpx = FrameSettings.clampOffsetPx(nextX),
                        offsetYpx = FrameSettings.clampOffsetPx(nextY),
                    ),
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f),
        )

        // 2. Bottom Zero-Scroll Porcelain Control Deck (46%)
        val deckShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.46f)
                .shadow(
                    elevation = 14.dp,
                    shape = deckShape,
                    ambientColor = Color(0x141E1715),
                    spotColor = Color(0x141E1715),
                )
                .graphicsLayer {
                    alpha = trayEnterProgress
                    translationY = (1f - trayEnterProgress) * 14f * density.density
                },
            color = Color.White,
            shape = deckShape,
            border = BorderStroke(1.dp, Color(0xFFF2E7E1)),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(top = 10.dp, bottom = 124.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Delicate centered grabber bar
                Box(
                    modifier = Modifier
                        .size(width = 32.dp, height = 3.5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE8DDD7)),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Compact 5-Mode Selector Strip (Single Row, Zero Nested Boxes)
                FitModeSelectorStrip(
                    activeTool = activeTool,
                    draft = draft,
                    onSelectTool = { tool ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        activeTool = tool
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                )

                // Focused Active Tool Area (Centered cleanly with generous whitespace)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = activeTool,
                        transitionSpec = {
                            fadeIn(tween(170))
                                .togetherWith(fadeOut(tween(130)))
                        },
                        label = "FitActiveToolTransition",
                    ) { tool ->
                        when (tool) {
                            FrameFitTool.WIDTH -> PixlooRulerDial(
                                value = draft.widthDeltaPx,
                                minValue = FrameSettings.MIN_SIZE_DELTA_PX,
                                maxValue = FrameSettings.MAX_SIZE_DELTA_PX,
                                defaultValue = 0,
                                unitSuffix = "px",
                                defaultLabel = "Default",
                                signedPositive = true,
                                onValueChange = { next ->
                                    onDraftChange(draft.copy(widthDeltaPx = next))
                                },
                            )

                            FrameFitTool.HEIGHT -> PixlooRulerDial(
                                value = draft.heightDeltaPx,
                                minValue = FrameSettings.MIN_SIZE_DELTA_PX,
                                maxValue = FrameSettings.MAX_SIZE_DELTA_PX,
                                defaultValue = 0,
                                unitSuffix = "px",
                                defaultLabel = "Default",
                                signedPositive = true,
                                onValueChange = { next ->
                                    onDraftChange(draft.copy(heightDeltaPx = next))
                                },
                            )

                            FrameFitTool.POSITION -> PositionPrecisionDeck(
                                offsetXpx = draft.offsetXpx,
                                offsetYpx = draft.offsetYpx,
                                onOffsetXChange = { nextX ->
                                    onDraftChange(draft.copy(offsetXpx = FrameSettings.clampOffsetPx(nextX)))
                                },
                                onOffsetYChange = { nextY ->
                                    onDraftChange(draft.copy(offsetYpx = FrameSettings.clampOffsetPx(nextY)))
                                },
                                onResetFit = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDraftChange(draft.withResetAlignment())
                                },
                            )

                            FrameFitTool.CORNERS -> PixlooRulerDial(
                                value = draft.cornerRadiusDp.roundToInt(),
                                minValue = FrameSettings.MIN_CORNER_RADIUS_DP.roundToInt(),
                                maxValue = 28,
                                defaultValue = 0,
                                unitSuffix = "dp",
                                defaultLabel = "Default",
                                signedPositive = true,
                                onValueChange = { next ->
                                    onDraftChange(draft.copy(cornerRadiusDp = next.toFloat()))
                                },
                            )

                            FrameFitTool.STYLE -> StyleDeckControls(
                                draft = draft,
                                onDraftChange = onDraftChange,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FitModeSelectorStrip(
    activeTool: FrameFitTool,
    draft: FrameFitDraft,
    onSelectTool: (FrameFitTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FrameFitTool.entries.forEach { tool ->
            val selected = tool == activeTool
            val isModified = when (tool) {
                FrameFitTool.WIDTH -> draft.widthDeltaPx != 0
                FrameFitTool.HEIGHT -> draft.heightDeltaPx != 0
                FrameFitTool.POSITION -> draft.offsetXpx != 0 || draft.offsetYpx != 0
                FrameFitTool.CORNERS -> draft.cornerRadiusDp > 0.5f
                FrameFitTool.STYLE -> draft.showSubtleBorder || draft.showSoftShadow
            }

            val bgColor by animateColorAsState(
                targetValue = if (selected) Color(0xFFFFEAE2) else Color.Transparent,
                animationSpec = tween(160),
                label = "ModeBg_${tool.name}",
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) Color(0xFFD95637) else Color(0xFF7D6D68),
                animationSpec = tween(160),
                label = "ModeText_${tool.name}",
            )

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bgColor)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelectTool(tool) }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = tool.label,
                    fontFamily = PixlooFontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1,
                )
                if (isModified) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE86A4A)),
                    )
                }
            }
        }
    }
}

@Composable
private fun PositionPrecisionDeck(
    offsetXpx: Int,
    offsetYpx: Int,
    onOffsetXChange: (Int) -> Unit,
    onOffsetYChange: (Int) -> Unit,
    onResetFit: () -> Unit,
) {
    val hasOffset = offsetXpx != 0 || offsetYpx != 0
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AxisPrecisionRow(
            axisLabel = "X",
            value = offsetXpx,
            onDelta = { d -> onOffsetXChange(offsetXpx + d) },
        )

        AxisPrecisionRow(
            axisLabel = "Y",
            value = offsetYpx,
            onDelta = { d -> onOffsetYChange(offsetYpx + d) },
        )

        Text(
            text = "Reset Fit",
            fontFamily = PixlooFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (hasOffset) Color(0xFFE86A4A) else Color(0xFFB5A59F),
            modifier = Modifier
                .clip(CircleShape)
                .clickable(enabled = hasOffset, onClick = onResetFit)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AxisPrecisionRow(
    axisLabel: String,
    value: Int,
    onDelta: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val formattedValue = when {
        value > 0 -> "+$value px"
        else -> "$value px"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AxisStepPill(
            text = "−5",
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDelta(-5)
            },
            modifier = Modifier.weight(1f),
        )
        AxisStepPill(
            text = "−1",
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDelta(-1)
            },
            modifier = Modifier.weight(1f),
        )

        Box(
            modifier = Modifier
                .width(74.dp)
                .height(34.dp)
                .clip(CircleShape)
                .background(if (value != 0) Color(0xFFFFF0EA) else Color(0xFFF6EEE9)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$axisLabel $formattedValue",
                style = PixlooTabularNumberStyle.copy(fontSize = 12.sp),
                color = if (value != 0) Color(0xFFE86A4A) else Color(0xFF231B1A),
                maxLines = 1,
            )
        }

        AxisStepPill(
            text = "+1",
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDelta(1)
            },
            modifier = Modifier.weight(1f),
        )
        AxisStepPill(
            text = "+5",
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onDelta(5)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AxisStepPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = Color(0xFFF6EEE9),
        border = BorderStroke(1.dp, Color(0xFFEAE0DA)),
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = PixlooTabularNumberStyle.copy(fontSize = 12.sp),
                color = Color(0xFF231B1A),
            )
        }
    }
}

@Composable
private fun StyleDeckControls(
    draft: FrameFitDraft,
    onDraftChange: (FrameFitDraft) -> Unit,
) {
    val colors = PixlooTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PixlooSegmentedPill(
            options = listOf(
                PixlooSegmentOption(true, "Seamless Flat"),
                PixlooSegmentOption(false, "Soft Card"),
            ),
            selectedValue = draft.isSeamlessFlat,
            height = 40.dp,
            onSelect = { flat ->
                if (flat) {
                    onDraftChange(draft.withSeamlessFlatStyle())
                } else {
                    onDraftChange(draft.withSoftCardStyle())
                }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (draft.isSeamlessFlat) 0.65f else 1f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Soft Border",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary,
                )
                PixlooMiniSwitch(
                    checked = draft.showSubtleBorder,
                    onCheckedChange = { onDraftChange(draft.copy(showSubtleBorder = it)) },
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFF3EAE4))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Drop Shadow",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.inkPrimary,
                )
                PixlooMiniSwitch(
                    checked = draft.showSoftShadow,
                    onCheckedChange = { onDraftChange(draft.copy(showSoftShadow = it)) },
                )
            }
        }
    }
}

@Composable
private fun PinnedFrameFitStage(
    deviceWidthPx: Int,
    deviceHeightPx: Int,
    draft: FrameFitDraft,
    backgroundBitmap: Bitmap?,
    frameBitmap: Bitmap?,
    isZoomed2x: Boolean,
    onToggleZoom: () -> Unit,
    onOffsetDragged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PixlooTheme.colors
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    var isDragging by remember { mutableStateOf(false) }
    val guidesAlpha by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "FitDragGuidesAlpha",
    )
    val animatedZoom by animateFloatAsState(
        targetValue = if (isZoomed2x) 2f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "StagePreviewZoom",
    )

    val bounds = remember(deviceWidthPx, deviceHeightPx, draft) {
        FrameGeometryCalculator.calculate(
            surfaceWidth = deviceWidthPx,
            surfaceHeight = deviceHeightPx,
            offsetXpx = draft.offsetXpx,
            offsetYpx = draft.offsetYpx,
            widthDeltaPx = draft.widthDeltaPx,
            heightDeltaPx = draft.heightDeltaPx,
        )
    }
    val zoomPivotX = (bounds.centerX / deviceWidthPx.toFloat()).coerceIn(0.15f, 0.85f)
    val zoomPivotY = (bounds.centerY / deviceHeightPx.toFloat()).coerceIn(0.15f, 0.85f)

    Column(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier
                        .aspectRatio(
                            ratio = FrameGeometrySpec.REFERENCE_WIDTH.toFloat() /
                                FrameGeometrySpec.REFERENCE_HEIGHT.toFloat(),
                            matchHeightConstraintsFirst = true,
                        )
                        .shadow(
                            elevation = 14.dp,
                            shape = RoundedCornerShape(24.dp),
                            ambientColor = Color(0x1C1E1715),
                            spotColor = Color(0x1C1E1715),
                        )
                        .graphicsLayer {
                            scaleX = animatedZoom
                            scaleY = animatedZoom
                            transformOrigin = TransformOrigin(zoomPivotX, zoomPivotY)
                        },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.5.dp, Color(0xFFE8DDD6)),
                    color = Color(0xFF1D1715),
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(22.5.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF1E1719),
                                        Color(0xFF2D2326),
                                        Color(0xFF171316),
                                    ),
                                ),
                            ),
                    ) {
                        val previewW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                        val scale = previewW / deviceWidthPx.toFloat()

                        val leftDp = with(density) { (bounds.left * scale).toDp() }
                        val topDp = with(density) { (bounds.top * scale).toDp() }
                        val widthDp = with(density) { (bounds.width * scale).toDp() }
                        val heightDp = with(density) { (bounds.height * scale).toDp() }
                        val scaledCornerDp = if (draft.cornerRadiusDp <= 0.5f) {
                            0.dp
                        } else {
                            (draft.cornerRadiusDp * scale).dp
                        }

                        if (backgroundBitmap != null && !backgroundBitmap.isRecycled) {
                            Image(
                                bitmap = backgroundBitmap.asImageBitmap(),
                                contentDescription = "Phone wallpaper mockup",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        val currentDraft by rememberUpdatedState(draft)
                        val currentOnOffsetDragged by rememberUpdatedState(onOffsetDragged)
                        var dragAccumX by remember { mutableFloatStateOf(0f) }
                        var dragAccumY by remember { mutableFloatStateOf(0f) }
                        var dragStartOffsetX by remember { mutableIntStateOf(draft.offsetXpx) }
                        var dragStartOffsetY by remember { mutableIntStateOf(draft.offsetYpx) }

                        val frameShape = RoundedCornerShape(scaledCornerDp)
                        val shadowMod = if (draft.showSoftShadow) {
                            Modifier.shadow(elevation = 6.dp, shape = frameShape)
                        } else {
                            Modifier
                        }

                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = with(density) { leftDp.roundToPx() },
                                        y = with(density) { topDp.roundToPx() },
                                    )
                                }
                                .size(width = widthDp, height = heightDp)
                                .then(shadowMod)
                                .clip(frameShape)
                                .then(
                                    if (draft.showSubtleBorder) {
                                        Modifier.border(
                                            width = 1.dp,
                                            color = Color.White.copy(alpha = 0.45f),
                                            shape = frameShape,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .pointerInput(scale) {
                                    detectDragGestures(
                                        onDragStart = {
                                            isDragging = true
                                            dragAccumX = 0f
                                            dragAccumY = 0f
                                            dragStartOffsetX = currentDraft.offsetXpx
                                            dragStartOffsetY = currentDraft.offsetYpx
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        },
                                        onDragEnd = { isDragging = false },
                                        onDragCancel = { isDragging = false },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragAccumX += dragAmount.x / scale
                                            dragAccumY += dragAmount.y / scale
                                            currentOnOffsetDragged(
                                                dragStartOffsetX + dragAccumX.roundToInt(),
                                                dragStartOffsetY + dragAccumY.roundToInt(),
                                            )
                                        },
                                    )
                                },
                        ) {
                            if (frameBitmap != null && !frameBitmap.isRecycled) {
                                Image(
                                    bitmap = frameBitmap.asImageBitmap(),
                                    contentDescription = "Draggable frame",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(colors.coralGradient),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Frame",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                    )
                                }
                            }

                            if (guidesAlpha > 0.01f) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val stroke = 1.5.dp.toPx()
                                    val arm = size.minDimension * 0.22f
                                    val w = size.width
                                    val h = size.height
                                    val guideColor = colors.coralStart.copy(alpha = guidesAlpha)
                                    val path = Path().apply {
                                        moveTo(0f, arm); lineTo(0f, 0f); lineTo(arm, 0f)
                                        moveTo(w - arm, 0f); lineTo(w, 0f); lineTo(w, arm)
                                        moveTo(w, h - arm); lineTo(w, h); lineTo(w - arm, h)
                                        moveTo(arm, h); lineTo(0f, h); lineTo(0f, h - arm)
                                    }
                                    drawPath(
                                        path = path,
                                        color = guideColor,
                                        style = Stroke(
                                            width = stroke,
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tiny floating (X, Y) pill shown ONLY while actively dragging inside the frame
            androidx.compose.animation.AnimatedVisibility(
                visible = isDragging,
                enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.90f),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.90f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xEB1E1715),
                    modifier = Modifier.shadow(
                        elevation = 6.dp,
                        shape = CircleShape,
                        ambientColor = Color(0x201E1715),
                        spotColor = Color(0x201E1715),
                    ),
                ) {
                    Text(
                        text = "(${draft.offsetXpx}, ${draft.offsetYpx})",
                        style = PixlooTabularNumberStyle.copy(fontSize = 11.5.sp),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            // Refined State-Aware 34dp Zoom Toggle Pill top-right
            Surface(
                shape = CircleShape,
                color = if (isZoomed2x) Color(0xFF1E1715) else Color.White,
                border = if (isZoomed2x) null else BorderStroke(1.dp, Color(0xFFEAE0DA)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .height(34.dp)
                    .shadow(
                        elevation = 6.dp,
                        shape = CircleShape,
                        ambientColor = Color(0x181E1715),
                        spotColor = Color(0x181E1715),
                    )
                    .clip(CircleShape)
                    .clickable(onClick = onToggleZoom),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    ZoomExpandIcon(
                        zoomed = isZoomed2x,
                        color = if (isZoomed2x) Color.White else Color(0xFF1E1715),
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.6.dp,
                    )
                    Text(
                        text = if (isZoomed2x) "2×" else "1×",
                        style = PixlooTabularNumberStyle.copy(fontSize = 12.sp),
                        color = if (isZoomed2x) Color.White else Color(0xFF1E1715),
                    )
                }
            }
        }

        Text(
            text = "Drag frame to align",
            fontFamily = PixlooFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFFA6968F),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
