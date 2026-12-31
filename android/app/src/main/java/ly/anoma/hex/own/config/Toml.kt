package ly.anoma.hex.own

/** What is wrong with a settings file, and in which line. */
internal class TomlProblem(val line: Int, val why: String) : Exception(why)

/** The part of TOML 1.0 that settings need: comments, [tables], dotted and quoted keys, strings on one line, whole numbers,
 * true and false, and lists of strings. Everything else is refused by name rather than guessed at. */
internal object Toml {
    class Value(val value: Any, val line: Int)

    /** Each value by its whole path ("press.speed"), in the order of the file. */
    fun read(text: String): Map<String, Value> = Reader(text).all()

    private class Reader(private val text: String) {
        private var at = 0
        private var line = 1
        private val found = LinkedHashMap<String, Value>()
        private val tables = HashSet<String>()

        private fun wrong(why: String): Nothing = throw TomlProblem(line, why)
        private fun peek(ahead: Int = 0) = text.getOrElse(at + ahead) { END }
        private fun space() { while (peek() == ' ' || peek() == '\t') at++ }
        private fun comment() { if (peek() == '#') while (at < text.length && peek() != '\n') at++ }
        /** Spaces, empty lines and comments. */
        private fun blank() {
            while (at < text.length) when (peek()) {
                ' ', '\t', '\r' -> at++
                '\n' -> { at++; line++ }
                '#' -> comment()
                else -> return
            }
        }
        private fun endOfLine() {
            space(); comment()
            if (peek() == '\r') at++
            if (at < text.length && peek() != '\n') wrong("Put each setting on a line of its own.")
        }

        fun all(): Map<String, Value> {
            var table = ""
            while (true) {
                blank()
                if (at >= text.length) return found
                if (peek() == '[') {
                    at++
                    if (peek() == '[') wrong("[[…]] isn’t used here. Write [section].")
                    val name = path()
                    if (peek() != ']') wrong("A section needs a closing ].")
                    at++
                    if (!tables.add(name)) wrong("The section [$name] is here twice.")
                    endOfLine()
                    table = "$name."
                } else {
                    val from = line
                    val name = table + path()
                    if (peek() != '=') wrong("“$name” needs = and a value.")
                    at++; space()
                    val value = value()
                    if (found.put(name, Value(value, from)) != null) { line = from; wrong("“$name” is here twice.") }
                    endOfLine()
                }
            }
        }

        private fun path(): String {
            val parts = ArrayList<String>()
            while (true) {
                space()
                parts += when (peek()) {
                    '"' -> basic()
                    '\'' -> literal()
                    else -> {
                        val from = at
                        while (peek().let { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }) at++
                        if (at == from) wrong("A setting’s name is missing here.")
                        text.substring(from, at)
                    }
                }
                space()
                if (peek() != '.') return parts.joinToString(".")
                at++
            }
        }

        private fun value(): Any = when (val first = peek()) {
            '"' -> basic()
            '\'' -> literal()
            '[' -> list()
            '{' -> wrong("{…} isn’t used here. Write a [section] instead.")
            else -> {
                val from = at
                while (at < text.length && peek() !in " \t\r\n#,]") at++
                val word = text.substring(from, at)
                when {
                    word == "true" -> true
                    word == "false" -> false
                    WHOLE.matches(word) -> word.replace("_", "").toLongOrNull() ?: wrong("$word is too large.")
                    word.isEmpty() -> wrong("A value is missing after =.")
                    first.isDigit() || first == '-' || first == '+' -> wrong("$word isn’t a whole number.")
                    else -> wrong("Put text in quotes: \"$word\".")
                }
            }
        }

        private fun list(): List<String> {
            at++
            val items = ArrayList<String>()
            while (true) {
                blank()
                when (peek()) {
                    ']' -> { at++; return items }
                    '"' -> items += basic()
                    '\'' -> items += literal()
                    END -> wrong("A list needs a closing ].")
                    else -> wrong("A list holds only text in quotes.")
                }
                blank()
                if (peek() == ',') at++ else if (peek() != ']') wrong("Put a comma between the items of a list.")
            }
        }

        private fun literal(): String {
            if (peek(1) == '\'' && peek(2) == '\'') wrong("Text over several lines isn’t used here.")
            val from = ++at
            while (peek() != '\'') { if (at >= text.length || peek() == '\n') wrong("A closing ' is missing."); at++ }
            return text.substring(from, at++)
        }
        private fun basic(): String {
            if (peek(1) == '"' && peek(2) == '"') wrong("Text over several lines isn’t used here.")
            at++
            val out = StringBuilder()
            while (true) {
                if (at >= text.length || peek() == '\n') wrong("A closing \" is missing.")
                when (val c = text[at++]) {
                    '"' -> return out.toString()
                    '\\' -> when (val code = peek().also { at++ }) {
                        'b' -> out.append('\b'); 't' -> out.append('\t'); 'n' -> out.append('\n'); 'f' -> out.append('\u000C'); 'r' -> out.append('\r')
                        '"', '\\' -> out.append(code)
                        'u', 'U' -> {
                            val long = if (code == 'u') 4 else 8
                            val point = text.substring(at, minOf(text.length, at + long)).takeIf { digits -> digits.length == long && digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } }?.toIntOrNull(16)
                            if (point == null || !Character.isValidCodePoint(point) || point in 0xD800..0xDFFF) wrong("\\$code needs $long digits of a character’s code.")
                            out.appendCodePoint(point); at += long
                        }
                        else -> wrong("\\$code isn’t known. For a backslash write \\\\.")
                    }
                    else -> out.append(c)
                }
            }
        }
    }

    /** [value] as it is written in a file. */
    fun write(value: Any?): String = when (value) {
        is List<*> -> value.joinToString(", ", "[", "]") { write(it) }
        is String -> buildString {
            append('"')
            for (c in value) when {
                c == '"' || c == '\\' -> append('\\').append(c)
                c == '\n' -> append("\\n")
                c == '\t' -> append("\\t")
                c < ' ' || c == '\u007F' -> append("\\u%04x".format(java.util.Locale.ROOT, c.code))
                else -> append(c)
            }
            append('"')
        }
        else -> value.toString()
    }

    private const val END = '\u0000'
    private val WHOLE = Regex("[+-]?(0|[1-9](_?[0-9])*)")
}
