package ly.anoma.hex.keyboard

import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.inputmethod.InputConnection
import android.view.inputmethod.SurroundingText

/**
 * Lend a multiline editor a temporary composing suffix so it can lay out and scroll its own text.
 * The engine continues to work at the original caret. Never replace a selection or another word.
 */
internal class EditorPreview(private val ime: HexKeyboard) {
    private data class Tail(val input: InputConnection, val start: Int, val prefix: String,
                            val text: String, val speech: Boolean) {
        val end get() = start + text.length
        val caret get() = if (speech) end else start

        fun inspect(): SurroundingText? {
            val window = input.getSurroundingText(text.length + CONTEXT, text.length + 1, 0) ?: return null
            val left = start - prefix.length - window.offset
            if (window.offset < 0 || left < 0 || window.offset + window.text.length != end) return null
            if (!window.text.toString().regionMatches(left, prefix + text, 0, prefix.length + text.length)) return null
            return window
        }
    }

    private companion object {
        const val CONTEXT = 48
        const val LIMIT = 1500
    }

    @Volatile private var tail: Tail? = null
    val active get() = tail != null
    val predicting get() = tail?.let { !it.speech && it.input === ime.currentInputConnection } == true

    // A background grammar check may read while a phrase is visible.
    fun original(input: InputConnection, offset: Int, value: String): String {
        val old = tail ?: return value
        if (input !== old.input || offset + value.length != old.end || !value.endsWith(old.text)) return value
        return value.dropLast(old.text.length)
    }

    fun show(value: String, speech: Boolean, opacity: Int): Boolean {
        val input = ime.currentInputConnection ?: return false
        val start = ime.engine.selectionStart
        val type = ime.currentInputEditorInfo?.inputType ?: return false
        if (value.isBlank() || value.length > LIMIT || !ime.engine.canPreviewInEditor || start < 0 ||
            type and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0) return false
        val old = tail
        val prefix = if (old == null) {
            val prior = input.getSurroundingText(CONTEXT, 1, 0) ?: return false
            if (prior.offset < 0 || prior.selectionStart != prior.selectionEnd ||
                prior.selectionEnd != prior.text.length || prior.offset + prior.text.length != start) return false
            prior.text.toString().takeLast(CONTEXT)
        } else {
            if (old.input !== input || old.speech != speech || old.start != start) return false
            val current = old.inspect() ?: return false
            if (current.selectionStart != current.selectionEnd || current.offset + current.selectionEnd != old.caret) return false
            old.prefix
        }
        val text = if (speech) dictationInsertion(value, prefix, null, false) else value
        if (old?.text == text) return true
        val styled = SpannableString(text).apply {
            val color = ((255 * opacity / 100) shl 24) or 0x808080
            setSpan(ForegroundColorSpan(color), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val next = Tail(input, start, prefix, text, speech)
        input.beginBatchEdit()
        try {
            // Mark the verified range explicitly. Some editors end composition between partials.
            if (old == null) input.finishComposingText()
            else if (!input.setComposingRegion(old.start, old.end)) return false
            tail = next
            if (!input.setComposingText(styled, if (speech) 1 else 0)) { tail = old; return false }
        } finally { input.endBatchEdit() }
        val placed = next.inspect()
        if (placed == null || placed.selectionStart != placed.selectionEnd || placed.offset + placed.selectionEnd != next.caret) {
            clear()
            return false
        }
        return true
    }

    /** Consume our own cursor notifications. Remap a real selection around the removed suffix. */
    fun moved(start: Int, end: Int): Boolean {
        val old = tail ?: return false
        if (old.input !== ime.currentInputConnection) { tail = null; return false }
        if (start == old.caret && end == start) return true
        // A batched replacement can report an older partial after the next one has appeared.
        val current = old.inspect()
        if (current != null && current.selectionStart == current.selectionEnd &&
            current.selectionEnd + current.offset == old.caret) return true
        val removed = clear()
        // Let the engine see edits that moved back into the real draft even if
        // removal leaves the selection unchanged and Android sends no second update.
        return removed && (start > old.start || end > old.start)
    }

    /** Only delete the exact suffix still attached to its original context. */
    fun clear(): Boolean {
        val old = tail ?: return false
        tail = null
        if (old.input !== ime.currentInputConnection) return false
        val current = old.inspect() ?: return false
        val a = current.offset + current.selectionStart
        val b = current.offset + current.selectionEnd
        val input = old.input
        input.beginBatchEdit()
        try {
            input.finishComposingText()
            if (a == b && a == old.end) return input.deleteSurroundingText(old.text.length, 0)
            if (a == b && a == old.start) return input.deleteSurroundingText(0, old.text.length)
            if (!input.setSelection(old.start, old.end) || !input.commitText("", 1)) return false
            input.setSelection(minOf(a, old.start), minOf(b, old.start))
            return true
        } finally { input.endBatchEdit() }
    }
}
