package com.framewall.app.ui.crop

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.data.media.ThumbnailLoader
import com.framewall.app.ui.components.PixlooGradientCta
import com.framewall.app.ui.components.PixlooHairlineSlider
import com.framewall.app.ui.components.PixlooTonalPill
import com.framewall.app.ui.icons.RotateLeftIcon
import com.framewall.app.ui.icons.RotateRightIcon
import com.framewall.app.ui.icons.TrashBinIcon
import com.framewall.app.ui.icons.UndoResetIcon
import com.framewall.app.ui.theme.PixlooTabularNumberStyle
import com.framewall.app.ui.theme.PixlooTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Interactive full-screen Crop & Rotate Studio locked strictly to [widgetAspectRatio].
 * Renders the bitmap via native Canvas Matrix (`translate -> rotate -> uniform scale -> drawBitmap`)
 * with 30% dimmed surround and 100% sharp crop cutout, mathematically preventing any aspect stretching.
 */
@Composable
fun PhotoCropDialog(
    initialItems: List<FramePhotoItem>,
    isBatchMode: Boolean,
    widgetAspectRatio: Float,
    thumbnailLoader: ThumbnailLoader,
    onDismiss: () -> Unit,
    onComplete: (List<FramePhotoItem>) -> Unit,
    onDeletePhoto: ((FramePhotoItem) -> Unit)? = null,
) {
    if (initialItems.isEmpty()) {
        onDismiss()
        return
    }

    val colors = PixlooTheme.colors
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val safeAspectRatio = widgetAspectRatio.coerceIn(0.45f, 2.2f)

    var currentIndex by remember(initialItems) { mutableIntStateOf(0) }
    val workingItems = remember(initialItems) { initialItems.toMutableList() }
    val previewCache = remember(initialItems) { mutableStateMapOf<String, Bitmap?>() }

    val activeItem = workingItems[currentIndex.coerceIn(0, workingItems.lastIndex)]
    var loadedBitmap by remember(activeItem.uri) { mutableStateOf(previewCache[activeItem.uri]) }
    var isLoadingBitmap by remember(activeItem.uri) { mutableStateOf(loadedBitmap == null) }

    LaunchedEffect(activeItem.uri) {
        val cached = previewCache[activeItem.uri]
        if (cached != null) {
            loadedBitmap = cached
            isLoadingBitmap = false
        } else {
            isLoadingBitmap = true
            val decoded = thumbnailLoader.loadUncroppedPreview(activeItem.uri)
            previewCache[activeItem.uri] = decoded
            loadedBitmap = decoded
            isLoadingBitmap = false
        }
    }

    var viewportSizePx by remember { mutableStateOf(Size.Zero) }
    var frameRect by remember { mutableStateOf(Rect.Zero) }
    var logicalRotation by remember(activeItem.uri) {
        mutableIntStateOf(FramePhotoItem.normalizeRotationDegrees(activeItem.rotationDegrees))
    }
    var visualRotationDegrees by remember(activeItem.uri) {
        mutableFloatStateOf(FramePhotoItem.normalizeRotationDegrees(activeItem.rotationDegrees).toFloat())
    }
    var transformState by remember(activeItem.uri) { mutableStateOf(CropTransformState()) }
    var hasModifiedCropOrZoom by remember(activeItem.uri) { mutableStateOf(false) }
    var resetToDefaultCrop by remember(activeItem.uri) { mutableStateOf(false) }
    var isInteracting by remember { mutableStateOf(false) }

    val dimPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = 77 // ~0.30f surround dim outside crop window
        }
    }
    val sharpPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = 255
        }
    }

    LaunchedEffect(activeItem.uri, loadedBitmap, viewportSizePx, safeAspectRatio) {
        val bmp = loadedBitmap ?: return@LaunchedEffect
        if (viewportSizePx.width <= 0f || viewportSizePx.height <= 0f) return@LaunchedEffect

        val insetPx = with(density) { 28.dp.toPx() }
        val availW = (viewportSizePx.width - insetPx * 2f).coerceAtLeast(64f)
        val availH = (viewportSizePx.height - insetPx * 2f).coerceAtLeast(64f)
        val fitScale = min(availW / safeAspectRatio, availH / 1f)
        val fW = safeAspectRatio * fitScale
        val fH = 1f * fitScale
        val fLeft = (viewportSizePx.width - fW) * 0.5f
        val fTop = (viewportSizePx.height - fH) * 0.5f
        frameRect = Rect(fLeft, fTop, fLeft + fW, fTop + fH)

        val initRot = FramePhotoItem.normalizeRotationDegrees(activeItem.rotationDegrees)
        logicalRotation = initRot
        visualRotationDegrees = initRot.toFloat()

        transformState = CropViewportMath.fromNormalizedCropRect(
            crop = activeItem.customCrop,
            fallbackAnchor = activeItem.cropAnchor,
            srcWidth = bmp.width,
            srcHeight = bmp.height,
            rotationDegrees = initRot,
            viewportWidth = fW,
            viewportHeight = fH,
        )
        hasModifiedCropOrZoom = false
        resetToDefaultCrop = false
    }

    val animatedRotation by animateFloatAsState(
        targetValue = visualRotationDegrees,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "CropRotateSpring",
    )

    val gridAlpha by animateFloatAsState(
        targetValue = if (isInteracting) 0.90f else 0.0f,
        animationSpec = tween(durationMillis = 180),
        label = "CropGridFade",
    )

    fun saveCurrentIntoWorkingCopy() {
        val bmp = loadedBitmap
        val cropToSave = when {
            resetToDefaultCrop && !hasModifiedCropOrZoom -> null
            hasModifiedCropOrZoom && bmp != null && frameRect.width > 0f && frameRect.height > 0f -> {
                CropViewportMath.toNormalizedCropRect(
                    srcWidth = bmp.width,
                    srcHeight = bmp.height,
                    rotationDegrees = logicalRotation,
                    viewportWidth = frameRect.width,
                    viewportHeight = frameRect.height,
                    userZoom = transformState.userZoom,
                    panX = transformState.panX,
                    panY = transformState.panY,
                )
            }
            else -> activeItem.customCrop
        }
        workingItems[currentIndex] = activeItem.copy(
            customCrop = cropToSave,
            rotationDegrees = logicalRotation,
        )
    }

    fun applyQuarterTurn(clockwise: Boolean) {
        val bmp = loadedBitmap ?: return
        if (frameRect.width <= 0f || frameRect.height <= 0f) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val delta = if (clockwise) 90 else -90
        val nextRot = FramePhotoItem.normalizeRotationDegrees(logicalRotation + delta)
        logicalRotation = nextRot
        visualRotationDegrees += delta.toFloat()

        transformState = CropViewportMath.rotateAndClampTransform(
            current = transformState,
            clockwise = clockwise,
            srcWidth = bmp.width,
            srcHeight = bmp.height,
            nextRotationDegrees = nextRot,
            viewportWidth = frameRect.width,
            viewportHeight = frameRect.height,
        )
        if (activeItem.customCrop != null ||
            transformState.userZoom > 1.001f ||
            abs(transformState.panX) > 0.5f ||
            abs(transformState.panY) > 0.5f
        ) {
            hasModifiedCropOrZoom = true
            resetToDefaultCrop = false
        }
    }

    fun resetAllTransforms() {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val remainder = ((visualRotationDegrees % 360f) + 360f) % 360f
        val shortestDelta = if (remainder > 180f) 360f - remainder else -remainder
        visualRotationDegrees += shortestDelta
        logicalRotation = 0
        transformState = CropTransformState(
            userZoom = CropTransformState.MIN_ZOOM,
            panX = 0f,
            panY = 0f,
        )
        hasModifiedCropOrZoom = false
        resetToDefaultCrop = true
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.canvas,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Warm Porcelain Studio Header
                Surface(
                    color = colors.surfaceElevated,
                    tonalElevation = 0.dp,
                ) {
                    Column(modifier = Modifier.statusBarsPadding()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "Cancel",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.inkSecondary,
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Frame Photo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.inkPrimary,
                                )
                                if (isBatchMode) {
                                    Surface(
                                        color = colors.softHighlight,
                                        shape = CircleShape,
                                    ) {
                                        Text(
                                            text = "${currentIndex + 1} of ${workingItems.size}",
                                            style = PixlooTabularNumberStyle,
                                            color = colors.coralEnd,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.surfaceRoseMist,
                                    border = BorderStroke(1.dp, colors.hairlineBorder),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(enabled = loadedBitmap != null) { resetAllTransforms() },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        UndoResetIcon(
                                            color = colors.inkPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "Reset",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.inkPrimary,
                                        )
                                    }
                                }

                                if (!isBatchMode && onDeletePhoto != null) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.softHighlight,
                                        border = BorderStroke(1.dp, colors.coralAccent.copy(alpha = 0.30f)),
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onDeletePhoto(activeItem)
                                            },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            TrashBinIcon(
                                                color = colors.coralEnd,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = colors.hairlineBorder)
                    }
                }

                // Native Uniform-Matrix Crop & Rotate Viewport
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Color(0xFF1A1412))
                        .clipToBounds(),
                    contentAlignment = Alignment.Center,
                ) {
                    val vW = constraints.maxWidth.toFloat()
                    val vH = constraints.maxHeight.toFloat()
                    LaunchedEffect(vW, vH) {
                        viewportSizePx = Size(vW, vH)
                    }

                    val bmp = loadedBitmap
                    if (isLoadingBitmap) {
                        CircularProgressIndicator(color = colors.coralStart)
                    } else if (bmp == null) {
                        Text(
                            text = "Could not load photo preview",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    } else {
                        val metrics = remember(
                            bmp.width,
                            bmp.height,
                            logicalRotation,
                            frameRect,
                            transformState.userZoom,
                            transformState.panX,
                            transformState.panY,
                        ) {
                            CropViewportMath.computeMetrics(
                                srcWidth = bmp.width,
                                srcHeight = bmp.height,
                                rotationDegrees = logicalRotation,
                                viewportWidth = frameRect.width.coerceAtLeast(1f),
                                viewportHeight = frameRect.height.coerceAtLeast(1f),
                                userZoom = transformState.userZoom,
                                panX = transformState.panX,
                                panY = transformState.panY,
                            )
                        }

                        val animatedBaseCover by animateFloatAsState(
                            targetValue = metrics.baseCoverScale,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            label = "CropUniformCoverScale",
                        )

                        // Uniform totalScale across BOTH X and Y mathematically prevents stretching!
                        val totalScale = animatedBaseCover *
                            transformState.userZoom.coerceIn(CropTransformState.MIN_ZOOM, CropTransformState.MAX_ZOOM)

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .pointerInput(activeItem.uri, bmp, frameRect, logicalRotation) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        isInteracting = true
                                        try {
                                            do {
                                                val event = awaitPointerEvent()
                                                val zoomChange = event.calculateZoom()
                                                val pan = event.calculatePan()
                                                val centroid = event.calculateCentroid(useCurrent = false)
                                                if (centroid != Offset.Unspecified &&
                                                    (zoomChange != 1f || pan != Offset.Zero)
                                                ) {
                                                    val cRelX = centroid.x - frameRect.center.x
                                                    val cRelY = centroid.y - frameRect.center.y
                                                    transformState = CropViewportMath.applyGesture(
                                                        current = transformState,
                                                        centroidRelX = cRelX,
                                                        centroidRelY = cRelY,
                                                        panDeltaX = pan.x,
                                                        panDeltaY = pan.y,
                                                        zoomChange = zoomChange,
                                                        srcWidth = bmp.width,
                                                        srcHeight = bmp.height,
                                                        rotationDegrees = logicalRotation,
                                                        viewportWidth = frameRect.width,
                                                        viewportHeight = frameRect.height,
                                                    )
                                                    hasModifiedCropOrZoom = true
                                                    resetToDefaultCrop = false
                                                }
                                                event.changes.forEach { change ->
                                                    if (change.positionChanged()) {
                                                        change.consume()
                                                    }
                                                }
                                            } while (event.changes.any { it.pressed })
                                        } finally {
                                            isInteracting = false
                                        }
                                    }
                                },
                        ) {
                            if (frameRect.width <= 0f || frameRect.height <= 0f) return@Canvas
                            val vpCenterX = frameRect.center.x
                            val vpCenterY = frameRect.center.y

                            drawIntoCanvas { composeCanvas ->
                                val nc = composeCanvas.nativeCanvas

                                // Pass 1: Surrounding uncropped area rendered at 30% alpha (zero distortion)
                                nc.save()
                                nc.translate(vpCenterX + metrics.clampedPanX, vpCenterY + metrics.clampedPanY)
                                nc.rotate(animatedRotation)
                                nc.scale(totalScale, totalScale)
                                nc.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, dimPaint)
                                nc.restore()

                                // Pass 2: Active crop window clipped to widgetAspectRatio rendered 100% sharp
                                nc.save()
                                nc.clipRect(frameRect.left, frameRect.top, frameRect.right, frameRect.bottom)
                                nc.translate(vpCenterX + metrics.clampedPanX, vpCenterY + metrics.clampedPanY)
                                nc.rotate(animatedRotation)
                                nc.scale(totalScale, totalScale)
                                nc.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, sharpPaint)
                                nc.restore()
                            }

                            // Subtle fade-in rule-of-thirds gridlines during drag/pinch
                            if (gridAlpha > 0.01f) {
                                val gridColor = Color.White.copy(alpha = gridAlpha * 0.58f)
                                val thirdW = frameRect.width / 3f
                                val thirdH = frameRect.height / 3f
                                val gridStroke = 1.dp.toPx()
                                for (i in 1..2) {
                                    val x = frameRect.left + thirdW * i
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(x, frameRect.top),
                                        end = Offset(x, frameRect.bottom),
                                        strokeWidth = gridStroke,
                                    )
                                    val y = frameRect.top + thirdH * i
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(frameRect.left, y),
                                        end = Offset(frameRect.right, y),
                                        strokeWidth = gridStroke,
                                    )
                                }
                            }

                            // Crisp frame rim
                            drawRect(
                                color = Color.White.copy(alpha = 0.85f),
                                topLeft = frameRect.topLeft,
                                size = frameRect.size,
                                style = Stroke(width = 1.5.dp.toPx()),
                            )

                            // White L-bracket handles inside crop corners
                            val handleLen = 22.dp.toPx()
                            val handleStroke = 3.2.dp.toPx()
                            val l = frameRect.left
                            val t = frameRect.top
                            val r = frameRect.right
                            val b = frameRect.bottom

                            fun corner(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float) {
                                drawLine(Color.White, Offset(ax, ay), Offset(bx, by), handleStroke, StrokeCap.Round)
                                drawLine(Color.White, Offset(bx, by), Offset(cx, cy), handleStroke, StrokeCap.Round)
                            }

                            corner(l, t + handleLen, l, t, l + handleLen, t)
                            corner(r - handleLen, t, r, t, r, t + handleLen)
                            corner(l, b - handleLen, l, b, l + handleLen, b)
                            corner(r - handleLen, b, r, b, r, b - handleLen)
                        }
                    }
                }

                // Bottom Rotation + Custom Pill Zoom + Coral Gradient CTA Tray
                Surface(
                    color = colors.surfaceElevated,
                    tonalElevation = 0.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HorizontalDivider(thickness = 1.dp, color = colors.hairlineBorder)

                        // Rotate -90° / Angle / Rotate +90° bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RotateActionPill(
                                label = "Rotate -90°",
                                icon = {
                                    RotateLeftIcon(
                                        color = colors.inkPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                enabled = loadedBitmap != null,
                                onClick = { applyQuarterTurn(clockwise = false) },
                                modifier = Modifier.weight(1f),
                            )

                            Surface(
                                shape = CircleShape,
                                color = if (logicalRotation != 0) colors.softHighlight else colors.surfaceRoseMist,
                                border = BorderStroke(
                                    1.dp,
                                    if (logicalRotation != 0) colors.coralAccent.copy(alpha = 0.35f) else colors.hairlineBorder,
                                ),
                            ) {
                                Text(
                                    text = "${logicalRotation}°",
                                    style = PixlooTabularNumberStyle,
                                    fontWeight = FontWeight.Bold,
                                    color = if (logicalRotation != 0) colors.coralEnd else colors.inkPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }

                            RotateActionPill(
                                label = "Rotate +90°",
                                icon = {
                                    RotateRightIcon(
                                        color = colors.inkPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                enabled = loadedBitmap != null,
                                onClick = { applyQuarterTurn(clockwise = true) },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // Sleek Hairline Zoom Slider
                        PixlooHairlineSlider(
                            label = "Zoom & Frame",
                            valueLabel = String.format(Locale.US, "%.1f×", transformState.userZoom),
                            value = transformState.userZoom,
                            valueRange = CropTransformState.MIN_ZOOM..CropTransformState.MAX_ZOOM,
                            detentValue = CropTransformState.MIN_ZOOM,
                            leftCaption = "1×",
                            rightCaption = "4×",
                            enabled = loadedBitmap != null,
                            onValueChange = { newZoom ->
                                val bmp = loadedBitmap ?: return@PixlooHairlineSlider
                                if (frameRect.width <= 0f || frameRect.height <= 0f) return@PixlooHairlineSlider
                                val safeOld = transformState.userZoom.coerceAtLeast(1f)
                                val zoomFactor = newZoom / safeOld
                                transformState = CropViewportMath.applyGesture(
                                    current = transformState,
                                    centroidRelX = 0f,
                                    centroidRelY = 0f,
                                    panDeltaX = 0f,
                                    panDeltaY = 0f,
                                    zoomChange = zoomFactor,
                                    srcWidth = bmp.width,
                                    srcHeight = bmp.height,
                                    rotationDegrees = logicalRotation,
                                    viewportWidth = frameRect.width,
                                    viewportHeight = frameRect.height,
                                )
                                hasModifiedCropOrZoom = true
                                resetToDefaultCrop = false
                            },
                        )

                        // Bottom Primary CTA Bar
                        val isLastInQueue = currentIndex >= workingItems.lastIndex
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isBatchMode) {
                                PixlooTonalPill(
                                    text = "Auto-Fit All",
                                    onClick = {
                                        saveCurrentIntoWorkingCopy()
                                        onComplete(workingItems.toList())
                                    },
                                    containerColor = colors.surfaceRoseMist,
                                    contentColor = colors.inkPrimary,
                                )
                            }

                            PixlooGradientCta(
                                text = when {
                                    isBatchMode && !isLastInQueue -> "Next"
                                    isBatchMode -> "Done Framing"
                                    else -> "Save Frame"
                                },
                                enabled = loadedBitmap != null,
                                onClick = {
                                    saveCurrentIntoWorkingCopy()
                                    if (isLastInQueue) {
                                        onComplete(workingItems.toList())
                                    } else {
                                        currentIndex += 1
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RotateActionPill(
    label: String,
    icon: @Composable () -> Unit,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PixlooTheme.colors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceRoseMist,
        border = BorderStroke(1.dp, colors.hairlineBorder),
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            icon()
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.inkPrimary,
            )
        }
    }
}
