package vn.udn.ute.tripmate.testutil

import java.io.File

/**
 * Bộ đọc JSON tối thiểu cho Unit Test (org.json trên JVM chỉ là stub của android.jar; không thêm thư viện mới).
 * Trả Map<String, Any?>, List<Any?>, String, Long, Double, Boolean hoặc null.
 */
object MiniJson {
    fun parse(text: String): Any? =
        Parser(text).run {
            val value = readValue()
            skipWs()
            require(pos == text.length) { "Thừa ký tự ở vị trí $pos" }
            value
        }

    /** Tìm tệp từ thư mục làm việc đi ngược lên (Gradle chạy test trong app/). */
    fun fixture(relativePath: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, relativePath)
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        error("Không thấy $relativePath")
    }

    private class Parser(
        private val s: String,
    ) {
        var pos = 0

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        fun readValue(): Any? {
            skipWs()
            return when (val c = s[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) readNumber() else error("Ký tự lạ '$c' ở $pos")
            }
        }

        private fun literal(
            word: String,
            value: Any?,
        ): Any? {
            require(s.startsWith(word, pos)) { "Mong đợi $word ở $pos" }
            pos += word.length
            return value
        }

        private fun readObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++
            skipWs()
            if (s[pos] == '}') return map.also { pos++ }
            while (true) {
                skipWs()
                val key = readString()
                skipWs()
                require(s[pos] == ':') { "Thiếu ':' ở $pos" }
                pos++
                map[key] = readValue()
                skipWs()
                when (s[pos++]) {
                    ',' -> continue
                    '}' -> return map
                    else -> error("Thiếu ',' hoặc '}' ở ${pos - 1}")
                }
            }
        }

        private fun readArray(): List<Any?> {
            val list = ArrayList<Any?>()
            pos++
            skipWs()
            if (s[pos] == ']') return list.also { pos++ }
            while (true) {
                list += readValue()
                skipWs()
                when (s[pos++]) {
                    ',' -> continue
                    ']' -> return list
                    else -> error("Thiếu ',' hoặc ']' ở ${pos - 1}")
                }
            }
        }

        private fun readString(): String {
            require(s[pos] == '"') { "Mong đợi chuỗi ở $pos" }
            pos++
            val sb = StringBuilder()
            while (s[pos] != '"') {
                val c = s[pos++]
                if (c != '\\') {
                    sb.append(c)
                    continue
                }
                when (val e = s[pos++]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'u' -> {
                        sb.append(s.substring(pos, pos + 4).toInt(16).toChar())
                        pos += 4
                    }
                    else -> sb.append(e)
                }
            }
            pos++
            return sb.toString()
        }

        private fun readNumber(): Any {
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] in "+-.eE")) pos++
            val raw = s.substring(start, pos)
            return raw.toLongOrNull() ?: raw.toDouble()
        }
    }
}
