package ly.anoma.hex.keyboard

import android.os.Build
import android.view.inputmethod.InputConnection
import ly.anoma.hex.typing.TypingWord

/** A short-lived replacement anchor. Equality includes both neighbors, the
 * absolute caret and the word's complete suffix, even at the field's start. */
internal data class EditorWord(val caret: Int,val start: Int,val spelling: String,
                               val left: String,val right: String) {
    data class Pick(val written: String, val advance: Int, val inserted: Boolean) {
        fun caret(start: Int) = start + written.length + advance
    }

    fun pick(text: String): Pick {
        if (spelling.isEmpty() && right.firstOrNull()?.isLetter() == true) return Pick("$text ", 0, true)
        val past = (caret - start - spelling.length).coerceAtLeast(0)
        val insert = past == 0 && right.isEmpty()
        return Pick(if (insert) "$text " else text,
            if (past == 0 && right.startsWith(' ')) 1 else past, insert)
    }

    fun nextCaret(replacement: String) = start+replacement.length+(caret-start-spelling.length).coerceAtLeast(0)

    companion object {
        const val WINDOW = 96
        private fun part(c: Char) = c.isLetter() || c == '\'' || c == '’'
        private fun delimiter(c: Char) = c == ' ' || c == '\t' || c in ",.!?;:…)”\""
        private fun unsafe(c: Char?) = c != null && (c.isLetterOrDigit() || c in "_#@/\\-" ||
            c.category == CharCategory.NON_SPACING_MARK)

        @JvmOverloads fun at(caret: Int,before: String,after: String,minimum: Int = 2): EditorWord? {
            if (caret < 0 || before.length != minOf(caret,WINDOW)) return null
            val window = before+after
            val cursor = before.length
            var point = cursor
            // At a word start, favor the word to the right. Just past ordinary
            // punctuation or space, recover the preceding word on this line.
            if (window.getOrNull(point)?.let(::part) != true) {
                while (point > 0 && cursor-point < 8 && delimiter(window[point-1])) point--
            }
            var begin = point
            var end = point
            while (begin > 0 && part(window[begin-1])) begin--
            while (end < window.length && part(window[end])) end++
            // Delimiting quotation marks belong to the editor. Apostrophes
            // inside a word stay part of its spelling.
            if (begin < end && window[begin] == '\'') begin++
            if (end > begin && window[end-1] in "'’") end--
            if (end-begin !in minimum..TypingWord.MAX_LENGTH || begin == 0 && before.length < caret ||
                end == window.length && after.length == WINDOW) return null
            val word = window.substring(begin,end)
            if (!word.first().isLetter() || !word.last().isLetter()) return null
            val preceding = window.getOrNull(begin-1)
            val following = window.getOrNull(end)
            if (unsafe(preceding) || unsafe(following) || preceding == ':' ||
                preceding == '.' && window.getOrNull(begin-2)?.isLetterOrDigit() == true ||
                following == '.' && window.getOrNull(end+1)?.isLetterOrDigit() == true) return null
            return EditorWord(caret,caret-cursor+begin,word,window.take(begin).takeLast(48),window.drop(end).take(48))
        }

        fun inspection(caret: Int, before: String, after: String): EditorWord? {
            // At a word start, an explicitly labelled insertion owns zero letters.
            if (before.length == minOf(caret, WINDOW) && before.endsWith(' ') &&
                (after.firstOrNull()?.isLetter() == true || after.startsWith(' ')) &&
                after.trimStart(' ').firstOrNull()?.isLetter() == true && before.trimEnd(' ').lastOrNull()?.isLetter() == true)
                return EditorWord(caret,caret,"",before.takeLast(48),after.take(48))
            return at(caret,before,after,1)
        }

        fun inspect(input: InputConnection, caret: Int, known: (String) -> Boolean = { true }) =
            context(input,caret)?.let { (before,after) ->
                val candidate = inspection(caret,before,after)
                // Keep correction priority at the start of an unknown word, using the same snapshot.
                if (candidate?.spelling == "" && after.firstOrNull()?.isLetter() == true &&
                    !known(after.takeWhile(::part).lowercase())) at(caret,before,after)
                else candidate
            }

        fun read(input: InputConnection,caret: Int,minimum: Int = 2): EditorWord? =
            context(input,caret)?.let { (before,after) -> at(caret,before,after,minimum) }

        private fun context(input: InputConnection,caret: Int): Pair<String,String>? {
            if (caret < 0) return null
            val near = input.getSurroundingText(WINDOW,WINDOW,0)
            if (near != null) {
                if (near.selectionStart != near.selectionEnd || near.selectionStart !in 0..near.text.length) return null
                if (near.offset >= 0) {
                    if (near.offset+near.selectionStart != caret) return null
                    val text = near.text.toString()
                    return text.take(near.selectionStart).takeLast(WINDOW) to text.drop(near.selectionEnd).take(WINDOW)
                }
            }
            // Some Compose editors omit the absolute offset. Require a bounded
            // read back to the field start, rather than assuming a relative one.
            if (caret > 4096 || !input.getSelectedText(0).isNullOrEmpty()) return null
            val left = input.getTextBeforeCursor(caret+1,0)?.toString() ?: return null
            if (left.length != caret) return null
            val right = input.getTextAfterCursor(WINDOW,0)?.toString() ?: return null
            return left.takeLast(WINDOW) to right
        }
    }

    /** One exact replacement. Never delete first or retry an uncertain edit.
     * Older editors queue the composing region and commit in the same batch. */
    fun replace(input: InputConnection,replacement: String,owns: () -> Boolean) =
        replace(input,Pick(replacement,nextCaret(replacement)-start-replacement.length,false),owns)

    fun replace(input: InputConnection,plan: Pick,owns: () -> Boolean): Boolean {
        val replacement = plan.written
        fun matches() = (if (spelling.isEmpty()) inspect(input,caret) else read(input,caret,1)) == this
        if (replacement.isBlank() || !owns() || !matches() || !owns()) return false
        input.beginBatchEdit()
        val next = plan.caret(start)
        // Android measures positive offsets from the replacement end, with 1
        // immediately after it. A rejected or delayed write must never leave
        // an independent setSelection queued against the old sentence.
        val cursor = 1 + plan.advance
        try {
            if (!owns() || !matches() || !owns() || !input.finishComposingText() || !owns()) return false
            val end = start+spelling.length
            val written = if (spelling.isEmpty()) {
                input.commitText(replacement,cursor)
            } else if (Build.VERSION.SDK_INT >= 34) {
                input.replaceText(start,end,replacement,cursor,null)
            } else {
                // Compose can queue both commands until endBatchEdit. Reading
                // inside the batch can show the old word even after success.
                if (!input.setComposingRegion(start,end)) return false
                if (!owns()) return false
                input.commitText(replacement,cursor).also { ok ->
                    if (!ok && owns()) input.finishComposingText()
                }
            }
            if (!written || !owns()) return false
        } finally { input.endBatchEdit() }

        // A length filter or rejected edit is not evidence for learning.
        // Never undo, delete or retry an uncertain edit. A delayed host
        // acknowledgement can still update the caret through the normal path.
        if (!owns()) return false
        val (before, after) = context(input,next) ?: return false
        val expected = (left + replacement + right.take(plan.advance)).takeLast(WINDOW)
        val remaining = right.drop(plan.advance)
        return owns() && before.endsWith(expected) &&
            (if (right.length < 48) after == remaining else after.startsWith(remaining))
    }
}
