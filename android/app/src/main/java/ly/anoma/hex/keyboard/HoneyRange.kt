package ly.anoma.hex.keyboard

// Scrubbing is provisional. No selection, composition or editor content is
// changed until lift, so CANCEL and a return to zero are lossless.
internal class HoneyRange(val connection: Any, val caret: Int, val left: String, val right: String) {
    private val breaks = android.icu.text.BreakIterator.getCharacterInstance().apply { setText(left) }
    fun suffix(count: Int): String {
        var start = left.length
        repeat(count.coerceIn(0,32)) {
            if (start == 0) return@repeat
            val next = breaks.preceding(start)
            // A truncated prefix may begin in the middle of a grapheme.
            if (next < 0 || next == 0 && caret > left.length) return@repeat
            start = next
        }
        return left.substring(start)
    }

    companion object {
        fun read(target: KeyboardTextTarget, caret: Int): HoneyRange? {
            val token = target.connectionToken ?: return null
            val (left,right) = target.honeyContext(token,caret) ?: return null
            if (token !== target.connectionToken || left.length != minOf(caret,96) || !target.selected().isNullOrEmpty()) return null
            return HoneyRange(token,caret,left,right)
        }
    }
}

internal data class HoneyRemoval(val connection: Any, val caret: Int, val left: String, val right: String, val text: String)
