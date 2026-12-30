package ly.anoma.hex.keyboard

import android.text.InputType
import android.os.Build
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.SurroundingText

/**
 * Lend a multiline editor a temporary composing suffix so it can lay out and scroll its own text.
 * The engine continues to work at the original caret. Never replace a selection or another word.
 */
internal class EditorPreview(private val ime: HexKeyboard) {
    private data class Tail(val input: InputConnection, val start: Int, val prefix: String,
                            val text: String, val speech: Boolean, val owner: Any, val color: Int) {
        val end get() = start + text.length
        val caret get() = if (speech) end else start

        // A tap can move the selection all the way to the start of the message.
        // Include the complete original range even when it is now far beyond the caret.
        fun window(): SurroundingText? {
            val near = input.getSurroundingText(text.length + CONTEXT, text.length + 1, InputConnection.GET_TEXT_WITH_STYLES) ?: return null
            if (near.offset < 0) return null
            if (near.offset + near.text.length >= end) return near
            val after = end - near.offset - maxOf(near.selectionStart, near.selectionEnd) + 1
            if (after <= text.length + 1 || after > MAX_START + LIMIT + 1) return near
            return input.getSurroundingText(text.length + CONTEXT, after, InputConnection.GET_TEXT_WITH_STYLES)
        }

        fun suffix(window: SurroundingText): String? {
            val left = start - prefix.length - window.offset
            if (window.offset < 0 || left < 0) return null
            val value = window.text.toString()
            if (!value.regionMatches(left, prefix, 0, prefix.length)) return null
            return value.substring(left + prefix.length)
        }

        /** Whether the app still shows it in its faded colour. One that answers without styles can't be known to. */
        fun faded(window: SurroundingText): Boolean {
            val all = window.text as? android.text.Spanned ?: return false
            val from = start - window.offset
            return from >= 0 && from + text.length <= all.length &&
                all.getSpans(from, from + text.length, android.text.style.ForegroundColorSpan::class.java).any { it.foregroundColor == color }
        }

        fun inspect() = window()?.takeIf { suffix(it) == text }
    }

    private companion object {
        const val CONTEXT = 48
        const val LIMIT = 1500
        const val MAX_START = 8000
    }

    @Volatile private var tail: Tail? = null
    private var filtered = false
    var uncertainSpeech = false
        private set
    private var ink: Int? = null
    /** Apps that took the draft and dropped its colour, WhatsApp among them: there it would look like text already typed.
     * Only in memory. The draft is drawn over their field instead. */
    private val unfaded = HashSet<String>()
    private fun app() = ime.currentInputEditorInfo?.packageName.orEmpty()
    /** Some apps restyle their text a moment later. True when [owner]'s draft has lost its colour since: it is taken out. */
    fun lostColor(owner: Any): Boolean {
        val now = tail?.takeIf { it.owner === owner } ?: return false
        val window = now.inspect() ?: return false
        if (now.faded(window)) return false
        unfaded += app()
        clear()
        return true
    }
    fun newField() { filtered = false; uncertainSpeech = false; ink = null }

    fun sampleInk() {
        if (Build.VERSION.SDK_INT < 34 || !ime.engine.previewsAllowed) return
        runCatching {
            ime.currentInputConnection?.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE,
                InputConnection.CURSOR_UPDATE_FILTER_TEXT_APPEARANCE)
        }
    }

    fun anchor(info: CursorAnchorInfo?) {
        if (Build.VERSION.SDK_INT >= 34 && tail == null && info?.selectionStart == ime.engine.selectionStart)
            info?.textAppearanceInfo?.let { ink = PreviewInk.usable(it.textColor) }
    }
    fun predictionColor(opacity: Int) = PreviewInk.predictionColor(opacity, ink)
    val active get() = tail != null
    val predicting get() = tail?.let { !it.speech && it.input === ime.currentInputConnection } == true

    // A background grammar check may read while a phrase is visible.
    fun original(input: InputConnection, offset: Int, value: String): String {
        val old = tail ?: return value
        if (input !== old.input || offset + value.length != old.end || !value.endsWith(old.text)) return value
        return value.dropLast(old.text.length)
    }

    fun show(value: String, speech: Boolean, opacity: Int, owner: Any = this): Boolean {
        val input = ime.currentInputConnection ?: return false
        val start = ime.engine.selectionStart
        val type = ime.currentInputEditorInfo?.inputType ?: return false
        if (filtered || app() in unfaded || uncertainSpeech || value.isBlank() || value.length > LIMIT || !ime.engine.canPreviewInEditor || start < 0 || !speech && start > MAX_START ||
            type and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0) return false
        val old = tail
        val prefix = if (old == null) {
            if (ime.editorComposing) return false
            val prior = input.getSurroundingText(CONTEXT, 1, 0) ?: return false
            if (prior.offset < 0 || prior.selectionStart != prior.selectionEnd ||
                prior.selectionEnd != prior.text.length || prior.offset + prior.text.length != start) return false
            prior.text.toString().takeLast(CONTEXT)
        } else {
            if (old.owner !== owner || old.input !== input || old.speech != speech || old.start != start) return false
            val current = old.inspect() ?: return false
            if (current.selectionStart != current.selectionEnd || current.offset + current.selectionEnd != old.caret) return false
            if (!old.faded(current)) { unfaded += app(); clear(); return false }
            old.prefix
        }
        val text = if (speech) dictationInsertion(value, prefix, null, false) else value
        if (old?.text == text) return true
        val styled = PreviewInk.style(text, opacity, ink)
        val next = Tail(input, start, prefix, text, speech, owner, predictionColor(opacity))
        input.beginBatchEdit()
        try {
            // Mark the verified range explicitly. Some editors end composition between partials.
            if (ime.currentInputConnection !== input) return false
            if (old != null && !input.setComposingRegion(old.start, old.end)) return false
            tail = next
            if (!input.setComposingText(styled, if (speech) 1 else 0)) { tail = old; return false }
        } finally { input.endBatchEdit() }
        val placed = next.window()
        val written = placed?.let(next::suffix)
        if (placed == null || written != text || placed.selectionStart != placed.selectionEnd || placed.offset + placed.selectionEnd != next.caret) {
            // Only the immediate readback at the original boundary can establish
            // ownership after a length or capitalization filter. Fall back to the
            // visual preview for subsequent partials in this editor.
            filtered = true
            if (!written.isNullOrEmpty() && placed.selectionStart == placed.selectionEnd &&
                placed.offset + placed.selectionEnd == (if (speech) start + written.length else start) &&
                (text.startsWith(written, ignoreCase = true) || text.uppercase().startsWith(written))) {
                tail = next.copy(text = written)
            }
            clear()
            return false
        }
        if (!next.faded(placed)) { unfaded += app(); clear(); return false }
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
        val removed = clear(current)
        // Let the engine see edits that moved back into the real draft even if
        // removal leaves the selection unchanged and Android sends no second update.
        return removed && (start > old.start || end > old.start)
    }

    /** Only delete the exact suffix still attached to its original context. */
    fun clearOwned(owner: Any) { if (tail?.owner === owner) clear() }
    fun clear(): Boolean = clear(null)

    private fun clear(verified: SurroundingText?): Boolean {
        val old = tail ?: return false
        if (old.speech) uncertainSpeech = true
        if (old.input !== ime.currentInputConnection) { tail = null; return false }
        val current = verified ?: old.inspect() ?: old.inspect()
        if (current == null) {
            // The editor may already own a different composition.
            tail = null
            return false
        }
        tail = null
        val a = current.offset + current.selectionStart
        val b = current.offset + current.selectionEnd
        val input = old.input
        input.beginBatchEdit()
        try {
            if (input !== ime.currentInputConnection || !input.setComposingRegion(old.start,old.end)) return false
            if (input !== ime.currentInputConnection || !input.commitText("",1)) return false
            val restored = a == b && (a == old.start || a == old.end) ||
                input.setSelection(minOf(a, old.start), minOf(b, old.start))
            if (old.speech && restored) uncertainSpeech = false
            return restored
        } finally { input.endBatchEdit() }
    }
}
