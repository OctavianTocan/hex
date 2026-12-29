package ly.anoma.hex.own

import ly.anoma.hex.keyboard.exchange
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

    fun apply(input: InputConnection, issue: Issue, next: Draft): Boolean =
        exchange(input, offset + issue.start, issue.original, issue.suggestion, start, end, next.start, next.end) == true

    companion object {
        const val LIMIT = 4000
        fun read(input: InputConnection, start: Int, end: Int, preview: ly.anoma.hex.keyboard.EditorPreview? = null): Draft? {
            if (start < 0 || end < 0 || kotlin.math.abs(end - start) > LIMIT) return null
            val reach = if (start == end) LIMIT + 1 else 0
            val window = input.getSurroundingText(reach, reach, 0) ?: return null
            val left = minOf(window.selectionStart, window.selectionEnd)
            val right = maxOf(window.selectionStart, window.selectionEnd)
            val offset = if (window.offset >= 0) window.offset else minOf(start, end) - left
            if (offset < 0 || offset + left != minOf(start, end) || offset + right != maxOf(start, end)) return null
            if (left != right) return Draft(window.text.subSequence(left, right).toString(), offset + left, start, end)
            val text = window.text.toString()
            return Draft(preview?.original(input, offset, text) ?: text, offset, start, end)
        }
    }
}

/** Live checks run after a pause on the existing word worker. The review re-reads on open, before
 * each edit and before undo. Dropping the keyboard or switching editors drops every draft. */
internal class GrammarReview(private val ime: HexKeyboard, private val host: View,
                             private val worker: Executor, private val count: (Int) -> Unit,
                             updates: ly.anoma.hex.keyboard.CursorUpdates) {
    enum class State { Ready, Empty, Unavailable, TooLong, Changed, Applied, Ignored }
    var state = State.Ready
        private set
    var issues = emptyList<Issue>()
        private set
    var index = 0
        private set
    private var draft: Draft? = null
    private val marks = GrammarMarks(ime, host, updates)
    private val undo = ArrayDeque<Issue>()
    private var ignored = emptySet<Issue>()
    val canUndo get() = undo.isNotEmpty()
    val selected get() = draft?.selected == true
    val current get() = issues.getOrNull(index)
    private var paused = false
    val muted get() = paused
    @Volatile private var generation = 0
    private var automaticTurn: Int? = null
    private var saved: Draft? = null
    private var additions = emptyList<Issue>()
    private var later: Runnable? = null
    private fun active(at: Int) = generation == at && host.isShown && ime.isInputViewShown &&
        ime.engine.grammarAllowed && !paused && enabled() && !ime.voiceEdit.working
    private fun enabled() = Grammar.live(ime) || GrammarSettings.automatic(ime)
    private fun combine(quick: List<Issue>, extra: List<Issue>): List<Issue> {
        val merged = quick.toMutableList()
        for (item in extra) {
            if (item in ignored) continue
            val collisions = merged.filter { it.start < item.end && item.start < it.end }
            if (collisions.isEmpty()) {
                merged.add(item)
                continue
            }
            // A model can add punctuation to the very spelling fix already offered.
            // Replace that fix only when both agree on the entire corrected word.
            val same = collisions.singleOrNull() ?: continue
            if (same.start == item.start && same.original == item.original && same.suggestion.isNotBlank() &&
                item.suggestion.startsWith(same.suggestion) && item.suggestion.length > same.suggestion.length &&
                item.suggestion.drop(same.suggestion.length).all { it in ".,!?:;…" }) {
                merged[merged.indexOf(same)] = item
            }
        }
        return merged.sortedBy { it.start }
    }

    private fun display(at: Int, source: Draft, found: List<Issue>) {
        if (!active(at)) return
        count(found.size)
        if (found.isEmpty()) marks.clear() else marks.show(source.offset, found) { active(at) && read() == source }
    }

    // Check just the sentence around the caret. Never send text away or apply model output automatically.
    private fun automatic(at: Int, source: Draft, quick: List<Issue>) {
        if (!active(at) || !GrammarSettings.automatic(ime) || read() != source ||
            !PhoneWriter.available(ime, true)) return
        val text = source.text
        val caret = (source.start - source.offset).coerceIn(0, text.length)
        val breaks = charArrayOf('.', '!', '?', '\n', '؟', '。')
        val focus = if (source.selected) 0 else text.take(caret).trimEnd().trimEnd(*breaks).length
        val start = if (source.selected) 0 else text.lastIndexOfAny(breaks, focus - 1) + 1
        val end = if (source.selected) text.length else text.indexOfAny(breaks, focus).let { if (it < 0) text.length else it + 1 }
        if (end - start !in 3..600) return
        val sentence = text.substring(start, end)
        if (sentence.count(Char::isLetter) < 3) return
        var answer = ""
        automaticTurn = Rewriter.start(ime, Way.Fix.asks, sentence, true, tell = { answer = it }) { result ->
            val edits = if (result == Rewriter.End.Done) GrammarEdits.compare(sentence, answer) else null
            host.post {
                if (!active(at)) return@post
                automaticTurn = null
                Language.leaveWriters()
                if (edits == null || !GrammarSettings.automatic(ime) || read() != source) return@post
                saved = source
                additions = edits.map { it.copy(start = it.start + start) }
                display(at, source, combine(quick, additions))
            }
        }
    }

    private val check = Runnable {
        val at = generation
        if (!active(at)) return@Runnable
        val input = ime.currentInputConnection ?: return@Runnable
        val start = ime.engine.selectionStart
        val end = ime.engine.selectionEnd
        val skipped = ignored
        val quick = ime.engine.quickGrammarAllowed && Grammar.live(ime)
        worker.execute {
            if (at != generation) return@execute
            val source = runCatching { Draft.read(input, start, end, ime.editorPreview) }.getOrNull()
            val found = if (!quick || source == null || source.text.length > Draft.LIMIT) emptyList()
                else runCatching { GrammarSettings.check(ime, source.text).filterNot { it in skipped } }.getOrDefault(emptyList())
            host.post {
                if (!active(at) || ime.currentInputConnection !== input) return@post
                if (source == null || source.text.isBlank() || source.text.length > Draft.LIMIT) {
                    count(0); saved = null; additions = emptyList(); return@post
                }
                if (source == saved && GrammarSettings.automatic(ime)) {
                    display(at, source, combine(found, additions))
                } else {
                    saved = null; additions = emptyList()
                    display(at, source, found)
                    if (GrammarSettings.automatic(ime)) {
                        later = Runnable { automatic(at, source, found) }.also { host.postDelayed(it, 350) }
                    }
                }
            }
        }
    }
    private fun stopLive() {
        marks.clear()
        generation++
        host.removeCallbacks(check)
        later?.let(host::removeCallbacks)
        later = null
        automaticTurn?.let(Rewriter::cancelIfCurrent)
        automaticTurn = null
    }
    fun schedule() {
        stopLive()
        count(0)
        if (!paused && ime.engine.grammarAllowed && enabled()) host.postDelayed(check, GrammarSettings.pause(ime).toLong())
    }
    fun cancel() {
        stopLive()
        count(0)
    }
    fun reset() {
        saved = null; additions = emptyList()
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
    var reviewProvider: String? = null
        private set
    val canCheck get() = draft != null && !checking
    val quick get() = ime.engine.quickGrammarAllowed

    fun stopReview() {
        reviewProvider = null
        reviewId++
        if (checking) Rewriter.stop()
        checking = false
        feedback = null
    }

    /** Explicit review can check the full message. Revalidate the editor after the asynchronous answer. */
    fun deeper(redraw: () -> Unit) {
        val before = draft ?: return
        if (!canCheck || !ime.engine.grammarAllowed) return
        if (read() != before) { leave(); state = State.Changed; redraw(); return }
        val id = ++reviewId
        reviewProvider = null
        checking = true
        feedback = null
        redraw()
        var answer = ""
        Rewriter.start(ime, Way.Fix.asks, before.text, true, tell = { answer = it }) { end ->
            val provider = PhoneWriter.grammar.value
            val extra = if (end == Rewriter.End.Done) GrammarEdits.compare(before.text, answer) else null
            host.post {
                if (id != reviewId || !checking) return@post
                checking = false
                Language.leaveWriters()
                if (read() != before) { leave(); state = State.Changed; redraw(); return@post }
                val updated = combine(issues, extra.orEmpty())
                reviewProvider = provider.takeIf { extra != null && it.isNotBlank() }
                val accepted = updated - issues.toSet()
                issues = updated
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
        return runCatching { Draft.read(input, ime.engine.selectionStart, ime.engine.selectionEnd, ime.editorPreview) }.getOrNull()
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
            val rules = if (quick) GrammarSettings.check(ime, now.text) else emptyList()
            issues = if (now == saved && GrammarSettings.automatic(ime)) combine(rules, additions) else rules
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
        if (!done && runCatching { Draft.read(input, before.start, before.end) }.getOrNull() == before) {
            // The edit was refused or rolled back. Earlier corrections remain undoable.
            android.widget.Toast.makeText(ime, R.string.grammar_edit_refused, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (!done || runCatching { Draft.read(input, after.start, after.end) }.getOrNull() != after) {
            leave(); state = State.Unavailable; return
        }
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
        issues = combine(basic, remaining)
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
