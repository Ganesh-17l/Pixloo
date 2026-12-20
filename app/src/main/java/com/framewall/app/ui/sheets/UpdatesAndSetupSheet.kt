package com.framewall.app.ui.sheets

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.framewall.app.BuildConfig
import com.framewall.app.R
import com.framewall.app.data.updater.DownloadState
import com.framewall.app.data.updater.UpdateManifest
import com.framewall.app.ui.components.PixlooGradientCta
import com.framewall.app.ui.components.PixlooStudioCard
import com.framewall.app.ui.components.PixlooTonalPill
import com.framewall.app.ui.icons.SparkleBadgeIcon
import com.framewall.app.ui.theme.PixlooTabularNumberStyle
import com.framewall.app.ui.theme.PixlooTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesAndSetupSheet(
    manifestUrlInput: String,
    onManifestUrlChange: (String) -> Unit,
    isCheckingUpdate: Boolean,
    availableManifest: UpdateManifest?,
    downloadState: DownloadState,
    updateStatusMessage: String?,
    onCheckForUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = PixlooTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val appIconBitmap = remember(context) {
        runCatching {
            ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
                ?.toBitmap(128, 128)
                ?.asImageBitmap()
        }.getOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.canvas,
        contentColor = colors.inkPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // App Version Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (appIconBitmap != null) {
                    Image(
                        bitmap = appIconBitmap,
                        contentDescription = "Pixloo icon",
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(15.dp)),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Pixloo v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.inkPrimary,
                        )
                        SparkleBadgeIcon(
                            color = colors.coralEnd,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = "Build ${BuildConfig.VERSION_CODE} • Light Studio & OTA Updates",
                        style = PixlooTabularNumberStyle,
                        color = colors.inkSecondary,
                    )
                }
            }

            // Live OTA Update Card
            PixlooStudioCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Live App Updates",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                    )

                    OutlinedTextField(
                        value = manifestUrlInput,
                        onValueChange = onManifestUrlChange,
                        label = { Text("Update manifest URL (version.json)") },
                        placeholder = { Text("http://YOUR_PC_IP:8080/version.json") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.coralEnd,
                            unfocusedBorderColor = colors.hairlineBorder,
                            focusedLabelColor = colors.coralEnd,
                            unfocusedLabelColor = colors.inkSecondary,
                            cursorColor = colors.coralEnd,
                            focusedContainerColor = colors.canvas.copy(alpha = 0.55f),
                            unfocusedContainerColor = colors.canvas.copy(alpha = 0.55f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val checkEnabled = !isCheckingUpdate && downloadState !is DownloadState.Downloading
                        Surface(
                            shape = CircleShape,
                            color = colors.surfaceRoseMist,
                            border = BorderStroke(1.dp, colors.hairlineBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(CircleShape)
                                .clickable(enabled = checkEnabled, onClick = onCheckForUpdate),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (isCheckingUpdate) "Checking…" else "Check Update",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (checkEnabled) colors.inkPrimary else colors.inkSecondary,
                                )
                            }
                        }

                        val readyApk = (downloadState as? DownloadState.ReadyToInstall)?.apkFile
                        val canInstall = (availableManifest != null || readyApk != null) &&
                            downloadState !is DownloadState.Downloading

                        PixlooGradientCta(
                            text = "Install Update",
                            enabled = canInstall,
                            onClick = onInstallUpdate,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                        )
                    }

                    when (downloadState) {
                        is DownloadState.Downloading -> {
                            val targetProgress = if (downloadState.totalBytes > 0L) {
                                (downloadState.progressPercent / 100f).coerceIn(0f, 1f)
                            } else {
                                0.35f
                            }
                            val animatedProgress by animateFloatAsState(
                                targetValue = targetProgress,
                                animationSpec = tween(180),
                                label = "OtaDownloadProgress",
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceRoseMist),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(animatedProgress.coerceIn(0.08f, 1f))
                                        .fillMaxHeight()
                                        .background(colors.coralGradient),
                                )
                            }
                            Text(
                                text = if (downloadState.totalBytes > 0L) {
                                    "Downloading… ${downloadState.progressPercent}%"
                                } else {
                                    "Downloading… ${downloadState.bytesDownloaded / 1024} KB"
                                },
                                style = PixlooTabularNumberStyle,
                                color = colors.inkSecondary,
                            )
                        }

                        is DownloadState.ReadyToInstall -> {
                            Text(
                                text = "APK verified: ${downloadState.apkFile.name}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.appliedContent,
                            )
                        }

                        else -> Unit
                    }

                    updateStatusMessage?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }

            // Xiaomi / Redmi MIUI & HyperOS Reliability Helper
            PixlooStudioCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Xiaomi / Redmi Reliability Setup",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                    )
                    Text(
                        text = "Prevent MIUI or HyperOS from pausing live wallpaper transitions after long sleep.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                    )

                    HorizontalDivider(color = colors.hairlineBorder)

                    ReliabilityHelperRow(
                        stepTitle = "1. Battery Optimization → No Restrictions",
                        actionLabel = "Open Battery",
                        onClick = { openBatterySettings(context) },
                    )

                    ReliabilityHelperRow(
                        stepTitle = "2. Enable Background Autostart",
                        actionLabel = "Open Autostart",
                        onClick = { openMiuiAutostart(context) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ReliabilityHelperRow(
    stepTitle: String,
    actionLabel: String,
    onClick: () -> Unit,
) {
    val colors = PixlooTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stepTitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        )
        PixlooTonalPill(
            text = actionLabel,
            onClick = onClick,
        )
    }
}

private fun openBatterySettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching {
        context.startActivity(appDetailsIntent)
    }.onFailure {
        runCatching { context.startActivity(batteryIntent) }
    }
}

private fun openMiuiAutostart(context: Context) {
    val miuiIntent = Intent().apply {
        component = ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity",
        )
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallbackAppDetails = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    runCatching {
        context.startActivity(miuiIntent)
    }.onFailure {
        runCatching { context.startActivity(fallbackAppDetails) }
    }
}
