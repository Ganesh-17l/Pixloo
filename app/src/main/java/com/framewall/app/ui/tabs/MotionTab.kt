package com.framewall.app.ui.tabs

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.framewall.app.core.geometry.FrameGeometrySpec
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.core.model.TransitionPreset
import com.framewall.app.data.media.ThumbnailLoader
import com.framewall.app.engine.animation.KenBurnsMotionCalculator
import com.framewall.app.engine.animation.KenBurnsTransform
import com.framewall.app.engine.animation.TransitionDrawState
import com.framewall.app.engine.animation.TransitionDrawerRegistry
import com.framewall.app.ui.components.PixlooHairlineSlider
import com.framewall.app.ui.components.PixlooMiniSwitch
import com.framewall.app.ui.components.PixlooSegmentOption
import com.framewall.app.ui.components.PixlooSegmentedPill
import com.framewall.app.ui.icons.AnimatedPresetGlyph
import com.framewall.app.ui.icons.SparkleBadgeIcon
import com.framewall.app.ui.state.MotionDraft
import com.framewall.app.ui.theme.PixlooTheme
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pinned Live GPU/AGSL Stage (41%) + Independently Scrollable Porcelain White Tray (59%)
 * featuring live AnimatedPresetGlyphs cards, PixlooSegmentedPill, PixlooHairlineSlider, and PixlooMiniSwitch.
 */
@Composable
fun MotionTab(
    settings: FrameSettings,
    draft: MotionDraft,
    onDraftChange: (MotionDraft) -> Unit,
    thumbnailLoader: ThumbnailLoader,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
) {
    val colors = PixlooTheme.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current

    var isLifecycleResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val isMotionActive = isActive && isLifecycleResumed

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
        label = "MotionTrayStagger",
    )

    val stagePair = rememberStageSampleBitmaps()
    val activePhotos = settings.activePhotos
    val firstPhoto = activePhotos.getOrNull(0)
    val secondPhoto = activePhotos.getOrNull(1)

    val loadedA by produceState<Bitmap?>(
        initialValue = null,
        key1 = firstPhoto?.uri,
        key2 = firstPhoto?.customCrop,
        key3 = firstPhoto?.rotationDegrees,
    ) {
        value = firstPhoto?.let {
            thumbnailLoader.loadPreviewBitmap(
                uri = it.uri,
                targetWidth = 440,
                targetHeight = 430,
                cropAnchor = it.cropAnchor,
                customCrop = it.customCrop,
                rotationDegrees = it.rotationDegrees,
            )
        }
    }
    val loadedB by produceState<Bitmap?>(
        initialValue = null,
        key1 = secondPhoto?.uri,
        key2 = secondPhoto?.customCrop,
        key3 = secondPhoto?.rotationDegrees,
    ) {
        value = secondPhoto?.let {
            thumbnailLoader.loadPreviewBitmap(
                uri = it.uri,
                targetWidth = 440,
                targetHeight = 430,
                cropAnchor = it.cropAnchor,
                customCrop = it.customCrop,
                rotationDegrees = it.rotationDegrees,
            )
        }
    }

    val bitmapA = loadedA?.takeIf { !it.isRecycled } ?: stagePair.first
    val bitmapB = loadedB?.takeIf { !it.isRecycled } ?: stagePair.second

    val drawerRegistry = remember { TransitionDrawerRegistry() }
    val drawState = remember { TransitionDrawState() }

    DisposableEffect(drawerRegistry) {
        onDispose { drawerRegistry.resetAll() }
    }

    var currentSlot by remember { mutableIntStateOf(0) }
    var isStageTransitioning by remember { mutableStateOf(false) }
    var transitionProgress by remember { mutableFloatStateOf(0f) }
    var transitionStartMs by remember { mutableLongStateOf(0L) }
    var idleCycleStartMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var kenBurnsProgress by remember { mutableFloatStateOf(0f) }
    var tapOriginX by remember { mutableFloatStateOf(0.5f) }
    var tapOriginY by remember { mutableFloatStateOf(0.5f) }

    fun replayPreview(originX: Float = 0.5f, originY: Float = 0.5f) {
        val now = SystemClock.elapsedRealtime()
        tapOriginX = originX.coerceIn(0.06f, 0.94f)
        tapOriginY = originY.coerceIn(0.06f, 0.94f)
        isStageTransitioning = true
        transitionProgress = 0f
        transitionStartMs = now
    }

    LaunchedEffect(
        isMotionActive,
        draft.transitionPreset,
        draft.transitionDurationMs,
        draft.kenBurnsEnabled,
    ) {
        if (!isMotionActive) {
            isStageTransitioning = false
            transitionProgress = 0f
            return@LaunchedEffect
        }
        idleCycleStartMs = SystemClock.elapsedRealtime()
        while (true) {
            withFrameNanos {
                val now = SystemClock.elapsedRealtime()
                if (draft.kenBurnsEnabled) {
                    val kbElapsed = (now - idleCycleStartMs).coerceAtLeast(0L)
                    val kbCycle = (kbElapsed % 7_000L).toFloat() / 3_500f
                    kenBurnsProgress = if (kbCycle <= 1f) kbCycle else 2f - kbCycle
                } else {
                    kenBurnsProgress = 0f
                }

                if (isStageTransitioning) {
                    val duration = draft.transitionDurationMs.coerceAtLeast(1)
                    val progress = ((now - transitionStartMs).toFloat() / duration.toFloat())
                        .coerceIn(0f, 1f)
                    transitionProgress = progress
                    if (progress >= 1f) {
                        isStageTransitioning = false
                        transitionProgress = 0f
                        currentSlot = 1 - currentSlot
                        idleCycleStartMs = now
                    }
                } else if (now - idleCycleStartMs >= 2_800L) {
                    replayPreview(0.5f, 0.5f)
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Pinned Top Live GPU Stage (41%)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.41f)
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier
                        .aspectRatio(
                            ratio = FrameGeometrySpec.TARGET_ASPECT_RATIO,
                            matchHeightConstraintsFirst = true,
                        )
                        .shadow(
                            elevation = 14.dp,
                            shape = RoundedCornerShape(24.dp),
                            ambientColor = colors.shadowAmbient,
                            spotColor = colors.shadowSpot,
                        ),
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(2.dp, Color.White),
                    color = colors.surfaceRoseMist,
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val ox = (offset.x / size.width.toFloat()).coerceIn(0.06f, 0.94f)
                                    val oy = (offset.y / size.height.toFloat()).coerceIn(0.06f, 0.94f)
                                    replayPreview(ox, oy)
                                }
                            },
                    ) {
                        val frameW = size.width
                        val frameH = size.height
                        if (frameW <= 1f || frameH <= 1f) return@Canvas

                        val outBmp = if (currentSlot == 0) bitmapA else bitmapB
                        val inBmp = if (currentSlot == 0) bitmapB else bitmapA
                        val drawer = drawerRegistry.drawerFor(draft.transitionPreset)

                        val currentTransform = if (draft.kenBurnsEnabled) {
                            KenBurnsMotionCalculator.computeTransform(
                                photoIndex = currentSlot,
                                progress = kenBurnsProgress,
                                enabled = true,
                                bitmapWidth = outBmp.width,
                                bitmapHeight = outBmp.height,
                                frameWidth = frameW.roundToInt(),
                                frameHeight = frameH.roundToInt(),
                            )
                        } else {
                            KenBurnsTransform.IDENTITY
                        }

                        drawIntoCanvas { composeCanvas ->
                            val nativeCanvas = composeCanvas.nativeCanvas
                            val saveCount = nativeCanvas.save()
                            nativeCanvas.clipRect(0f, 0f, frameW, frameH)
                            if (isStageTransitioning) {
                                drawState.update(
                                    frameWidth = frameW,
                                    frameHeight = frameH,
                                    currentBitmap = outBmp,
                                    nextBitmap = inBmp,
                                    rawProgress = transitionProgress,
                                    currentKenBurns = currentTransform,
                                    nextKenBurns = KenBurnsTransform.IDENTITY,
                                    originNormX = tapOriginX,
                                    originNormY = tapOriginY,
                                    density = density,
                                )
                                drawer.drawTransition(nativeCanvas, drawState)
                            } else {
                                drawer.drawIdle(
                                    canvas = nativeCanvas,
                                    frameWidth = frameW,
                                    frameHeight = frameH,
                                    currentBitmap = outBmp,
                                    currentTransform = currentTransform,
                                )
                            }
                            nativeCanvas.restoreToCount(saveCount)
                        }
                    }
                }
            }

            Surface(
                color = colors.surfaceElevated,
                shape = CircleShape,
                border = BorderStroke(1.dp, colors.hairlineBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SparkleBadgeIcon(
                        color = colors.coralEnd,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Tap preview to test transition",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkSecondary,
                    )
                }
            }
        }

        // Bottom Independently Scrollable Porcelain White Tray (59%) — NO Double-Boxing
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.59f)
                .shadow(
                    elevation = 14.dp,
                    shape = sheetShape,
                    ambientColor = Color(0x141E1715),
                    spotColor = Color(0x141E1715),
                )
                .graphicsLayer {
                    alpha = trayEnterProgress
                    translationY = (1f - trayEnterProgress) * 16f * density
                },
            color = colors.surfaceElevated,
            shape = sheetShape,
            border = BorderStroke(1.dp, Color(0xFFF2E7E1)),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 32.dp, height = 3.5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE8DDD7)),
                )

                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val fadeHeightPx = 14.dp.toPx()
                            if (size.height > fadeHeightPx && fadeHeightPx > 0f) {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        1f to Color.Black,
                                        startY = 0f,
                                        endY = fadeHeightPx,
                                    ),
                                    size = Size(size.width, fadeHeightPx),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 132.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // 2x3 Live Animated Preset Grid directly on clean white studio tray
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Transition Presets",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary,
                        )

                        val rows = TransitionPreset.entries.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rows.forEach { rowPresets ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    rowPresets.forEach { preset ->
                                        ExpressivePresetCard(
                                            preset = preset,
                                            selected = draft.transitionPreset == preset,
                                            animating = isMotionActive,
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onDraftChange(draft.copy(transitionPreset = preset))
                                                replayPreview(0.5f, 0.5f)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFF3EAE4))

                    // Interval Selector
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Interval",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.inkPrimary,
                        )
                        PixlooSegmentedPill(
                            options = listOf(
                                PixlooSegmentOption(10, "10s"),
                                PixlooSegmentOption(30, "30s"),
                                PixlooSegmentOption(60, "1m"),
                                PixlooSegmentOption(300, "5m"),
                                PixlooSegmentOption(900, "15m"),
                                PixlooSegmentOption(1800, "30m"),
                            ),
                            selectedValue = draft.intervalSeconds,
                            height = 40.dp,
                            onSelect = { sec ->
                                onDraftChange(draft.copy(intervalSeconds = sec))
                            },
                        )
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFF3EAE4))

                    // Sleek Hairline Transition Speed Slider
                    PixlooHairlineSlider(
                        label = "Transition Speed",
                        valueLabel = String.format(
                            Locale.US,
                            "%.1fs",
                            draft.transitionDurationMs / 1000f,
                        ),
                        value = draft.transitionDurationMs.toFloat().coerceIn(450f, 1600f),
                        valueRange = 450f..1600f,
                        leftCaption = "Fast",
                        rightCaption = "Cinematic",
                        onValueChange = { ms ->
                            onDraftChange(draft.copy(transitionDurationMs = ms.roundToInt()))
                        },
                    )

                    HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFF3EAE4))

                    // Toggle Rows separated by 0.5dp #F3EAE4 hairline divider
                    Column {
                        MotionToggleRow(
                            title = "Gentle Zoom Motion",
                            subtitle = "Slow cinematic breathing movement",
                            checked = draft.kenBurnsEnabled,
                            onCheckedChange = {
                                onDraftChange(draft.copy(kenBurnsEnabled = it))
                            },
                        )

                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = Color(0xFFF3EAE4),
                            modifier = Modifier.padding(vertical = 12.dp),
                        )

                        MotionToggleRow(
                            title = "Tap Frame to Skip",
                            subtitle = "Single tap on home screen advances photo",
                            checked = draft.tapToSkipEnabled,
                            onCheckedChange = {
                                onDraftChange(draft.copy(tapToSkipEnabled = it))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressivePresetCard(
    preset: TransitionPreset,
    selected: Boolean,
    animating: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PixlooTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "PresetCardScale",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) colors.softHighlight else colors.surfaceElevated,
        animationSpec = tween(200),
        label = "PresetTileBg",
    )
    val glyphColor by animateColorAsState(
        targetValue = if (selected) colors.coralEnd else colors.inkSecondary,
        animationSpec = tween(200),
        label = "PresetGlyphColor",
    )

    val cardShape = RoundedCornerShape(18.dp)
    val borderMod = if (selected) {
        Modifier.border(1.8.dp, colors.coralGradient, cardShape)
    } else {
        Modifier.border(1.dp, colors.hairlineBorder, cardShape)
    }

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .shadow(
                elevation = if (selected) 9.dp else 4.dp,
                shape = cardShape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot,
            )
            .clip(cardShape)
            .then(borderMod)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = cardShape,
        color = containerColor,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedPresetGlyph(
                preset = preset,
                selected = selected,
                color = glyphColor,
                modifier = Modifier.size(36.dp),
                animating = selected && animating,
            )
            Text(
                text = friendlyPresetName(preset),
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) colors.coralEnd else colors.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MotionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = PixlooTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.inkPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        PixlooMiniSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun rememberStageSampleBitmaps(): Pair<Bitmap, Bitmap> = remember {
    fun buildArt(topColor: Int, bottomColor: Int, glowColor: Int): Bitmap {
        val w = 360
        val h = 352
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            intArrayOf(topColor, bottomColor),
            null,
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        paint.color = glowColor
        c.drawCircle(w * 0.7f, h * 0.34f, w * 0.24f, paint)
        return bmp
    }

    buildArt(
        topColor = AndroidColor.rgb(255, 163, 128),
        bottomColor = AndroidColor.rgb(220, 92, 59),
        glowColor = AndroidColor.argb(95, 255, 245, 232),
    ) to buildArt(
        topColor = AndroidColor.rgb(66, 56, 72),
        bottomColor = AndroidColor.rgb(184, 108, 92),
        glowColor = AndroidColor.argb(90, 247, 160, 114),
    )
}

private fun friendlyPresetName(preset: TransitionPreset): String = when (preset) {
    TransitionPreset.SILK_CROSSFADE -> "Silk Fade"
    TransitionPreset.PARALLAX_GLIDE -> "Parallax"
    TransitionPreset.CARD_FLIP_3D -> "3D Flip"
    TransitionPreset.ORGANIC_DISSOLVE -> "Dissolve"
    TransitionPreset.LIQUID_GLASS_RIPPLE -> "Liquid"
    TransitionPreset.SOFT_BLUR_MORPH -> "Soft Blur"
}
