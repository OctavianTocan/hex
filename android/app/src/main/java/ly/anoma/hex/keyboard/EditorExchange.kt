package ly.anoma.hex.keyboard

import android.os.Build
import android.view.inputmethod.InputConnection

/**
 * Verify a replacement between unchanged neighbors. InputConnection can report success
 * even if a length filter dropped part of the text. Read outside the batch so editors
 * that queue batched edits get a chance to apply them. Null means no inspection was
 * possible and no edit was attempted. Never retry a write with an unknown outcome.
 */
internal fun exchange(input: InputConnection, at: Int, from: String, to: String, cursor: Int, anchor: Int,
                      nextStart: Int = at + to.length, nextEnd: Int = nextStart): Boolean? {
    if (at < 0 || cursor < 0 || anchor < 0) return null
    val left = minOf(cursor, anchor)
    val right = maxOf(cursor, anchor)
    val context = input.readWindow(32 + maxOf(0, left - at), 32 + maxOf(0, at + from.length - right), 0, cursor, anchor)
        ?: return null
    if (context.offset < 0) return null
    if (context.offset + minOf(context.selectionStart, context.selectionEnd) != left ||
        context.offset + maxOf(context.selectionStart, context.selectionEnd) != right) return false
    val original = context.text.toString()
    val first = at - context.offset
    if (first < 0 || !original.regionMatches(first, from, 0, from.length)) return false
    val before = original.substring(0, first).takeLast(32)
    val after = original.substring(first + from.length).take(32)

    fun write(old: String, replacement: String, selected: Boolean): Boolean {
        if (!input.finishComposingText()) return false
        if (selected) return input.commitText(replacement, 1)
        if (Build.VERSION.SDK_INT >= 34) return input.replaceText(at, at + old.length, replacement, 1, null)
        if (!input.setSelection(at, at + old.length)) return false
        val check = input.readWindow(0, 0, 0, at, at + old.length) ?: return false
        if (check.offset != at || check.selectionStart != 0 || check.selectionEnd != old.length ||
            check.text.toString() != old) return false
        return input.commitText(replacement, 1)
    }

    fun received(length: Int): String? {
        val window = input.readWindow(length + before.length, 32, 0) ?: return null
        val start = at - window.offset
        val caret = window.selectionEnd
        val actual = window.text.toString()
        if (window.offset < 0 || caret != window.selectionStart || caret > actual.length ||
            start !in before.length..caret || !actual.regionMatches(start - before.length, before, 0, before.length) ||
            actual.substring(caret).take(after.length) != after ||
            (after.length < 32 && actual.length - caret != after.length)) return null
        return actual.substring(start, caret)
    }

    if (!write(from, to, left == at && right == at + from.length)) {
        input.setSelection(cursor, anchor)
        return false
    }
    val actual = received(maxOf(to.length, to.uppercase().length)) ?: return false
    // A field that writes everything in capitals dropped nothing.
    if (actual == to || actual.length == to.length && actual == to.uppercase()) {
        if (nextStart != at + to.length || nextEnd != nextStart) input.setSelection(nextStart, nextEnd)
        return true
    }
    // Roll back only a confirmed filtered prefix. Leave an unrelated edit alone.
    if (actual == from || ((to.startsWith(actual, ignoreCase = true) || to.uppercase().startsWith(actual)) &&
            write(actual, from, actual.isEmpty()) && received(from.length) == from)) {
        input.setSelection(cursor, anchor)
    }
    return false
}
