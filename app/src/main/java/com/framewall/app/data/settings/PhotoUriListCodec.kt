package com.framewall.app.data.settings

/**
 * Pure Kotlin JSON string-array codec for persisting ordered URI lists in DataStore
 * without relying on Android `org.json` stubs or unordered string sets.
 */
internal object PhotoUriListCodec {

    fun encode(uris: List<String>): String = buildString {
        append('[')
        uris.forEachIndexed { index, uri ->
            if (index > 0) append(',')
            appendEscapedJsonString(uri)
        }
        append(']')
    }

    fun decode(encoded: String?): List<String> {
        if (encoded.isNullOrBlank()) return emptyList()
        return parseJsonStringArray(encoded) ?: emptyList()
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

    private fun parseJsonStringArray(input: String): List<String>? {
        val parser = JsonStringArrayParser(input)
        return parser.parse()
    }

    private class JsonStringArrayParser(private val input: String) {
        private var pos = 0

        fun parse(): List<String>? {
            skipWhitespace()
            if (!consume('[')) return null
            skipWhitespace()

            val result = mutableListOf<String>()
            if (peek() == ']') {
                pos++
                skipWhitespace()
                return if (pos == input.length) result else null
            }

            while (true) {
                skipWhitespace()
                val item = parseString() ?: return null
                result.add(item)
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        skipWhitespace()
                        return if (pos == input.length) result else null
                    }
                    else -> return null
                }
            }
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
                                val hex = input.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: return null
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
    }
}
