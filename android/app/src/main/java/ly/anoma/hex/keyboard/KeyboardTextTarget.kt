package ly.anoma.hex.keyboard

import android.inputmethodservice.InputMethodService
import android.text.Spanned
import android.text.style.CharacterStyle
import android.text.style.SuggestionSpan
import android.view.inputmethod.InputConnection

/** Everything the keyboard engine may read from or do to the editor. The IME passes its live
 * InputConnection; a test can pass a fake. Each call reaches the field focused at that moment. */
internal interface KeyboardTextTarget {
    val connected: Boolean
    val connectionToken: Any? get() = if (connected) this else null
    fun wordAt(token: Any,caret: Int): EditorWord? = null
    fun inspectWord(token: Any,caret: Int,known: (String) -> Boolean): EditorWord? = wordAt(token,caret)
    fun liveWordAt(token: Any,caret: Int): EditorWord? = wordAt(token,caret)
    fun replaceWord(token: Any,word: EditorWord,text: EditorWord.Pick,owns: () -> Boolean): Boolean = false
    fun honeyContext(token: Any, caret: Int): Pair<String,String>? = null
    fun replaceOwned(token: Any, caret: Int, suffix: String, replacement: String): Boolean = false
    fun before(length: Int): String?
    fun after(length: Int): String?
    fun selected(): String?
    /** Whether the live selection lies at these absolute bounds; null means the editor cannot say. */
    fun selectionAt(token: Any, start: Int, end: Int): Boolean? = null
    fun dictationOutcomeWindow(token:Any,caret:Int,reach:Int):EditorWindow? = null

    /** Read one consistent draft, only at the end of an unselected field. */
    fun draftAtEnd(length: Int): String? =
        if (after(1) == "" && selected().isNullOrEmpty()) before(length) else null
    /** The whole text, or null when the app gives none or only a part. */
    fun whole(most: Int): String? = null
    /** A complete field at a known live caret, for a deliberate destructive gesture. */
    fun wholeAt(token: Any, caret: Int, most: Int): String? = null
    /** Only the same verified draft can be cleared; one attempt, never replay on an unknown result. */
    fun clearAt(token: Any, caret: Int, draft: String, most: Int): Boolean = false
    fun capsMode(mask: Int): Int
    fun commit(text: String): Boolean
    fun exchangeAt(at: Int, from: String, to: String, cursor: Int, anchor: Int): Boolean? = null
    /** Sets [text] as the editor's composing text, to be replaced whole by a later [commit] or finished as text
     * ([finishComposing]). A target that keeps no composing region (a fake, a terminal) commits it instead. */
    fun compose(text: String): Boolean = commit(text)
    /** The composing text is done: the editor keeps it as its own text (Labs › Keyboard › Hardware keyboard). */
    fun finishComposing() {}
    /** The editor underlines what stands from [start] to [end], until [finishComposing]. */
    fun mark(start: Int, end: Int): Boolean = false
    fun deleteBefore(length: Int): Boolean
    fun deleteCodePointsBefore(count: Int): Boolean
    /** Deletes this much on both sides of the cursor. */
    fun deleteAround(before: Int, after: Int): Boolean = false
    /** Whether the last [length] letters before the cursor carry more than letters: bold, a link, a mention. */
    fun styled(length: Int): Boolean = false
    fun beginBatch()
    fun endBatch()
    fun setSelection(start: Int, end: Int): Boolean
    fun performEditorAction(id: Int): Boolean
    fun defaultEditorAction(): Boolean
    fun sendKey(code: Int)
}

/** The current editor's InputConnection, looked up on every call: it changes with each field. */
internal class InputConnectionTarget(private val ime: InputMethodService) : KeyboardTextTarget {
    private val ic get() = ime.currentInputConnection
    override val connected get() = ic != null
    override val connectionToken: Any? get() = ic

    override fun wordAt(token: Any,caret: Int): EditorWord? {
        val input = ic?.takeIf { it === token } ?: return null
        return EditorWord.read(input,caret)?.takeIf { input === ic }
    }
    override fun inspectWord(token: Any,caret: Int,known: (String) -> Boolean): EditorWord? {
        // The worker receives only the connection captured by the IME thread.
        val input = token as? InputConnection ?: return null
        return EditorWord.inspect(input,caret,known)
    }
    override fun liveWordAt(token: Any,caret: Int): EditorWord? {
        val input = ic?.takeIf { it === token } ?: return null
        return EditorWord.read(input,caret,1)?.takeIf { input === ic }
    }
    override fun replaceWord(token: Any,word: EditorWord,text: EditorWord.Pick,owns: () -> Boolean): Boolean {
        val input = ic?.takeIf { it === token } ?: return false
        return word.replace(input,text) { input === ic && owns() }
    }

    // A cached cursor offset is insufficient for a destructive scrub. Require
    // the live connection to report both the same absolute caret and context.
    override fun honeyContext(token: Any, caret: Int): Pair<String,String>? {
        val input = ic ?: return null
        if (input !== token) return null
        val around = input.readWindow(96,32,0,caret,caret) ?: return null
        if (around.offset < 0 || around.selectionStart !in 0..around.text.length || around.selectionStart != around.selectionEnd ||
            around.offset + around.selectionStart != caret || input !== ic) return null
        val value = around.text.toString()
        return value.take(around.selectionStart) to value.drop(around.selectionEnd)
    }

    // Compose can queue setSelection and omit surrounding-text offsets. Use the same
    // connection for the entire batch and never retry a partially accepted edit.
    override fun replaceOwned(token: Any, caret: Int, suffix: String, replacement: String): Boolean {
        val input = ic ?: return false
        if (input !== token || suffix.isEmpty() || caret < suffix.length) return false
        input.beginBatchEdit()
        try {
            if (input !== ic || !input.getSelectedText(0).isNullOrEmpty()) return false
            val reach = minOf(caret, 128)
            val left = input.getTextBeforeCursor(reach + 1, 0)?.toString() ?: return false
            if (left.length < reach || left.length > caret || !left.endsWith(suffix) || input !== ic) return false
            if (!input.deleteSurroundingText(suffix.length, 0)) return false
            return input === ic && (replacement.isEmpty() || input.commitText(replacement, 1))
        } finally { input.endBatchEdit() }
    }
    override fun before(length: Int) = ic?.getTextBeforeCursor(length, 0)?.toString()
    override fun after(length: Int) = ic?.getTextAfterCursor(length, 0)?.toString()
    override fun selected() = ic?.getSelectedText(0)?.toString()
    override fun selectionAt(token: Any, start: Int, end: Int): Boolean? {
        val input = ic?.takeIf { it === token } ?: return false
        val around = if (android.os.Build.VERSION.SDK_INT >= 31) input.getSurroundingText(0, 0, 0) else null
        if (input !== ic) return false
        if (around != null && around.offset >= 0) return around.offset.toLong() + minOf(around.selectionStart, around.selectionEnd) == start.toLong() &&
            around.offset.toLong() + maxOf(around.selectionStart, around.selectionEnd) == end.toLong()
        val full = input.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        if (input !== ic) return false
        return full?.takeIf { it.startOffset == 0 && it.partialStartOffset < 0 }?.let {
            minOf(it.selectionStart, it.selectionEnd) == start && maxOf(it.selectionStart, it.selectionEnd) == end
        }
    }
    override fun dictationOutcomeWindow(token:Any,caret:Int,reach:Int):EditorWindow? {
        val input=ic?.takeIf{it===token}?:return null
        if(caret<0||reach !in 1..4096)return null
        val window=runCatching{input.readWindow(reach,reach,0,caret,caret,legacyPrefixLimit=reach+1)}.getOrNull()?:return null
        return window.takeIf{input===ic&&it.offset>=0&&it.selectionStart==it.selectionEnd&&
            it.selectionStart in 0..it.text.length&&it.offset.toLong()+it.selectionStart==caret.toLong()&&
            it.text.length<=2*reach}
    }
    override fun draftAtEnd(length: Int): String? {
        val input = ic ?: return null
        // Android 12+ can answer all three questions in one round trip. Some
        // editors only implement the older before/after/selection protocol.
        val near = if (android.os.Build.VERSION.SDK_INT >= 31) input.getSurroundingText(length, 1, 0) else null
        if (input !== ic) return null
        if (near == null) return super.draftAtEnd(length)?.takeIf { input === ic }
        if (near.selectionStart != near.selectionEnd || near.selectionEnd != near.text.length) return null
        return near.text.toString().takeLast(length)
    }
    override fun whole(most: Int): String? {
        val input = ic ?: return null
        val text = input.getExtractedText(android.view.inputmethod.ExtractedTextRequest().apply { hintMaxChars = most + 1 }, 0) ?: return null
        // A part says where it starts, or that it only covers a change.
        if (input !== ic || text.startOffset != 0 || text.partialStartOffset >= 0) return null
        val said = text.text?.toString() ?: return null
        // Some editors give a window without saying so: what stands around the cursor has to be in it, and nothing after it.
        val end = maxOf(text.selectionStart, text.selectionEnd)
        if (said.length > most || end !in 0..said.length) return null
        val after = input.getTextAfterCursor(said.length - end + 1, 0) ?: return null
        return said.takeIf { after.toString() == said.substring(end) }
    }
    override fun wholeAt(token: Any, caret: Int, most: Int): String? {
        val input = ic?.takeIf { it === token } ?: return null
        return wholeAt(input, caret, most)
    }
    private fun wholeAt(input: InputConnection, caret: Int, most: Int): String? {
        if (caret !in 0..most || input !== ic) return null
        // Many editors do not implement ExtractedText. A complete, absolutely located surrounding window is equally useful.
        val around = if (android.os.Build.VERSION.SDK_INT >= 31) input.getSurroundingText(caret + 1, most - caret + 1, 0) else null
        if (around != null && around.offset >= 0 && (around.selectionStart != around.selectionEnd ||
            around.selectionStart !in 0..around.text.length || around.offset.toLong() + around.selectionStart != caret.toLong())) return null
        val value = around?.takeIf { it.offset == 0 && it.selectionStart == caret && it.selectionEnd == caret }?.text?.toString()
            ?: input.getExtractedText(android.view.inputmethod.ExtractedTextRequest().apply { hintMaxChars = most + 1 }, 0)
                ?.takeIf { it.startOffset == 0 && it.partialStartOffset < 0 && it.selectionStart == caret && it.selectionEnd == caret }
                ?.text?.toString() ?: return null
        if (input !== ic || value.length > most || caret > value.length) return null
        // A window can be shorter than requested. Independently confirm both boundaries and the collapsed selection.
        if (!input.getSelectedText(0).isNullOrEmpty() || input.getTextBeforeCursor(caret + 1, 0)?.toString() != value.substring(0, caret) ||
            input.getTextAfterCursor(value.length - caret + 1, 0)?.toString() != value.substring(caret)) return null
        return value.takeIf { input === ic }
    }
    override fun clearAt(token: Any, caret: Int, draft: String, most: Int): Boolean {
        val input = ic?.takeIf { it === token } ?: return false
        // Finish a composing region before removing both sides of the caret; finishing must not change the draft.
        if (draft.isEmpty() || wholeAt(input, caret, most) != draft || !input.finishComposingText() || wholeAt(input, caret, most) != draft) return false
        if (input !== ic || !input.deleteSurroundingText(caret, draft.length - caret)) return false
        return wholeAt(input, 0, most) == ""
    }
    override fun capsMode(mask: Int) = ic?.getCursorCapsMode(mask) ?: 0
    override fun commit(text: String) = ic?.commitText(text, 1) ?: false
    override fun exchangeAt(at: Int, from: String, to: String, cursor: Int, anchor: Int): Boolean? {
        val input = ic ?: return false
        return exchange(input, at, from, to, cursor, anchor)
    }
    // The word a physical keyboard is typing (Labs › Keyboard › Hardware keyboard), replaced whole each letter.
    override fun compose(text: String) = ic?.setComposingText(text, 1) ?: false
    override fun finishComposing() { ic?.finishComposingText() }
    override fun mark(start: Int, end: Int) = ic?.setComposingRegion(start, end) ?: false
    override fun deleteBefore(length: Int) = ic?.deleteSurroundingText(length, 0) ?: false
    override fun deleteCodePointsBefore(count: Int) = ic?.deleteSurroundingTextInCodePoints(count, 0) ?: false
    override fun deleteAround(before: Int, after: Int) = ic?.deleteSurroundingText(before, after) ?: false
    override fun styled(length: Int): Boolean {
        val text = ic?.getTextBeforeCursor(length, InputConnection.GET_TEXT_WITH_STYLES) as? Spanned ?: return false
        return text.getSpans(0, text.length, CharacterStyle::class.java).any { it !is SuggestionSpan }
    }
    override fun beginBatch() { ic?.beginBatchEdit() }
    override fun endBatch() { ic?.endBatchEdit() }
    override fun setSelection(start: Int, end: Int) = ic?.setSelection(start, end) ?: false
    override fun performEditorAction(id: Int) = ic?.performEditorAction(id) ?: false
    override fun defaultEditorAction() = ime.sendDefaultEditorAction(true)
    override fun sendKey(code: Int) = ime.sendDownUpKeyEvents(code)
}
