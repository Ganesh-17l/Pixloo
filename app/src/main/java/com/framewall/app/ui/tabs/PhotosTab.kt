package com.framewall.app.ui.tabs

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.data.media.ThumbnailLoader
import com.framewall.app.data.media.UriAccessManager
import com.framewall.app.ui.components.PixlooStudioCard
import com.framewall.app.ui.components.PixlooTonalPill
import com.framewall.app.ui.crop.PhotoCropDialog
import com.framewall.app.ui.icons.CheckDrawIcon
import com.framewall.app.ui.icons.CloseCrossIcon
import com.framewall.app.ui.icons.CropRotateIcon
import com.framewall.app.ui.icons.PlusAddIcon
import com.framewall.app.ui.state.PhotosDraft
import com.framewall.app.ui.theme.PixlooTabularNumberStyle
import com.framewall.app.ui.theme.PixlooTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Editorial Light Studio Gallery tab with compact Home Wallpaper hero banner,
 * clean Loop Gallery header, and spotless 3-column cropped/rotated tiles.
 */
@Composable
fun PhotosTab(
    draft: PhotosDraft,
    onDraftChange: (PhotosDraft) -> Unit,
    widgetAspectRatio: Float,
    thumbnailLoader: ThumbnailLoader,
    uriAccessManager: UriAccessManager,
    modifier: Modifier = Modifier,
) {
    val colors = PixlooTheme.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var pendingBatchCropQueue by remember { mutableStateOf<List<FramePhotoItem>?>(null) }
    var editingSingleItem by remember { mutableStateOf<FramePhotoItem?>(null) }

    val backgroundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val durableUri = uriAccessManager.persistReadAccess(uri.toString())
            onDraftChange(draft.copy(backgroundWallpaperUri = durableUri))
        }
    }

    val photosPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val existingSet = draft.photos.asSequence().map { it.uri }.toSet()
            val addedItems = uris
                .map { uri -> uriAccessManager.persistReadAccess(uri.toString()) }
                .filter { it.isNotBlank() && it !in existingSet }
                .distinct()
                .map { durableUri -> FramePhotoItem(uri = durableUri, enabled = true) }

            if (addedItems.isNotEmpty()) {
                pendingBatchCropQueue = addedItems
            }
        }
    }

    val safeAspect = widgetAspectRatio.coerceIn(0.45f, 2.2f)
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier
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
            },
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp,
            bottom = 132.dp + navBottomPadding,
        ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "bg_card", span = { GridItemSpan(3) }) {
            StaggeredItemContainer(index = 0, densityPx = density.density) {
                HeroBackgroundBannerCard(
                    backgroundUri = draft.backgroundWallpaperUri,
                    thumbnailLoader = thumbnailLoader,
                    onChangeClick = {
                        backgroundPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onClearClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDraftChange(draft.copy(backgroundWallpaperUri = null))
                    },
                )
            }
        }

        item(key = "photos_header", span = { GridItemSpan(3) }) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Loop Gallery",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.inkPrimary,
                    )
                    Surface(
                        color = colors.softHighlight,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.coralAccent.copy(alpha = 0.20f)),
                    ) {
                        Text(
                            text = "${draft.activeCount} active",
                            style = PixlooTabularNumberStyle,
                            color = colors.coralEnd,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))

                    // Compact gradient "+ Add" pill button
                    val addInteraction = remember { MutableInteractionSource() }
                    val addPressed by addInteraction.collectIsPressedAsState()
                    val addScale by animateFloatAsState(
                        targetValue = if (addPressed) 0.95f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "AddButtonScale",
                    )
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = addScale
                                scaleY = addScale
                            }
                            .shadow(
                                elevation = 8.dp,
                                shape = CircleShape,
                                ambientColor = colors.shadowAmbient,
                                spotColor = colors.shadowSpot,
                            )
                            .clip(CircleShape)
                            .background(colors.coralGradient)
                            .clickable(
                                interactionSource = addInteraction,
                                indication = null,
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                photosPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp),
                        ) {
                            PlusAddIcon(color = Color.White, modifier = Modifier.size(13.dp))
                            Text(
                                text = "Add",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }

                if (draft.photos.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Select all",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.coralEnd,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDraftChange(draft.setAllEnabled(true))
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.mutedSand,
                        )
                        Text(
                            text = "Deselect all",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDraftChange(draft.setAllEnabled(false))
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (draft.photos.isEmpty()) {
            item(key = "empty_photos", span = { GridItemSpan(3) }) {
                StaggeredItemContainer(index = 1, densityPx = density.density) {
                    PixlooStudioCard(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Curate your loop gallery",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                            )
                            Text(
                                text = "Add your favorite portraits or memories to cycle softly inside your frame.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            PixlooTonalPill(
                                text = "Add Photos",
                                leadingIcon = {
                                    PlusAddIcon(
                                        color = colors.coralEnd,
                                        modifier = Modifier.size(13.dp),
                                    )
                                },
                                onClick = {
                                    photosPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = draft.photos,
                key = { _, item -> item.uri },
            ) { index, item ->
                StaggeredItemContainer(
                    index = (index + 1).coerceAtMost(8),
                    densityPx = density.density,
                    modifier = Modifier.animateItem(),
                ) {
                    EditorialGalleryTile(
                        item = item,
                        widgetAspectRatio = safeAspect,
                        thumbnailLoader = thumbnailLoader,
                        onToggleSelected = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDraftChange(draft.togglePhotoEnabled(item.uri))
                        },
                        onCropRotateClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            editingSingleItem = item
                        },
                    )
                }
            }
        }
    }

    val batchQueue = pendingBatchCropQueue
    if (batchQueue != null && batchQueue.isNotEmpty()) {
        PhotoCropDialog(
            initialItems = batchQueue,
            isBatchMode = true,
            widgetAspectRatio = safeAspect,
            thumbnailLoader = thumbnailLoader,
            onDismiss = { pendingBatchCropQueue = null },
            onComplete = { croppedItems ->
                val existingSet = draft.photos.asSequence().map { it.uri }.toSet()
                val uniqueNew = croppedItems.filter { it.uri !in existingSet }
                if (uniqueNew.isNotEmpty()) {
                    onDraftChange(draft.copy(photos = draft.photos + uniqueNew))
                }
                pendingBatchCropQueue = null
            },
        )
    }

    val editTarget = editingSingleItem
    if (editTarget != null) {
        PhotoCropDialog(
            initialItems = listOf(editTarget),
            isBatchMode = false,
            widgetAspectRatio = safeAspect,
            thumbnailLoader = thumbnailLoader,
            onDismiss = { editingSingleItem = null },
            onComplete = { updatedList ->
                val updated = updatedList.firstOrNull()
                if (updated != null) {
                    onDraftChange(
                        draft.updatePhotoTransform(
                            uri = editTarget.uri,
                            customCrop = updated.customCrop,
                            rotationDegrees = updated.rotationDegrees,
                        ),
                    )
                }
                editingSingleItem = null
            },
            onDeletePhoto = { target ->
                onDraftChange(draft.removePhoto(target.uri))
                editingSingleItem = null
            },
        )
    }
}

@Composable
private fun HeroBackgroundBannerCard(
    backgroundUri: String?,
    thumbnailLoader: ThumbnailLoader,
    onChangeClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    val colors = PixlooTheme.colors
    val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = backgroundUri) {
        value = backgroundUri?.let {
            thumbnailLoader.loadPreviewBitmap(it, targetWidth = 144, targetHeight = 312)
        }
    }
    val hasBitmap = previewBitmap?.let { !it.isRecycled } == true
    val imageAlpha by animateFloatAsState(
        targetValue = if (hasBitmap) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "HeroBgFade",
    )

    val shimmerTransition = rememberInfiniteTransition(label = "HeroBgWarmShimmer")
    val shimmerAlpha by shimmerTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "HeroShimmerPulse",
    )

    PixlooStudioCard(
        shape = RoundedCornerShape(20.dp),
        elevation = 8.dp,
        borderColor = Color(0xFFF3E8E1),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .aspectRatio(6f / 13f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colors.softHighlight.copy(alpha = if (hasBitmap) 1f else shimmerAlpha),
                                colors.surfaceRoseMist.copy(alpha = if (hasBitmap) 1f else shimmerAlpha),
                            ),
                        ),
                    )
                    .border(1.dp, colors.hairlineBorder, RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBitmap
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Home wallpaper preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(imageAlpha),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = "Home Wallpaper",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary,
                )
                Surface(
                    color = if (backgroundUri != null) colors.softHighlight else colors.surfaceRoseMist,
                    shape = CircleShape,
                ) {
                    Text(
                        text = if (backgroundUri != null) "Custom backdrop" else "Studio default",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (backgroundUri != null) colors.coralEnd else colors.inkSecondary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixlooTonalPill(
                    text = "Change",
                    onClick = onChangeClick,
                )
                AnimatedVisibility(visible = backgroundUri != null) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceRoseMist,
                        border = BorderStroke(1.dp, colors.hairlineBorder),
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClearClick),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CloseCrossIcon(
                                color = colors.inkSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialGalleryTile(
    item: FramePhotoItem,
    widgetAspectRatio: Float,
    thumbnailLoader: ThumbnailLoader,
    onToggleSelected: () -> Unit,
    onCropRotateClick: () -> Unit,
) {
    val colors = PixlooTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val tileScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "TileBounceScale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (item.enabled) 1f else 0.42f,
        animationSpec = tween(durationMillis = 200),
        label = "TileEnableAlpha",
    )
    val saturation by animateFloatAsState(
        targetValue = if (item.enabled) 1f else 0.18f,
        animationSpec = tween(durationMillis = 200),
        label = "TileSaturation",
    )

    val thumbnail by produceState<Bitmap?>(
        initialValue = null,
        key1 = item.uri,
        key2 = item.customCrop,
        key3 = item.rotationDegrees,
    ) {
        value = thumbnailLoader.loadThumbnail(
            uri = item.uri,
            cropAnchor = item.cropAnchor,
            sizePx = 240,
            customCrop = item.customCrop,
            rotationDegrees = item.rotationDegrees,
        )
    }

    val isThumbReady = thumbnail?.let { !it.isRecycled } == true
    val thumbFadeAlpha by animateFloatAsState(
        targetValue = if (isThumbReady) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "TileThumbFade",
    )

    val shimmerTransition = rememberInfiniteTransition(label = "TileWarmShimmer")
    val shimmerAlpha by shimmerTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "TileShimmerPulse",
    )

    val colorMatrix = remember { ColorMatrix() }
    colorMatrix.setToSaturation(saturation)

    val tileShape = RoundedCornerShape(16.dp)
    val borderMod = if (item.enabled) {
        Modifier.border(
            width = 2.dp,
            brush = colors.coralGradient,
            shape = tileShape,
        )
    } else {
        Modifier.border(
            width = 1.dp,
            color = colors.hairlineBorder,
            shape = tileShape,
        )
    }

    val hasCustomEdits = item.customCrop != null || item.rotationDegrees != 0

    Box(
        modifier = Modifier
            .aspectRatio(widgetAspectRatio)
            .graphicsLayer {
                scaleX = tileScale
                scaleY = tileScale
            }
            .then(
                if (item.enabled) {
                    Modifier.shadow(
                        elevation = 8.dp,
                        shape = tileShape,
                        ambientColor = colors.shadowAmbient,
                        spotColor = colors.shadowSpot,
                    )
                } else {
                    Modifier
                },
            )
            .clip(tileShape)
            .background(colors.surfaceRoseMist.copy(alpha = if (isThumbReady) 1f else shimmerAlpha))
            .then(borderMod)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggleSelected,
            ),
    ) {
        val bmp = thumbnail
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Loop gallery photo",
                contentScale = ContentScale.Crop,
                colorFilter = ColorFilter.colorMatrix(colorMatrix),
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(contentAlpha * thumbFadeAlpha),
            )
        }

        // Top-right animated stroke-draw checkmark circle (or subtle unselected ring)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(7.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    brush = if (item.enabled) {
                        colors.coralGradient
                    } else {
                        Brush.linearGradient(listOf(Color(0x401E1715), Color(0x401E1715)))
                    },
                )
                .border(
                    width = 1.4.dp,
                    color = Color.White.copy(alpha = if (item.enabled) 0.92f else 0.72f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CheckDrawIcon(
                visible = item.enabled,
                color = Color.White,
                modifier = Modifier.size(13.dp),
                strokeWidth = 2.dp,
            )
        }

        // Single frosted-white 28dp Crop & Rotate icon pill tucked bottom-right
        Surface(
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.88f),
            border = BorderStroke(
                width = if (hasCustomEdits) 1.5.dp else 1.dp,
                color = if (hasCustomEdits) colors.coralEnd else colors.hairlineBorder,
            ),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(7.dp)
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onCropRotateClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                CropRotateIcon(
                    color = if (hasCustomEdits) colors.coralEnd else colors.inkPrimary,
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.85.dp,
                )
            }
        }
    }
}

@Composable
private fun StaggeredItemContainer(
    index: Int,
    densityPx: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (index > 0) delay(index * 35L)
        revealed = true
    }
    val progress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "TileStagger",
    )
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 14f * densityPx
        },
    ) {
        content()
    }
}
