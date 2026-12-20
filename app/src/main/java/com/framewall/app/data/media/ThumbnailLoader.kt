package com.framewall.app.data.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import android.util.LruCache
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.NormalizedCropRect
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Lightweight, memory-safe thumbnail and studio preview decoder with LRU cache (~16 MB).
 *
 * Keys cached previews by `uri + cropAnchor + customCrop + size` so interactive crops and
 * previews reflect user framing immediately.
 */
class ThumbnailLoader(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(3),
) {
    private val appContext: Context = context.applicationContext

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    suspend fun loadThumbnail(
        uri: String,
        cropAnchor: CropAnchor = CropAnchor.CENTER,
        sizePx: Int = DEFAULT_THUMBNAIL_SIZE_PX,
        customCrop: NormalizedCropRect? = null,
        rotationDegrees: Int = 0,
    ): Bitmap? = loadPreviewBitmap(
        uri = uri,
        targetWidth = sizePx,
        targetHeight = sizePx,
        cropAnchor = cropAnchor,
        customCrop = customCrop,
        rotationDegrees = rotationDegrees,
    )

    suspend fun loadPreviewBitmap(
        uri: String,
        targetWidth: Int,
        targetHeight: Int,
        cropAnchor: CropAnchor = CropAnchor.CENTER,
        customCrop: NormalizedCropRect? = null,
        rotationDegrees: Int = 0,
    ): Bitmap? {
        if (uri.isBlank() || targetWidth <= 0 || targetHeight <= 0) return null

        val normalizedRot = FramePhotoItem.normalizeRotationDegrees(rotationDegrees)
        val cropKey = customCrop?.sanitized()?.cacheKeySuffix() ?: "auto"
        val key = "$uri|${cropAnchor.name}|$cropKey|r$normalizedRot|${targetWidth}x$targetHeight"
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val decoded = withContext(ioDispatcher) {
            decodePreviewBitmap(
                uri = uri,
                cropAnchor = cropAnchor,
                customCrop = customCrop,
                rotationDegrees = normalizedRot,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
            )
        } ?: return null

        memoryCache.put(key, decoded)
        return decoded
    }

    /**
     * Decodes the full uncropped photo scaled proportionally so its longest side stays within
     * [maxEdgePx] (`ALLOCATOR_SOFTWARE`), used by the interactive crop studio.
     */
    suspend fun loadUncroppedPreview(
        uri: String,
        maxEdgePx: Int = DEFAULT_CROP_STAGE_MAX_EDGE_PX,
    ): Bitmap? {
        if (uri.isBlank() || maxEdgePx <= 0) return null

        val key = "$uri|uncropped|$maxEdgePx"
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val decoded = withContext(ioDispatcher) {
            decodeUncroppedInternal(uri, maxEdgePx)
        } ?: return null

        memoryCache.put(key, decoded)
        return decoded
    }

    fun clear() {
        memoryCache.evictAll()
    }

    private fun decodePreviewBitmap(
        uri: String,
        cropAnchor: CropAnchor,
        customCrop: NormalizedCropRect?,
        rotationDegrees: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): Bitmap? = try {
        val source = createImageSource(uri) ?: return null
        val rawBitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val srcW = info.size.width
            val srcH = info.size.height
            if (srcW <= 0 || srcH <= 0) {
                throw IOException("Invalid image dimensions: ${srcW}x${srcH}")
            }

            val plan = ImageCropCalculator.computeCropPlan(
                sourceWidth = srcW,
                sourceHeight = srcH,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                anchor = cropAnchor,
                customCrop = customCrop,
                rotationDegrees = rotationDegrees,
            )
            decoder.setTargetSize(plan.decodeWidth, plan.decodeHeight)
            decoder.setCrop(
                Rect(
                    plan.cropRect.left,
                    plan.cropRect.top,
                    plan.cropRect.right,
                    plan.cropRect.bottom,
                ),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }
        val finalBitmap = if (rotationDegrees != 0) {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(
                rawBitmap,
                0,
                0,
                rawBitmap.width,
                rawBitmap.height,
                matrix,
                true,
            )
            if (rotated !== rawBitmap) {
                rawBitmap.recycle()
            }
            rotated
        } else {
            rawBitmap
        }
        finalBitmap.prepareToDraw()
        finalBitmap
    } catch (e: ImageDecoder.DecodeException) {
        Log.w(TAG, "DecodeException loading thumbnail", e)
        null
    } catch (e: IOException) {
        Log.w(TAG, "IOException loading thumbnail", e)
        null
    } catch (e: SecurityException) {
        Log.w(TAG, "SecurityException loading thumbnail", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Invalid URI loading thumbnail", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "OutOfMemoryError loading thumbnail", e)
        null
    }

    private fun decodeUncroppedInternal(uri: String, maxEdgePx: Int): Bitmap? = try {
        val source = createImageSource(uri) ?: return null
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val srcW = info.size.width
            val srcH = info.size.height
            if (srcW <= 0 || srcH <= 0) {
                throw IOException("Invalid image dimensions: ${srcW}x${srcH}")
            }
            val longest = max(srcW, srcH)
            if (longest > maxEdgePx) {
                val scale = maxEdgePx.toDouble() / longest.toDouble()
                decoder.setTargetSize(
                    (srcW * scale).roundToInt().coerceAtLeast(1),
                    (srcH * scale).roundToInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
        }
        bitmap.prepareToDraw()
        bitmap
    } catch (e: ImageDecoder.DecodeException) {
        Log.w(TAG, "DecodeException loading uncropped preview", e)
        null
    } catch (e: IOException) {
        Log.w(TAG, "IOException loading uncropped preview", e)
        null
    } catch (e: SecurityException) {
        Log.w(TAG, "SecurityException loading uncropped preview", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Invalid URI loading uncropped preview", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w(TAG, "OutOfMemoryError loading uncropped preview", e)
        null
    }

    private fun createImageSource(uriString: String): ImageDecoder.Source? {
        val parsed = Uri.parse(uriString)
        return if (parsed.scheme == ContentResolver.SCHEME_FILE) {
            val path = parsed.path?.takeIf { it.isNotBlank() } ?: return null
            val file = File(path)
            if (!file.exists() || !file.isFile) return null
            ImageDecoder.createSource(file)
        } else {
            ImageDecoder.createSource(appContext.contentResolver, parsed)
        }
    }

    companion object {
        const val DEFAULT_THUMBNAIL_SIZE_PX = 240
        const val DEFAULT_CROP_STAGE_MAX_EDGE_PX = 1600
        private const val MAX_CACHE_BYTES = 16 * 1024 * 1024
        private const val TAG = "ThumbnailLoader"
    }
}
