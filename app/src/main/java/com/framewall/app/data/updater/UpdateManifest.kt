package com.framewall.app.data.updater

/**
 * Parsed OTA release manifest metadata describing the latest available APK build.
 */
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String? = null,
    val changelog: String = "",
)
