package ly.anoma.hex.keyboard

/** A slide left from delete, as on Gboard (black box, Pixel 8 emulator, API 36): past [start] the
 * word before the cursor is selected, one more every [step]; sliding back selects fewer, and lifting
 * deletes what is selected, or nothing. A press that moved more than [cancel] left types no delete. */
internal class DeleteGesture(private val start: Float, private val step: Float, private val cancel: Float, private val stillSlop: Float) {
    private var originX = 0f
    private var farthest = 0f
    private var moved = 0f
    fun down(x: Float) { originX = x; farthest = 0f; moved = 0f }
    /** How many words the finger asks for now. */
    fun move(x: Float): Int {
        val distance = originX - x
        farthest = maxOf(farthest, distance)
        moved = maxOf(moved, kotlin.math.abs(distance))
        return if (distance < start) 0 else ((distance - start) / step).toInt() + 1
    }
    /** Held still enough to repeat (Gboard stops repeating once the finger moves). */
    val still get() = moved < stillSlop
    /** Lifted without selecting: whether it still counts as a tap on delete. */
    val tap get() = farthest < cancel
}

/** Selects whole words back from the cursor while a delete slide runs. Words are what Option-Delete
 * takes on a Mac: the spaces and punctuation before the cursor go with the word in front of them. */
internal class DeleteSlide(private val target: KeyboardTextTarget, cursor: Int, private val before: String,
                           private val lengths: IntArray = wordLengths(before)) {
    /** The field it began in. Another one is never touched, not even to put its cursor back. */
    private val token = target.connectionToken
    private val anchor = maxOf(0, cursor, before.length)
    var words = 0
        private set
    /** How much is there to mark. */
    val most get() = lengths.size
    private val length get() = if (words == 0) 0 else lengths[words - 1]
    /** What is marked now. */
    val marked get() = before.takeLast(length)
    /** Every selection asked for: an editor reports them late, and any other one is somebody else's. */
    private val asked = hashSetOf(anchor)

    /** Selects [count] words back from the cursor; true when the number of selected words changed. */
    fun select(count: Int): Boolean {
        val next = count.coerceIn(0, lengths.size)
        if (next == words || target.connectionToken !== token) return false
        val from = if (next == 0) anchor else (anchor - lengths[next - 1]).coerceIn(0, anchor)
        val new = asked.add(from)
        if (!target.setSelection(from, anchor)) { if (new) asked.remove(from); return false }
        words = next
        return true
    }
    /** The editor selected [start] to [end]: whether that is this slide's doing. */
    fun owns(start: Int, end: Int) = target.connectionToken === token && end == anchor && start in asked
    /** Whether the same field still has exactly the marked text selected. Deleting without this could take something else. */
    fun intact(): Boolean {
        val owner = token ?: return false
        if (words == 0 || target.connectionToken !== owner || target.selected() != marked) return false
        val at = target.selectionAt(owner, anchor - length, anchor)
        // If absolute selection reporting is missing, accept only the complete known prefix at this anchor,
        // not an indistinguishable marked word somewhere else in a long field.
        val matches = at ?: (before.length == anchor && target.before(anchor - length + 1) == before.dropLast(length))
        return matches && target.connectionToken === owner
    }

    companion object {
        /** How many letters a [DeleteTrack] marks one by one before it goes on by words. */
        const val LETTERS = 24
        /** How much text before the cursor a slide reads. */
        const val READS = 2000
        /** How many characters [text] has as people see them. */
        fun characters(text: String): Int {
            val it = java.text.BreakIterator.getCharacterInstance().apply { setText(text) }
            var count = 0
            while (it.next() != java.text.BreakIterator.DONE) count++
            return count
        }
        /** Cumulative UTF-16 lengths for a [DeleteTrack]: the last [LETTERS] characters as people see them, then whole
         * words. [cut]: [before] is not the field's beginning, so its first character or word may be half of one. */
        fun trackLengths(before: String, cut: Boolean): IntArray {
            val out = BoundaryLengths(before.length)
            val it = java.text.BreakIterator.getCharacterInstance().apply { setText(before) }
            var at = it.last()
            while (out.size < LETTERS) {
                at = it.previous()
                if (at == java.text.BreakIterator.DONE) break
                out.add(before.length - at)
            }
            val letters = out.lastOrZero()
            // An emoji made of several is one character, though a word may seem to end inside it.
            for (length in wordLengths(before)) if (length > letters && it.isBoundary(before.length - length)) out.add(length)
            if (cut) out.removeLastIf(before.length)
            return out.toArray()
        }

        /** Whole Latin words for the optional swipe selector. Single CJK/emoji/punctuation graphemes stay
         * precise; an apostrophe joins only two letters. Never select an unseen prefix across a truncated read. */
        fun wordTrack(before: String, cut: Boolean): IntArray {
            if (before.isEmpty()) return IntArray(0)
            val bounds = java.text.BreakIterator.getCharacterInstance().apply { setText(before) }
            val ends = BoundaryLengths(before.length)
            var end = bounds.last()
            fun latin(i: Int) = i >= 0 && Character.isLetter(before.codePointAt(i)) &&
                Character.UnicodeScript.of(before.codePointAt(i)) == Character.UnicodeScript.LATIN
            while (end > 0) {
                var start = bounds.previous()
                if (latin(start)) {
                    while (start > 0) {
                        val left = bounds.previous()
                        if (latin(left)) { start = left; continue }
                        if ((before[left] == '\'' || before[left] == '’') && left > 0) {
                            val prior = bounds.previous()
                            if (latin(prior)) { start = prior; continue }
                            bounds.next() // Return from the unaccepted lookahead to the apostrophe.
                        }
                        bounds.next() // Keep the iterator at the accepted word start for the next step.
                        break
                    }
                }
                if (!cut || start != 0) ends.add(before.length-start)
                end = start
            }
            return ends.toArray()
        }

        /** The UTF-16 length of the last character of [before] as people see it (a grapheme cluster). */
        fun lastCharacter(before: String): Int {
            if (before.isEmpty()) return 0
            val it = java.text.BreakIterator.getCharacterInstance().apply { setText(before) }
            return before.length - it.preceding(before.length)
        }
        /** Cumulative UTF-16 lengths of the last words of [before], nearest first. */
        fun wordLengths(before: String): IntArray {
            val out = BoundaryLengths(before.length)
            var i = before.length
            while (i > 0) {
                i = wordStart(before, i)
                out.add(before.length - i)
            }
            return out.toArray()
        }
        /** Held delete only needs the nearest word, not every boundary in the editor window. */
        fun lastWordLength(before: String): Int = before.length - wordStart(before, before.length)

        private fun wordStart(text: String, end: Int): Int {
            var i = end
            while (i > 0 && !isWordCharacter(text, i)) i = previous(text, i)
            while (i > 0 && isWordCharacter(text, i)) i = previous(text, i)
            return i
        }
        private fun previous(text: String, i: Int) = if (i >= 2 && Character.isLowSurrogate(text[i - 1]) && Character.isHighSurrogate(text[i - 2])) i - 2 else i - 1
        /** Letters, digits, emoji and the apostrophe inside "don't" belong to a word. */
        private fun isWordCharacter(text: String, end: Int): Boolean {
            val c = text.codePointBefore(end)
            return Character.isLetterOrDigit(c) || c == '_'.code || c == '\''.code || c == '’'.code ||
                Character.getType(c) == Character.OTHER_SYMBOL.toInt() || Character.getType(c) == Character.NON_SPACING_MARK.toInt()
        }
    }
}

/** Labs › Keyboard › Delete words when held, as SwiftKey's held delete: after the usual hold
 * ([KeyboardMetrics.DELETE_REPEAT_DELAY]) the word before the cursor goes at once, then one more word after the
 * initial delay ([FIRST_GAP] ms by default), each next gap the acceleration ([SPEEDUP]% by default) shorter than the
 * one before, never under [SHORTEST_GAP] ms: 500, 400, 320, 256… ms. Both are the lab's sliders (#3032). A word is
 * what a delete slide takes ([DeleteSlide.wordLengths]). */
internal object HeldDeleteWords {
    const val FIRST_GAP = 500
    const val DELAY_MIN = 200
    const val DELAY_MAX = 1000
    const val DELAY_STEP = 50
    const val SPEEDUP = 20
    const val SPEEDUP_MIN = 0
    const val SPEEDUP_MAX = 50
    const val SPEEDUP_STEP = 5
    const val SHORTEST_GAP = 90L

    fun clampDelay(ms: Int) = ms.coerceIn(DELAY_MIN, DELAY_MAX)
    fun clampSpeedup(percent: Int) = percent.coerceIn(SPEEDUP_MIN, SPEEDUP_MAX)
    /** The gap before the word after one that waited [gap] ms, each [speedup]% shorter. */
    fun next(gap: Long, speedup: Int = SPEEDUP): Long =
        maxOf(SHORTEST_GAP, Math.round(gap * (1 - clampSpeedup(speedup) / 100.0)))
}
