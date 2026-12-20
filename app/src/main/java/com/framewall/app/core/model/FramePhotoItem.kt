package com.framewall.app.core.model

/**
 * Immutable entry in the user's photo collection with selection, crop framing, and orthogonal rotation.
 */
data class FramePhotoItem(
    val uri: String,
    val enabled: Boolean = true,
    val cropAnchor: CropAnchor = CropAnchor.CENTER,
    val customCrop: NormalizedCropRect? = null,
    val rotationDegrees: Int = 0,
) {
    fun sanitized(): FramePhotoItem = copy(
        customCrop = customCrop?.sanitized(),
        rotationDegrees = normalizeRotationDegrees(rotationDegrees),
    )

    companion object {
        fun normalizeRotationDegrees(degrees: Int): Int {
            val positiveMod = ((degrees % 360) + 360) % 360
            return when (positiveMod) {
                0, 90, 180, 270 -> positiveMod
                else -> (((positiveMod + 45) / 90) * 90) % 360
            }
        }
    }
}
