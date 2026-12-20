package com.framewall.app.data.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.NormalizedCropRect
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Contract for decoding an image URI into a target-sized [Bitmap].
 */
interface BitmapDecoder : MediaDecoder<Bitmap>

/**
 * Single-pass memory-safe [BitmapDecoder] powered by Android [ImageDecoder].
 *
 * Uses [ImageCropCalculator.computeCropPlan] inside `OnHeaderDecodedListener` to
 * downsample and crop in native code directly to the required dimensions without allocating
 * full-resolution camera bitmaps on the Java heap.
 */
class ImageDecoderBitmapDecoder(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BitmapDecoder {

    private val appContext: Context = context.applicationContext

    override suspend fun decode(
        uri: String,
        targetWidth: Int,
        targetHeight: Int,
        cropAnchor: CropAnchor,
        customCrop: NormalizedCropRect?,
        rotationDegrees: Int,
    ): Bitmap? {
        if (uri.isBlank() || targetWidth <= 0 || targetHeight <= 0) return null
        val normalizedRotation = FramePhotoItem.normalizeRotationDegrees(rotationDegrees)

        return withContext(ioDispatcher) {
            try {
                val source = createImageSource(uri) ?: return@withContext null
                val rawBitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val srcWidth = info.size.width
                    val srcHeight = info.size.height
                    if (srcWidth <= 0 || srcHeight <= 0) {
                        throw IOException("Invalid image header dimensions: ${srcWidth}x${srcHeight}")
                    }

                    val plan = ImageCropCalculator.computeCropPlan(
                        sourceWidth = srcWidth,
                        sourceHeight = srcHeight,
                        targetWidth = targetWidth,
                        targetHeight = targetHeight,
                        anchor = cropAnchor,
                        customCrop = customCrop,
                        rotationDegrees = normalizedRotation,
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
                val finalBitmap = if (normalizedRotation != 0) {
                    val matrix = Matrix().apply { postRotate(normalizedRotation.toFloat()) }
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
                Log.w(TAG, "DecodeException while decoding image", e)
                null
            } catch (e: IOException) {
                Log.w(TAG, "IOException while decoding image", e)
                null
            } catch (e: SecurityException) {
                Log.w(TAG, "SecurityException while decoding image", e)
                null
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Invalid image or URI while decoding", e)
                null
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "OutOfMemoryError while decoding image", e)
                null
            }
        }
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

    private companion object {
        const val TAG = "ImageDecoderBitmapDec"
    }
}
