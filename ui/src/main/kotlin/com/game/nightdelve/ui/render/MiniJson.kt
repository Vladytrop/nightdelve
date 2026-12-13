package com.game.nightdelve.ui.render

/**
 * Разборщик на минимальный набор: объекты, массивы, строки, числа, `true`,
 * `false`, `null`.
 *
 * <p>Полноценная библиотека тянет зависимость, а JSON нужен в двух местах:
 * заголовок `.glb` и манифест спрайтов. В обоих случаях полей десяток, и
 * хватает того, что есть.
 */
internal object MiniJson {

    fun parse(text: String): Any? {
        val cursor = Cursor(text)
        val value = cursor.value()
        cursor.skipSpace()
        require(cursor.end) { "JSON: лишние данные на позиции ${cursor.at}" }
        return value
    }

    private class Cursor(val text: String) {
        var at = 0

        val end get() = at >= text.length

        fun skipSpace() {
            while (at < text.length && text[at].isWhitespace()) at++
        }

        fun value(): Any? {
            skipSpace()
            require(!end) { "JSON: неожиданный конец" }
            return when (val c = text[at]) {
                '{' -> obj()
                '[' -> array()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> {
                    require(c == '-' || c.isDigit()) { "JSON: неожиданный символ '$c' на $at" }
                    number()
                }
            }
        }

        private fun literal(word: String, value: Any?): Any? {
            require(text.startsWith(word, at)) { "JSON: ждали $word на $at" }
            at += word.length
            return value
        }

        private fun obj(): Map<String, Any?> {
            at++ // {
            val map = LinkedHashMap<String, Any?>()
            skipSpace()
            if (at < text.length && text[at] == '}') { at++; return map }
            while (true) {
                skipSpace()
                val key = string()
                skipSpace()
                require(text[at] == ':') { "JSON: ждали ':' на $at" }
                at++
                map[key] = value()
                skipSpace()
                require(!end) { "JSON: объект не закрыт" }
                when (text[at]) {
                    ',' -> at++
                    '}' -> { at++; return map }
                    else -> error("JSON: ждали ',' или '}' на $at")
                }
            }
        }

        private fun array(): List<Any?> {
            at++ // [
            val list = ArrayList<Any?>()
            skipSpace()
            if (at < text.length && text[at] == ']') { at++; return list }
            while (true) {
                list += value()
                skipSpace()
                require(!end) { "JSON: массив не закрыт" }
                when (text[at]) {
                    ',' -> at++
                    ']' -> { at++; return list }
                    else -> error("JSON: ждали ',' или ']' на $at")
                }
            }
        }

        private fun string(): String {
            require(text[at] == '"') { "JSON: ждали строку на $at" }
            at++
            val out = StringBuilder()
            while (true) {
                require(!end) { "JSON: строка не закрыта" }
                when (val c = text[at++]) {
                    '"' -> return out.toString()
                    '\\' -> {
                        require(!end) { "JSON: обрыв после '\\'" }
                        when (val esc = text[at++]) {
                            '"', '\\', '/' -> out.append(esc)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                out.append(text.substring(at, at + 4).toInt(16).toChar())
                                at += 4
                            }
                            else -> error("JSON: неизвестная последовательность \\$esc")
                        }
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun number(): Double {
            val start = at
            if (text[at] == '-') at++
            while (at < text.length && (text[at].isDigit() || text[at] in ".eE+-")) at++
            return text.substring(start, at).toDouble()
        }
    }
}
