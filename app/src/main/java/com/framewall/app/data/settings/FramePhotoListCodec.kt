package com.framewall.app.data.settings

import com.framewall.app.core.model.CropAnchor
import com.framewall.app.core.model.FramePhotoItem
import com.framewall.app.core.model.NormalizedCropRect

/**
 * Pure Kotlin JSON array codec for persisting ordered [FramePhotoItem] collections
 * (`[{"uri":...,"enabled":true,"cropAnchor":"CENTER","customCrop":{...}}]`)
 * without Android `org.json` stubs.
 */
internal object FramePhotoListCodec {

    fun encode(items: List<FramePhotoItem>): String = buildString {
        append('[')
        items.forEachIndexed { index, item ->
            if (index > 0) append(',')
            append("{\"uri\":")
            appendEscapedJsonString(item.uri)
            append(",\"enabled\":")
            append(item.enabled)
            append(",\"cropAnchor\":")
            appendEscapedJsonString(item.cropAnchor.name)
            val crop = item.customCrop?.sanitized()
            if (crop != null) {
                append(",\"customCrop\":{\"left\":")
                append(crop.left)
                append(",\"top\":")
                append(crop.top)
                append(",\"right\":")
                append(crop.right)
                append(",\"bottom\":")
                append(crop.bottom)
                append('}')
            }
            val normalizedRotation = FramePhotoItem.normalizeRotationDegrees(item.rotationDegrees)
            if (normalizedRotation != 0) {
                append(",\"rotationDegrees\":")
                append(normalizedRotation)
            }
            append('}')
        }
        append(']')
    }

    fun decode(encoded: String?): List<FramePhotoItem> {
        if (encoded.isNullOrBlank()) return emptyList()
        return JsonPhotoArrayParser(encoded).parse() ?: emptyList()
    }

    private fun StringBuilder.appendEscapedJsonString(value: String) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch < ' ') {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    private class JsonPhotoArrayParser(private val input: String) {
        private var pos = 0

        fun parse(): List<FramePhotoItem>? {
            skipWhitespace()
            if (!consume('[')) return null
            skipWhitespace()

            val items = mutableListOf<FramePhotoItem>()
            if (peek() == ']') {
                pos++
                skipWhitespace()
                return if (pos == input.length) items else null
            }

            while (true) {
                skipWhitespace()
                val obj = parseObject() ?: return null
                val uri = obj["uri"] as? String
                if (!uri.isNullOrBlank()) {
                    val enabled = (obj["enabled"] as? Boolean) ?: true
                    val anchorName = obj["cropAnchor"] as? String
                    val cropAnchor = CropAnchor.entries.firstOrNull { it.name == anchorName }
                        ?: CropAnchor.CENTER
                    val rawCrop = obj["customCrop"] as? Map<*, *>
                    val customCrop = rawCrop?.let(::decodeNormalizedCropRect)
                    val rotationDegrees = FramePhotoItem.normalizeRotationDegrees(
                        (obj["rotationDegrees"] as? Number)?.toInt() ?: 0,
                    )
                    items.add(
                        FramePhotoItem(
                            uri = uri,
                            enabled = enabled,
                            cropAnchor = cropAnchor,
                            customCrop = customCrop,
                            rotationDegrees = rotationDegrees,
                        ),
                    )
                }
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        skipWhitespace()
                        return if (pos == input.length) items else null
                    }
                    else -> return null
                }
            }
        }

        private fun decodeNormalizedCropRect(map: Map<*, *>): NormalizedCropRect? {
            val left = (map["left"] as? Number)?.toFloat() ?: return null
            val top = (map["top"] as? Number)?.toFloat() ?: return null
            val right = (map["right"] as? Number)?.toFloat() ?: return null
            val bottom = (map["bottom"] as? Number)?.toFloat() ?: return null
            return NormalizedCropRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
            ).sanitized()
        }

        private fun parseObject(): Map<String, Any?>? {
            if (!consume('{')) return null
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (!consume(':')) return null
                skipWhitespace()
                val value = parseValue()
                if (value === INVALID) return null
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> return null
                }
            }
        }

        private fun parseValue(): Any? = when (peek()) {
            '"' -> parseString() ?: INVALID
            '{' -> parseObject() ?: INVALID
            '[' -> parseSkippedArray() ?: INVALID
            't' -> if (consumeLiteral("true")) true else INVALID
            'f' -> if (consumeLiteral("false")) false else INVALID
            'n' -> if (consumeLiteral("null")) null else INVALID
            '-', in '0'..'9' -> parseNumber() ?: INVALID
            else -> INVALID
        }

        private fun parseSkippedArray(): Unit? {
            if (!consume('[')) return null
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return Unit
            }
            while (true) {
                skipWhitespace()
                if (parseValue() === INVALID) return null
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return Unit
                    }
                    else -> return null
                }
            }
        }

        private fun parseNumber(): Double? {
            val start = pos
            if (peek() == '-') pos++
            if (pos >= input.length || !input[pos].isDigit()) return null
            while (pos < input.length && (input[pos].isDigit() || input[pos] in ".eE+-")) {
                pos++
            }
            return input.substring(start, pos).toDoubleOrNull()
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
                    else -> sb.append(ch)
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
