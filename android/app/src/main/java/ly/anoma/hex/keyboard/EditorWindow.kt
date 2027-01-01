package ly.anoma.hex.keyboard

import android.os.Build
import android.text.SpannableStringBuilder
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/** Framework SurroundingText is API31+. The older protocol verifies the absolute selection with a bounded read back
 * to the start, preserving styled slices. Never guess a destructive edit's offset from a truncated cursor window.
 * An optional extracted snapshot is used only by the already-explicit composing/rewrite transaction, not field hints. */
internal data class EditorWindow(val text: CharSequence, val selectionStart: Int, val selectionEnd: Int, val offset: Int)
private const val LEGACY_LIMIT = 10_000
internal fun InputConnection.readWindow(before: Int, after: Int, flags: Int, expectedStart: Int? = null, expectedEnd: Int? = null,
                                        legacyPrefixLimit: Int = LEGACY_LIMIT): EditorWindow? {
    if (before < 0 || after < 0) return null
    if (Build.VERSION.SDK_INT >= 31) return getSurroundingText(before, after, flags)?.let { EditorWindow(it.text, it.selectionStart, it.selectionEnd, it.offset) }
    val requestedFlags = flags
    return runCatching {
        val extracted = if (expectedStart == null || expectedEnd == null) getExtractedText(ExtractedTextRequest().apply {
            hintMaxChars = LEGACY_LIMIT + 1; hintMaxLines = 64; this.flags = requestedFlags
        }, 0)?.takeIf { it.startOffset == 0 && it.partialStartOffset < 0 && (it.text?.length ?: Int.MAX_VALUE) <= LEGACY_LIMIT } else null
        val start = expectedStart ?: extracted?.selectionStart ?: return null
        val end = expectedEnd ?: extracted?.selectionEnd ?: return null
        val left = minOf(start, end); val right = maxOf(start, end)
        if (left < 0 || left >= legacyPrefixLimit || left >= LEGACY_LIMIT || right - left > LEGACY_LIMIT) return null
        val full = getTextBeforeCursor(left + 1, flags) ?: return null
        if (full.length != left) return null
        val selected = getSelectedText(flags) ?: ""
        if (selected.length != right - left) return null
        if (extracted != null) {
            val snapshot = extracted.text?.toString() ?: return null
            if (right > snapshot.length || snapshot.substring(0, left) != full.toString() || snapshot.substring(left, right) != selected.toString()) return null
        }
        val prior = full.subSequence((full.length - before).coerceAtLeast(0), full.length)
        val next = if (after == 0) "" else getTextAfterCursor(after, flags) ?: return null
        val text = SpannableStringBuilder().append(prior).append(selected).append(next)
        val a = prior.length + if (start > end) selected.length else 0
        val b = prior.length + if (end > start) selected.length else 0
        EditorWindow(text, a, b, left - prior.length)
    }.getOrNull()
}
