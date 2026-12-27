package ly.anoma.hex.own

/** Only reuse text verified by the current editor. Growing a short prompt gives
 * the model a stable start between rebases, even when the editor truncates on the left. */
internal object PredictionWindow {
    const val DRAFT = 2048
    const val REACH = 640
    const val MAX = 1536

    fun recent(text: String): String = tail(text, REACH)

    fun tail(text: String, size: Int): String {
        if (text.length <= size) return text
        val from = text.length - size
        val boundary = text.indexOf(' ', from).takeIf { it in from until text.length - 1 }
        return text.substring(boundary?.plus(1) ?: if (text[from].isLowSurrogate()) from + 1 else from)
    }

    fun next(previous: String?, text: String): String {
        if (!previous.isNullOrEmpty()) {
            val start = text.lastIndexOf(previous)
            if (start >= 0 && text.length - start <= MAX &&
                (start == 0 || text[start - 1].isWhitespace()) &&
                (start + previous.length == text.length || text[start + previous.length].isWhitespace())) {
                return text.substring(start)
            }
        }
        return recent(text)
    }
}
