package com.framewall.app.data.media

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Ensures selected media URIs remain readable across process restarts and cleans up
 * any internal fallback copies that are no longer referenced by user settings.
 */
interface UriAccessManager {
    suspend fun persistReadAccess(uriString: String): String
    suspend fun cleanupOrphanedFiles(activeUris: Set<String>)
}

/**
 * Persists SAF URI read grants and automatically copies fragile Photo Picker URIs or
 * non-persisted grants (common on MIUI/HyperOS) atomically into app-private storage at
 * `filesDir/framewall_media/<sha256>.img`.
 */
class AndroidUriAccessManager(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : UriAccessManager {

    private val appContext: Context = context.applicationContext
    private val mediaDir: File
        get() = File(appContext.filesDir, UriFragilityClassifier.MEDIA_DIR_NAME)

    override suspend fun persistReadAccess(uriString: String): String {
        if (uriString.isBlank()) return uriString

        val uri = Uri.parse(uriString)
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val file = File(path)
                val insideMediaDir = withContext(ioDispatcher) {
                    runCatching {
                        file.canonicalFile.parentFile == mediaDir.canonicalFile &&
                            file.exists() &&
                            file.isFile &&
                            file.length() > 0L
                    }.getOrDefault(false)
                }
                if (insideMediaDir) {
                    return uriString
                }
            }
        }

        // Android Photo Picker grants (`content://media/picker/...`, `picker_get_content`, etc.)
        // expire after backgrounding, process kills, or reboots on MIUI/HyperOS; copy them immediately.
        if (UriFragilityClassifier.isFragilePickerUri(uriString)) {
            return copyToInternalMedia(uriString, uri)
        }

        val persistableAttempted = try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            true
        } catch (_: SecurityException) {
            false
        } catch (_: UnsupportedOperationException) {
            false
        }

        val verifiedPersisted = persistableAttempted &&
            runCatching {
                appContext.contentResolver.persistedUriPermissions.any { perm ->
                    perm.uri == uri && perm.isReadPermission
                }
            }.getOrDefault(false)

        if (verifiedPersisted) {
            return uriString
        }

        return copyToInternalMedia(uriString, uri)
    }

    override suspend fun cleanupOrphanedFiles(activeUris: Set<String>) {
        withContext(ioDispatcher) {
            val dir = mediaDir
            if (!dir.exists() || !dir.isDirectory) return@withContext

            val activeFiles = activeUris
                .asSequence()
                .mapNotNull { raw ->
                    val parsed = Uri.parse(raw)
                    if (parsed.scheme == ContentResolver.SCHEME_FILE && !parsed.path.isNullOrBlank()) {
                        runCatching { File(parsed.path!!).canonicalFile }.getOrNull()
                    } else {
                        null
                    }
                }
                .toSet()

            dir.listFiles()?.forEach { candidate ->
                if (candidate.isFile) {
                    val canonical = runCatching { candidate.canonicalFile }.getOrNull()
                    if (canonical == null || canonical !in activeFiles) {
                        candidate.delete()
                    }
                }
            }
        }
    }

    private suspend fun copyToInternalMedia(uriString: String, uri: Uri): String =
        withContext(ioDispatcher) {
            val dir = mediaDir
            if (!dir.exists() && !dir.mkdirs()) {
                Log.w(TAG, "Unable to create internal media directory: ${dir.absolutePath}")
                return@withContext uriString
            }

            val hash = sha256Hex(uriString)
            val targetFile = File(dir, "$hash.img")
            if (targetFile.exists() && targetFile.isFile && targetFile.length() > 0L) {
                return@withContext Uri.fromFile(targetFile).toString()
            }

            val tempFile = File(dir, "$hash.img.tmp")
            try {
                val inputStream = appContext.contentResolver.openInputStream(uri)
                if (inputStream == null) {
                    Log.w(TAG, "openInputStream returned null for URI fallback copy")
                    return@withContext uriString
                }

                inputStream.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }

                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
                Uri.fromFile(targetFile).toString()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to copy URI stream to internal storage", e)
                tempFile.delete()
                uriString
            } catch (e: SecurityException) {
                Log.w(TAG, "Permission denied while copying URI stream", e)
                tempFile.delete()
                uriString
            }
        }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val unsigned = byte.toInt() and 0xFF
                append(HEX_CHARS[unsigned ushr 4])
                append(HEX_CHARS[unsigned and 0x0F])
            }
        }
    }

    private companion object {
        const val TAG = "AndroidUriAccessManager"
        const val HEX_CHARS = "0123456789abcdef"
    }
}
