package com.framewall.app.data.media

/**
 * Pure Kotlin URI classifier (zero Android framework imports) used to identify fragile
 * Photo Picker content URIs that must be copied into app-private storage for durable access.
 */
object UriFragilityClassifier {

    const val MEDIA_DIR_NAME: String = "framewall_media"

    /**
     * Returns true if [uriString] is a `file://` URI already stored inside Pixloo's
     * private `framewall_media` directory.
     */
    fun isInternalMediaFileUri(uriString: String): Boolean {
        if (!uriString.startsWith("file://", ignoreCase = true)) return false
        val path = stripQueryAndFragment(uriString).substringAfter("://", "")
        return path.contains("/$MEDIA_DIR_NAME/")
    }

    /**
     * Returns true if [uriString] is a `content://` URI whose authority or path points to an
     * Android Photo Picker provider (for example `content://media/picker/...` or
     * `content://media/picker_get_content/...`), whose read grants expire after backgrounding
     * or process restarts.
     */
    fun isFragilePickerUri(uriString: String): Boolean {
        if (!isContentUri(uriString)) return false
        val clean = stripQueryAndFragment(uriString)
        val afterScheme = clean.substringAfter("://", "")
        if (afterScheme.isEmpty()) return false

        val slashIndex = afterScheme.indexOf('/')
        val authority = if (slashIndex >= 0) afterScheme.substring(0, slashIndex) else afterScheme
        val path = if (slashIndex >= 0) afterScheme.substring(slashIndex + 1) else ""

        if (authority.contains("picker", ignoreCase = true)) {
            return true
        }
        return path.split('/').any { segment ->
            segment.equals("picker", ignoreCase = true) ||
                segment.startsWith("picker_", ignoreCase = true) ||
                segment.contains("photopicker", ignoreCase = true)
        }
    }

    /**
     * Returns true if [uriString] uses the Android `content://` scheme.
     */
    fun isContentUri(uriString: String): Boolean =
        uriString.startsWith("content://", ignoreCase = true)

    private fun stripQueryAndFragment(uriString: String): String {
        val queryIdx = uriString.indexOf('?')
        val fragIdx = uriString.indexOf('#')
        val cutIndex = when {
            queryIdx >= 0 && fragIdx >= 0 -> minOf(queryIdx, fragIdx)
            queryIdx >= 0 -> queryIdx
            fragIdx >= 0 -> fragIdx
            else -> -1
        }
        return if (cutIndex >= 0) uriString.substring(0, cutIndex) else uriString
    }
}
