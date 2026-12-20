package com.framewall.app.data.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateManifestParserTest {

    @Test
    fun `parses valid manifest json with all fields and escaped strings`() {
        val json = """
            {
              "versionCode": 2,
              "versionName": "0.4.0",
              "apkUrl": "https://example.com/releases/pixloo-0.4.0.apk",
              "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
              "changelog": "Line 1\n\"Quoted\" item",
              "extraIgnored": { "nested": [1, 2, true, null] }
            }
        """.trimIndent()

        val manifest = UpdateManifestParser.parse(json).getOrThrow()
        assertEquals(2, manifest.versionCode)
        assertEquals("0.4.0", manifest.versionName)
        assertEquals("https://example.com/releases/pixloo-0.4.0.apk", manifest.apkUrl)
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            manifest.sha256,
        )
        assertEquals("Line 1\n\"Quoted\" item", manifest.changelog)
        assertTrue(UpdateManifestParser.isUpdateAvailable(manifest, currentVersionCode = 1))
        assertFalse(UpdateManifestParser.isUpdateAvailable(manifest, currentVersionCode = 2))
        assertFalse(UpdateManifestParser.isUpdateAvailable(manifest, currentVersionCode = 3))
    }

    @Test
    fun `parses manifest with null sha256 and omitted changelog`() {
        val json = """
            {
              "versionCode": 5,
              "versionName": "1.0.0",
              "apkUrl": "pixloo-update.apk",
              "sha256": null
            }
        """.trimIndent()

        val manifest = UpdateManifestParser.parse(json).getOrThrow()
        assertEquals(5, manifest.versionCode)
        assertNull(manifest.sha256)
        assertEquals("", manifest.changelog)
    }

    @Test
    fun `rejects malformed json and missing or invalid required fields`() {
        assertTrue(UpdateManifestParser.parse("not json").isFailure)
        assertTrue(UpdateManifestParser.parse("{}").isFailure)
        assertTrue(
            UpdateManifestParser.parse(
                """{"versionCode": 0, "versionName": "1.0", "apkUrl": "https://a/b.apk"}""",
            ).isFailure,
        )
        assertTrue(
            UpdateManifestParser.parse(
                """{"versionCode": 2, "versionName": "", "apkUrl": "https://a/b.apk"}""",
            ).isFailure,
        )
        assertTrue(
            UpdateManifestParser.parse(
                """{"versionCode": 2, "versionName": "1.0", "apkUrl": "   "}""",
            ).isFailure,
        )
        assertTrue(
            UpdateManifestParser.parse(
                """{"versionCode": "2", "versionName": "1.0", "apkUrl": "https://a/b.apk"}""",
            ).isFailure,
        )
    }

    @Test
    fun `computes and verifies sha256 checksums case-insensitively`() {
        val digest = UpdateManifestParser.sha256Hex("Pixloo".toByteArray(Charsets.UTF_8))
        assertEquals(64, digest.length)
        assertTrue(UpdateManifestParser.verifySha256(digest, digest.uppercase()))
        assertTrue(UpdateManifestParser.verifySha256(digest, null))
        assertTrue(UpdateManifestParser.verifySha256(digest, "   "))
        assertFalse(UpdateManifestParser.verifySha256(digest, "0".repeat(64)))
        assertFalse(UpdateManifestParser.verifySha256(digest, "short"))
    }
}
