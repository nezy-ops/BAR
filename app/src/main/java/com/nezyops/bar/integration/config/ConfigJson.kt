package com.nezyops.bar.integration.config

/**
 * Minimal flat-JSON encode/decode for configuration import/export.
 *
 * Deliberately tiny and pure: a flat object of string/number/boolean/null values,
 * which is all [BARConfiguration] needs. No new dependency (Redmi A3 budget),
 * strict enough to reject garbage with a clear error instead of half-applying it.
 */
object ConfigJson {

    /** Encodes a flat string map as a JSON object (keys sorted for stable files). */
    fun encode(values: Map<String, String>): String {
        val body = values.entries.sortedBy { it.key }.joinToString(",") { (key, value) ->
            "${quote(key)}:${quote(value)}"
        }
        return "{$body}"
    }

    private fun quote(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    /**
     * Decodes a flat JSON object into a string map. Numbers/booleans/null become
     * their literal text (null becomes ""), which is exactly what the flat
     * key-value store expects. Returns null on any malformed input.
     */
    fun decode(text: String): Map<String, String>? {
        val parser = Parser(text)
        val result = parser.parseObject() ?: return null
        parser.skipWhitespace()
        return if (parser.isAtEnd()) result else null
    }

    private class Parser(private val text: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= text.length

        fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }

        fun parseObject(): Map<String, String>? {
            skipWhitespace()
            if (pos >= text.length || text[pos] != '{') return null
            pos++
            val result = LinkedHashMap<String, String>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') return null
                pos++
                skipWhitespace()
                val value = parseValue() ?: return null
                result[key] = value
                skipWhitespace()
                if (pos >= text.length) return null
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }
                    else -> return null
                }
            }
        }

        private fun parseString(): String? {
            if (pos >= text.length || text[pos] != '"') return null
            pos++
            val out = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (pos >= text.length) return null
                        when (val esc = text[pos++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'u' -> {
                                if (pos + 4 > text.length) return null
                                val hex = text.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: return null
                                out.append(code.toChar())
                                pos += 4
                            }
                            else -> return null // unknown escape: malformed for our purposes
                        }
                    }
                    else -> out.append(ch)
                }
            }
            return null
        }

        private fun parseValue(): String? {
            if (pos >= text.length) return null
            return when (text[pos]) {
                '"' -> parseString()
                else -> {
                    val start = pos
                    while (pos < text.length && text[pos] !in ",} \t\n\r") pos++
                    if (pos == start) null else text.substring(start, pos)
                }
            }
        }
    }
}
