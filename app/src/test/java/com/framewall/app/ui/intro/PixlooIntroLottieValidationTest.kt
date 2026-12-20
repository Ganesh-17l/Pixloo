package com.framewall.app.ui.intro

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PixlooIntroLottieValidationTest {

    @Test
    fun `pixloo_intro raw resource is valid 60fps 144-frame vector Lottie JSON with cubic-bezier easing`() {
        val lottieFile = listOf(
            File("src/main/res/raw/pixloo_intro.json"),
            File("app/src/main/res/raw/pixloo_intro.json"),
        ).firstOrNull { it.isFile }
        assertNotNull(lottieFile, "Missing app/src/main/res/raw/pixloo_intro.json")

        val rawJson = lottieFile.readText(Charsets.UTF_8)
        assertTrue(rawJson.isNotBlank(), "Lottie JSON must not be blank")

        val root = StrictJsonParser(rawJson).parseObject()

        val version = root["v"] as? String
        assertTrue(!version.isNullOrBlank(), "Lottie version 'v' must be present")
        assertEquals(60.0, (root["fr"] as? Number)?.toDouble())
        assertEquals(0.0, (root["ip"] as? Number)?.toDouble())
        assertEquals(144.0, (root["op"] as? Number)?.toDouble())
        assertEquals(512.0, (root["w"] as? Number)?.toDouble())
        assertEquals(512.0, (root["h"] as? Number)?.toDouble())

        @Suppress("UNCHECKED_CAST")
        val layers = root["layers"] as? List<Any?>
        assertNotNull(layers, "Expected 'layers' array")
        assertTrue(layers.isNotEmpty(), "Expected non-empty Lottie layers list")

        layers.forEachIndexed { index, layerAny ->
            @Suppress("UNCHECKED_CAST")
            val layer = layerAny as? Map<String, Any?>
            assertNotNull(layer, "Layer[$index] must be a JSON object")
            assertNotNull(layer["ty"] as? Number, "Layer[$index] missing numeric 'ty'")
            assertTrue((layer["nm"] as? String)?.isNotBlank() == true, "Layer[$index] missing 'nm'")
            assertTrue(layer["ks"] is Map<*, *>, "Layer[$index] missing transform 'ks'")
            assertNotNull(layer["ip"] as? Number, "Layer[$index] missing 'ip'")
            assertNotNull(layer["op"] as? Number, "Layer[$index] missing 'op'")
        }

        validateNormalizedColorChannelsAndEasing(root)
    }

    private fun validateNormalizedColorChannelsAndEasing(node: Any?, path: String = "root") {
        when (node) {
            is Map<*, *> -> {
                val shapeType = node["ty"] as? String
                if (shapeType == "fl" || shapeType == "st") {
                    @Suppress("UNCHECKED_CAST")
                    val colorObj = node["c"] as? Map<String, Any?>
                    assertNotNull(colorObj, "Missing color 'c' at $path")
                    @Suppress("UNCHECKED_CAST")
                    val channels = colorObj["k"] as? List<Any?>
                    assertNotNull(channels, "Expected static RGBA float array at $path.c.k")
                    assertTrue(channels.size in 3..4, "Expected RGB/RGBA color array at $path")
                    channels.forEach { ch ->
                        val v = (ch as? Number)?.toDouble()
                        assertNotNull(v, "Non-numeric color channel at $path")
                        assertTrue(v in 0.0..1.0, "Color channel $v outside [0.0, 1.0] at $path")
                    }
                }
                if ((node["a"] as? Number)?.toInt() == 1) {
                    val keyframes = node["k"] as? List<*>
                    assertNotNull(keyframes, "Expected keyframe list at $path")
                    assertTrue(keyframes.size >= 2, "Expected >=2 keyframes at $path")
                    for (i in 0 until keyframes.size - 1) {
                        val kf = keyframes[i] as? Map<*, *>
                        assertNotNull(kf, "Keyframe[$i] must be object at $path")
                        assertNotNull(kf["t"] as? Number, "Missing t at $path[$i]")
                        assertTrue(kf.containsKey("s"), "Missing s at $path[$i]")
                        val inTangent = kf["i"] as? Map<*, *>
                        val outTangent = kf["o"] as? Map<*, *>
                        assertNotNull(inTangent, "Missing cubic-bezier 'i' at $path[$i]")
                        assertNotNull(outTangent, "Missing cubic-bezier 'o' at $path[$i]")
                        assertTrue((inTangent["x"] as? List<*>)?.isNotEmpty() == true)
                        assertTrue((outTangent["x"] as? List<*>)?.isNotEmpty() == true)
                    }
                }
                node.forEach { (k, v) ->
                    validateNormalizedColorChannelsAndEasing(v, "$path.$k")
                }
            }

            is List<*> -> {
                node.forEachIndexed { idx, item ->
                    validateNormalizedColorChannelsAndEasing(item, "$path[$idx]")
                }
            }
        }
    }

    private class StrictJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWhitespace()
            val obj = readObject()
            skipWhitespace()
            require(pos == src.length) { "Unexpected trailing JSON data at index $pos" }
            return obj
        }

        private fun readValue(): Any? {
            skipWhitespace()
            require(pos < src.length) { "Unexpected end of JSON" }
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> {
                    require(src.startsWith("true", pos)) { "Invalid token at $pos" }
                    pos += 4
                    true
                }
                'f' -> {
                    require(src.startsWith("false", pos)) { "Invalid token at $pos" }
                    pos += 5
                    false
                }
                'n' -> {
                    require(src.startsWith("null", pos)) { "Invalid token at $pos" }
                    pos += 4
                    null
                }
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (peek(',')) {
                    pos++
                } else {
                    expect('}')
                    break
                }
            }
            return map
        }

        private fun readArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(readValue())
                skipWhitespace()
                if (peek(',')) {
                    pos++
                } else {
                    expect(']')
                    break
                }
            }
            return list
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    require(pos < src.length) { "Unterminated escape" }
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            require(pos + 4 <= src.length) { "Incomplete unicode escape" }
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape \\$esc")
                    }
                } else {
                    sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun readNumber(): Number {
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            while (pos < src.length && (src[pos].isDigit() || src[pos] in setOf('.', 'e', 'E', '+', '-'))) {
                pos++
            }
            val token = src.substring(start, pos)
            return token.toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid JSON number '$token' at $start")
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        private fun peek(expected: Char): Boolean = pos < src.length && src[pos] == expected

        private fun expect(expected: Char) {
            require(pos < src.length && src[pos] == expected) {
                "Expected '$expected' at index $pos"
            }
            pos++
        }
    }
}
