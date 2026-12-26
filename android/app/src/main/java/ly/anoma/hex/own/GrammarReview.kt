package ly.anoma.hex.own

import android.os.Build
import android.view.View
import android.view.inputmethod.InputConnection
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.R
import ly.anoma.hex.own.Grammar.Issue
import java.util.concurrent.Executor

/** A field or selection as the editor supplied it. Offsets and comparison include whitespace.
 * No document-wide delete/paste, even when changing a single word in a rich text editor. */
private data class Draft(val text: String, val offset: Int, val start: Int, val end: Int) {
    val selected get() = start != end

    fun changed(issue: Issue): Draft {
        val delta = issue.suggestion.length - issue.original.length
        fun moved(position: Int) = when {
            position <= offset + issue.start -> position
            position >= offset + issue.end -> position + delta
            else -> offset + issue.start + issue.suggestion.length
        }
        return copy(text = text.replaceRange(issue.start, issue.end, issue.suggestion), start = moved(start), end = moved(end))
    }

    fun apply(input: InputConnection, issue: Issue, next: Draft): Boolean {
        val from = offset + issue.start
        val to = offset + issue.end
        input.beginBatchEdit()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                if (!input.replaceText(from, to, issue.suggestion, 1, null)) return false
            } else {
                if (!input.finishComposingText() || !input.setSelection(from, to)) return false
                if (input.getSelectedText(0)?.toString() != issue.original || !input.commitText(issue.suggestion, 1)) {
                    input.setSelection(start, end)
                    return false
                }
            }
            input.setSelection(next.start, next.end)
        } finally { input.endBatchEdit() }
        return true
    }

    companion object {
        const val LIMIT = 4000
        fun read(input: InputConnection, start: Int, end: Int): Draft? {
            if (start < 0 || end < 0 || kotlin.math.abs(end - start) > LIMIT) return null
            val reach = if (start == end) LIMIT + 1 else 0
            val window = input.getSurroundingText(reach, reach, 0) ?: return null
            val left = minOf(window.selectionStart, window.selectionEnd)
            val right = maxOf(window.selectionStart, window.selectionEnd)
            val offset = if (window.offset >= 0) window.offset else minOf(start, end) - left
            if (offset < 0 || offset + left != minOf(start, end) || offset + right != maxOf(start, end)) return null
            if (left != right) return Draft(window.text.subSequence(left, right).toString(), offset + left, start, end)
            return Draft(window.text.toString(), offset, start, end)
        }
    }
}

/** Live checks run after a pause on the existing word worker. The review re-reads on open, before
 * each edit and before undo. Dropping the keyboard or switching editors drops every draft. */
internal class GrammarReview(private val ime: HexKeyboard, private val host: View,
                             private val worker: Executor, private val count: (Int) -> Unit,
                             watchingCursor: () -> Boolean) {
    enum class State { Ready, Empty, Unavailable, TooLong, Changed, Applied, Ignored }
    var state = State.Ready
        private set
    var issues = emptyList<Issue>()
        private set
    var index = 0
        private set
    private var draft: Draft? = null
    private val marks = GrammarMarks(ime, host, watchingCursor)
    private val undo = ArrayDeque<Issue>()
    private var ignored = emptySet<Issue>()
    val canUndo get() = undo.isNotEmpty()
    val selected get() = draft?.selected == true
    val current get() = issues.getOrNull(index)
    private var paused = false
    val muted get() = paused
    @Volatile private var generation = 0
    private val check = Runnable {
        if (!host.isShown || !ime.isInputViewShown || !ime.engine.quickGrammarAllowed || paused || !Grammar.live(ime)) return@Runnable
        val input = ime.currentInputConnection ?: return@Runnable
        val start = ime.engine.selectionStart
        val end = ime.engine.selectionEnd
        val skipped = ignored
        val at = generation
        worker.execute {
            if (at != generation) return@execute
            val read = runCatching { Draft.read(input, start, end) }.getOrNull()
            val found = if (read == null || read.text.length > Draft.LIMIT) emptyList()
                else runCatching { GrammarSettings.check(ime, read.text).filterNot { it in skipped } }.getOrDefault(emptyList())
            host.post {
                if (generation == at && host.isShown && ime.engine.quickGrammarAllowed && ime.currentInputConnection === input) {
                    count(found.size)
                    if (read != null && found.isNotEmpty()) marks.show(read.offset, found) { generation == at && this.read() == read }
                }
            }
        }
    }
    fun schedule() {
        marks.clear()
        generation++
        host.removeCallbacks(check)
        if (!paused && ime.engine.quickGrammarAllowed && Grammar.live(ime)) host.postDelayed(check, GrammarSettings.pause(ime).toLong())
        else count(0)
    }
    fun cancel() {
        marks.clear()
        generation++
        host.removeCallbacks(check)
        count(0)
    }
    fun reset() {
        cancel()
        leave()
        ignored = emptySet()
        paused = false
    }
    private var reviewId = 0
    var checking = false
        private set
    var feedback: Int? = null
        private set
    val canCheck get() = draft != null && !checking
    val quick get() = ime.engine.quickGrammarAllowed

    fun stopReview() {
        reviewId++
        if (checking) Rewriter.stop()
        checking = false
        feedback = null
    }

    /** Only explicit requests use a model. Revalidate the editor after the asynchronous answer. */
    fun deeper(redraw: () -> Unit) {
        val before = draft ?: return
        if (!canCheck || !ime.engine.grammarAllowed) return
        if (read() != before) { leave(); state = State.Changed; redraw(); return }
        val id = ++reviewId
        checking = true
        feedback = null
        redraw()
        var answer = ""
        Rewriter.start(ime, Way.Fix.asks, before.text, true, { answer = it }) { end ->
            val extra = if (end == Rewriter.End.Done) GrammarEdits.compare(before.text, answer) else null
            host.post {
                if (id != reviewId || !checking) return@post
                checking = false
                Language.leaveWriters()
                if (read() != before) { leave(); state = State.Changed; redraw(); return@post }
                val accepted = extra.orEmpty().filter { item ->
                    item !in ignored && issues.none { it.start < item.end && item.start < it.end }
                }
                issues = (issues + accepted).sortedBy { it.start }
                if (accepted.isNotEmpty()) index = issues.indexOf(accepted.first())
                feedback = when {
                    end == Rewriter.End.NoRoom -> R.string.own_rewrite_memory
                    end == Rewriter.End.TooLong -> R.string.grammar_shorter
                    extra == null -> R.string.grammar_model_failed
                    accepted.isEmpty() -> R.string.grammar_model_no_more
                    else -> R.string.grammar_model_more
                }
                redraw()
            }
        }
    }

    fun anchor(info: android.view.inputmethod.CursorAnchorInfo?) = marks.cursor(info)

    fun highlight() {
        marks.clear()
        val snapshot = draft ?: return
        val issue = current ?: return
        if (!paused) host.post {
            if (draft === snapshot && current === issue && !paused)
                marks.show(snapshot.offset, listOf(issue)) { read() == snapshot }
        }
    }

    fun leave() {
        marks.clear()
        stopReview()
        draft = null
        undo.clear()
        issues = emptyList()
        index = 0
    }
    private fun read(): Draft? {
        if (!ime.engine.grammarAllowed) return null
        val input = ime.currentInputConnection ?: return null
        return runCatching { Draft.read(input, ime.engine.selectionStart, ime.engine.selectionEnd) }.getOrNull()
    }
    fun open() {
        leave()
        ime.engine.unmark()
        val now = read()
        state = when {
            kotlin.math.abs(ime.engine.selectionStart - ime.engine.selectionEnd) > Draft.LIMIT -> State.TooLong
            now == null -> State.Unavailable
            now.text.length > Draft.LIMIT -> State.TooLong
            now.text.isBlank() -> State.Empty
            else -> State.Ready
        }
        if (state == State.Ready && now != null) {
            draft = now
            issues = if (quick) GrammarSettings.check(ime, now.text) else emptyList()
            // Manually reopening the panel lets you reconsider an ignored suggestion.
            ignored = emptySet()
        }
    }
    fun next() { if (issues.isNotEmpty()) index = (index + 1) % issues.size }
    fun ignore() {
        val one = current ?: return
        ignored = ignored + one
        issues = issues - one
        if (index >= issues.size) index = 0
        state = State.Ignored
    }
    fun settings() = ime.openSettings(ly.anoma.hex.MainActivity.PAGE_WRITING)
    fun pause() { paused = !paused }

    fun change(revert: Boolean) {
        val one = (if (revert) undo.lastOrNull() else current) ?: return
        val before = draft ?: return
        val input = ime.currentInputConnection
        if (input == null || read() != before) { leave(); state = State.Changed; return }
        stopReview()
        val after = before.changed(one)
        ime.engine.pasted()
        val done = runCatching { before.apply(input, one, after) }.getOrDefault(false)
        if (!done || runCatching { Draft.read(input, after.start, after.end) }.getOrNull() != after) { leave(); state = State.Unavailable; return }
        if (revert) undo.removeLast()
        else undo.addLast(one.copy(original = one.suggestion, suggestion = one.original))
        // Rebase ignored ranges for an edit before them. No saved grammar decisions across fields.
        ignored = ignored.mapTo(mutableSetOf()) { if (it.start >= one.end)
            it.copy(start = it.start + one.suggestion.length - one.original.length) else it }
        draft = after
        val basic = if (quick) GrammarSettings.check(ime, after.text).filterNot { it in ignored } else emptyList()
        val remaining = issues.filter { it.kind == R.string.grammar_model &&
            (it.end <= one.start || it.start >= one.end) }.map {
            if (it.start >= one.end) it.copy(start = it.start + one.suggestion.length - one.original.length) else it
        }
        issues = (basic + remaining.filter { item -> basic.none { it.start < item.end && item.start < it.end } }).sortedBy { it.start }
        index = issues.indexOfFirst { it.start >= one.start }.coerceAtLeast(0)
        state = if (revert) State.Ready else State.Applied
    }

    /** A short excerpt around the replacement, preserving whitespace and intact words. */
    fun context(one: Issue): Pair<String, String> {
        val text = draft?.text ?: return "" to ""
        val left = text.substring(0, one.start).substringAfterLast('\n')
        val right = text.substring(one.end).substringBefore('\n')
        return (if (left.length > 23) "…" + left.takeLast(23).substringAfter(' ', "") else left) to
            (if (right.length > 23) right.take(23).substringBeforeLast(' ', "") + "…" else right)
    }
}
