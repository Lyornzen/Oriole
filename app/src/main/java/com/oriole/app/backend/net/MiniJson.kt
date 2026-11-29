package com.oriole.app.backend.net

/**
 * Lightweight, dependency-free JSON AST and recursive-descent parser so backend logic
 * runs identically on Android and pure JVM unit tests without `org.json` stubs.
 */
sealed interface JsonValue {
    val isNull: Boolean get() = this is JsonNull
    fun asObj(): JsonObj? = this as? JsonObj
    fun asArr(): JsonArr? = this as? JsonArr
    fun asStr(): String? = (this as? JsonStr)?.value
    fun asInt(): Int? = (this as? JsonNum)?.let { (it.longValue ?: it.doubleValue.toLong()).toInt() }
    fun asLong(): Long? = (this as? JsonNum)?.let { it.longValue ?: it.doubleValue.toLong() }
    fun asDouble(): Double? = (this as? JsonNum)?.doubleValue
    fun asBool(): Boolean? = (this as? JsonBool)?.value
}

data object JsonNull : JsonValue
data class JsonBool(val value: Boolean) : JsonValue
data class JsonNum(val doubleValue: Double, val longValue: Long? = null) : JsonValue
data class JsonStr(val value: String) : JsonValue

data class JsonObj(val map: Map<String, JsonValue>) : JsonValue {
    operator fun get(key: String): JsonValue? = map[key]
    fun str(key: String): String? = map[key]?.asStr()
    fun int(key: String): Int? = map[key]?.asInt()
    fun long(key: String): Long? = map[key]?.asLong()
    fun double(key: String): Double? = map[key]?.asDouble()
    fun bool(key: String): Boolean? = map[key]?.asBool()
    fun obj(key: String): JsonObj? = map[key]?.asObj()
    fun arr(key: String): JsonArr? = map[key]?.asArr()
}

data class JsonArr(val items: List<JsonValue>) : JsonValue {
    val size: Int get() = items.size
    operator fun get(index: Int): JsonValue? = items.getOrNull(index)
    fun obj(index: Int): JsonObj? = items.getOrNull(index)?.asObj()
    fun str(index: Int): String? = items.getOrNull(index)?.asStr()
}

fun JsonValue?.str(key: String): String? = (this as? JsonObj)?.str(key)
fun JsonValue?.int(key: String): Int? = (this as? JsonObj)?.int(key)
fun JsonValue?.long(key: String): Long? = (this as? JsonObj)?.long(key)
fun JsonValue?.double(key: String): Double? = (this as? JsonObj)?.double(key)
fun JsonValue?.bool(key: String): Boolean? = (this as? JsonObj)?.bool(key)
fun JsonValue?.obj(key: String): JsonObj? = (this as? JsonObj)?.obj(key)
fun JsonValue?.arr(key: String): JsonArr? = (this as? JsonObj)?.arr(key)

object MiniJson {

    /**
     * Parses [json] into a [JsonValue] tree. Throws [IllegalArgumentException] on invalid syntax.
     */
    fun parse(json: String): JsonValue {
        val parser = Parser(json)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.isAtEnd) {
            throw IllegalArgumentException("Unexpected trailing character at index ${parser.pos}")
        }
        return value
    }

    /** Parses [json] into a [JsonValue], returning null instead of throwing on invalid input. */
    fun parseOrNull(json: String): JsonValue? = runCatching { parse(json) }.getOrNull()

    private class Parser(private val src: String) {
        var pos: Int = 0
            private set

        val isAtEnd: Boolean get() = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isJsonWhitespace()) {
                pos++
            }
        }

        fun parseValue(): JsonValue {
            skipWhitespace()
            if (isAtEnd) throw IllegalArgumentException("Unexpected end of JSON input")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> JsonStr(parseString())
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '$ch' at index $pos")
            }
        }

        private fun parseObject(): JsonObj {
            pos++ // '{'
            skipWhitespace()
            val map = LinkedHashMap<String, JsonValue>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return JsonObj(map)
            }
            while (true) {
                skipWhitespace()
                if (pos >= src.length || src[pos] != '"') {
                    throw IllegalArgumentException("Expected object key string at index $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= src.length || src[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' after key at index $pos")
                }
                pos++
                map[key] = parseValue()
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated JSON object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonObj(map)
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray(): JsonArr {
            pos++ // '['
            skipWhitespace()
            val list = ArrayList<JsonValue>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return JsonArr(list)
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated JSON array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonArr(list)
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape at $pos")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) {
                                    throw IllegalArgumentException("Invalid unicode escape at index $pos")
                                }
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid hex '\\u$hex' at index $pos")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc' at index $pos")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseBoolean(): JsonBool {
            return if (src.startsWith("true", pos)) {
                pos += 4
                JsonBool(true)
            } else if (src.startsWith("false", pos)) {
                pos += 5
                JsonBool(false)
            } else {
                throw IllegalArgumentException("Invalid boolean literal at index $pos")
            }
        }

        private fun parseNull(): JsonNull {
            if (src.startsWith("null", pos)) {
                pos += 4
                return JsonNull
            }
            throw IllegalArgumentException("Invalid null literal at index $pos")
        }

        private fun parseNumber(): JsonNum {
            val start = pos
            if (src[pos] == '-') pos++
            if (pos >= src.length || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid number at index $start")
            }
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isFloating = false
            if (pos < src.length && src[pos] == '.') {
                isFloating = true
                pos++
                if (pos >= src.length || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid fraction at index $pos")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloating = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                if (pos >= src.length || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("Invalid exponent at index $pos")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val raw = src.substring(start, pos)
            val doubleVal = raw.toDoubleOrNull()
                ?: throw IllegalArgumentException("Malformed number '$raw'")
            val longVal = if (!isFloating) raw.toLongOrNull() else null
            return JsonNum(doubleValue = doubleVal, longValue = longVal)
        }

        private fun Char.isJsonWhitespace(): Boolean =
            this == ' ' || this == '\t' || this == '\n' || this == '\r'
    }
}
