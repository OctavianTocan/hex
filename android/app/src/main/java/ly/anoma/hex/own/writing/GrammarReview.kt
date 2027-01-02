package ly.anoma.hex.own

import ly.anoma.hex.keyboard.readWindow
import ly.anoma.hex.keyboard.exchange
import android.text.Spanned
import android.text.style.SuggestionSpan
import android.view.View
import android.view.inputmethod.InputConnection
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.R
import ly.anoma.hex.own.Grammar.By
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
            val window = input.readWindow(reach, reach, 0, start, end) ?: return null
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
    /** Each step back, with its edits in the order they were made. Fix all is one step. */
    private val undo = ArrayDeque<List<Issue>>()
    private var ignored = emptySet<Issue>()
    val canUndo get() = undo.isNotEmpty()
    val selected get() = draft?.selected == true
    val current get() = issues.getOrNull(index)
    private var paused = false
    val muted get() = paused
    @Volatile private var generation = 0
    private var automaticTurn: Int? = null
    private var liveTrace:WritingTrace?=null
    private var reviewTrace:WritingTrace?=null
    private var lastDrawn:Issue?=null
    private data class Scheduled(val edit:Int,val start:Int,val end:Int)
    private var scheduled:Scheduled?=null
    private var pendingCheck=false
    private var checkingLive=false
    private var scheduleBegan=0L
    private var scheduleConsent:KeyboardStats.Session?=null
    private var schedulesCoalesced=0L
    private var schedulesRestarted=0L
    private var saved: Draft? = null
    private var additions = emptyList<Issue>()
    private var later: Runnable? = null
    /** Spellings left as they are in this field, and the fixes already worked out for it. */
    private val kept = HashSet<String>()
    private val memo = Spelling.Memo()
    /** The spelling issues of the last check, for the strip and to open the review with. [whole] unless a word was still
     * being typed then. */
    private class Spelled(val source: Draft, val issues: List<Issue>, val whole: Boolean)
    private var spelled: Spelled? = null
    @Volatile private var spellingId = 0
    /** The open review still waits for its spelling, or is having it checked. */
    private var unspelled = false
    var spelling = false
        private set
    private var asked: SystemSpelling? = null
    private var again: Runnable? = null
    private fun active(at: Int) = generation == at && host.isShown && ime.isInputViewShown &&
        ime.engine.grammarAllowed && !paused && enabled() && !ime.voiceEdit.working
    private fun enabled() = Grammar.live(ime) || GrammarSettings.automatic(ime) || Spelling.on(ime)
    private fun skipped(one: Issue) = ignored.any { it.start == one.start && it.original == one.original && it.kind == one.kind }
    private fun spellingWords() = if (Spelling.on(ime)) ime.engine.spellingWords() else null
    /** Reads which words are the person's own, on the main thread. */
    private fun personal(): (String) -> Boolean {
        val left = kept.toSet(); val own = ime.engine.spellingWords()?.mine
        return { word -> PersonalFixes.plain(word).let { it in left || own?.invoke(it) == true } }
    }
    /** What the rules find. A spelling the person keeps is left alone by them too. */
    private fun ruled(text: String, mine: (String) -> Boolean): List<Issue> = GrammarSettings.check(ime, text).filterNot { it.spells && mine(it.original) }
    /** Adds what another checker found and returns what was new. */
    private fun adds(extra: List<Issue>?): List<Issue> {
        val updated = combine(issues, extra.orEmpty())
        val accepted = updated - issues.toSet()
        issues = updated
        if (accepted.isNotEmpty()) index = issues.indexOf(accepted.first())
        return accepted
    }
    /** Runs on the word worker. Null when [current] stopped holding before the end. */
    private fun spell(text: String, words: ly.anoma.hex.keyboard.KeyboardEngine.SpellingWords, left: Set<String>,
                      typingAt: Int, current: () -> Boolean): List<Issue>? {
        val prefs = GrammarSettings.prefs(ime)
        fun wanted(kind: Int) = prefs.getBoolean(GrammarSettings.key(ime, kind), true)
        return Spelling.check(text, words.models, { it in left || words.mine(it) }, words.strange,
            context = wanted(R.string.grammar_word_choice), typingAt, memo, current)?.map {
            if (it.known) Issue(it.start, it.word, it.fixes[0], R.string.grammar_word_choice, R.string.spelling_mixup_why,
                By.Context, it.fixes, false, it.language)
            else Issue(it.start, it.word, it.fixes[0], R.string.grammar_spelling, R.string.spelling_unknown_why,
                By.Words, it.fixes, it.sure, it.language)
        }?.filter { wanted(it.kind) }
    }
    private fun combine(quick: List<Issue>, extra: List<Issue>): List<Issue> {
        val merged = quick.toMutableList()
        for (item in extra) {
            if (skipped(item)) continue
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
        val trace=liveTrace?.takeIf{ime.engine.measureField()}
        trace?.event("proposal",mapOf("issues" to found.size.toLong())+found.groupingBy{it.by}.eachCount().mapKeys{"source_${it.key.name}"}.mapValues{it.value.toLong()})
        again?.let(host::removeCallbacks); again = null
        if (found.isEmpty()) return marks.clear()
        val shown = unmarked(source, found)
        marks.show(source.offset, shown, drawn = { trace?.event("first underline draw") }) { active(at) && read() == source }
        // An app's own spell checker answers a little later than this one: look once more, and step back where it marked.
        if (shown.any { it.by == By.Words }) again = Runnable {
            again = null
            if (active(at) && read() == source) {
                val now = unmarked(source, shown)
                if (now.size < shown.size) marks.show(source.offset, now) { active(at) && read() == source }
            }
        }.also { host.postDelayed(it, 1200) }
    }

    /** [found] without the spellings the app underlines itself, where it says so. They still count as issues. */
    private fun unmarked(source: Draft, found: List<Issue>): List<Issue> {
        if (found.none { it.by == By.Words }) return found
        val theirs = runCatching<List<IntRange>> {
            val from = minOf(source.start, source.end); val to = maxOf(source.start, source.end)
            val window = ime.currentInputConnection?.readWindow(from - source.offset,
                (source.offset + source.text.length - to).coerceAtLeast(0), InputConnection.GET_TEXT_WITH_STYLES, source.start, source.end)
                ?: return@runCatching emptyList()
            val text = window.text as? Spanned ?: return@runCatching emptyList()
            val offset = (if (window.offset >= 0) window.offset else from - minOf(window.selectionStart, window.selectionEnd)) - source.offset
            text.getSpans(0, text.length, SuggestionSpan::class.java)
                .filter { it.flags and (SuggestionSpan.FLAG_MISSPELLED or SuggestionSpan.FLAG_GRAMMAR_ERROR) != 0 }
                .map { offset + text.getSpanStart(it) until offset + text.getSpanEnd(it) }
        }.getOrDefault(emptyList())
        return found.filterNot { one -> one.by == By.Words && theirs.any { it.first < one.end && one.start <= it.last } }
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
        val trace=liveTrace
        trace?.event("automatic model started",mapOf("configuredDelayMs" to GrammarSettings.pause(ime).toLong(),"extraDelayMs" to 350L))
        automaticTurn = Rewriter.start(ime, Way.Fix.asks, sentence, true, grammarTrace=trace,tell = { answer = it }) { result ->
            val edits = if (result == Rewriter.End.Done) GrammarEdits.compare(sentence, answer) else null
            host.post {
                if (!active(at)) {trace?.event("model proposal discarded",mapOf("stale" to 1L));return@post}
                automaticTurn = null
                Language.leaveWriters()
                if (edits == null || !GrammarSettings.automatic(ime) || read() != source) {trace?.event("model proposal unavailable");return@post}
                saved = source
                additions = edits.map { it.copy(start = it.start + start) }
                trace?.event("model proposal available",mapOf("issues" to additions.size.toLong()))
                display(at, source, combine(quick, additions))
            }
        }
    }

    private val check = Runnable {
        val at = generation
        pendingCheck=false
        if (!active(at)) return@Runnable
        val input = ime.currentInputConnection ?: return@Runnable
        val start = ime.engine.selectionStart
        val end = ime.engine.selectionEnd
        val quick = ime.engine.quickGrammarAllowed && Grammar.live(ime)
        val words = spellingWords()
        val left = kept.toSet()
        val mine = personal()
        val mixups = Spelling.mixups(ime)
        checkingLive=true
        val trace=if(scheduleConsent!=null&&scheduleConsent===KeyboardStats.consent)WritingTrace.begin(ime,WritingTrace.Trigger.Live,mapOf("debounceWaitMs" to KeyboardStats.now()-scheduleBegan,
            "coalescedSuggestionRefreshes" to schedulesCoalesced,"restartedChecks" to schedulesRestarted))else null
        liveTrace=trace;schedulesCoalesced=0;schedulesRestarted=0
        worker.execute {
            if (at != generation) {trace?.event("local check discarded",mapOf("stale" to 1L));return@execute}
            val workBegan=KeyboardStats.now()
            val source = runCatching { Draft.read(input, start, end, ime.editorPreview) }.getOrNull()
            val rules = if (!quick || source == null || source.text.length > Draft.LIMIT) emptyList()
                else runCatching { ruled(source.text, mine) }.getOrDefault(emptyList())
            // Null when nothing was checked, which is not the same as nothing found.
            val own = if (words == null || source == null || source.text.length > Draft.LIMIT) null
                else runCatching {
                    spell(source.text, words, left, if (words.typing) source.start - source.offset else -1) { at == generation }
                }.getOrNull()
            val workMs=KeyboardStats.now()-workBegan
            host.post {
                if (at==generation)checkingLive=false
                if (!active(at) || ime.currentInputConnection !== input) {trace?.event("local check discarded",mapOf("workMs" to workMs,"stale" to 1L));return@post}
                trace?.event("local check complete",mapOf("workMs" to workMs,"ruleIssues" to rules.size.toLong(),"spellingIssues" to (own?.size?.toLong()?:0L),"spellingChecked" to if(own!=null)1L else 0L))
                if (source == null || source.text.isBlank() || source.text.length > Draft.LIMIT) {
                    count(0); saved = null; additions = emptyList(); spelled = null; return@post
                }
                spelled = own?.let { Spelled(source, it, words?.typing == false) }
                val found = combine(rules.filterNot(::skipped), own.orEmpty().filter { mixups || it.by != By.Context })
                if (source == saved && GrammarSettings.automatic(ime)) {
                    display(at, source, combine(found, additions))
                } else {
                    saved = null; additions = emptyList()
                    display(at, source, found)
                    if (GrammarSettings.automatic(ime)) {
                        later = Runnable { later=null;automatic(at, source, found) }.also { host.postDelayed(it, 350) }
                    }
                }
            }
        }
    }
    private companion object {
        /** The most edits one Fix all makes. */
        const val ALL = 25
    }
    private fun stopLive(reason:WritingTrace.Cancel) {
        if(scheduleConsent!=null&&scheduleConsent===KeyboardStats.consent&&ime.engine.measureField()&&(pendingCheck||checkingLive||later!=null||automaticTurn!=null))schedulesRestarted++
        pendingCheck=false;checkingLive=false;scheduled=null
        again?.let(host::removeCallbacks); again = null
        marks.clear()
        generation++
        host.removeCallbacks(check)
        later?.let(host::removeCallbacks)
        later = null
        automaticTurn?.let{Rewriter.cancelIfCurrent(it,reason)}
        automaticTurn = null
        liveTrace=null
    }
    /** The number on the strip stays until the next check knows better: it would blink with every letter. It is only a way in,
     * and [open] reads the text anew, so it never leads to an old place. */
    fun schedule(suggestionRefresh:Boolean=false) {
        val eligible=!paused&&ime.engine.grammarAllowed&&enabled()
        val next=Scheduled(ime.engine.editRevision,ime.engine.selectionStart,ime.engine.selectionEnd)
        val session=KeyboardStats.consent?.takeIf{eligible&&ime.engine.measureField()}
        if(session!==scheduleConsent){schedulesCoalesced=0;schedulesRestarted=0;scheduleConsent=null}
        // Multiple asynchronous suggestion/refinement publications for a single edit
        // must not postpone or cancel the live check already running for that edit.
        // Editor/caret changes and other UI transitions travel through schedule(false).
        if(eligible&&suggestionRefresh&&next==scheduled&&(pendingCheck||checkingLive||later!=null||automaticTurn!=null)){
            if(session!=null&&session===scheduleConsent)schedulesCoalesced++
            return
        }
        stopLive(WritingTrace.Cancel.NewEdit)
        if (eligible) {
            scheduleBegan=KeyboardStats.now();scheduleConsent=session;scheduled=next;pendingCheck=true
            host.postDelayed(check, GrammarSettings.pause(ime).toLong())
        }else count(0)
    }
    fun cancel() {
        stopLive(WritingTrace.Cancel.SurfaceHidden)
        count(0)
    }
    fun reset() {
        saved = null; additions = emptyList(); spelled = null
        stopLive(WritingTrace.Cancel.FieldEnded);count(0)
        schedulesCoalesced=0;schedulesRestarted=0;scheduleConsent=null
        leave()
        ignored = emptySet()
        kept.clear(); memo.clear()
        paused = false
    }
    private var reviewId = 0
    var checking = false
        private set
    var feedback: String? = null
        private set
    var reviewProvider: String? = null
        private set
    val canCheck get() = draft != null && !checking
    val quick get() = ime.engine.quickGrammarAllowed

    fun stopReview() {
        reviewProvider = null
        reviewId++
        val system = asked
        asked = null
        system?.cancel()
        if (checking && system == null) Rewriter.stop(WritingTrace.Cancel.ReviewClosed)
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
        val trace=WritingTrace.begin(ime,WritingTrace.Trigger.ManualModel)
        Rewriter.start(ime, Way.Fix.asks, before.text, true,grammarTrace=trace,tell = { answer = it }) { end ->
            val provider = PhoneWriter.grammar.value
            val extra = if (end == Rewriter.End.Done) GrammarEdits.compare(before.text, answer) else null
            host.post {
                if (id != reviewId || !checking) {trace?.event("model proposal discarded",mapOf("stale" to 1L));return@post}
                checking = false
                Language.leaveWriters()
                if (read() != before) { leave(); state = State.Changed; redraw(); return@post }
                reviewProvider = provider.takeIf { extra != null && it.isNotBlank() }
                val accepted = adds(extra)
                trace?.event(if(extra==null)"model proposal unavailable" else "model proposal available",mapOf("issues" to accepted.size.toLong()))
                feedback = if (end == Rewriter.End.NoRoom) PhoneWriter.shortage(ime, true) else ime.getString(when {
                    end == Rewriter.End.TooLong -> R.string.grammar_shorter
                    extra == null -> R.string.grammar_model_failed
                    accepted.isEmpty() -> R.string.grammar_model_no_more
                    else -> R.string.grammar_model_more
                })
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
        reviewTrace?.event("review closed",mapOf("remaining" to issues.size.toLong()))
        reviewTrace=null;lastDrawn=null
        spellingId++; spelling = false; unspelled = false
        always = null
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
            // Manually reopening the panel lets you reconsider an ignored suggestion.
            ignored = emptySet()
            val rules = if (quick) ruled(now.text, personal()) else emptyList()
            val own = spelled?.takeIf { it.whole && it.source.text == now.text }?.issues
            unspelled = own == null
            issues = combine(rules, own.orEmpty().filterNot { PersonalFixes.plain(it.original) in kept })
            if (now == saved && GrammarSettings.automatic(ime)) issues = combine(issues, additions)
            reviewTrace=WritingTrace.begin(ime,WritingTrace.Trigger.ManualReview,mapOf("issues" to issues.size.toLong()))
        }
    }
    fun actuallyDrawn(one:Issue){
        if(ime.engine.measureField()&&one===current&&one!==lastDrawn){lastDrawn=one;reviewTrace?.event("first issue draw",mapOf("source_${one.by.name}" to 1L))}
    }
    fun next() { if (issues.isNotEmpty()) index = (index + 1) % issues.size }
    /** Not an issue here. A spelling left alone once is left alone everywhere in this field. */
    fun ignore() {
        val one = current ?: return
        reviewTrace?.event("ignored",mapOf("source_${one.by.name}" to 1L))
        ignored = ignored + one
        issues = issues - one
        if (one.by == By.Words || one.by == By.Context || one.spells) {
            keep(one.original)
            issues = issues.filterNot { it.by == one.by && PersonalFixes.plain(it.original) == PersonalFixes.plain(one.original) }
        }
        if (index >= issues.size) index = 0
        state = State.Ignored
    }
    private fun keep(word: String) {
        kept.add(PersonalFixes.plain(word))
        ime.engine.keepSpelling(word)
    }
    val canAdd get() = current?.by == By.Words
    /** The spelling joins Android's personal dictionary, without a capital only its sentence gave it. */
    fun addToDictionary() {
        val one = current?.takeIf { it.by == By.Words } ?: return
        val before = draft?.text?.substring(0, one.start) ?: return
        val start = ly.anoma.hex.typing.TypingWord.startsSentence(before)
        ime.addSpelling(if (start) one.original.replaceFirstChar { it.lowercase() } else one.original, one.language ?: return)
        ignore()
    }
    /** Another of the current issue's fixes. */
    fun choose(fix: String) {
        val one = current?.takeIf { fix in it.fixes } ?: return
        issues = issues.map { if (it === one) it.copy(suggestion = fix) else it }
    }

    /** Checks the spelling of an open review that no check while typing covered. */
    fun completeSpelling(redraw: () -> Unit) {
        val before = draft ?: return
        if (!unspelled) return
        unspelled = false
        val words = spellingWords() ?: return
        val left = kept.toSet()
        val id = ++spellingId
        spelling = true
        worker.execute {
            val own = runCatching { spell(before.text, words, left, -1) { id == spellingId } }.getOrNull()
            host.post {
                if (id != spellingId) return@post
                spelling = false
                val now = draft ?: return@post
                if (now.text != before.text) unspelled = true
                else if (own != null) {
                    val was = current
                    issues = combine(issues, own.filterNot { PersonalFixes.plain(it.original) in kept })
                    index = issues.indexOf(was).coerceAtLeast(0)
                }
                redraw()
            }
        }
    }

    /** The other checker's name while it may be asked. */
    val systemChecker get() = if (SystemSpelling.on(ime) && ime.engine.grammarAllowed) SystemSpelling.name(ime) else null
    /** Sends this one message to the spell checker chosen in Android. Its answers wait for a tap like all others. */
    fun askSystem(redraw: () -> Unit) {
        val before = draft ?: return
        val name = systemChecker ?: return
        if (!canCheck) return
        if (read() != before) { leave(); state = State.Changed; redraw(); return }
        val id = ++reviewId
        reviewProvider = null; feedback = null
        asked = SystemSpelling.ask(ime, before.text) { found ->
            if (id != reviewId) return@ask
            checking = false; asked = null
            if (read() != before) { leave(); state = State.Changed; redraw(); return@ask }
            val accepted = adds(found)
            reviewProvider = name.takeIf { found != null }
            feedback = ime.getString(when {
                found == null -> R.string.spelling_system_silent
                accepted.isEmpty() -> R.string.spelling_system_nothing
                else -> R.string.spelling_system_more
            })
            redraw()
        }
        checking = asked != null
        if (asked == null) feedback = ime.getString(R.string.spelling_system_silent)
        redraw()
    }

    /** The question whether an often accepted fix should happen by itself, and its answer. */
    var always: Pair<String, String>? = null
        private set
    fun answerAlways(yes: Boolean) {
        val (typed, meant) = always ?: return
        always = null
        if (yes && ime.engine.alwaysFix(typed, meant)) PersonalFixes.settled(ime, typed, meant)
        else PersonalFixes.declined(ime, typed, meant)
    }

    // The strip offers what was marked, by its place in the field. A word that moved or changed is not found.
    private fun marked(start: Int, word: String): Issue? = spelled?.let { now ->
        now.issues.firstOrNull { now.source.offset + it.start == start && it.original == word &&
            (it.by == By.Words || Spelling.mixups(ime)) && PersonalFixes.plain(word) !in kept }
    }
    fun fixesAt(start: Int, word: String) = if (paused || !Spelling.on(ime)) emptyList() else marked(start, word)?.fixes.orEmpty()
    /** The language of the kept word when it could join the dictionary, else null. */
    fun keepAt(start: Int, word: String): String? {
        val one = marked(start, word)
        keep(word)
        return one?.takeIf { it.by == By.Words }?.language
    }
    /** Whether the check counts a fix the strip put in for an unknown [word], marked yet or not; [ask] when it was accepted
     * often enough to be made automatic. */
    fun accepted(word: String, fix: String, ask: () -> Unit): Boolean {
        if (!Spelling.on(ime)) return false
        if (PersonalFixes.accepted(ime, word, fix)) ask()
        return true
    }

    fun settings() = ime.openSettings(ly.anoma.hex.MainActivity.PAGE_WRITING)
    fun pause() { paused = !paused }

    /** Fixes that may go in together: one clear spelling, or a rule that leaves no choice. */
    private fun together() = issues.filter { it.sure || it.by == By.Rules && when (it.kind) {
        R.string.grammar_spelling, R.string.grammar_case, R.string.grammar_spacing -> true
        // "your" and "its" are words of their own.
        R.string.grammar_apostrophe -> it.why == R.string.grammar_apostrophe_why
        else -> false
    } }
    /** How many edits Fix all would make now. */
    val fixable get() = together().size.coerceAtMost(ALL)

    /** Makes one edit and makes sure of it. False when the text is not what was reviewed, or the app did something else with
     * the edit; the review is left then, unless the text is still untouched. [follows] another edit of the same tap, whose
     * new caret Android has not reported yet. */
    private fun put(one: Issue, follows: Boolean): Boolean {
        val before = draft ?: return false
        val input = ime.currentInputConnection
        val now = if (input == null || !ime.engine.grammarAllowed) null
            else if (follows) runCatching { Draft.read(input, before.start, before.end) }.getOrNull() else read()
        if (input == null || now != before) { leave(); state = State.Changed; return false }
        val after = before.changed(one)
        ime.engine.pasted()
        val done = runCatching { before.apply(input, one, after) }.getOrDefault(false)
        if (!done && runCatching { Draft.read(input, before.start, before.end) }.getOrNull() == before) {
            // The edit was refused or rolled back. Earlier corrections remain undoable.
            android.widget.Toast.makeText(ime, R.string.grammar_edit_refused, android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        if (!done || runCatching { Draft.read(input, after.start, after.end) }.getOrNull() != after) {
            leave(); state = State.Unavailable; return false
        }
        // Rebase what comes after the edit. No saved grammar decisions across fields.
        val delta = one.suggestion.length - one.original.length
        fun moved(it: Issue) = if (it.start >= one.end) it.copy(start = it.start + delta) else it
        ignored = ignored.mapTo(mutableSetOf(), ::moved)
        issues = issues.filter { it.end <= one.start || it.start >= one.end }.map(::moved)
        draft = after
        return true
    }
    /** Whether [typed], fixed as in [one], says something about the person's own slips: a spelling no active dictionary has,
     * not a real word or a model's idea. */
    private fun counts(one: Issue, typed: String) = !ime.engine.knownSpelling(typed) &&
        (one.by == By.Words || one.by == By.Rules && one.kind == R.string.grammar_spelling)
    private fun reversed(one: Issue) = one.copy(original = one.suggestion, suggestion = one.original)
    /** The rules again, for the text as it now is. */
    private fun recheck(near: Int) {
        val text = draft?.text ?: return
        val basic = if (quick) ruled(text, personal()).filterNot(::skipped) else emptyList()
        issues = combine(basic, issues.filter { it.by != By.Rules })
        index = issues.indexOfFirst { it.start >= near }.coerceAtLeast(0)
    }

    fun change(revert: Boolean) {
        if (revert) return stepBack()
        val one = current ?: return
        stopReview()
        always = null
        if (!put(one, false)) {reviewTrace?.event("apply unavailable");return}
        reviewTrace?.event("applied",mapOf("source_${one.by.name}" to 1L,"verifiedEdits" to 1L))
        undo.addLast(listOf(reversed(one)))
        recheck(one.start)
        state = State.Applied
        if (counts(one, one.original) && PersonalFixes.accepted(ime, one.original, one.suggestion)) always = one.original to one.suggestion
    }

    /** Puts in every fix that leaves no choice, last one first so the places of the others stay right. */
    fun fixAll() {
        val all = together().sortedByDescending { it.start }.take(ALL)
        if (all.isEmpty()) return
        stopReview()
        always = null
        val done = ArrayList<Issue>()
        for (one in all) {
            if (!put(one, done.isNotEmpty())) break
            reviewTrace?.event("applied in group",mapOf("source_${one.by.name}" to 1L,"verifiedEdits" to 1L))
            done += reversed(one)
        }
        // After a change from outside nothing is left to undo safely.
        if (draft == null || done.isEmpty()) return
        undo.addLast(done)
        recheck(0)
        state = State.Applied
    }

    private fun stepBack() {
        val step = undo.removeLastOrNull() ?: return
        stopReview()
        always = null
        for ((made, one) in step.asReversed().withIndex()) {
            if (put(one, made > 0)) {reviewTrace?.event("undo verified",mapOf("source_${one.by.name}" to 1L,"verifiedEdits" to 1L));continue}
            // What the app refused can still be tried again.
            if (draft != null) { undo.addLast(step.dropLast(made)); recheck(0) }
            return
        }
        if (step.size == 1 && counts(step[0], step[0].suggestion)) PersonalFixes.takenBack(ime, step[0].suggestion, step[0].original)
        recheck(step.last().start)
        unspelled = true
        state = State.Ready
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
