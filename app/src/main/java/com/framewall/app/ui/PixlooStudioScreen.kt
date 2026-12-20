package com.framewall.app.ui

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.framewall.app.BuildConfig
import com.framewall.app.R
import com.framewall.app.core.geometry.FrameGeometryCalculator
import com.framewall.app.core.model.FrameSettings
import com.framewall.app.data.media.AndroidUriAccessManager
import com.framewall.app.data.media.ThumbnailLoader
import com.framewall.app.data.media.migrateFragileUris
import com.framewall.app.data.settings.SettingsRepository
import com.framewall.app.data.updater.AppUpdateManager
import com.framewall.app.data.updater.DownloadState
import com.framewall.app.data.updater.InstallLaunchResult
import com.framewall.app.data.updater.UpdateCheckResult
import com.framewall.app.data.updater.UpdateManifest
import com.framewall.app.engine.PixlooWallpaperService
import com.framewall.app.ui.components.PixlooFloatingApplyPill
import com.framewall.app.ui.components.PixlooFloatingNavDock
import com.framewall.app.ui.icons.SettingsGearIcon
import com.framewall.app.ui.icons.WallpaperApplyIcon
import com.framewall.app.ui.theme.PixlooFontFamily
import com.framewall.app.ui.sheets.UpdatesAndSetupSheet
import com.framewall.app.ui.state.FrameFitDraft
import com.framewall.app.ui.state.MotionDraft
import com.framewall.app.ui.state.PhotosDraft
import com.framewall.app.ui.tabs.FrameFitTab
import com.framewall.app.ui.tabs.MotionTab
import com.framewall.app.ui.tabs.PhotosTab
import com.framewall.app.ui.theme.PixlooPorcelainBackdrop
import com.framewall.app.ui.theme.PixlooTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class StudioTab(val label: String) {
    PHOTOS("Photos"),
    FRAME_FIT("Frame Fit"),
    MOTION("Motion"),
}

@Composable
fun PixlooStudioScreen(
    sharedThumbnailLoader: ThumbnailLoader? = null,
    onContentReady: () -> Unit = {},
    onHydratedPreviewUris: (List<String>) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = PixlooTheme.colors

    val settingsRepository = remember(context) { SettingsRepository(context) }
    val uriAccessManager = remember(context) { AndroidUriAccessManager(context) }
    val ownedThumbnailLoader = sharedThumbnailLoader == null
    val thumbnailLoader = remember(context, sharedThumbnailLoader) {
        sharedThumbnailLoader ?: ThumbnailLoader(context)
    }
    val appUpdateManager = remember(context) { AppUpdateManager(context) }

    if (ownedThumbnailLoader) {
        DisposableEffect(thumbnailLoader) {
            onDispose { thumbnailLoader.clear() }
        }
    }

    LaunchedEffect(settingsRepository, uriAccessManager) {
        migrateFragileUris(settingsRepository, uriAccessManager)
    }

    val settingsState: FrameSettings? by settingsRepository.settingsFlow.collectAsState(initial = null)

    var hasHydratedInitialSettings by remember { mutableStateOf(false) }
    var lastSyncedSettings by remember { mutableStateOf(FrameSettings()) }
    var photosDraft by remember { mutableStateOf(PhotosDraft()) }
    var frameFitDraft by remember { mutableStateOf(FrameFitDraft()) }
    var motionDraft by remember { mutableStateOf(MotionDraft()) }

    LaunchedEffect(settingsState) {
        val hydrated = settingsState ?: return@LaunchedEffect
        val previewUris = hydrated.activePhotos.take(2).map { it.uri }
        onHydratedPreviewUris(previewUris)
        if (!hasHydratedInitialSettings) {
            hasHydratedInitialSettings = true
            lastSyncedSettings = hydrated
            photosDraft = PhotosDraft.fromSettings(hydrated)
            frameFitDraft = FrameFitDraft.fromSettings(hydrated)
            motionDraft = MotionDraft.fromSettings(hydrated)
            Log.d("PixlooStudio", "settings_hydrated photos=${hydrated.photos.size} active=${hydrated.activePhotos.size}")
        } else {
            if (!photosDraft.hasPendingChanges(lastSyncedSettings)) {
                photosDraft = PhotosDraft.fromSettings(hydrated)
            }
            if (!frameFitDraft.hasPendingChanges(lastSyncedSettings)) {
                frameFitDraft = FrameFitDraft.fromSettings(hydrated)
            }
            if (!motionDraft.hasPendingChanges(lastSyncedSettings)) {
                motionDraft = MotionDraft.fromSettings(hydrated)
            }
            lastSyncedSettings = hydrated
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(StudioTab.PHOTOS) }
    var showUpdatesSheet by rememberSaveable { mutableStateOf(false) }

    var manifestUrlInput by rememberSaveable { mutableStateOf("") }
    var hasInitializedManifestUrl by rememberSaveable { mutableStateOf(false) }
    var hasAutoCheckedUpdates by rememberSaveable { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var availableManifest by remember { mutableStateOf<UpdateManifest?>(null) }
    var downloadState by remember { mutableStateOf<DownloadState>(DownloadState.Idle) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }

    val loadedSettings = settingsState
    LaunchedEffect(loadedSettings?.updateManifestUrl) {
        val manifestUrl = loadedSettings?.updateManifestUrl.orEmpty()
        if (!hasInitializedManifestUrl && manifestUrl.isNotEmpty()) {
            manifestUrlInput = manifestUrl
            hasInitializedManifestUrl = true
        }
        if (!hasAutoCheckedUpdates && manifestUrl.isNotEmpty()) {
            hasAutoCheckedUpdates = true
            val result = appUpdateManager.checkForUpdate(
                manifestUrl = manifestUrl,
                currentVersionCode = BuildConfig.VERSION_CODE,
            )
            if (result is UpdateCheckResult.UpdateAvailable) {
                availableManifest = result.manifest
                updateStatusMessage = buildString {
                    append("Update ready: v${result.manifest.versionName} (${result.manifest.versionCode})")
                    result.manifest.changelog.takeIf { it.isNotBlank() }?.let { append(" — $it") }
                }
            }
        }
    }

    if (loadedSettings == null || !hasHydratedInitialSettings) {
        PixlooPorcelainBackdrop { }
        return
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        onContentReady()
    }

    val widgetAspectRatio = remember(context, frameFitDraft.widthDeltaPx, frameFitDraft.heightDeltaPx) {
        val metrics = context.resources.displayMetrics
        val w = minOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(360)
        val h = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(780)
        FrameGeometryCalculator.calculate(
            surfaceWidth = w,
            surfaceHeight = h,
            widthDeltaPx = frameFitDraft.widthDeltaPx,
            heightDeltaPx = frameFitDraft.heightDeltaPx,
        ).aspectRatio
    }

    val activeApplyLabel = when (selectedTab) {
        StudioTab.PHOTOS -> "Apply Photos"
        StudioTab.FRAME_FIT -> "Apply Fit"
        StudioTab.MOTION -> "Apply Motion"
    }

    val activeHasPendingChanges = when (selectedTab) {
        StudioTab.PHOTOS -> photosDraft.hasPendingChanges(loadedSettings)
        StudioTab.FRAME_FIT -> frameFitDraft.hasPendingChanges(loadedSettings)
        StudioTab.MOTION -> motionDraft.hasPendingChanges(loadedSettings)
    }

    val slideDistancePx = with(LocalDensity.current) { 18.dp.toPx().roundToInt() }

    PixlooPorcelainBackdrop {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                StudioTopHeader(
                    hasUpdateAvailable = availableManifest != null,
                    onSetWallpaperClick = { launchLiveWallpaperPicker(context) },
                    onSettingsClick = { showUpdatesSheet = true },
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val enterSlide = slideInHorizontally(animationSpec = tween(240)) {
                                if (forward) slideDistancePx else -slideDistancePx
                            } + fadeIn(animationSpec = tween(240))
                            val exitSlide = slideOutHorizontally(animationSpec = tween(180)) {
                                if (forward) -slideDistancePx else slideDistancePx
                            } + fadeOut(animationSpec = tween(180))
                            enterSlide togetherWith exitSlide
                        },
                        label = "StudioTabContentTransition",
                        modifier = Modifier.fillMaxSize(),
                    ) { tab ->
                        when (tab) {
                            StudioTab.PHOTOS -> PhotosTab(
                                draft = photosDraft,
                                onDraftChange = { photosDraft = it },
                                widgetAspectRatio = widgetAspectRatio,
                                thumbnailLoader = thumbnailLoader,
                                uriAccessManager = uriAccessManager,
                            )

                            StudioTab.FRAME_FIT -> FrameFitTab(
                                settings = loadedSettings,
                                draft = frameFitDraft,
                                onDraftChange = { frameFitDraft = it },
                                thumbnailLoader = thumbnailLoader,
                            )

                            StudioTab.MOTION -> MotionTab(
                                settings = loadedSettings,
                                draft = motionDraft,
                                onDraftChange = { motionDraft = it },
                                thumbnailLoader = thumbnailLoader,
                                isActive = selectedTab == StudioTab.MOTION && !showUpdatesSheet,
                            )
                        }
                    }
                }
            }

            // Floating Apply Pill (centered 10dp above dock) + Floating Frosted Capsule Nav Dock
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PixlooFloatingApplyPill(
                    applyLabel = activeApplyLabel,
                    hasPendingChanges = activeHasPendingChanges,
                    onApply = {
                        when (selectedTab) {
                            StudioTab.PHOTOS -> {
                                val snapshot = photosDraft.normalized()
                                lastSyncedSettings = lastSyncedSettings.copy(
                                    backgroundWallpaperUri = snapshot.backgroundWallpaperUri,
                                    photos = snapshot.photos,
                                    shuffleEnabled = false,
                                    autoLoopPaused = false,
                                )
                                scope.launch {
                                    settingsRepository.applyPhotosSection(
                                        backgroundWallpaperUri = snapshot.backgroundWallpaperUri,
                                        photos = snapshot.photos,
                                    )
                                    val referencedUris = buildSet {
                                        snapshot.backgroundWallpaperUri?.let { add(it) }
                                        snapshot.photos.forEach { add(it.uri) }
                                    }
                                    uriAccessManager.cleanupOrphanedFiles(referencedUris)
                                }
                            }

                            StudioTab.FRAME_FIT -> {
                                val clean = frameFitDraft.clamped()
                                lastSyncedSettings = lastSyncedSettings.copy(
                                    offsetXpx = clean.offsetXpx,
                                    offsetYpx = clean.offsetYpx,
                                    widthDeltaPx = clean.widthDeltaPx,
                                    heightDeltaPx = clean.heightDeltaPx,
                                    cornerRadiusDp = clean.cornerRadiusDp,
                                    showSubtleBorder = clean.showSubtleBorder,
                                    showSoftShadow = clean.showSoftShadow,
                                )
                                scope.launch {
                                    settingsRepository.applyFrameFitSection(
                                        offsetXpx = clean.offsetXpx,
                                        offsetYpx = clean.offsetYpx,
                                        widthDeltaPx = clean.widthDeltaPx,
                                        heightDeltaPx = clean.heightDeltaPx,
                                        cornerRadiusDp = clean.cornerRadiusDp,
                                        showSubtleBorder = clean.showSubtleBorder,
                                        showSoftShadow = clean.showSoftShadow,
                                    )
                                }
                            }

                            StudioTab.MOTION -> {
                                val clean = motionDraft.clamped()
                                lastSyncedSettings = lastSyncedSettings.copy(
                                    transitionPreset = clean.transitionPreset,
                                    transitionDurationMs = clean.transitionDurationMs,
                                    intervalSeconds = clean.intervalSeconds,
                                    kenBurnsEnabled = clean.kenBurnsEnabled,
                                    tapToSkipEnabled = clean.tapToSkipEnabled,
                                )
                                scope.launch {
                                    settingsRepository.applyMotionSection(
                                        transitionPreset = clean.transitionPreset,
                                        transitionDurationMs = clean.transitionDurationMs,
                                        intervalSeconds = clean.intervalSeconds,
                                        kenBurnsEnabled = clean.kenBurnsEnabled,
                                        tapToSkipEnabled = clean.tapToSkipEnabled,
                                    )
                                }
                            }
                        }
                    },
                    onReset = {
                        when (selectedTab) {
                            StudioTab.PHOTOS -> photosDraft = PhotosDraft.fromSettings(loadedSettings)
                            StudioTab.FRAME_FIT -> frameFitDraft = FrameFitDraft.fromSettings(loadedSettings)
                            StudioTab.MOTION -> motionDraft = MotionDraft.fromSettings(loadedSettings)
                        }
                    },
                    modifier = Modifier.padding(bottom = 10.dp),
                )

                PixlooFloatingNavDock(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                )
            }
        }
    }

    if (showUpdatesSheet) {
        UpdatesAndSetupSheet(
            manifestUrlInput = manifestUrlInput,
            onManifestUrlChange = { manifestUrlInput = it },
            isCheckingUpdate = isCheckingUpdate,
            availableManifest = availableManifest,
            downloadState = downloadState,
            updateStatusMessage = updateStatusMessage,
            onCheckForUpdate = {
                hasInitializedManifestUrl = true
                scope.launch {
                    isCheckingUpdate = true
                    updateStatusMessage = "Checking for update…"
                    settingsRepository.updateManifestUrl(manifestUrlInput)
                    when (
                        val result = appUpdateManager.checkForUpdate(
                            manifestUrl = manifestUrlInput,
                            currentVersionCode = BuildConfig.VERSION_CODE,
                        )
                    ) {
                        is UpdateCheckResult.UpdateAvailable -> {
                            availableManifest = result.manifest
                            downloadState = DownloadState.Idle
                            val notes = result.manifest.changelog.takeIf { it.isNotBlank() }
                            updateStatusMessage = buildString {
                                append("Update ready: v${result.manifest.versionName} (${result.manifest.versionCode})")
                                if (notes != null) append(" — $notes")
                            }
                        }

                        is UpdateCheckResult.UpToDate -> {
                            availableManifest = null
                            downloadState = DownloadState.Idle
                            updateStatusMessage =
                                "Up to date (v${BuildConfig.VERSION_NAME}, build ${result.currentVersionCode})."
                        }

                        is UpdateCheckResult.Error -> {
                            availableManifest = null
                            updateStatusMessage = "Check failed: ${result.message}"
                        }
                    }
                    isCheckingUpdate = false
                }
            },
            onInstallUpdate = {
                val readyApk = (downloadState as? DownloadState.ReadyToInstall)?.apkFile
                if (readyApk != null) {
                    handleInstallLaunch(
                        context = context,
                        result = appUpdateManager.launchInstall(context, readyApk),
                        onStatus = { updateStatusMessage = it },
                    )
                    return@UpdatesAndSetupSheet
                }
                val manifest = availableManifest ?: return@UpdatesAndSetupSheet
                scope.launch {
                    appUpdateManager.downloadApk(
                        apkUrl = manifest.apkUrl,
                        expectedSha256 = manifest.sha256,
                    ).collect { state ->
                        downloadState = state
                        when (state) {
                            is DownloadState.ReadyToInstall -> {
                                handleInstallLaunch(
                                    context = context,
                                    result = appUpdateManager.launchInstall(context, state.apkFile),
                                    onStatus = { updateStatusMessage = it },
                                )
                            }

                            is DownloadState.Error -> {
                                updateStatusMessage = "Download failed: ${state.message}"
                            }

                            else -> Unit
                        }
                    }
                }
            },
            onDismiss = { showUpdatesSheet = false },
        )
    }
}

@Composable
private fun StudioTopHeader(
    hasUpdateAvailable: Boolean,
    onSetWallpaperClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    val context = LocalContext.current
    val colors = PixlooTheme.colors
    val haptics = LocalHapticFeedback.current
    val headerShadow = Color(0x141E1715)

    val iconBitmap = remember(context) {
        runCatching {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                ?.toBitmap(96, 96)
                ?.asImageBitmap()
        }.getOrNull()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = "Pixloo",
                    modifier = Modifier
                        .size(32.dp)
                        .shadow(
                            elevation = 4.dp,
                            shape = RoundedCornerShape(9.dp),
                            ambientColor = headerShadow,
                            spotColor = headerShadow,
                        )
                        .clip(RoundedCornerShape(9.dp)),
                )
            }
            Text(
                text = "Pixloo",
                fontFamily = PixlooFontFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                color = Color(0xFF1E1715),
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFECE0D8)),
                modifier = Modifier
                    .height(36.dp)
                    .shadow(
                        elevation = 5.dp,
                        shape = CircleShape,
                        ambientColor = headerShadow,
                        spotColor = headerShadow,
                    )
                    .clip(CircleShape)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSetWallpaperClick()
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WallpaperApplyIcon(
                        color = colors.coralEnd,
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 1.5.dp,
                    )
                    Text(
                        text = "Set Wallpaper",
                        fontFamily = PixlooFontFamily,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF231B1A),
                        maxLines = 1,
                    )
                }
            }

            Box {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFFECE0D8)),
                    modifier = Modifier
                        .size(36.dp)
                        .shadow(
                            elevation = 5.dp,
                            shape = CircleShape,
                            ambientColor = headerShadow,
                            spotColor = headerShadow,
                        )
                        .clip(CircleShape)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSettingsClick()
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        SettingsGearIcon(
                            color = Color(0xFF4A3E3B),
                            modifier = Modifier.size(17.dp),
                            accentFill = Color.Transparent,
                            strokeWidth = 1.6.dp,
                        )
                    }
                }

                if (hasUpdateAvailable) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-1).dp, y = 1.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(colors.coralEnd)
                            .border(1.5.dp, colors.canvas, CircleShape),
                    )
                }
            }
        }
    }
}

private fun launchLiveWallpaperPicker(context: Context) {
    val directIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
        putExtra(
            WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
            ComponentName(context, PixlooWallpaperService::class.java),
        )
    }
    try {
        context.startActivity(directIntent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
    }
}

private fun handleInstallLaunch(
    context: Context,
    result: InstallLaunchResult,
    onStatus: (String) -> Unit,
) {
    when (result) {
        is InstallLaunchResult.Launched -> onStatus("Installer launched.")
        is InstallLaunchResult.PermissionRequired -> {
            context.startActivity(result.settingsIntent)
            onStatus("Allow 'Install unknown apps' for Pixloo, then tap Install Update again.")
        }

        is InstallLaunchResult.Error -> onStatus("Install error: ${result.message}")
    }
}
