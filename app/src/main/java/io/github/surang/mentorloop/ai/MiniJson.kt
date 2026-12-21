package io.github.surang.mentorloop.ai

/**
 * Small JSON codec for the OpenAI-compatible gateway. Chat requests need only JSON string
 * escaping and SSE chunks need only JSON parsing; keeping this local avoids pulling a serialization
 * runtime into the app for two tiny use cases and keeps JVM unit tests free of Android stubs.
 */
object MiniJson {
    fun parse(text: String): Any? {
        val parser = Parser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        require(parser.atEnd()) { "Unexpected trailing JSON content" }
        return value
    }

    fun stringify(value: Any?): String = buildString {
        writeValue(this, value)
    }

    private fun writeValue(out: StringBuilder, value: Any?) {
        when (value) {
            null -> out.append("null")
            is String -> out.append(quote(value))
            is Boolean -> out.append(if (value) "true" else "false")
            is Number -> {
                if (value is Double && (value.isNaN() || value.isInfinite())) {
                    out.append("null")
                } else if (value is Float && (value.isNaN() || value.isInfinite())) {
                    out.append("null")
                } else {
                    out.append(value.toString())
                }
            }
            is Map<*, *> -> {
                out.append('{')
                var first = true
                value.forEach { (key, item) ->
                    if (!first) out.append(',')
                    first = false
                    out.append(quote(key?.toString() ?: "null"))
                    out.append(':')
                    writeValue(out, item)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                var first = true
                value.forEach { item ->
                    if (!first) out.append(',')
                    first = false
                    writeValue(out, item)
                }
                out.append(']')
            }
            else -> out.append(quote(value.toString()))
        }
    }

    fun quote(value: String): String = buildString {
        append('"')
        for (character in value) {
            when (character) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (character < ' ') {
                    append("\\u")
                    append(character.code.toString(16).padStart(4, '0'))
                } else {
                    append(character)
                }
            }
        }
        append('"')
    }

    private class Parser(private val source: String) {
        private var index = 0

        fun atEnd(): Boolean = index >= source.length

        fun skipWhitespace() {
            while (!atEnd() && source[index].isJsonWhitespace()) {
                index += 1
            }
        }

        fun parseValue(): Any? {
            skipWhitespace()
            require(!atEnd()) { "Unexpected end of JSON" }
            return when (val character = source[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                else -> if (character == '-' || character.isDigit()) parseNumber() else {
                    throw IllegalArgumentException("Unexpected JSON character at $index")
                }
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val result = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                index += 1
                return result
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                result[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> index += 1
                    '}' -> {
                        index += 1
                        return result
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $index")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val result = ArrayList<Any?>()
            if (peek() == ']') {
                index += 1
                return result
            }
            while (true) {
                result += parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> index += 1
                    ']' -> {
                        index += 1
                        return result
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $index")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val builder = StringBuilder()
            while (!atEnd()) {
                val character = source[index]
                index += 1
                when (character) {
                    '"' -> return builder.toString()
                    '\\' -> {
                        require(!atEnd()) { "Unterminated escape sequence" }
                        val escaped = source[index]
                        index += 1
                        when (escaped) {
                            '"' -> builder.append('"')
                            '\\' -> builder.append('\\')
                            '/' -> builder.append('/')
                            'b' -> builder.append('\b')
                            'f' -> builder.append('\u000C')
                            'n' -> builder.append('\n')
                            'r' -> builder.append('\r')
                            't' -> builder.append('\t')
                            'u' -> {
                                require(index + 4 <= source.length) { "Invalid unicode escape" }
                                val hex = source.substring(index, index + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid unicode escape")
                                builder.append(code.toChar())
                                index += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape sequence")
                        }
                    }
                    else -> builder.append(character)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): Any {
            val start = index
            if (peek() == '-') index += 1
            while (!atEnd() && source[index].isDigit()) index += 1
            var isFloating = false
            if (!atEnd() && source[index] == '.') {
                isFloating = true
                index += 1
                while (!atEnd() && source[index].isDigit()) index += 1
            }
            if (!atEnd() && (source[index] == 'e' || source[index] == 'E')) {
                isFloating = true
                index += 1
                if (!atEnd() && (source[index] == '+' || source[index] == '-')) index += 1
                while (!atEnd() && source[index].isDigit()) index += 1
            }
            val token = source.substring(start, index)
            require(token.isNotEmpty() && token != "-") { "Invalid JSON number" }
            return if (isFloating) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid JSON number")
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull()
                    ?: throw IllegalArgumentException("Invalid JSON number")
            }
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            require(source.startsWith(literal, index)) { "Invalid JSON literal" }
            index += literal.length
            return value
        }

        private fun expect(expected: Char) {
            require(!atEnd() && source[index] == expected) {
                "Expected '$expected' at $index"
            }
            index += 1
        }

        private fun peek(): Char? = if (atEnd()) null else source[index]

        private fun Char.isJsonWhitespace(): Boolean =
            this == ' ' || this == '\t' || this == '\n' || this == '\r'
    }
}
