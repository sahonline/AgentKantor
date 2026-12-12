package com.agentkantor.agent

/**
 * Parser JSON minimal, Kotlin murni, tanpa dependensi.
 *
 * Dipakai untuk mengurai output JSON agent dan respons Gemini API.
 * Sengaja tidak memakai org.json: di unit test JVM, org.json dari
 * android.jar hanya stub dan melempar "not mocked"; parser ini bisa
 * diuji di JVM maupun di perangkat. Mendukung objek, array, string
 * (termasuk escape \", \\, \/, \b, \f, \n, \r, \t, \uXXXX), angka,
 * true/false/null, dan whitespace JSON.
 *
 * Bukan parser JSON umum untuk semua keperluan — cukup untuk kontrak
 * v1. Bila input bukan JSON valid, [JsonParseException] dilempar dan
 * pemanggil menandainya sebagai gagal parsing (§3.3, §5.5).
 */
class JsonParseException(message: String) : Exception(message)

object SimpleJson {

    /** Urai teks menjadi Map untuk objek JSON tingkat atas. */
    fun parseObject(text: String): Map<String, Any?> {
        val value = Parser(text).parseValue()
        val map = value as? Map<String, Any?>
        return map ?: throw JsonParseException("JSON tingkat atas bukan objek")
    }

    /** Urai nilai JSON apa pun: Map, List, String, Double/Long, Boolean, atau null. */
    fun parse(text: String): Any? = Parser(text).parseDocument()

    /**
     * Escape string agar aman disisipkan sebagai nilai string JSON.
     * Dipakai saat membangun body request Gemini secara manual.
     */
    fun escape(value: String): String {
        val out = StringBuilder(value.length + 16)
        for (ch in value) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> {
                    if (ch < ' ') {
                        out.append(String.format("\\u%04x", ch.code))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        return out.toString()
    }

    private class Parser(private val text: String) {
        private var pos = 0

        fun parseDocument(): Any? {
            val value = parseValue()
            skipWhitespace()
            if (pos != text.length) {
                throw JsonParseException("Karakter tambahan setelah nilai JSON pada posisi $pos")
            }
            return value
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) {
                throw JsonParseException("JSON berakhir sebelum waktunya")
            }
            return when (text[pos]) {
                '{' -> parseObjectValue()
                '[' -> parseArrayValue()
                '"' -> parseStringValue()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> parseNumberValue()
            }
        }

        private fun parseObjectValue(): Map<String, Any?> {
            expect('{')
            val result = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseStringValue()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                result[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> {
                        pos++
                    }
                    '}' -> {
                        pos++
                        return result
                    }
                    else -> throw JsonParseException("Mengharapkan ',' atau '}' pada posisi $pos")
                }
            }
        }

        private fun parseArrayValue(): List<Any?> {
            expect('[')
            val result = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return result
            }
            while (true) {
                result += parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> {
                        pos++
                    }
                    ']' -> {
                        pos++
                        return result
                    }
                    else -> throw JsonParseException("Mengharapkan ',' atau ']' pada posisi $pos")
                }
            }
        }

        private fun parseStringValue(): String {
            expect('"')
            val out = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (pos >= text.length) break
                        when (val esc = text[pos++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) {
                                    throw JsonParseException("Escape \\u tidak lengkap")
                                }
                                val code = text.substring(pos, pos + 4).toIntOrNull(16)
                                    ?: throw JsonParseException("Escape \\u tidak valid")
                                pos += 4
                                out.append(code.toChar())
                            }
                            else -> throw JsonParseException("Escape tidak dikenal: \\$esc")
                        }
                    }
                    else -> out.append(ch)
                }
            }
            throw JsonParseException("String JSON tidak ditutup")
        }

        private fun parseLiteral(word: String, value: Any?): Any? {
            if (!text.startsWith(word, pos)) {
                throw JsonParseException("Literal tidak valid pada posisi $pos")
            }
            pos += word.length
            return value
        }

        private fun parseNumberValue(): Any {
            val start = pos
            while (pos < text.length && text[pos] in "-+0123456789.eE") {
                pos++
            }
            if (start == pos) {
                throw JsonParseException("Nilai tidak dikenal pada posisi $pos")
            }
            val raw = text.substring(start, pos)
            return raw.toDoubleOrNull()
                ?: throw JsonParseException("Angka tidak valid: $raw")
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos] in " \t\n\r") {
                pos++
            }
        }

        private fun peek(): Char {
            if (pos >= text.length) {
                throw JsonParseException("JSON berakhir sebelum waktunya")
            }
            return text[pos]
        }

        private fun expect(ch: Char) {
            skipWhitespace()
            if (pos >= text.length || text[pos] != ch) {
                throw JsonParseException("Mengharapkan '$ch' pada posisi $pos")
            }
            pos++
        }
    }
}

/** Ambil string dari map JSON; null bila tidak ada / bukan string. */
fun Map<String, Any?>.stringField(name: String): String? =
    (this[name] as? String)?.takeIf { it.isNotBlank() }

/** Ambil daftar string dari map JSON; daftar kosong bila tidak ada / bukan array. */
fun Map<String, Any?>.stringListField(name: String): List<String> {
    val list = this[name] as? List<*> ?: return emptyList()
    return list.mapNotNull { it as? String }
}

/** Ambil daftar objek dari map JSON; daftar kosong bila tidak ada / bukan array. */
fun Map<String, Any?>.objectListField(name: String): List<Map<String, Any?>> {
    val list = this[name] as? List<*> ?: return emptyList()
    val result = list.mapNotNull { it as? Map<String, Any?> }
    return result
}
