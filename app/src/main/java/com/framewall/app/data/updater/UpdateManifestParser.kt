package com.framewall.app.data.updater

import java.security.MessageDigest

/**
 * Pure Kotlin parser and SHA-256 verification helper for OTA [UpdateManifest] JSON.
 *
 * Avoids `org.json` Android stubs so JVM unit tests run without mocking or Robolectric.
 */
object UpdateManifestParser {

    private const val HEX_CHARS = "0123456789abcdef"

    fun parse(json: String): Result<UpdateManifest> = runCatching {
        val fields = JsonObjectParser(json).parseObject()
            ?: throw IllegalArgumentException("Invalid JSON manifest object")

        val versionCodeNumber = fields["versionCode"] as? Long
            ?: throw IllegalArgumentException("Missing or invalid integer 'versionCode'")
        if (versionCodeNumber <= 0 || versionCodeNumber > Int.MAX_VALUE) {
            throw IllegalArgumentException("versionCode must be a positive 32-bit integer, was $versionCodeNumber")
        }

        val versionName = (fields["versionName"] as? String)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing or blank 'versionName'")

        val apkUrl = (fields["apkUrl"] as? String)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing or blank 'apkUrl'")

        val sha256Raw = fields["sha256"]
        val sha256 = when (sha256Raw) {
            null -> null
            is String -> sha256Raw.trim().takeIf { it.isNotEmpty() }
            else -> throw IllegalArgumentException("'sha256' must be a string or null")
        }

        val changelogRaw = fields["changelog"]
        val changelog = when (changelogRaw) {
            null -> ""
            is String -> changelogRaw.trim()
            else -> throw IllegalArgumentException("'changelog' must be a string or null")
        }

        UpdateManifest(
            versionCode = versionCodeNumber.toInt(),
            versionName = versionName,
            apkUrl = apkUrl,
            sha256 = sha256,
            changelog = changelog,
        )
    }

    fun isUpdateAvailable(manifest: UpdateManifest, currentVersionCode: Int): Boolean =
        manifest.versionCode > currentVersionCode

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return bytesToHex(digest)
    }

    fun bytesToHex(digest: ByteArray): String = buildString(digest.size * 2) {
        for (byte in digest) {
            val unsigned = byte.toInt() and 0xFF
            append(HEX_CHARS[unsigned ushr 4])
            append(HEX_CHARS[unsigned and 0x0F])
        }
    }

    fun verifySha256(actualHex: String, expectedHex: String?): Boolean {
        val expected = expectedHex?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        if (expected.length != 64) return false
        return actualHex.trim().equals(expected, ignoreCase = true)
    }

    private class JsonObjectParser(private val input: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?>? {
            skipWhitespace()
            val map = parseObjectInternal() ?: return null
            skipWhitespace()
            return if (pos == input.length) map else null
        }

        private fun parseObjectInternal(): Map<String, Any?>? {
            if (!consume('{')) return null
            skipWhitespace()
            val result = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (!consume(':')) return null
                skipWhitespace()
                val value = parseValue()
                if (value === INVALID) return null
                result[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }
                    else -> return null
                }
            }
        }

        private fun parseValue(): Any? = when (val ch = peek()) {
            '"' -> parseString() ?: INVALID
            '{' -> parseObjectInternal() ?: INVALID
            '[' -> parseArrayInternal() ?: INVALID
            't' -> if (consumeLiteral("true")) true else INVALID
            'f' -> if (consumeLiteral("false")) false else INVALID
            'n' -> if (consumeLiteral("null")) null else INVALID
            '-', in '0'..'9' -> parseNumber() ?: INVALID
            else -> INVALID
        }

        private fun parseArrayInternal(): List<Any?>? {
            if (!consume('[')) return null
            skipWhitespace()
            val list = mutableListOf<Any?>()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                skipWhitespace()
                val value = parseValue()
                if (value === INVALID) return null
                list.add(value)
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> return null
                }
            }
        }

        private fun parseNumber(): Any? {
            val start = pos
            if (peek() == '-') pos++
            if (pos >= input.length || !input[pos].isDigit()) return null
            if (input[pos] == '0') {
                pos++
            } else {
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            var isFloating = false
            if (peek() == '.') {
                isFloating = true
                pos++
                if (pos >= input.length || !input[pos].isDigit()) return null
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                isFloating = true
                pos++
                if (peek() == '+' || peek() == '-') pos++
                if (pos >= input.length || !input[pos].isDigit()) return null
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            val raw = input.substring(start, pos)
            return if (isFloating) raw.toDoubleOrNull() else raw.toLongOrNull()
        }

        private fun parseString(): String? {
            if (!consume('"')) return null
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) return null
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) return null
                                val code = input.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    else -> {
                        if (ch < ' ') return null
                        sb.append(ch)
                    }
                }
            }
            return null
        }

        private fun consumeLiteral(literal: String): Boolean {
            if (input.regionMatches(pos, literal, 0, literal.length)) {
                pos += literal.length
                return true
            }
            return false
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) {
                pos++
            }
        }

        private fun consume(expected: Char): Boolean {
            if (pos < input.length && input[pos] == expected) {
                pos++
                return true
            }
            return false
        }

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private object INVALID
    }
}
