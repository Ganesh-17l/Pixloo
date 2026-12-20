package com.framewall.app.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val manifest: UpdateManifest) : UpdateCheckResult
    data class UpToDate(val currentVersionCode: Int, val latestVersionCode: Int) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(
        val progressPercent: Int,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : DownloadState

    data class ReadyToInstall(val apkFile: File) : DownloadState
    data class Error(val message: String) : DownloadState
}

sealed interface InstallLaunchResult {
    data object Launched : InstallLaunchResult
    data class PermissionRequired(val settingsIntent: Intent) : InstallLaunchResult
    data class Error(val message: String) : InstallLaunchResult
}

/**
 * Lightweight HTTP OTA self-updater supporting GitHub raw/releases manifests and
 * local Wi-Fi development servers via `HttpURLConnection` and `FileProvider`.
 */
class AppUpdateManager(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext: Context = context.applicationContext

    suspend fun checkForUpdate(
        manifestUrl: String,
        currentVersionCode: Int,
    ): UpdateCheckResult = withContext(ioDispatcher) {
        val trimmedUrl = manifestUrl.trim()
        if (trimmedUrl.isEmpty()) {
            return@withContext UpdateCheckResult.Error("Enter an update manifest URL first.")
        }

        var connection: HttpURLConnection? = null
        try {
            val url = URL(trimmedUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("Server returned HTTP $code")
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = UpdateManifestParser.parse(body).getOrElse { error ->
                return@withContext UpdateCheckResult.Error(
                    error.message ?: "Failed to parse update manifest",
                )
            }

            val resolvedApkUrl = resolveApkUrl(trimmedUrl, parsed.apkUrl)
            val resolvedManifest = parsed.copy(apkUrl = resolvedApkUrl)

            if (UpdateManifestParser.isUpdateAvailable(resolvedManifest, currentVersionCode)) {
                UpdateCheckResult.UpdateAvailable(resolvedManifest)
            } else {
                UpdateCheckResult.UpToDate(
                    currentVersionCode = currentVersionCode,
                    latestVersionCode = resolvedManifest.versionCode,
                )
            }
        } catch (e: IOException) {
            UpdateCheckResult.Error(e.message ?: "Network error while checking for updates")
        } catch (e: IllegalArgumentException) {
            UpdateCheckResult.Error(e.message ?: "Invalid manifest URL")
        } finally {
            connection?.disconnect()
        }
    }

    fun downloadApk(
        apkUrl: String,
        expectedSha256: String?,
    ): Flow<DownloadState> = flow {
        val trimmedUrl = apkUrl.trim()
        if (trimmedUrl.isEmpty()) {
            emit(DownloadState.Error("Invalid APK URL"))
            return@flow
        }

        val updatesDir = File(appContext.cacheDir, UPDATES_DIR_NAME)
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            emit(DownloadState.Error("Failed to prepare cache updates directory"))
            return@flow
        }

        val tempFile = File(updatesDir, "$APK_FILE_NAME.tmp")
        val targetFile = File(updatesDir, APK_FILE_NAME)
        var connection: HttpURLConnection? = null

        try {
            emit(DownloadState.Downloading(progressPercent = 0, bytesDownloaded = 0L, totalBytes = -1L))

            val url = URL(trimmedUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = DOWNLOAD_READ_TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                emit(DownloadState.Error("Download failed with HTTP $code"))
                return@flow
            }

            val totalBytes = connection.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastEmittedPercent = -1

            connection.inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read

                        val percent = if (totalBytes > 0L) {
                            ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            0
                        }
                        if (percent != lastEmittedPercent || totalBytes <= 0L) {
                            lastEmittedPercent = percent
                            emit(
                                DownloadState.Downloading(
                                    progressPercent = percent,
                                    bytesDownloaded = downloaded,
                                    totalBytes = totalBytes,
                                ),
                            )
                        }
                    }
                    output.flush()
                }
            }

            val actualSha256 = UpdateManifestParser.bytesToHex(digest.digest())
            if (!UpdateManifestParser.verifySha256(actualSha256, expectedSha256)) {
                tempFile.delete()
                emit(DownloadState.Error("SHA-256 checksum mismatch for downloaded APK"))
                return@flow
            }

            Files.move(
                tempFile.toPath(),
                targetFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
            emit(DownloadState.ReadyToInstall(targetFile))
        } catch (e: IOException) {
            tempFile.delete()
            emit(DownloadState.Error(e.message ?: "Network error while downloading APK"))
        } catch (e: IllegalArgumentException) {
            tempFile.delete()
            emit(DownloadState.Error(e.message ?: "Invalid APK download URL"))
        } finally {
            connection?.disconnect()
        }
    }.flowOn(ioDispatcher)

    fun launchInstall(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists() || !apkFile.isFile) {
            return InstallLaunchResult.Error("Downloaded APK file not found")
        }

        if (!context.packageManager.canRequestPackageInstalls()) {
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return InstallLaunchResult.PermissionRequired(permissionIntent)
        }

        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.Launched
        } catch (e: Exception) {
            InstallLaunchResult.Error(e.message ?: "Unable to launch package installer")
        }
    }

    private fun resolveApkUrl(manifestUrl: String, apkUrl: String): String =
        runCatching { URI(manifestUrl).resolve(apkUrl).toString() }.getOrDefault(apkUrl)

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val DOWNLOAD_READ_TIMEOUT_MS = 30_000
        const val UPDATES_DIR_NAME = "updates"
        const val APK_FILE_NAME = "pixloo-update.apk"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
