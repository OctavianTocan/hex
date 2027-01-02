package ly.anoma.hex.keyboard

import ly.anoma.hex.keyboard.CorrectionTrace.Reason
import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.own.TypingStats
import ly.anoma.hex.own.PredictionSettings
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import java.util.concurrent.Executor
import ly.anoma.hex.own.Crashes.guard
import ly.anoma.hex.speech.DictationEdit
import ly.anoma.hex.speech.DictationEdits
import ly.anoma.hex.speech.DictationText
import ly.anoma.hex.speech.LetterCase
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.SpokenText
import ly.anoma.hex.typing.AdaptiveTouch
import ly.anoma.hex.typing.Correction
import ly.anoma.hex.typing.FastTaps
import ly.anoma.hex.typing.JointStrip
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.LearnedWords
import ly.anoma.hex.typing.PendingKeep
import ly.anoma.hex.typing.PersonalWords
import ly.anoma.hex.typing.SmartQuotes
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.SpellingChoices
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.typing.SwipeReader
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.typing.TypingWord
import ly.anoma.hex.typing.corrector
import ly.anoma.hex.typing.exerciseCopy

/** Keys in, text out: the current word, autocorrection and its undo, spaces, shift and the key pages.
 * It talks to the editor only through [KeyboardTextTarget] and to the views through [KeyboardSurface]. */
internal class KeyboardEngine(
    private val target: KeyboardTextTarget,
    private val feedback: TypingPreferences,
    private val layoutLanguage: () -> Spoken,
    /** The typing model's language, or null when the keys are only English's stand-in for a dictation language
     * with no layout: they keep English's keys and accents, but must not suggest or correct English words. */
    private val typingLanguage: () -> String?,
    private val loadDecoder: (String) -> SpatialDecoder,
    /** Reads Android's personal dictionary for a model; runs on [background]. */
    private val readPersonal: ((TypingModel) -> PersonalWords)? = null,
    private val background: Executor = Executor { it.run() },
    /** The bundled emoji words (Labs › Keyboard › Emoji suggestions), read lazily. */
    private val emoji: EmojiWords? = null,
    /** A swipe that can't be read ([swipeUnreadable]) went down: the strip says why, the first time in a field. */
    private val swipeUnavailable: () -> Unit = {},
    private val clock: () -> Long = { SystemClock.uptimeMillis() },
    private val main: Handler? = runCatching { Handler(Looper.getMainLooper()) }.getOrNull(),
    /** Labs › Learn from my fixes: what became of a tracked dictation. Null reports nothing; the tracker
     * only follows a dictation when [insertDictation] is told to learn. */
    private val learned: ((DictationEdit) -> Unit)? = null,
    /** Word labels for Adaptive touch and thumb refinement. */
    private val adaptiveTouch: () -> AdaptiveTouch? = { null },
    /** Labs › Keyboard › Looser fast taps while it is on, else null. */
    private val fastTaps: () -> FastTaps? = { null },
    /** Labs › Keyboard › Learn new words: adds a spelling (and its model's language) to Android's personal dictionary. */
    private val learnWord: ((String, String) -> Unit)? = null,
    private val learnMeasured: ((String, String, TypingStats.LearnOrigin?) -> Unit)? = null,
    /** The other language these keys type, or null (own/keyboard/TwoLanguages.kt). */
    private val secondLanguage: () -> String? = { null },
    /** Nothing may be learned now, whatever the field says (own/keyboard/Typing.kt). */
    private val privately: () -> Boolean = { false },
    /** The emoji a name like the one after a colon finds. */
    private val emojiNamed: (String) -> List<String> = { emptyList() },
    /** A full stop has the whole sentence looked through again (own/prediction/SentenceCheck.kt). */
    private val wholeSentence: () -> Boolean = { false },
    private val predictionSettings: () -> PredictionSettings,
    private val underlineCorrections: () -> Boolean = { true },
    private val readPacks: ((TypingModel) -> ly.anoma.hex.speech.VocabularyPacks.TypingLookup)? = null,
    private val lessOftenWords:()->Set<String> = {emptySet()}
) {
    private companion object {
        /** The fix and the decoder's readings wait for this pause in typing: working them out costs a
         * search (2 ms median, 16 ms p95 per letter on the API 31 emulator), which shouldn't delay keys. */
        const val CHIP_PAUSE_MS = 100L
        /** Undo dictation stays this long unless something else happens first (iPhone Hex: 12 s). */
        const val UNDO_MS = 12_000L
        /** How much more the last words must be the other language's for it to read the next, in nats. */
        const val SWITCH = 3.0
        /** What a word costs more, in nats, in the language the last words were not in. */
        const val OTHER = JointStrip.OTHER
        /** How much better the correcting language must fit before a word of the other one is changed. */
        const val CLEARLY = 2.0
        /** What a word costs at most, in nats, that its language uses often. */
        const val OFTEN = 7.0
        /** How much of the text a full stop looks back over, and how many of its words. */
        const val SENTENCE = 400
        const val SENTENCE_WORDS = 40
        /** A word that is only a guess has to be this common, in nats, to go into a finished sentence. */
        const val COMMON = 10.0
        /** How long the underline stays with each corrected word, and with the last. */
        const val MARK_MS = 450L
        const val LAST_MARK_MS = 1_600L
        /** The field is asked again for its capital this long after it opened or was emptied. */
        val CAPS_AGAIN_MS = longArrayOf(60, 250, 700)
        /** Longer than the last of those, so that none of them takes the capital away again. */
        const val NEW_LINE_MS = 1000L
        /** No app tells of an edit later than this: what it tells then is a tap. */
        const val LATE_MS = 4000L
        val WORDS = Regex("\\p{L}[\\p{L}'’]*")
        val EMOJI_NAME = Regex("(?:^|\\s):([a-z_]{2,20}):?$")
    }
    private var pendingChip: Runnable? = null
    private val steady = SteadyStrip()
    var surface: KeyboardSurface? = null
        set(value) {
            field = value
            // Restore an offer made while only the collapsed microphone was visible.
            // Keep its original expiry and never offer it in a different draft.
            if (value != null) dictated?.let { if (undoable(it)) value.undoDictation(true) else offerUndo(null) }
        }
    /** The small voice bar has no surface but offers the same Undo dictation. */
    var undoOffered: (Boolean) -> Unit = {}
    val canUndoDictation get() = dictated != null
    private val models = HashMap<String, SpatialDecoder>()
    private var word: TypingWord? = null
    private var editor: EditorInfo? = null
    // A word model may still support swipes where the editor forbids correction offers.
    private var wordField = false
    private var correctingField = false
    // A URL or web search field (FieldTyping.exact): no double-space period, text replacement or nearby letter, and
    // a picked word's space gives way to any joining mark ("github." and "github/").
    private var exactField = false
    // A field that keeps its own text (TYPE_NULL, a terminal's): nothing can be read back or edited as text, so
    // delete, the cursor and Enter go in as key events.
    private var keyEventEditor = false
    // A field that asks not to be learned from (IME_FLAG_NO_PERSONALIZED_LEARNING): suggestions stay, but
    // nothing typed there is remembered (an undone correction, an emoji pick).
    var learnsTyping = true
        private set
    private var fieldLearns = true
    // Do not retain draft contents. Only remember which editor last had learning paused.
    private val protectedEditors = mutableSetOf<Pair<String?, Int>>()
    private val privateEditors = mutableSetOf<Pair<String?, Int>>()
    private val location get() = editor?.packageName to (editor?.fieldId ?: 0)
    private var protectedDraft = false
    fun privacyChanged() {
        protectDraft()
        resumeIfEmpty()
        surface?.toolsChanged()
    }
    // A word in progress can include letters entered privately before the switch changed.
    fun protectDraft() {
        packStrip?.discard();packStrip=null;selectingPack?.owner?.discard();selectingPack=null;priorPackEpisode=0L;packSettings=null;offers.discard();boundaryTicket=null
        invalidateChoices()
        adaptive?.forget()
        word?.adaptive = null
        protectedEditors.add(location)
        privateEditors.add(location)
        protectedDraft = true
        learnsTyping = false
        hintTally.reset(); hintConsent = null; forgetNextKey()
        word?.retainContext = false
        word?.twin?.retainContext = false
        tracker.discard();outcomes.discard();main?.removeCallbacks(checkOutcome)
        main?.removeCallbacks(checkDictation)
        surface?.clearEditFeedback()
        ly.anoma.hex.own.Nearby.forget()
        forgetFieldWords()
    }
    private fun resumeIfEmpty() {
        if (japanese) return
        if (protectedDraft && !privately() && fieldLearns && !secure && selStart == 0 && selEnd == 0 &&
            target.before(1) == "" && target.after(1) == "") {
            // Chat apps reuse IDs. An empty chat is safe to learn in, but it does not
            // prove that a private draft sharing this ID was discarded. If we return to
            // a nonempty editor with that ID, pause again. Never save any private text.
            protectedDraft = false
            learnsTyping = true
            word?.adaptive = centres?.takeUnless { word?.standIn == true }
        }
    }
    private var prefix = ""
    private var expectedCaret = -1
    private val pendingCarets = ArrayDeque<Int>()
    private var selectionSeq = 0
    internal val selectionStart get() = selStart
    internal val selectionEnd get() = selEnd
    // [speed]: how fast the corrected word was typed (Labs › Keyboard › Looser fast taps).
    private data class Undo(
        val language: String,
        val original: String,
        val replacement: String,
        val speed: Double = 0.0,
        val trailing: String = " ",
        val caret: Int = -1,
        val episode:Long=ly.anoma.hex.own.KeyboardStats.id(),
        val traceSource:String?=null,
        val detailToken:TypingStats.DetailConsent?=null,
    ) {
        val committed get() = replacement + trailing
    }
    private var undo: Undo? = null
    // Labs › Keyboard › Learn new words: the spelling an undone autocorrection put back, the text before it then
    // ([before]) and right after it ([anchor]). It is learned only once that same word ends unchanged (space or a
    // closing mark); any delete, letter or other edit drops it, so holding Delete never teaches a typo.
    private val kept = PendingKeep()
    private val shift = ShiftState()
    private var symbols = false
    private var more = false
    /** Something was typed on the symbol page since it opened. */
    private var symbolTyped = false
    // A number, phone or date field's pad, or the number pad the symbol page's 1234 key opens.
    private var pad: Pad? = null
    // Whether the keys' emoji key was on the page the strip's Emoji tool mirrors (the letters).
    private var lastEmojiAvailable = true
    private var selStart = -1
        set(value) {
            if (field >= 0 && value != field) {
                if (passedCarets.isNotEmpty() || field != toldCaret) passedCarets.addLast(field)
                if (passedCarets.size > 32) passedCarets.removeFirst()
                passedAt = clock()
            }
            field = value
        }
    private var selEnd = -1
    /** Where our own edits had the cursor since the app last told of it, that place itself, and when the last edit was. */
    private val passedCarets = ArrayDeque<Int>()
    private var toldCaret = -1
    private var passedAt = 0L
    // Labs › Keyboard › Hardware keyboard: the word a physical keyboard is typing is the editor's composing text,
    // replaced whole at each letter ([composeToTarget]), from [composingStart] in the field.
    private var composing = false
    private var composingStart = -1
    // Labs › Keyboard › Korean layout: the jamo typed since the last commit, shown as composing text from [composingStart].
    private val hangul = HangulComposer()
    private val telex = VietnameseTelex()
    private var telexOwner:Any?=null

    private fun recordExpectedCaret(caret: Int) {
        expectedCaret = caret
        if (caret < 0) { pendingCarets.clear(); return }
        if (pendingCarets.size >= 16) pendingCarets.removeFirst()
        pendingCarets.addLast(caret)
    }

    private fun advanceBefore(before: String, deleted: Int, inserted: String): String =
        (before.dropLast(deleted.coerceIn(0, before.length)) + inserted).takeLast(96)

    private fun wordBeforeCursorMatches(w: TypingWord, before: String? = null): Boolean {
        val token = w.token
        if (token.isEmpty() || secure) return false
        // A text the caller already read is used when it ends with the word: reading the field again waits on the app's
        // main thread for what the caller has. One that no longer does is a field that changed under it, read afresh.
        val window = before?.takeIf { it.endsWith(token) } ?: target.before(token.length + 16) ?: return false
        if (!window.endsWith(token)) return false
        if (window.length == token.length) return true
        return starts(w, window.dropLast(token.length))
    }

    private fun commitToTarget(text: String): Boolean {
        unmark(); swept = null
        val seq = selectionSeq
        val hadKnown = selStart >= 0 && selEnd >= 0
        val base = minOf(selStart, selEnd)
        val replacingSelection = selStart != selEnd
        if (!target.commit(text)) return false
        boundaryTicket?.takeIf{it.expected!=null&&it.owner===target.connectionToken&&edits>it.revision&&text.isNotEmpty()}?.subsequentCommit=true
        if (replacingSelection) typedTail = ""
        written(text)
        if (selectionSeq == seq && hadKnown) {
            val caret = base + text.length
            selStart = caret; selEnd = caret
        }
        return true
    }

    private fun deleteBeforeTarget(length: Int, codePoints: Boolean = false): Boolean {
        val seq = selectionSeq
        val hadKnown = selStart >= 0 && selEnd >= 0 && selStart == selEnd
        val beforeCaret = selStart
        val ok = if (codePoints) target.deleteCodePointsBefore(length) else target.deleteBefore(length)
        if (!ok) return false
        typedTail = typedTail.dropLast(length)
        if (selectionSeq == seq && hadKnown) {
            val delta = if (codePoints) 1 else length
            val caret = (beforeCaret - delta).coerceAtLeast(0)
            selStart = caret; selEnd = caret
        }
        return true
    }

    /** Sets [text] as the editor's composing text from [at] on: the word a physical keyboard is typing, which each letter
     * replaces whole and space or a mark replaces with what it spells. */
    private fun composeToTarget(text: String, at: Int): Boolean {
        unmark()
        val seq = selectionSeq
        val removed = if (composing && at in 0..selStart) selStart - at else 0
        if (!target.compose(text)) return false
        written(text, removed)
        if (selectionSeq == seq) { selStart = at + text.length; selEnd = selStart }
        return true
    }

    /** The word a physical keyboard was composing is done: the editor keeps it as text, never as a stale region. */
    private fun endComposing() {
        telex.reset();telexOwner=null
        if (!composing) return
        composing = false; composingStart = -1; hangul.reset()
        target.finishComposing()
    }

    /** Labs › Keyboard › Korean layout: [jamo] joins the syllables being composed (null takes the last jamo back), which
     * the editor shows as its composing text until space, a mark, Enter or a cursor move finishes them. */
    private fun composeHangul(jamo: Char?): Boolean {
        if (jamo == null && (!composing || hangul.isEmpty || hasSelection())) return false
        keyIn(); edited(); kept.drop(); undo = null; clearSpaces()
        if (hangul.isEmpty) { endComposing(); composing = true; composingStart = minOf(selStart, selEnd) }
        val shown = if (jamo != null) hangul.type(jamo) else hangul.backspace().orEmpty()
        val at = composingStart
        if (if (at >= 0) !composeToTarget(shown, at) else !target.compose(shown)) { resetTyping(); return true }
        recordExpectedCaret(if (at >= 0) at + shown.length else -1)
        if (shown.isEmpty()) endComposing()
        inputDone()
        return true
    }
    /** Local Telex input only in the explicitly chosen, ordinary text layout.
     * Held alternates are explicit literal text, and URL/password/terminal keys
     * retain their existing original behavior. */
    internal fun vietnameseLetter(text:String):Boolean = !symbols && !secure && !keyEventEditor && !exactField && emojiQuery==null && plainTextField() &&
        layoutLanguage()==Spoken.Vietnamese && text.length==1 && text[0].lowercaseChar() in 'a'..'z' && composeVietnamese(text[0])

    private fun composeVietnamese(key:Char?):Boolean {
        if(key==null && (!composing||telex.isEmpty||hasSelection()))return false
        if(selStart<0||selEnd!=selStart||!target.connected){if(!telex.isEmpty)endComposing();return false}
        val owner=target.connectionToken?:return false
        if(telex.isEmpty){
            // Never reopen or accent a pre-existing word beyond this keyboard's
            // newly owned composing region (including a deliberate held letter).
            if(key==null||(selStart>0&&target.before(1)?.lastOrNull()?.isLetter()!=false))return false
            endComposing();composing=true;composingStart=selStart;telexOwner=owner
        }else if(telexOwner!==owner||!composing||composingStart<0||composingStart+telex.visible.length!=selStart||
            (toldCaret==selStart&&(hostStart!=composingStart||hostEnd!=selStart))){
            endComposing();return false // editor/cursor left our region; key follows ordinary literal route
        }
        if(key!=null&&telex.full){endComposing();return false}
        keyIn();edited();kept.drop();undo=null;clearSpaces()
        val shown=if(key!=null)telex.type(key)else telex.backspace().orEmpty()
        val at=composingStart
        if(!composeToTarget(shown,at)){endComposing();resetTyping();return true}
        recordExpectedCaret(at+shown.length)
        if(shown.isEmpty())endComposing()
        inputDone();return true
    }
    private fun hangulKey(text: String) = !symbols && !secure && !keyEventEditor && text.length == 1 &&
        HangulComposer.isJamo(text[0]) && layoutLanguage() == Spoken.Korean
    private val anchors = EditorAnchors()
    private fun clearSpaces() = anchors.reset()

    var secure = true
        private set
    // Undo dictation, as iPhone Hex's: the dictation just inserted and the text after it then, offered
    // back until the next edit, 12 s, or the cursor leaving its end, so the chip never does nothing.
    private data class Dictated(val caret: Int, val text: String, val after: String, val original: String)
    private var dictated: Dictated? = null
    private val dropDictation = Runnable { offerUndo(null) }
    private val continuation = DictationContinuation()
    // Labs › Learn from my fixes: the dictation just inserted, followed by anchors until it settles (60 s, a new
    // dictation, or leaving the field). It holds text only in memory and reports only what it saw in place.
    private val tracker = DictationTracker(target, clock) { learned?.invoke(it) }
    private val outcomes=DictationOutcomeTracker(target,clock,::measureField)
    private val checkOutcome=object:Runnable{
        override fun run(){
            outcomes.observe(selStart,selEnd)
            if(outcomes.watching)main?.postDelayed(this,DictationOutcomeTracker.CHECK_MS)
        }
    }
    private fun stopOutcome(){
        outcomes.finish();main?.removeCallbacks(checkOutcome)
    }
    private val checkDictation = object : Runnable {
        override fun run() {
            tracker.observe()
            if (tracker.isTracking) main?.postDelayed(this, DictationTracker.checkInterval)
        }
    }
    // Keyboard › Swipe typing (SwipeTyping.kt). The word a swipe just typed, until anything else changes the text:
    // the strip offers its other readings, any of which takes its place, and delete takes it back.
    private data class Swiped(val word: String, val alternatives: List<String>)
    private var swiped: Swiped? = null
    // The word delete just took back and the text before the cursor then: the strip offers it again (Gboard).
    private var takenBack: Pair<String, String>? = null
    private val retries = SwipeRetries()
    /** A swipe is under way: from the touch becoming one until it ends. */
    var swiping = false
        private set
    /** The strip already said, in this field, that its swipes can't be read. */
    private var toldSwipe = false

    internal fun measureField(): Boolean {
        if (!correctingField || !learnsTyping || !fieldLearns || exerciseField ||
            secure || exactField || keyEventEditor || privately() || !plainTextField() || !target.connected) return false
        val input = editor ?: return false
        if (input.inputType and InputType.TYPE_MASK_VARIATION != InputType.TYPE_TEXT_VARIATION_NORMAL ||
            input.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 ||
            !input.privateImeOptions.isNullOrEmpty()) return false
        return true
    }

    /** Explicit selected-word lookup, separate from learning/analytics opt-in.
     * Never offer a handoff from a protected field, private draft or non-text editor. */
    internal fun selectedWordLookupField(): Boolean {
        if (!learnsTyping || !fieldLearns || exerciseField || secure || exactField || keyEventEditor || privately() || !plainTextField() || !target.connected) return false
        val input = editor ?: return false
        if (input.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 || !input.privateImeOptions.isNullOrEmpty()) return false
        return when(input.inputType and InputType.TYPE_MASK_VARIATION){
            InputType.TYPE_TEXT_VARIATION_NORMAL, InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE -> true
            else -> false
        }
    }

    /** Decorative, local companion animation is not analytics or word learning.
     * Ordinary message editors may use SHORT_MESSAGE/LONG_MESSAGE; they do not
     * need to be the NORMAL variant required by the actual measurement gate.
     * Keep every other protected-field/draft restriction. No editor text is read. */
    internal fun companionField(): Boolean {
        if (!correctingField || !learnsTyping || !fieldLearns || exerciseField ||
            secure || exactField || keyEventEditor || privately() || !plainTextField() || !target.connected) return false
        val input = editor ?: return false
        if (input.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 || !input.privateImeOptions.isNullOrEmpty()) return false
        return when (input.inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_NORMAL, InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE -> true
            else -> false
        }
    }

    /** Ordinary diagnostic history remains text-free. Only the distinct, explicitly enabled local
     * detail history receives a bounded correction span or the actual displayed candidates. */
    private fun packSources(item:Suggestion):List<String> {
        if(!item.pack)return emptyList()
        val w=word
        val one=w?.decoder?.packTerms?.sourcePacks(item.text).orEmpty()
        val two=w?.twin?.decoder?.packTerms?.sourcePacks(item.text).orEmpty()
        return ly.anoma.hex.speech.VocabularyPacks.mergeSources(one,two)
    }
    private fun packAttribution(item:Suggestion):PackStripMeasurement.Source {
        if(!item.pack)return PackStripMeasurement.Source(item.kind.name,false,emptyList(),emptyList())
        val w=word
        val primary=w?.decoder?.packTerms
        val twin=w?.twin?.decoder?.packTerms
        val one=primary?.sourcePacks(item.text).orEmpty()
        val two=twin?.sourcePacks(item.text).orEmpty()
        // Resolve groups before the cross-language cap; a secondary group can
        // still be visible even when its ID falls outside the first twelve.
        return PackStripMeasurement.Source(item.kind.name,true,
            ly.anoma.hex.speech.VocabularyPacks.mergeSources(one,two),
            ly.anoma.hex.speech.VocabularyPacks.mergeSources(primary?.groupsForSources(one).orEmpty(),twin?.groupsForSources(two).orEmpty()))
    }
    private fun diagnosticShown() = if(lastShown.isNotEmpty())lastShown else diagnosticStrip
    private fun shownForDetail():List<TypingStats.Offered> = diagnosticShown().mapIndexedNotNull{index,item->
        if(item==null||item.kind==Suggestion.Kind.Emoji||item.kind==Suggestion.Kind.Fix&&(word?.shortcut==true||word?.twin?.shortcut==true))null else TypingStats.Offered(index+1,item.kind.name,item.pack,item.text,
            lastProposal.indexOfFirst{it.kind==item.kind&&sameSpelling(it.text,item.text)}.takeIf{it>=0}?.plus(1),packSources(item))
    }
    private fun trace(reason: Reason, typed: String? = null, meant: String? = null, language: String? = null, episode:Long=0, origin:String?=null, details:Map<String,Int> = emptyMap(),showCandidates:Boolean=false,
        detailToken:TypingStats.DetailConsent?=TypingStats.detailConsent,detailSource:String?=origin,offerEpisode:Long=0) {
        if ((!CorrectionTrace.active && !TypingStats.enabled) || !measureField()) return
        val settings = predictionSettings()
        if (CorrectionTrace.active) CorrectionTrace.record(reason, settings,
            if (typed != null && meant != null) Slip.of(typed, meant) else null, language,episode,origin,details,offerEpisode)
        TypingStats.correction(reason,language,origin,settings.packCount,typed,meant,details)
        if(detailToken!=null&&episode>0)TypingStats.detail(detailToken,reason.name,language,detailSource,settings.packCount,KeyboardStats.episode(episode),
            typed,meant,if(showCandidates)shownForDetail()else emptyList(),details)
    }

    /** An autocorrection dispatch is not confirmation from the editor, and
     * retention is not correctness. Observe only the already existing bounded
     * before-cursor reads; never issue another InputConnection query or persist
     * the expected text. The ticket references the same transient Undo object. */
    private class BoundaryTicket(val id:Long,val language:String,val source:String,val settings:PredictionSettings,
        val owner:Any?,val correctionEpoch:Long?,val statsToken:TypingStats.Consent?,val revision:Int){
        var expected:Undo?=null;var observed=false;var subsequentCommit=false
    }
    private var boundaryTicket:BoundaryTicket?=null
    private fun boundaryEvent(ticket:BoundaryTicket,reason:Reason,stage:String,result:String){
        if(ticket.correctionEpoch!=null&&ticket.correctionEpoch==CorrectionTrace.epoch())CorrectionTrace.record(reason,ticket.settings,
            language=ticket.language,episode=ticket.id,origin=result,details=mapOf("editorObserved" to if(ticket.observed)1 else 0))
        TypingStats.boundaryOutcome(ticket.statsToken,ticket.language,stage,result)
    }
    private fun finishBoundary(reason:String,episode:Long?=null){
        val ticket=boundaryTicket?:return
        if(episode!=null&&ticket.id!=episode)return
        boundaryTicket=null
        boundaryEvent(ticket,Reason.DECODER_TERMINAL,"terminal",reason)
    }
    private fun dispatchBoundary(last:Undo?){
        val ticket=boundaryTicket?:return
        if(last==null||ticket.id!=last.episode)return
        ticket.expected=last
        boundaryEvent(ticket,Reason.DECODER_DISPATCHED,"dispatch","replacement dispatched")
    }
    private fun observeBoundary(before:String?){
        val ticket=boundaryTicket?:return;val expected=ticket.expected?:return
        if(ticket.owner!==target.connectionToken){finishBoundary("editor changed; later outcome unknown");return}
        if(before==null||!measureField()||expected.caret<0||selStart!=selEnd||selStart<expected.caret)return
        val delta=selStart-expected.caret;val suffix=expected.committed
        val end=before.length-delta
        if(delta>32||end<suffix.length||suffix.isEmpty())return
        val matches=before.regionMatches(end-suffix.length,suffix,0,suffix.length)
        if(!matches){if(ticket.observed&&ticket.subsequentCommit&&delta>0)finishBoundary("changed or relocated after observation");return}
        if(!ticket.observed){ticket.observed=true;boundaryEvent(ticket,Reason.DECODER_EDITOR_OBSERVED,"observed","actual suffix observed")}
        if(ticket.subsequentCommit&&edits>ticket.revision&&delta>0)finishBoundary("retained through subsequent edit")
    }
    private fun opportunity(language:String, original:String, candidate:Correction?, source:String):Long {
        if((!CorrectionTrace.active&&!TypingStats.enabled)||!measureField())return 0
        finishBoundary("superseded; later outcome unknown")
        val id=ly.anoma.hex.own.KeyboardStats.id()
        boundaryTicket=BoundaryTicket(id,language,source,predictionSettings(),target.connectionToken,CorrectionTrace.epoch(),TypingStats.consent,edits)
        val gap=word?.let{w->w.twin?.let{twin->kotlin.math.abs(w.fit(false,false)-twin.fit(false,false))}}
        val confidence=when{gap==null->3;!gap.isFinite()||gap>=4.0->3;gap>=2.0->2;gap>=.7->1;else->0}
        val score=word?.let{w->(listOfNotNull(w,w.twin).firstOrNull{it.decoder.model.language==language}?:w).fit(false,false)}
        val scoreBucket=when{score==null||!score.isFinite()->4;score<4.0->0;score<7.0->1;score<10.0->2;else->3}
        val habits=ly.anoma.hex.own.Habits.counts()
        val counts=mapOf("habitWords" to habits.words,"habitPairs" to habits.pairs,"habitPending" to habits.pending,"habitFixes" to habits.fixes,
            "visibleOptions" to lastShown.count{it!=null&&it.kind!=Suggestion.Kind.Typed&&it.kind!=Suggestion.Kind.Emoji},
            "visiblePackOptions" to lastShown.count{it?.pack==true},"languageConfidence" to confidence,"wordScoreBucket" to scoreBucket,
            "providerEntries" to (word?.decoder?.personal?.providerCount?:-1))
        trace(Reason.DECODER_OPPORTUNITY,typed=original,language=language,episode=id,origin=source,details=counts,showCandidates=true,offerEpisode=priorPackEpisode)
        if(candidate!=null)trace(Reason.DECODER_CANDIDATE,candidate.original,candidate.replacement,language,id,source,counts,offerEpisode=priorPackEpisode)
        return id
    }

    private fun tracePick(plan: EditorWord.Pick, success: Boolean) = trace(when {
        !success -> Reason.PICK_UNVERIFIED
        plan.advance > 0 -> Reason.PICK_ADVANCE
        plan.inserted -> Reason.PICK_INSERT
        else -> Reason.PICK_HOLD
    })

    fun startInput(attribute: EditorInfo) {
        statsKeyAt=0L;statsKeyToken=null
        TypingStats.flushSoon()
        retireHints()
        finishBoundary("field ended; later outcome unknown")
        retirePack("field changed");priorPackEpisode=0;packSettings=null
        offers.retire("terminal field changed")
        lastPick = null
        honeySession++
        invalidateChoices()
        showStrip(emptyList())
        kanaEdits.clear()
        tracker.finish();stopOutcome()
        edited()
        // The previous field's word, composing region and all, is gone with it.
        composing = false; composingStart = -1; hangul.reset();telex.reset();telexOwner=null
        editor = attribute
        val field = FieldTyping.of(attribute.inputType, attribute.imeOptions)
        honeyRemoved = null
        secure = field.secure
        kanaEdits.romanTail = ""
        wordField = field.words
        correctingField = field.corrects
        exactField = field.exact
        keyEventEditor = field.keyEvents
        fieldLearns = field.learns
        if (privately() || secure) privateEditors.add(location)
        if (privately() || !fieldLearns || secure) protectedEditors.add(location)
        protectedDraft = location in protectedEditors
        learnsTyping = fieldLearns && !protectedDraft
        resetTyping(); word = null; clearSpaces(); forgetSwipe(); toldSwipe = false; habitWatch.forget()
        adaptive = if (exerciseField) null else touchLabels()
        adaptive?.beginSession()
        fast = fastTaps()
        pad = Pad.of(attribute.inputType)
        symbols = pad != null
        more = false; shift.reset()
        hostComposition(-1,-1); unmarkedAt = -1
        selStart = attribute.initialSelStart; selEnd = attribute.initialSelEnd; passedCarets.clear(); toldCaret = selStart
        resumeIfEmpty()
        forgetFieldWords()
        refreshCaps(force = true); capsSoon()
    }

    fun updateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int) {
        if (kanaEdits.acknowledgesEarlier(oldSelStart, oldSelEnd, newSelStart, newSelEnd, selStart)) return
        // An app that answers late still tells of a place the cursor was at before our last edits. That moves nothing: a tap
        // is told of after all of them, and starts from where the cursor is now.
        val told = toldCaret
        toldCaret = newSelStart
        if (newSelStart == newSelEnd && selStart == selEnd && newSelStart != selStart && (oldSelStart != selStart || told == selStart) &&
            clock() - passedAt < LATE_MS) {
            // Only the underline came or went, at the place it told of before.
            if (oldSelStart == newSelStart && oldSelEnd == newSelEnd && newSelStart == told) return
            val earlier = passedCarets.indexOf(newSelStart)
            if (earlier >= 0) { repeat(earlier + 1) { passedCarets.removeFirst() }; return }
        }
        if (onlyUnderlined(oldSelStart, oldSelEnd, newSelStart, newSelEnd)) return
        val relocated = newSelStart != selStart || newSelEnd != selEnd
        if(relocated&&!telex.isEmpty)endComposing()
        if (relocated) {
            forgetNextKey()
            val hadSpelling = liveSpelling != null || middleUndo != null
            if (expectedCaret != newSelStart || newSelStart != newSelEnd) clearSpaces()
            afterRead = false
            invalidateChoices()
            if (hadSpelling || instead != null || newSelStart != newSelEnd) showStrip(emptyList())
        }
        tracker.observe()
        if (marked && (newSelStart != selStart || newSelEnd != selEnd)) unmark()
        selectionSeq++
        selStart = newSelStart; selEnd = newSelEnd; passedCarets.clear()
        outcomes.observe(selStart,selEnd)
        resumeIfEmpty()
        dictated?.let { if (!undoable(it)) offerUndo(null) }
        if (!relocated && oldSelStart == newSelStart && oldSelEnd == newSelEnd && newSelStart == newSelEnd &&
            !composing && !marked && !surfaceHasDraft() && !checkingWord && undo == null) revisitSoon()
        if (relocated || oldSelStart != newSelStart || oldSelEnd != newSelEnd) {
            if (expectedCaret >= 0) {
                if (newSelStart == expectedCaret && newSelEnd == expectedCaret) {
                    pendingCarets.clear()
                } else if (newSelStart != newSelEnd || oldSelStart == expectedCaret) {
                    adaptive?.forget(); resetTyping(); showStrip(emptyList())
                } else {
                    val idx = pendingCarets.indexOf(newSelStart)
                    if (idx >= 0) {
                        repeat(idx + 1) { pendingCarets.removeFirst() }
                    } else {
                        val lastUndo = undo
                        val activeWord = word?.takeIf { it.token.isNotEmpty() }
                        val matchesHost = when {
                            lastUndo != null -> endsWith(lastUndo.committed)
                            activeWord != null -> wordBeforeCursorMatches(activeWord)
                            else -> false
                        }
                        if (!matchesHost) {
                            adaptive?.forget(); resetTyping(); showStrip(emptyList())
                        } else {
                            expectedCaret = newSelStart
                            pendingCarets.clear()
                        }
                    }
                }
            }
            // The cursor left the word a swipe typed (or the place delete took it back from): its strip goes.
            val s = swiped; val back = takenBack
            if (!swiping && ((s != null && (newSelStart != newSelEnd || !endsWith(s.word))) ||
                    (back != null && (newSelStart != newSelEnd || !anchors.sameAnchor(back.second, before()))))) {
                forgetSwipe(); retries.forget(); showStrip(emptyList())
            }
            refreshCaps()
            // Emptied, as when a message was sent.
            if (newSelStart == 0 && newSelEnd == 0) capsSoon()
            if (newSelStart == newSelEnd && relocated) {
                val active = word
                if (active != null && active.token.isNotEmpty() && expectedCaret < 0) {
                    adaptive?.forget()
                    resetTyping()
                    showStrip(emptyList())
                }
                if (word?.token?.isEmpty() == true) revisitSoon()
            }
            // The strip's Undo tool follows the autocorrection still being right before the cursor.
            if (feedback.keyboardTools && undo != null) surface?.toolsChanged()
        }
    }

    /** The number row changed (Labs › Keyboard › Number row): the keys redraw with it at once. */
    fun numberRowChanged() { showPlane() }

    /** Labs › Keyboard › SwiftKey layout changed: the keys redraw with it, or without it, at once. */
    fun swiftKeyLayoutChanged() { showPlane() }

    /** Labs › Keyboard › Compact German layout changed: German's keys redraw with or without their umlaut keys. */
    fun compactGermanChanged() { showPlane() }
    fun hungarianQwertyChanged() { showPlane() }
    /** Labs › Keyboard › Split keyboard when unfolded changed: the keys redraw split or joined at once. */
    fun splitChanged() { showPlane() }

    /** The local currency changed (Labs › Keyboard › Local currency): the ?123 page and d's held symbol
     * redraw with the phone's own. */
    fun localCurrencyChanged() { showPlane() }

    /** Suggest swear words changed: the current word's suggestions follow at once. */
    fun swearWordsChanged() {
        word?.let {
            it.suggestSwearWords = feedback.suggestSwearWords
            showSuggestions(it)
        }
    }

    fun letterSpacesChanged() {
        word?.let {
            it.letterSpaces = feedback.letterSpaces
            showSuggestions(it)
        }
    }

    fun shiftedWordsChanged() {
        word?.let {
            it.shiftedWords = feedback.shiftedWords
            showSuggestions(it)
        }
    }

    /** Labs › Keyboard › Emoji suggestions changed: the current word's strip follows at once,
     * reading the bundled list then if it was never read. */
    fun emojiSuggestionsChanged() { word?.let { showSuggestions(it) } }
    fun expandedSuggestionsChanged() { word?.let{showSuggestions(it)} }

    /** Labs › Keyboard › Keyboard tools (or Keyboard tools between words) changed: the strip's tools follow at once,
     * and a field with nothing before the cursor or a sentence's end before it asks for its predictions again
     * because its sentence starters depend on the labs. A word being typed, a swipe's readings and a word Delete
     * took back own the strip, so they are left alone. */
    fun keyboardToolsChanged() {
        val w = word
        if (w != null && w.token.isEmpty() && !secure && !symbols && !swiping &&
            swiped == null && takenBack == null && selStart == selEnd) {
            val b = before()
            if (b.isEmpty() || TypingWord.startsSentence(b)) showPredictions(b)
        }
        surface?.toolsChanged()
    }

    /** The clipboard changed: the strip's Paste tool comes or goes at once. */
    fun clipboardChanged() { surface?.toolsChanged() }

    /** Android's personal dictionary changed: every loaded language reads it again, off the main thread. */
    /** New complete offline data may change a previously absent dictionary
     * or lazy contextual model. Called only after startInput retired the
     * old composition; never reset an active word or editor for a download. */
    fun offlineDataChanged(){if(word==null)models.clear()}
    fun personalWordsChanged() { packSettings=null;for (decoder in models.values) loadPersonal(decoder) }
    private fun loadPersonal(decoder: SpatialDecoder) {
        if(readPersonal==null&&readPacks==null)return
        val eligible=measureField()
        val session=ly.anoma.hex.own.KeyboardStats.consent.takeIf{eligible}
        val stats=TypingStats.consent.takeIf{eligible}
        val measured=session!=null||stats!=null
        val began=if(measured)ly.anoma.hex.own.KeyboardStats.now()else 0L
        background.execute { guard("dictionary", Unit) {
            val started=if(measured)ly.anoma.hex.own.KeyboardStats.now()else 0L
            decoder.personal = readPersonal?.invoke(decoder.model)
            val personalDone=if(measured)ly.anoma.hex.own.KeyboardStats.now()else 0L
            val lookup=readPacks?.invoke(decoder.model)
            decoder.packTerms = lookup?.terms
            if(!measured)return@guard
            val packDone=ly.anoma.hex.own.KeyboardStats.now()
            val heap=Runtime.getRuntime().let{(it.totalMemory()-it.freeMemory())/1048576}
            val ended=ly.anoma.hex.own.KeyboardStats.now()
            // The old total starts at submission and ends after the heap sample.
            // These fixed numeric phases partition that same observed interval.
            val timing=ly.anoma.hex.own.DictionaryLoadTiming(began,started,personalDone,packDone,ended)
            ly.anoma.hex.own.KeyboardStats.event(session,"Typing dictionary","lexicon",if((decoder.personal?.providerCount?:-1)>=0)"loaded" else "provider_unavailable",
                timing.total,decoder.model.language,details=mapOf("providerEntries" to (decoder.personal?.providerCount?.toLong()?:-1),"packCandidates" to (decoder.packTerms?.size?.toLong()?:0),"javaHeapMiB" to heap)+timing.details(readPersonal!=null,lookup?.cacheHit)+decoder.packTerms?.indexEvidence().orEmpty(),statsToken=stats)
        } }
    }

    // The caps mode the field last answered, for this cursor, this mask and this edit: a space asks for the next words it
    // offers and again when the app reports the space, and getCursorCapsMode waits on the app's main thread like every
    // other call. Any edit of ours asks again ([edits]).
    private var capsCaret = -2
    private var capsMask = -1
    private var capsEdits = -1
    private var capsAnswer = false
    @Volatile private var edits = 0
    internal val editRevision get() = edits
    /** Whether the field asks for a capital here (with Auto-capitalisation on), or caps lock is on: what shift would show.
     * [known] is the text before the cursor where it was just read. */
    private fun hasAutomaticCase()=LetterCase.hasAutomaticCase(layoutLanguage().layoutCode)
    private fun capsWanted(known: String? = null): Boolean {
        if (shift.locked) return true
        // Korean has no capitals: its shift doubles a consonant, so it never comes on by itself.
        if (!feedback.autoCapitalize || !hasAutomaticCase()) return false
        val mask = capsMask()
        if (emojiQuery != null || secure || mask == 0) return false
        // Right after Enter an app may still answer for the line before. What was just typed is known better here.
        if (lineEdits == edits && clock() - lineAt < NEW_LINE_MS) return true
        // A field that never told us where its cursor is has no "same cursor" to keep: ask it every time.
        if (selStart < 0) return capsAt(mask, known)
        if (capsCaret == selStart && capsMask == mask && capsEdits == edits) return capsAnswer
        capsAnswer = capsAt(mask, known)
        capsCaret = selStart; capsMask = mask; capsEdits = edits
        return capsAnswer
    }
    /** When the last edit was a line break typed here: its time, and the edit it was. */
    private var lineAt = 0L
    private var lineEdits = -1
    /** Opening the keyboard again on the same field can skip startInput. leave() has released Shift. */
    fun resumeCaps() {
        capsCaret = -2
        refreshCaps()
        capsSoon()
    }

    private fun capsMask(): Int {
        val type = editor?.inputType ?: return 0
        if (!wordField || !plainTextField()) return 0
        val mask = type and (InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        if (mask != 0) return mask
        // Chat editors often manage suggestions themselves and omit all capitalisation flags.
        // Capitalisation is independent of permission to replace words.
        val action = (editor?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_GO) return 0
        return when (type and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_NORMAL, InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,
            InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE, InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
            InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT -> InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            else -> 0
        }
    }
    private fun capsAt(mask: Int, known: String?): Boolean {
        if (selStart == 0 && selEnd == 0) return true
        if (!target.connected) return false
        if (target.capsMode(mask) != 0) return true
        // Nothing starts within a word, and reading the field waits for the app on every key.
        if (word?.token?.isNotEmpty() == true) return false
        // An empty paragraph of a rich editor may hold only a mark nobody sees.
        return opens(known ?: target.before(32) ?: return false, mask)
    }
    /** Whether a capital is due after [text], the end of what is before the cursor. */
    private fun opens(text: String, mask: Int): Boolean {
        val before = text.takeLast(32).trimEnd('\u200B', '\u2060', '\uFEFF')
        if (before.isEmpty() || before.last() == '\n') return true
        if (mask and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES == 0 || !before.last().isWhitespace()) return false
        val trimmed = before.trimEnd(' ', '\t')
        return (trimmed.isEmpty() && before.length < 32) || trimmed.endsWith('\n') ||
            android.text.TextUtils.getCapsMode("x" + before, before.length + 1, mask) != 0
    }
    // An app that is still opening its field, or emptying it, may answer for the text of a moment ago: it is asked again.
    private var capsAsked = -1
    private val capsAgain = Runnable {
        if (edits == capsAsked && target.connected && !shift.held) { capsCaret = -2; refreshCaps() }
    }
    private fun capsSoon() {
        capsAsked = edits
        main?.removeCallbacks(capsAgain)
        for (wait in CAPS_AGAIN_MS) main?.postDelayed(capsAgain, wait)
    }
    private fun refreshCaps(force: Boolean = false) {
        val was = shift.uppercase
        shift.auto(capsWanted())
        if (force || was != shift.uppercase) showPlane()
    }
    private fun showPlane() {
        // A number, phone or date pad never draws a currency, so it never reads the phone's. The letters
        // page reads it for d's held symbol, as the ?123 page does for its $.
        surface?.showPage(KeyboardPage(layoutLanguage(), symbols, more, shift.uppercase, shift.locked, EnterKey.from(editor),
            FieldKind.of(editor?.inputType ?: 0), pad, feedback.numberRow,
            if (feedback.localCurrency && pad == null) LocalCurrency.local() else null, feedback.swiftKeyLayout,
            feedback.compactGerman, feedback.hungarianQwerty))
        // The strip's Emoji tool follows the page (Labs › Keyboard › Keyboard tools): the keys' emoji key is
        // on the letters only, never on a symbol page or a pad.
        val emoji = emojiAvailable
        val changed = emoji != lastEmojiAvailable
        lastEmojiAvailable = emoji
        if (changed && feedback.keyboardTools) surface?.toolsChanged()
    }
    /** Shift went down: it acts at once, so a held shift and a letter type a capital. */
    fun shiftDown() {
        main?.removeCallbacks(capsAgain)
        if (symbols || recase()) return
        shift.down(clock()); showPlane()
    }
    /** With text selected, shift changes its case instead: small letters, then Each Word, then ALL OF IT. */
    private fun recase(): Boolean {
        if (emojiQuery != null || secure || keyEventEditor || !target.connected || selStart < 0 || selStart == selEnd) return false
        val old = target.selected() ?: return false
        if (old.length > 5_000 || old.none { it.isLetter() }) return false
        val lower = old.lowercase(); val upper = old.uppercase()
        val words = Regex("\\p{L}[\\p{L}'’]*").replace(lower) { it.value.replaceFirstChar(Char::uppercase) }
        val next = when (old) { upper -> lower; words -> upper; lower -> words; else -> lower }
        val from = minOf(selStart, selEnd)
        edited(); resetTyping(); clearSpaces()
        target.beginBatch()
        try { if (target.commit(next)) target.setSelection(from, from + next.length) } finally { target.endBatch() }
        return true
    }
    /** Shift lifted: releases a held shift or tap, never toggling symbol pages. */
    fun shiftUp() {
        val was = shift.uppercase
        shift.up()
        if (!symbols && was != shift.uppercase) showPlane()
    }
    /** Symbol page switch (=< and ?123 on row 3 of the symbol pages). */
    fun moreSymbols() {
        if (!symbols) return
        more = !more
        showPlane()
    }
    /** Cancels a held shift without locking or toggling symbol pages. */
    fun cancelShift() {
        if (!shift.held) return
        val was = shift.uppercase
        shift.typed()
        shift.up()
        if (!shift.locked) shift.auto(capsWanted())
        if (!symbols && was != shift.uppercase) showPlane()
    }
    /** ?123 and ABC. A word being typed goes along, as on Gboard and iPhone Hex: its strip stays, a mark on the
     * symbol page ends it as on the letters ("teh" ?123 "?" is "the?"), and back on the letters it goes on. */
    fun mode() {
        if (shift.held) {
            shift.typed()
            shift.up()
            if (!shift.locked) shift.auto(capsWanted())
        }
        symbols = !symbols; more = false; symbolTyped = false; shift.forgetTap(); showPlane()
        val w = word
        if (w != null && w.token.isNotEmpty() && wordBeforeCursorMatches(w)) { showSuggestions(w); return }
        // Changing planes edits no text. Keep the checked word and separator
        // anchors for a colon after a correction or a letter after ?!. Never
        // keep a double-space timer or swipe across the switch.
        resetTyping()
        anchors.spaceAnchor = null
        anchors.pulledAnchor = null
        anchors.swipeAnchor = null
        showStrip(emptyList())
    }
    /** As on Gboard, a space after a symbol goes back to the letters. */
    fun spaced() {
        if (!symbols || pad != null || !symbolTyped) return
        symbols = false; more = false; symbolTyped = false; shift.forgetTap(); showPlane()
    }
    /** Back to the letters page from wherever (the emoji panel's and the symbol pad's ABC). */
    fun letters() {
        if (pad == null && !symbols) return
        adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList())
        pad = null; symbols = false; more = false; shift.forgetTap(); showPlane()
    }
    /** A pad's own switches: the phone pad's symbols and back, the symbol page's 1234 key. */
    fun pad(next: Pad) { adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList()); pad = next; symbols = true; more = false; showPlane() }
    /** The symbol pad's !?#: back to the symbol page. */
    fun symbolsPage() { adaptive?.forget(); resetTyping(); pad = null; symbols = true; more = false; symbolTyped = false; showPlane() }
    private fun resetTyping() {
        forgetNextKey()
        invalidateChoices()
        tapOwner = null
        endComposing()
        steady.forget();nextWordAnchor=null
        cancelChip(); word?.reset(); undo = null; expectedCaret = -1; pendingCarets.clear(); prefix = ""; kept.drop()
    }


    // Labs › Keyboard › Adaptive touch while it is on: the word reads your own key centres once it has them.
    internal var exerciseField = false
    private var adaptive: AdaptiveTouch? = null
    // It learns only where autocorrect reads words: a field that takes corrections and lets Hex learn, never a password
    // or a terminal, with Autocorrect and Spatial autocorrect on and a typing model of the layout's own.
    private var touchLabelsLayout: String? = null
    private fun touchLabels(): AdaptiveTouch? {
        touchLabelsLayout = layoutLanguage().layoutCode
        return if (!exerciseField && (feedback.adaptiveTouch || feedback.improveFit))
            adaptiveTouch()?.also { it.centresEnabled = feedback.adaptiveTouch } else null
    }
    private val eligibleTouchField get() = correctingField && learnsTyping && !privately() && !exactField &&
        !secure && !keyEventEditor && feedback.autocorrect && feedback.spatial
    internal val canStudyFit get() = feedback.improveFit && teacher != null && !japanese && !symbols &&
        !swiping && emojiQuery == null && selStart >= 0 && selStart == selEnd
    private val teacher get() = adaptive?.takeIf { eligibleTouchField && word?.standIn == false }
    private val centres get() = adaptive?.takeIf { feedback.adaptiveTouch && eligibleTouchField }
    /** Labs › Keyboard › Adaptive touch was turned on or off: the word in progress reads with it, or without it, now. */
    fun adaptiveTouchChanged() {
        adaptive?.save(); adaptive?.forget()
        adaptive = touchLabels()
        word?.adaptive = centres?.takeUnless { word?.standIn == true }
    }
    fun profileChanged() {
        adaptiveTouchChanged()
        showPlane()
    }
    // What a space, mark or Return tells Adaptive touch about the word it ends, [before] the text still ending in it: the
    // word as typed, or what autocorrect made of it ([fix]). Two words joined teach nothing, and neither does a word the
    // keys lost track of or, left as typed, one no dictionary has.
    private fun teachEnd(before: String, fix: Correction? = null) {
        val t = teacher ?: return
        val token = word?.token.orEmpty()
        if (token.isNotEmpty() && !before.endsWith(token)) return t.forget()
        // A word left as typed teaches only when a dictionary has it: a typo left in place would teach its misses.
        val known = token.isNotEmpty() && word?.knows(token) == true
        if (fix == null) return t.finish(token.ifEmpty { null }, before, known = known)
        if (' ' in fix.original && ' ' !in fix.replacement) return t.forget()
        val kept = fix.replacement == token || fix.replacement.endsWith(" $token")
        t.finish(token.ifEmpty { null }, before, if (kept) null else fix.replacement, ' ' in fix.original, known)
    }
    // Labs › Keyboard › Looser fast taps while it is on: fast taps read looser, tuned only where Adaptive touch learns.
    private var fast: FastTaps? = null
    private val tuner get() = fast?.takeIf { eligibleTouchField && word?.standIn == false }
    /** Labs › Keyboard › Looser fast taps was turned on or off: the next taps read with it, or without it. */
    fun fastTapsChanged() { fast = fastTaps(); word?.fastTaps = fast }
    /** Looser fast taps' saved gain changed (reset in Settings, or its own step): the keys read with [saved] now. */
    fun fastTapsGainChanged(saved: Double) { fast?.retune(saved) }
    // A key went in now: how fast it came after the last one (0 with Looser fast taps off).
    private fun keyIn(): Double = fast?.key(clock()) ?: 0.0
    private var statsKeyAt=0L
    private var statsKeyToken:TypingStats.Consent?=null
    /** Counts successful keyboard input actions, never editing in another app or unverified predictions. */
    private fun noteTypingKey(letter:Boolean=false) {
        val token=TypingStats.consent?.takeIf { measureField() }
        if(token==null){statsKeyAt=0;statsKeyToken=null;return}
        val now=clock();val span=if(token===statsKeyToken&&statsKeyAt>0)now-statsKeyAt else 0L
        statsKeyAt=now;statsKeyToken=token
        TypingStats.key(token,writes,span,letter)
    }
    private fun noteWord(value:String?) { if(value!=null&&TypingStats.enabled&&measureField())TypingStats.word(TypingStats.consent,value) }
    private fun statsWord(w:TypingWord?,before:String):String? = if(TypingStats.enabled&&measureField()&&w!=null&&w.token.isNotEmpty()&&before.endsWith(w.token)&&wordBeforeCursorMatches(w,before))w.token else null
    private fun forgetSwipe() { swiped = null; takenBack = null }
    private fun cancelChip() { pendingChip?.let { main?.removeCallbacks(it) }; pendingChip = null }
    private fun newWord(language: String, standIn: Boolean) = oneWord(language, standIn).also { it.twin = other(it)?.let { second -> oneWord(second.model.language, false) } }
    private fun oneWord(language: String, standIn: Boolean) =
        TypingWord(models.getOrPut(language) { loadDecoder(language).also(::loadPersonal) }, feedback.spatial)
            .also {
                it.retainContext = learnsTyping && !privately()
                it.standIn = standIn
                it.suggestSwearWords = feedback.suggestSwearWords
                it.letterSpaces = feedback.letterSpaces
                it.shiftedWords = feedback.shiftedWords
                it.addsCapitals = feedback.autoCapitalize
                it.adaptive = if (standIn) null else centres
                it.fastTaps = fast
            }

    fun configureTyping(keepWord: Boolean = false) {
        packSettings=null
        val typing = typingLanguage()
        // No model of its own: English's word list still gives the keys their geometry and your personal
        // dictionary, marked as a stand-in so none of English's words reach the strip or autocorrect. A layout
        // with keys of its own but no model yet (Русский) reads no words: its letters type as tapped.
        val layout = layoutLanguage()
        // The labels-only teacher is available only for a trained physical
        // profile. A language/layout switch in the same editor must refresh it,
        // not continue using the previous layout's teacher or pending span.
        if (touchLabelsLayout != layout.layoutCode) adaptiveTouchChanged()
        val language = typing?.let { main -> leaning?.takeIf { it == secondLanguage() && it != main } ?: main } ?: layout.layoutCode
        val standIn = typing == null
        literalLayout = typing == null && !layout.hasModel
        val active = word
        if (wordField && keepWord && active != null && active.standIn == standIn && active.decoder.model.language == language &&
            active.spatial == feedback.spatial && active.token.isNotEmpty() && wordBeforeCursorMatches(active)) {
            active.addsCapitals = feedback.autoCapitalize
            showPlane(); showSuggestions(active); return
        }
        resetTyping()
        word = if (wordField && !literalLayout) {
            try {
                newWord(language, standIn)
            } catch (_: java.io.IOException) { null } // The editor can still type if its assets cannot be read.
        } else null
        // What stands there already tells which of two languages is written here.
        guard("language", Unit) { if (word?.twin != null && plainTextField()) follow(before()) }
        showPlane()
        showSuggestions(word)
        revisitSoon()
    }

    // The strip while a word is typed: completions at once, then, after a pause, the model's whole
    // strip with what space will put in. A fix you turned down twice shows as a plain word. Words keep
    // their slots from one strip to the next while the same word is typed ([SteadyStrip]).
    private fun showSuggestions(w: TypingWord?) {
        cancelChip()
        if (!wordField || !correctingField || secure || exactField || keyEventEditor) {
            showStrip(emptyList())
            return
        }
        if (w != null && w.token.isNotEmpty()) {
            // A stand-in's strip already is the finished one: nothing there changes after the pause.
            // A field that asked for no suggestions of its own gets no fix: space leaves its words alone.
            // With Keyboard › Autocorrect off the near words still come, as plain words space never puts in.
            val pause = correctingField && !w.standIn && canEndWord()
            val token = w.token
            val typed = shown(Suggestion(token, Suggestion.Kind.Typed))
            showWord(token, Suggestion.withEmoji(guard("strip", emptyList()) { strip(w, autocorrect = false).rank() }.map(::shown), emojiFor(w)),
                if (pause) typed else null, early = pause)
            if (!pause) {
                if (!w.standIn) revisitSoon()
                return
            }
            val fixes = feedback.autocorrect
            val request = ownerOfWord() ?: return
            pendingChip = Runnable {
                pendingChip = null
                if (request.valid() && word === w && w.token == token) {
                    val snapshot = guard("strip",null as JointStrip?) { strip(w,fixes,nearWords = true) } ?: return@Runnable
                    val ranked = snapshot.rank()
                    showWord(token,Suggestion.withEmoji(ranked.map(::shown),emojiFor(w)),typed)
                    if (middleAllowed() && !afterOnce().isNullOrEmpty()) {
                        inspectMiddle(request) { range ->
                            if (range != null && w.token == token && range.spelling == token &&
                                range.start + token.length == request.caret) completeMiddle(request,range,w)
                        }
                    }
                    // Only a pause can start the bounded fallback. Do not disturb
                    // a real correction or an already compelling completion.
                    if (snapshot.requests.isNotEmpty() && canLookAgain()) {
                        spelling.begin(request)
                        spelling.search(snapshot,request) { choices ->
                            if (w.token == token && choices.isNotEmpty() && !surfaceHasDraft()) {
                                val range = target.wordAt(request.connection,request.caret)
                                if (range != null && request.valid() && range.spelling == token &&
                                    range.start+token.length == request.caret) {
                                    val updated = snapshot.rank(choices).map(::shown)
                                    val added = updated.filter { entry -> entry.kind == Suggestion.Kind.Word &&
                                        choices.values.any { list -> list.any { it.text.equals(entry.text,true) } }
                                    }.map { it.text }
                                    if (added.isNotEmpty()) {
                                        liveSpelling = Instead(added,"","",request,range)
                                        showWord(token,Suggestion.withEmoji(updated,emojiFor(w)),typed)
                                    }
                                }
                            }
                        }
                    }
                }
            }.also { main?.postDelayed(it, CHIP_PAUSE_MS) ?: it.run() }
            return
        }
        val b = if (w != null && !symbols && selStart == selEnd) before() else null
        showPredictions(if (b != null && w?.let { starts(it, b) } == true && TypingWord.boundary(b.lastOrNull())) b else null)
    }
    /** Only the actual Space correction keeps its Fix role. Merge both
     * languages before allocating slots, without a quota for either one. */
    private fun strip(w: TypingWord, autocorrect: Boolean, nearWords: Boolean = autocorrect): JointStrip {
        val fixer = if (autocorrect) corrector(w) else
            w.twin?.takeIf { !w.shortcut && it.shortcut && it.token == w.token } ?: w
        val carried = if (w === word) steady.completion(w.token) else null
        val measure=if(w===word)packMeasurement() else null
        val pass=if(nearWords)"settled" else "early"
        val report:((String,Map<String,Long>)->Unit)?=measure?.let{seen->{language,counts->seen.query(language,pass,counts)}}
        return JointStrip.prepare(w,autocorrect,nearWords,carried,report,
            nextCarried=if(w===word&&nextCarryAllowed())steady.nextPredictions(w.token)else{if(w===word)steady.clearPredictions();emptyList()},keepPrefix=w===word&&nextCarryAllowed()) { one,text ->
            one === fixer && (one.shortcut || !keeps(one.decoder.model.language,one.token,text))
        }
    }
    // A separate word buffer for the prompted board. No editor edits, labels,
    // history, or model updates. The active language pair still competes.
    internal fun exerciseWord(): TypingWord? {
        val source = word ?: return null
        if (!eligibleTouchField || source.standIn || !plainTextField() || selStart != 0 || selEnd != 0 ||
            japanese || symbols || swiping || emojiQuery != null) return null
        return exerciseCopy(source)
    }
    internal fun exerciseFinish(w: TypingWord): String {
        val by = corrector(w)
        return by.finish(commit = ::smartWord) { original, replacement ->
            keeps(by.decoder.model.language,original,replacement)
        }?.replacement ?: w.token
    }

    /** Whether a word starts after [before] in either language: French has one after "l'". */
    private fun starts(w: TypingWord, before: String) = w.startsWord(before) || w.twin?.startsWord(before) == true
    private fun phrase(w: TypingWord, before: String) = w.textReplacement(before) ?: w.twin?.textReplacement(before)

    /** The word being typed's strip, its words kept in their slots ([SteadyStrip]). */
    private var packStrip:PackStripMeasurement?=null
    private var packSettings:PredictionSettings?=null
    private var packSettingsAt=0L
    private var packSettingsConsent:KeyboardStats.Session?=null
    private var selectingPack:PackStripMeasurement.Slot?=null
    private var priorPackEpisode=0L
    private fun packMeasurement():PackStripMeasurement? {
        val session=KeyboardStats.consent?.takeIf{measureField()}?:return null
        val old=packStrip
        if(old!=null&&old.revision==edits&&old.session===session&&!old.finished)return old
        old?.finish("superseded")
        // The settings snapshot reads all selected packs and preferences. Reuse
        // for at most 1s while typing, invalidate on field/config changes and
        // declare its actual age rather than claiming a per-key fresh snapshot.
        val now=KeyboardStats.now()
        val settings=packSettings?.takeIf{packSettingsConsent===session&&now-packSettingsAt in 0L..1000L}?:predictionSettings().also{
            packSettings=it;packSettingsAt=now;packSettingsConsent=session
        }
        return PackStripMeasurement(edits,session,settings).also{it.settingsAge(now-packSettingsAt);packStrip=it}
    }
    private fun retirePack(reason:String):Long {
        val old=packStrip?:return 0L
        packStrip=null
        if(selectingPack?.owner!==old)old.finish(reason)
        return old.id.takeIf{old.session===KeyboardStats.consent}?:0L
    }
    private fun packSlot(position:Int,item:Suggestion?):PackStripMeasurement.Slot? {
        val measure=packStrip?.takeIf{it.revision==edits&&it.session===KeyboardStats.consent&&!it.finished}?:return null
        if(!measureField()||item==null||lastShown.getOrNull(position-1)!=item)return null
        return measure.slot(position)
    }
    private var lastShown:List<Suggestion?> = emptyList()
    private var lastProposal:List<Suggestion> = emptyList()
    private var diagnosticStrip:List<Suggestion?> = emptyList()
    private val suggestionFeedback=SuggestionFeedback()
    internal fun mayReduceSuggestions()=wordField&&correctingField&&learnsTyping&&!privately()&&!secure&&!exactField&&!keyEventEditor&&
        !exerciseField&&!symbols&&!literalLayout&&!swiping&&wordOffer==null&&word?.standIn==false&&plainTextField()
    private fun lessOften(slots:List<Suggestion>,token:String)=if(mayReduceSuggestions())suggestionFeedback.display(slots,token,edits,lessOftenWords())else slots
    /** Explicit feedback changes only this strip. It never writes to the editor or changes Space's correction. */
    internal fun lessOftenChanged(text:String){
        suggestionFeedback.forget(text)
        if(mayReduceSuggestions())word?.let{if(it.token.isNotEmpty())showSuggestions(it)else showPredictions(before())}
    }
    private fun showWord(token: String, slots: List<Suggestion>, typed: Suggestion?, early: Boolean = false) {
        instead = null
        if (!correctingField || secure || keyEventEditor || exactField) { showStrip(emptyList()); return }
        offers.retire("terminal prefix began")
        showNextKey()
        val candidates=lessOften(slots,token)
        val next=steady.arrange(token,candidates,typed,early)
        val changed=lastShown!=next
        lastShown=next
        packStrip?.takeIf{it.revision==edits&&it.session===KeyboardStats.consent&&measureField()}?.publish(changed){
            next.map{item->item?.let(::packAttribution)}
        }
        diagnosticStrip=emptyList()
        lastProposal=if(TypingStats.detailsEnabled&&measureField())candidates else emptyList()
        surface?.shown(lastShown,token)
    }
    // A word often publishes several suggestion passes. Those passes are not new keystrokes.
    private var hintWord: TypingWord? = null
    private var hintToken = ""
    private var hintEdit = -1
    @Volatile private var hintRequest = 0L
    private val hintTally = HintTally()
    private var hintConsent: KeyboardStats.Session? = null
    private var hintTime = 0L
    private var hintCandidate: Char? = null

    private fun hintSession(): KeyboardStats.Session? {
        val session = KeyboardStats.consent?.takeIf { measureField() }
        if (session !== hintConsent) { hintTally.reset(); hintConsent = session }
        return session
    }
    private fun flushHints() {
        val session = hintConsent
        val counts = hintTally.drain()
        if (session != null && session === KeyboardStats.consent && counts.isNotEmpty())
            KeyboardStats.event(session, "Next key cue", "local dictionary", "window", details = counts)
    }
    private fun finishHint(input:Char?=null,reason:HintEnd=if(input!=null)HintEnd.NextKey else HintEnd.Edit) {
        if (hintConsent != null && hintSession() != null) {
            hintTally.finish(input?.let { it.lowercaseChar() == hintCandidate?.lowercaseChar() },reason,
                if(input!=null)KeyboardStats.now()-hintTime else -1)
            if (hintTally.full) flushHints()
        }
        hintCandidate = null
    }
    private fun retireHints() {
        // These are already collected aggregate outcomes from the previous eligible field, not reads from its successor.
        if (hintConsent != null && hintConsent === KeyboardStats.consent){hintTally.finish(null,HintEnd.FieldEnded);flushHints()}else hintTally.reset()
        hintConsent = null
        forgetNextKey()
    }
    private fun forgetNextKey(reason:HintEnd=HintEnd.Edit) {
        if (hintWord == null && hintCandidate == null && hintConsent == null) return
        finishHint(reason=reason)
        hintRequest++; hintWord = null; hintEdit = -1; hintToken = ""; surface?.nextLetter(null)
    }
    /** Called only when the actual keyboard drew a cue on a visible key, never for a settings sample. */
    fun nextKeyDrawn(letter: Char,strength:Int,edgeAlpha:Int,reveal:Float) {
        if (hintCandidate == letter && hintEdit == edits && hintWord === word && hintSession() != null)
            hintTally.seen(KeyboardStats.now() - hintTime,strength,edgeAlpha,reveal)
    }
    /** Prefer agreement; abstain on a close bilingual disagreement. If only one dictionary recognizes a
     * continuation it can still help, including when that dictionary is the secondary language. */
    private fun showNextKey() {
        val w = word
        if (!feedback.nextKey || w == null || secure || !learnsTyping || privately() || exactField || keyEventEditor) { forgetNextKey(HintEnd.Unavailable); return }
        val typed = w.token; val at = edits
        if (hintWord === w && hintToken == typed && hintEdit == at) return
        finishHint()
        hintWord = w; hintToken = typed; hintEdit = at
        val ticket = ++hintRequest
        surface?.nextLetter(null)
        hintTime = KeyboardStats.now()
        val session = hintSession()
        if (session != null) hintTally.request()
        // A newly typed prefix must not wait behind a long traversal for an old prefix.
        var reasonA:TypingWord.KeyHintReason?=null;var reasonB:TypingWord.KeyHintReason?=null
        var confidenceA:Double?=null;var confidenceB:Double?=null
        val observePrimary:((TypingWord.KeyHintReason,Double?)->Unit)?=if(session!=null)({reason,confidence->reasonA=reason;confidenceA=confidence})else null
        val observeSecondary:((TypingWord.KeyHintReason,Double?)->Unit)?=if(session!=null)({reason,confidence->reasonB=reason;confidenceB=confidence})else null
        val primary=w.nextKeyMeasured({hintRequest!=ticket},observePrimary)
        val secondary=w.twin?.takeIf{it.token==typed}?.nextKeyMeasured({hintRequest!=ticket},observeSecondary)
        if(primary==null&&secondary==null){if(session!=null)hintTally.result(false,0,HintDecision.Ineligible);return}
        val began=hintTime
        val work=Runnable {
            if(hintRequest!=ticket)return@Runnable
            val workerStart=if(session!=null)KeyboardStats.now()else 0L
            var decision=HintDecision.Error
            val selected=guard("next key",null){
                val a=primary?.invoke();val b=secondary?.invoke()
                when{
                    a==null&&b==null->{decision=when{
                        reasonA==TypingWord.KeyHintReason.LowConfidence||reasonB==TypingWord.KeyHintReason.LowConfidence->HintDecision.LowConfidence
                        reasonA==TypingWord.KeyHintReason.WeakMargin||reasonB==TypingWord.KeyHintReason.WeakMargin->HintDecision.WeakMargin
                        reasonA==TypingWord.KeyHintReason.Unsupported||reasonB==TypingWord.KeyHintReason.Unsupported->HintDecision.Unsupported
                        else->HintDecision.NoMass};null}
                    a==null->{decision=HintDecision.SecondaryOnly;b}
                    b==null->{decision=HintDecision.PrimaryOnly;a}
                    a.letter==b.letter->{decision=HintDecision.Agreement;if(a.confidence>=b.confidence)a else b}
                    a.confidence - b.confidence >= .22->{decision=HintDecision.PrimaryClear;a}
                    b.confidence - a.confidence >= .22->{decision=HintDecision.SecondaryClear;b}
                    else->{decision=HintDecision.BilingualDisagreement;null}
                }
            }
            val workerEnd=if(session!=null)KeyboardStats.now()else 0L
            val show=Runnable {
                if(hintRequest == ticket && feedback.nextKey && !secure && learnsTyping && !privately() && !exactField && !keyEventEditor && word === w && w.token == typed && edits == at){
                    hintCandidate=selected?.letter
                    if(session!=null&&session===hintSession()){
                        val now=KeyboardStats.now()
                        val confidence=selected?.confidence?:listOfNotNull(confidenceA,confidenceB).maxOrNull()
                        hintTally.result(selected!=null,now-began,decision,confidence,workerStart-began,workerEnd-workerStart,now-workerEnd)
                    }
                    surface?.nextLetter(selected?.letter)
                }
            }
            main?.post(show)?:show.run()
        }
        background?.execute(work) ?: work.run()
    }
    /** Any other strip (next words, a swipe's, nothing): the next word's strip is laid out afresh. */
    private fun showStrip(slots: List<Suggestion>, measurement: StripMeasurement? = null) {
        retirePack("strip replaced")
        lastShown=emptyList();lastProposal=emptyList();diagnosticStrip=emptyList()
        // This is the same placement KeyboardSurface.suggestions draws; do not alter the
        // actual steady strip or retain a second copy in fields where measurement is forbidden.
        if(slots.isNotEmpty()&&(TypingStats.enabled||CorrectionTrace.active||KeyboardStats.consent!=null)&&measureField()){
            diagnosticStrip=Suggestion.place(slots)
            if(TypingStats.detailsEnabled)lastProposal=slots
        }
        forgetNextKey()
        liveSpelling = null
        if(measurement==null)offers.retire("terminal not offered")
        steady.forget();nextWordAnchor=null; offered = false; instead = null
        surface?.suggestions(slots)
    }
    /** The current word's emoji when Labs › Keyboard › Emoji suggestions is on and the word names
     * one. The bundled list is read off the main thread the first time; once it is in memory this
     * word's strip is shown again. */
    private fun emojiFor(w: TypingWord): String? {
        if (w.standIn || !feedback.emojiSuggestions) return null
        val list = emoji ?: return null
        val hit = list.match(w.token, w.decoder.model.language) ?: w.twin?.let { list.match(w.token, it.decoder.model.language) }
        if (hit == null && !list.requested) list.load {
            // A pending autocorrect runnable draws this word again with the emoji when it fires.
            // Re-rendering now would cancel and restart its delay, flickering the Fix chip.
            val refresh = Runnable {
                if (pendingChip == null && word === w && w.token.isNotEmpty() && feedback.emojiSuggestions)
                    showSuggestions(w)
            }
            main?.post(refresh) ?: refresh.run()
        }
        return hit
    }

    /** Next words for the text before the cursor, capitalised as shift would be. An empty field with
     * Keyboard tools on leaves the strip's line to the tools instead of sentence starters, and so does a
     * sentence's end with Labs › Keyboard › Keyboard tools between words on too. */
    private fun showPredictions(before: String?) {
        if (japanese) return
        if (!correctingField || secure || keyEventEditor || exactField) { showStrip(emptyList()); return }
        val w = word
        if (before != null && named(before)) return
        val session=KeyboardStats.consent?.takeIf{w!=null&&before!=null&&surface!=null&&measureField()}
        val request=session?.let{offers.request(it,edits,predictionSettings)}
        if (w != null && before != null) listen(before,request)
        var source = "Built-in"
        val rankStarted=if(request!=null)KeyboardStats.now()else 0L
        val proposed = if (w != null && before != null && !symbols && canEndWord() &&
            !KeyboardTools.showsInEmptyField(feedback.keyboardTools, before) { afterOnce() } &&
            !KeyboardTools.showsAfterSentence(feedback.keyboardTools && feedback.toolsBetweenWords, before))
            guard("next words", emptyList()) { w.predictions(before, capitalize = capsWanted(before)) { source = it } }.map { shown(Suggestion(it, Suggestion.Kind.Next)) } else emptyList()
        val next=lessOften(proposed,"")
        request?.stage(source,if(next.isEmpty())"no strip candidates" else "strip calculated",w?.decoder?.model?.language.orEmpty(),KeyboardStats.now()-rankStarted, mapOf("candidates" to next.size.toLong(),"requestMs" to request.elapsed()))
        val measurement = if(request!=null&&next.isNotEmpty()) {
            val placed=Suggestion.place(next)
            offers.publish(request,source,placed.count{it!=null},diagnosticStrip!=placed)
        } else null
        showStrip(next, measurement)
        offered = next.isNotEmpty()
        if(offered&&before!=null&&nextCarryAllowed()&&selStart>=0&&selStart==selEnd){
            target.connectionToken?.let{own->nextWordAnchor=NextWordAnchor(own,edits,carryCaret(),before.takeLast(96))}
        }
    }

    /** The sentence model hears what now stands before the cursor, and the next words come again once it knows better ones
     * (own/prediction/Sentence.kt). */
    private fun listen(before: String,measurement:ly.anoma.hex.own.NextWordTrace?=null) {
        if (!learnsTyping || privately() || secure || exactField || keyEventEditor) return
        val w = word?.takeIf { !it.standIn } ?: return
        val sentence = w.decoder.model.sentence ?: return
        if (!TypingWord.boundary(before.lastOrNull())) return
        val at = edits
        val trace=measurement?.takeIf{previewsAllowed}?:KeyboardStats.consent?.takeIf{previewsAllowed&&measureField()}?.let{offers.request(it,edits,predictionSettings)}
        val started=if(trace!=null)KeyboardStats.now() else 0L
        val text = target.before(sentence.windowSize())?.takeIf { it.endsWith(before) } ?: before
        val previous=w.decoder.model.context(TypingWord.previousWord(before))
        trace?.stage("local","context acquired",w.decoder.model.language,KeyboardStats.now()-started, mapOf("requestMs" to trace.elapsed()))
        sentence.follow(text,previous,trace=trace) {
            main?.post { if (word === w && edits == at && w.token.isEmpty() && swiped == null && !swiping && offered) showPredictions(before()) }
        }
    }

    /** Same-field, same-caret, transient until the next deliberate key. No saved history, no new
     * editor reads, no dependency on analytics. The actual painted strip supplies the words. */
    private data class NextWordAnchor(val owner:Any,val revision:Int,val caret:Int,val before:String)
    private data class NextWordSeed(val anchor:NextWordAnchor,val visible:List<String>)
    private var nextWordAnchor:NextWordAnchor?=null
    private fun carryCaret()=if(expectedCaret>=0)expectedCaret else selStart
    private fun nextCarryAllowed()=wordField&&correctingField&&learnsTyping&&!privately()&&!secure&&!exactField&&
        !keyEventEditor&&!symbols&&!literalLayout&&!japanese&&!swiping&&!exerciseField&&plainTextField()
    private fun nextWordSeed():NextWordSeed?{
        val anchor=nextWordAnchor?:return null
        if(word?.token?.isNotEmpty()!=false||!nextCarryAllowed()||selStart<0||selStart!=selEnd||
            anchor.owner!==target.connectionToken||anchor.revision!=edits||anchor.caret!=carryCaret())return null
        val visible=surface?.drawnNextWords().orEmpty()
        return NextWordSeed(anchor,visible).takeIf{visible.isNotEmpty()}
    }
    private fun nextSeedMatches(seed:NextWordSeed?,before:String,afterSpace:String)=seed!=null&&
        seed.anchor.owner===target.connectionToken&&edits==seed.anchor.revision+1&&
        seed.anchor.before==before.takeLast(96)&&before==afterSpace
    /** An explicit expanded chooser uses this exact input owner's existing rank. Keep the
     * temporary before-cursor text only for this open chooser, never in settings/history. */
    internal class ExpandedChoice(val slot:Suggestion,val action:SlotAction)
    internal class ExpandedSession(val choices:List<ExpandedChoice>,val valid:()->Boolean,
                                   val pick:(ExpandedChoice)->Boolean)
    internal fun expandedAllowed()=feedback.expandedSuggestions&&nextCarryAllowed()&&
        word?.standIn==false&&wordOffer==null&&swiped==null&&takenBack==null&&emojiQuery==null&&!surfaceHasDraft()&&
        target.connected&&selStart>=0&&selStart==selEnd
    /** Call only on the visible arrow; the leading entries are actual bound actions,
     * not diagnostic candidates. No extra rank or editor reads on ordinary keystrokes. */
    internal fun openExpanded(leading:List<ExpandedChoice>):ExpandedSession?{
        if(!expandedAllowed()||leading.isEmpty()||leading.any{!it.action.valid()})return null
        val w=word?:return null
        val start=selStart;val revision=edits;val generation=spelling.generation
        val connection=target.connectionToken?:return null;val session=honeySession;val token=w.token
        val context=target.before(96)?:return null
        if(token.isEmpty()){
            val anchor=nextWordAnchor?:return null
            if(anchor.owner!==connection||anchor.revision!=revision||anchor.caret!=carryCaret()||
                anchor.before!=context.takeLast(96)||leading.any{it.slot.kind!=Suggestion.Kind.Next})return null
        }else if(!wordBeforeCursorMatches(w,context)||leading.any{it.slot.kind==Suggestion.Kind.Next||it.slot.kind==Suggestion.Kind.Emoji})return null
        fun valid()=expandedAllowed()&&target.connectionToken===connection&&honeySession==session&&
            edits==revision&&spelling.generation==generation&&selStart==start&&selEnd==start&&word===w&&w.token==token
        val proposed=guard("expanded suggestions",emptyList<Suggestion>()){
            if(token.isEmpty())w.morePredictions(context,capsWanted(context)).map{shown(Suggestion(it,Suggestion.Kind.Next))}
            else{
                val fixes=feedback.autocorrect
                val fixer=if(fixes)corrector(w)else w.twin?.takeIf{!w.shortcut&&it.shortcut&&it.token==token}?:w
                val carry=leading.firstOrNull{it.slot.kind==Suggestion.Kind.Word&&it.slot.text.startsWith(token,true)}?.slot?.text
                JointStrip.prepare(w,fixes,true,carried=carry,expanded=true){one,text->
                    one===fixer&&(one.shortcut||!keeps(one.decoder.model.language,one.token,text))
                }.expanded().map(::shown)
            }
        }
        if(!valid())return null
        val actual=leading.distinctBy{TypingWord.lookup(it.slot.text.lowercase(java.util.Locale.ROOT))}
        val extras=proposed.filter{p->actual.none{TypingWord.lookup(it.slot.text).equals(TypingWord.lookup(p.text),true)}}
            .take((24-actual.size).coerceAtLeast(0)).map{p->
                // Only an actual leading Fix can be offered as a Fix. Additional
                // spelling candidates are an explicit pick, never an automatic correction.
                val slot=if(p.kind==Suggestion.Kind.Fix)p.copy(kind=Suggestion.Kind.Word)else p
                ExpandedChoice(slot,bindSuggestion(slot.text,0,slot))
            }
        if(extras.isEmpty())return ExpandedSession(emptyList(),::valid,{false})
        val all=actual+extras
        return ExpandedSession(all,::valid){choice->
            if(choice !in all||!valid()||!choice.action.valid()||target.before(96)!=context||!valid())false
            else{choice.action.pick();true}
        }
    }

    /** The strip offers next words now. */
    private val offers = StripOffers()
    private var lastPick: StripMeasurement? = null
    private var offered = false
    private val habitWatch = ly.anoma.hex.own.HabitWatch()
    /** The language the last words were in, when it is the second one. */
    private var leaning: String? = null

    /** The other of the two languages than the one [w] is read in, or null with one language only. */
    private fun other(w: TypingWord): SpatialDecoder? {
        if (w.standIn) return null
        val main = typingLanguage() ?: return null
        val second = secondLanguage()?.takeIf { it != main } ?: return null
        val language = if (w.decoder.model.language == main) second else main
        return try { models.getOrPut(language) { loadDecoder(language).also(::loadPersonal) } } catch (_: java.io.IOException) { null }
    }

    /** Whether space leaves [typed] as it is: its fix was turned down before, or it is a word of the other language that the
     * sentence doesn't speak against ("adn" is Spanish, but in English "and" was meant). In a sentence of its own language a
     * word always stays, and there a missing accent is always put in ("version" is English, but in Spanish "versión"). */
    private fun keeps(language: String, typed: String, fix: String) = feedback.blocked(language, typed, fix) ||
        word?.let { w ->
            val both = listOfNotNull(w, w.twin)
            val by = both.firstOrNull { it.decoder.model.language == language }
            val other = both.firstOrNull { it !== by && ly.anoma.hex.own.TwoLanguages.has(it.decoder.model, typed) }
            // At the very start of a text a frequent word of the other language stays ("Im Moment").
            other != null && !(by === w && w.token == typed && !other.owned &&
                (ly.anoma.hex.own.TwoLanguages.accents(typed, fix) || other.fit(unfinished = false, near = false).let {
                    (it > OFTEN || prefix.isNotBlank()) && w.fit(unfinished = false, near = true) + CLEARLY <= it + OTHER
                }))
        } == true

    /** A word ended and [text] stands before the cursor: what was written before it is learned, and the next word is read in
     * the language of the last ones. [all] when the text ends here. */
    private fun wordEnded(text: String, all: Boolean = false) = guard("learning", Unit) { wordEndedNow(text, all) }
    private fun wordEndedNow(text: String, all: Boolean) {
        val w = word ?: return
        if (secure || exactField || keyEventEditor || w.standIn) return
        val model = w.decoder.model
        settleChange(text)
        if (learnsTyping && model.habits != null) habitWatch.ended(text, ::habitsOf, all) { typed, before ->
            val by=w.twin?.takeIf{ly.anoma.hex.own.TwoLanguages.nearer(typed,model,it.decoder.model)}?:w
            learn(by,typed,before)
        }
        if (w.token.isEmpty()) follow(text)
    }
    /** Each word is a habit of its own language. */
    private fun habitsOf(typed: String): ly.anoma.hex.own.Habits? {
        val model = word?.decoder?.model ?: return null
        val other = word?.twin?.decoder?.model
        return if (other != null && ly.anoma.hex.own.TwoLanguages.nearer(typed, model, other)) other.habits else model.habits
    }

    /** A word that is being deleted, with the text before it, until a word ends in its place. */
    private class Dropped(val rest: String, val word: String)
    private var dropping: Dropped? = null
    /** The last corrections with the text before each, for when one is deleted later than the Delete that would undo it. */
    private val corrected = ArrayDeque<Pair<Undo, String>>()
    /** Spellings that were put back or kept as typed: no sentence check touches them again. */
    private val leave = LinkedHashSet<String>()
    /** The correction that was just undone, until its word is kept or changed. */
    private var refused: Undo? = null

    private fun part(c: Char) = c.isLetter() || c == '\'' || c == '’'
    private fun plain(text: String) = text.lowercase().replace('’', '\'')
    private fun sameEnd(a: String, b: String) = a.takeLast(48) == b.takeLast(48)
    private fun leaveAlone(typed: String) {
        if (!learnsTyping || privately()) return
        leave.add(plain(typed))
        if (leave.size > 200) leave.remove(leave.first())
    }
    private fun fixed(fix: Undo, rest: String) { corrected.addLast(fix to rest.takeLast(48)); if (corrected.size > 12) corrected.removeFirst() }

    /** Something at the end of [before] is being deleted: its last word doesn't count as written any more, and what is
     * written in its place says what was meant. */
    private fun dropWord(before: String) = guard("learning", Unit) { dropWordNow(before) }
    private fun dropWordNow(before: String) {
        val w = word
        if (w == null || w.standIn || !learnsTyping || secure || exactField || keyEventEditor) { dropping = null; return }
        val text = before.trimEnd()
        val last = text.takeLastWhile(::part)
        if (last.isEmpty()) return
        val rest = text.dropLast(last.length)
        val was = dropping
        if (was != null && was.word.length >= last.length && sameEnd(was.rest, rest)) return
        dropping = Dropped(rest, last)
        habitWatch.dropped(text, ::habitsOf)
    }
    private fun settleChange(text: String) {
        val was = dropping ?: return
        dropping = null
        if (!learnsTyping) return
        val whole = text.trimEnd { !part(it) }
        val now = whole.takeLastWhile(::part)
        if (now.isNotEmpty() && sameEnd(was.rest, whole.dropLast(now.length))) changed(was.word, now, was.rest)
    }
    /** [was] stood in the text after [rest] and now [now] stands there, by hand. */
    private fun changed(was: String, now: String, rest: String) {
        if (!learnsTyping || plain(was) == plain(now)) return
        val ours = corrected.lastOrNull { (fix, before) -> plain(fix.replacement) == plain(was) && ' ' !in fix.original && sameEnd(before, rest) }?.first
        if (ours == null) { slipped(was, now); return }
        corrected.removeAll { it.first == ours }
        habitsOf(ours.replacement)?.unslipped(plain(ours.original), plain(ours.replacement))
        if (plain(ours.original) == plain(now)) { refuse(ours); leaveAlone(now) }
        else { feedback.undo(ours.language, ours.original, ours.replacement); slipped(ours.original, now) }
    }
    /** [typed], which no dictionary has, meant [meant], which one has. */
    private fun slipped(typed: String, meant: String) {
        val w = word ?: return
        val from = plain(typed); val to = plain(meant)
        fun known(one: String) = w.knows(one) || w.twin?.knows(one) == true
        if (from.length < 3 || known(from) || !known(to) || !ly.anoma.hex.own.SentenceCheck.near(from, to)) return
        habitsOf(to)?.slipped(from, if (meant.drop(1).any { it.isUpperCase() }) meant.replace('’', '\'') else to)
    }
    /** A correction that was wrong is not made again; one between two real words may be right another time. */
    private fun refuse(fix: Undo) {
        if (!learnsTyping) return
        feedback.undo(fix.language, fix.original, fix.replacement)
        val w = word ?: return
        if (' ' !in fix.original && !w.knows(fix.original) && w.twin?.knows(fix.original) != true)
            feedback.undo(fix.language, fix.original, fix.replacement)
    }

    // MARK: The whole sentence, once its full stop is typed

    private class Sweep(val caret: Int, val old: String, val new: String, val fixes: List<Undo>)
    /** What the last full stop corrected, until anything else is typed. */
    private var swept: Sweep? = null
    /** Only the contiguous text written here is eligible. An app's Paste menu, cursor jump or
     * independent rewrite can change the editor without calling pasted(). Fail closed on a mismatch. */
    private var typedTail = ""
    private fun written(text: String, removed: Int = 0) {
        if (secure || !correctingField || !feedback.autocorrect || !wholeSentence()) { typedTail = ""; return }
        typedTail = (typedTail.dropLast(removed) + text).takeLast(SENTENCE)
    }
    internal val grammarAllowed get() = correctingField && learnsTyping && !privately() && !secure && !exactField &&
        !keyEventEditor && plainTextField() && target.connected
    internal val quickGrammarAllowed get() = grammarAllowed && typingLanguage() != null && word?.standIn != true && writes == "en"
    /** What the spelling check needs to know, read here on the main thread and then used on another. Null where nothing
     * may be checked. */
    internal class SpellingWords(val models: List<TypingModel>, val typing: Boolean, val mine: (String) -> Boolean,
                                 val strange: (String) -> Int)
    internal fun spellingWords(): SpellingWords? {
        val w = word ?: return null
        if (!grammarAllowed || typingLanguage() == null || w.standIn) return null
        val decoders = listOfNotNull(w, w.twin).map { it.decoder }
        if (decoders.none { it.model.language in ly.anoma.hex.own.Spelling.JUDGED }) return null
        val left = leave.toSet()
        return SpellingWords(decoders.map { it.model }, w.token.isNotEmpty(),
            { one -> one in left || TypingWord.isShorthand(one) || decoders.any { it.personal?.owns(one) == true } },
            { one -> decoders.maxOf { it.model.habits?.strangers(one) ?: 0 } })
    }
    /** Whether a dictionary of either active language has it. Such a word is never fixed by itself. */
    internal fun knownSpelling(typed: String) = word?.let { it.knows(typed) || it.twin?.knows(typed) == true } != false
    /** The person keeps this spelling: no sentence check touches it in this field again. */
    internal fun keepSpelling(typed: String) = leaveAlone(typed)
    /** From now on Space and a closing mark turn [typed] into [meant], as with any correction, Undo included. */
    internal fun alwaysFix(typed: String, meant: String): Boolean {
        val w = word ?: return false
        val from = plain(typed)
        if (!learnsTyping || privately() || from.length < 3 || knownSpelling(from)) return false
        val habits = habitsOf(plain(meant)) ?: return false
        val to = if (meant.drop(1).any { it.isUpperCase() }) meant.replace('’', '\'') else plain(meant)
        habits.always(from, to)
        for (one in listOfNotNull(w, w.twin)) feedback.allow(one.decoder.model.language, from, to)
        return true
    }
    /** Only what somebody could show anybody: no password, no private typing, no field that asks not to be learned from. */
    internal val mayReadAloud get() = correctingField && learnsTyping && !privately() && !secure && !exactField && !keyEventEditor && target.connected
    /** The selection, else the whole field. A selection the app won't give is never taken for none. */
    internal fun readable(): ly.anoma.hex.own.Readable {
        if (!mayReadAloud) return ly.anoma.hex.own.Readable.Empty
        val chosen = target.selected().orEmpty()
        val text = if (chosen.isNotEmpty() || hasSelection()) chosen else target.whole(ly.anoma.hex.own.ReadAloud.MOST)
        return when {
            text == null || text.isEmpty() && hasSelection() || text.length > ly.anoma.hex.own.ReadAloud.MOST -> ly.anoma.hex.own.Readable.Unknown
            text.none { it.isLetterOrDigit() } -> ly.anoma.hex.own.Readable.Empty
            else -> ly.anoma.hex.own.Readable.Text(text)
        }
    }
    internal val previewsAllowed get() = !japanese && correctingField && learnsTyping && !privately() && !secure && !exactField && !keyEventEditor && !hasSelection() && target.connected
    internal val canPreviewInEditor get() = previewsAllowed && !composing && !marked && !swiping && plainTextField()
    internal fun atEnd() = previewsAllowed && target.after(1) == "" && target.selected().isNullOrEmpty()
    internal val predictions = PredictionSession(main, object : PredictionEditor {
        override val word get() = this@KeyboardEngine.word
        override val edits get() = this@KeyboardEngine.edits
        override val hardwareTyping get() = this@KeyboardEngine.hardwareTyping
        override val swiping get() = this@KeyboardEngine.swiping
        override val attached get() = surface != null
        override fun measurementSettings() = if (measureField()) predictionSettings() else null
        override val previewsAllowed get() = this@KeyboardEngine.previewsAllowed
        override val canPreviewInEditor get() = this@KeyboardEngine.canPreviewInEditor
        override fun atEnd() = this@KeyboardEngine.atEnd()
        override fun before() = this@KeyboardEngine.before()
        override fun predictionDraft(length: Int) = if (previewsAllowed) target.draftAtEnd(length) else null
        override fun smartWord(text: String) = this@KeyboardEngine.smartWord(text)
        override fun chooseSuggestion(text: String) = this@KeyboardEngine.chooseSuggestion(text)
        override fun appendPrediction(text: String) = this@KeyboardEngine.appendPrediction(text)
    })

    private fun appendPrediction(text: String): Boolean {
        edited()
        val b = before()
        val holds = SpaceRules.separates(afterOnce())
        val inserted = if (holds) text else "$text "
        if (!replace("", inserted)) return false
        clearSpaces()
        resetTyping()
        val after = advanceBefore(b, 0, inserted)
        if (holds) anchors.heldAnchor = after else anchors.pickedAnchor = after
        wordEnded(after)
        showPredictions(after)
        inputDone()
        return true
    }

    private fun forgetFieldWords() {
        leaning = null
        models.values.forEach { it.model.sentence?.forget() }
        typedTail = ""; dropping = null; refused = null
        corrected.clear(); leave.clear(); habitWatch.forget()
    }
    private val marks = ArrayDeque<IntRange>()
    private var marked = false
    /** Where the cursor stood when the underline last went, until the field reports another place. */
    private var unmarkedAt = -1
    /** The field reports, after more was typed, that the underline came or went. The cursor did not move back. */
    private fun onlyUnderlined(oldStart: Int, oldEnd: Int, start: Int, end: Int): Boolean {
        if (start != unmarkedAt || end != unmarkedAt) { unmarkedAt = -1; return false }
        return oldStart == start && oldEnd == end && selStart != start && selStart == expectedCaret
    }
    private val nextMark = object : Runnable {
        override fun run() {
            val one = marks.removeFirstOrNull() ?: return unmark()
            marked = target.mark(one.first, one.last + 1)
            main?.postDelayed(this, if (marks.isEmpty()) LAST_MARK_MS else MARK_MS)
        }
    }
    /** The underline goes. Text put in while it is there would take the place of what it is under, so every edit calls this first. */
    fun unmark() {
        main?.removeCallbacks(nextMark); marks.clear()
        if (marked) { marked = false; unmarkedAt = selStart; target.finishComposing() }
    }

    private fun underline(fix: Undo) {
        if (!underlineCorrections() || fix !== undo || selStart != selEnd || selStart < fix.committed.length ||
            !endsWith(fix.committed)) return
        val start = selStart - fix.committed.length
        marks.addLast(start until start + fix.replacement.length)
        nextMark.run()
    }

    /** [mark] ended a sentence and went in as [put]. An ordinary fix gets the same underline. */
    private fun sweepSoon(mark: String, put: String, last: Undo? = null) {
        if (mark.length != 1 || mark[0] !in ".!?" || !wholeSentence()) {
            last?.let(::underline)
            return
        }
        val at = edits
        val run = Runnable {
            if (edits == at) guard("sentence check", Unit) {
                val ending = last?.takeIf { it === undo && endsWith(it.committed) && !hasSelection() }
                sweep(put, ending)
                if (ending != null && swept == null) underline(ending)
            }
        }
        main?.post(run) ?: run.run()
    }
    private fun sweep(put: String, ending: Undo?) {
        val w = word ?: return
        if (!feedback.autocorrect || !correctingField || !plainTextField() || exactField || keyEventEditor || w.standIn || w.token.isNotEmpty() ||
            !target.connected || hasSelection()) return
        val text = target.before(SENTENCE)?.takeIf { it.endsWith(put) } ?: return
        val end = text.length - put.length
        var from = end - 1
        while (from >= 0 && text[from] != '\n' && !(text[from] in ".!?…" && text.getOrNull(from + 1)?.isWhitespace() == true)) from--
        // The first word of a text that was cut may be half a word.
        if (from < 0 && text.length >= SENTENCE) from = text.indexOf(' ').takeIf { it >= 0 } ?: return
        if (typedTail.isEmpty() || !text.endsWith(typedTail)) { typedTail = ""; return }
        from = maxOf(from, text.length - typedTail.length - 1)
        val found = WORDS.findAll(text.substring(0, end)).filter { it.range.first > from }.toList().takeLast(SENTENCE_WORDS)
        val fixes = ArrayList<Pair<IntRange, String>>(); val undos = ArrayList<Undo>()
        for ((i, one) in found.withIndex()) {
            if (ending != null && one.range.last >= end - ending.replacement.length) continue
            val after = text.getOrNull(one.range.last + 1)
            // Part of an address, a number, a name of a file.
            if (listOf(text.getOrNull(one.range.first - 1), after).any { it != null && (it.isDigit() || it in "@/_#\\-") } ||
                text.getOrNull(one.range.first - 1) == '.' || after == '.' && text.getOrNull(one.range.last + 2)?.isLetter() == true) continue
            val next = found.getOrNull(i + 1)?.takeIf { text.substring(one.range.last + 1, it.range.first).isBlank() }?.value
            val (language, fix) = mend(w, one.value, text.substring(0, one.range.first), next) ?: continue
            fixes += one.range to fix
            undos += Undo(language, one.value, fix, trailing = "",traceSource="sentence",detailToken=TypingStats.detailConsent?.takeIf{measureField()})
        }
        if (fixes.isEmpty()) return
        val start = fixes.first().first.first
        val old = text.substring(start)
        // A mention is more than its letters, which are all that would be put back.
        if ('@' in old || target.styled(old.length)) return
        val places = ArrayList<IntRange>()
        val new = buildString {
            var at = start
            for ((range, fix) in fixes) {
                append(text, at, range.first)
                places += length until length + fix.length
                append(fix); at = range.last + 1
            }
            append(text, at, text.length)
        }
        if (!swap(old, new)) return
        for (fix in undos) trace(Reason.SENTENCE_CORRECTED, fix.original, fix.replacement, fix.language,fix.episode,"sentence",detailToken=fix.detailToken)
        val base = if (selStart >= 0 && selStart == selEnd) selStart - new.length else -1
        if (learnsTyping) for ((i, fix) in undos.withIndex()) {
            fixed(fix, text.substring(0, start) + new.substring(0, places[i].first))
            // The final word may not have been counted yet. Only retract a recorded occurrence.
            habitWatch.dropped(text.substring(0, fixes[i].first.last + 1), ::habitsOf)
        }
        // The entire punctuation press has a single undo, including the last-word fix.
        val original = if (ending != null && old.endsWith(ending.committed)) {
            undos += ending
            places += (new.length - ending.committed.length) until (new.length - put.length)
            undo = null
            old.dropLast(ending.committed.length) + ending.original + put
        } else old
        swept = Sweep(selStart, original, new, undos)
        if (feedback.keyboardTools) surface?.toolsChanged()
        // The offers were for the text before this.
        showPredictions(before())
        if (base >= 0 && underlineCorrections()) { places.forEach { marks.addLast(base + it.first..base + it.last) }; nextMark.run() }
    }
    /** What [typed] after [rest] should have been, with the language that says so, or null to leave it. */
    private fun mend(w: TypingWord, typed: String, rest: String, next: String?): Pair<String, String>? {
        val bare = plain(typed)
        if (bare.length !in 2 until TypingWord.MAX_LENGTH || bare in leave || typed.drop(1).any { it.isUpperCase() }) return null
        val both = listOfNotNull(w, w.twin)
        val known = both.any { it.knows(bare) }
        val starts = TypingWord.startsSentence(rest)
        // A capital inside a sentence is a name.
        if (!known && typed[0].isUpperCase() && !starts || both.any { !known && (it.decoder.model.habits?.strangers(bare) ?: 0) > 1 }) return null
        for (one in both) {
            val model = one.decoder.model
            if (known && !one.knows(bare)) continue
            val again = oneWord(model.language, standIn = false)
            again.reset(rest)
            typed.forEach { again.hardwareLetter(it.toString()) }
            if (again.shortcut || again.owned) return null
            val previous = TypingWord.previousWord(rest)
            val fix = again.replacement()?.takeIf {
                known || again.settled || model.index(plain(it)).let { id -> id >= 0 && model.languageCost(model.context(previous), id) <= COMMON }
            } ?: if (known && next != null && '\'' !in bare && !ly.anoma.hex.typing.ContextWords.keepsTypedAccent(model.language, typed))
                ly.anoma.hex.typing.ContextWords.choice(model, typed, previous.ifEmpty { null }, plain(next), starts) else null
            if (fix != null && fix != typed && !keeps(model.language, typed, fix)) return model.language to smartWord(fix)
            if (known) return null
        }
        return null
    }
    /** Changes the end of the text and all that was remembered of it. */
    private fun swap(old: String, new: String): Boolean {
        val was = before(); val base = selStart
        if (!replace(old, new)) return false
        val now = before()
        fun moved(anchor: String?) = if (anchors.sameAnchor(anchor, was)) now else anchor
        anchors.spaceAnchor = moved(anchors.spaceAnchor); anchors.pickedAnchor = moved(anchors.pickedAnchor); anchors.fixedAnchor = moved(anchors.fixedAnchor); anchors.pulledAnchor = moved(anchors.pulledAnchor)
        if (expectedCaret >= 0) recordExpectedCaret(if (base >= 0) base - old.length + new.length else -1)
        return true
    }
    /** Puts back what a full stop corrected. */
    private fun unsweep(last: Sweep): Boolean {
        if (last.caret < 0 || last.caret != selStart || hasSelection() || !swap(last.new, last.old)) return false
        for (fix in last.fixes) {
            // Once, as after any correction: the full stop may have been the mistake.
            if (learnsTyping) feedback.undo(fix.language, fix.original, fix.replacement)
            trace(Reason.SENTENCE_UNDONE, fix.original, fix.replacement, fix.language,fix.episode,fix.traceSource,detailToken=fix.detailToken)
            leaveAlone(fix.original); corrected.removeAll { it.first == fix }
            habitsOf(fix.replacement)?.unslipped(plain(fix.original), plain(fix.replacement))
        }
        if (feedback.keyboardTools) surface?.toolsChanged()
        before().let { showPredictions(it); capsAfter(it) }
        return true
    }

    /** The next word is thought likelier in the language of the last ones in [text]. */
    private fun follow(text: String) {
        val w = word ?: return
        val twin = w.twin?.decoder?.model ?: return
        if (ly.anoma.hex.own.TwoLanguages.lean(text, w.decoder.model, twin) > SWITCH) lean(twin.language)
    }
    private fun lean(language: String) {
        val w = word ?: return
        if (w.token.isNotEmpty() || w.twin?.decoder?.model?.language != language) return
        leaning = language
        word = newWord(language, standIn = false)
    }

    /** A slot as the strip shows it: with Labs › Keyboard › Smart quotes on, a word shows the ’ it
     * will insert ("I'm" shows "I’m"). A pick runs [smartWord] over this text again, which leaves a
     * curly apostrophe unchanged. */
    private fun shown(slot: Suggestion) =
        if (smartQuotesHere()) slot.copy(text=SmartQuotes.word(slot.text)) else slot
    private fun before():String {
        if(secure)return ""
        val text=target.before(96)
        if(boundaryTicket!=null)observeBoundary(text)
        return text.orEmpty()
    }
    private fun endsWith(suffix: String) = !secure && target.before(suffix.length) == suffix
    /** Whether text is selected, from the selection the field last reported ([updateSelection], or its own when the
     * keyboard started on it): getSelectedText waits on the app's main thread (up to 2 s), so it is asked only while
     * that selection is unknown, either end below 0. */
    private fun hasSelection() = if (selStart >= 0 && selEnd >= 0) selStart != selEnd
        else !secure && target.selected()?.isNotEmpty() == true
    // The text after the cursor for one key press: getTextAfterCursor waits on the app's main thread (up to 2 s),
    // and one press asked up to three times (canEndWord, then the strip's fix and its tools).
    private var afterRead = false
    private var afterText: String? = null
    private fun afterOnce(): String? {
        if (!afterRead) { afterRead = true; afterText = target.after(1) }
        return afterText
    }
    private fun canEndWord() = !secure && (afterOnce()?.firstOrNull()?.let {
        !it.isLetterOrDigit() && it !in "'’_/@#"
    } ?: true)
    /** [now]: the end of the text before the cursor, where it is known. A sentence that starts there gets its capital at once:
     * a slow app tells where its cursor is only after the next letter. */
    private fun inputDone(now: String? = null) {
        val was = shift.uppercase
        shift.typed()
        if (now != null && opensHere(now)) shift.auto(true)
        if (was != shift.uppercase) showPlane()
    }
    /** The same after something was deleted or put back. */
    private fun capsAfter(now: String) {
        val was = shift.uppercase
        shift.auto(opensHere(now))
        if (was != shift.uppercase) showPlane()
    }
    private fun opensHere(now: String): Boolean {
        if (!feedback.autoCapitalize || !hasAutomaticCase() || emojiQuery != null || secure) return false
        val mask = capsMask()
        // As the app itself will say, which also looks past an opening quote. A text cut off at its start isn't one that begins there.
        val text = if (now.length < 96) now else "x$now"
        return mask != 0 && (opens(now, mask) || android.text.TextUtils.getCapsMode(text, text.length, mask) != 0)
    }
    /** The letter a touch near a key's edge types: the key it landed on, or a neighbour within
     * TypingWord.REACH dp ([near], distances in dp) that the word list makes clearly likelier next. Only
     * while autocorrect is on in a word field on the letters page, never in a URL field, and never with caps lock. */
    private var tapOwner: Any? = null
    // Only cached state here. Reading the editor on DOWN can block the popup.
    val predictiveTapAllowed get() = wordField && correctingField && learnsTyping && !privately() &&
        !secure && !keyEventEditor && !exactField && !literalLayout && !japanese && !swiping &&
        !symbols && !shift.locked && emojiQuery == null && feedback.autocorrect && feedback.spatial &&
        selStart >= 0 && selStart == selEnd && (expectedCaret < 0 || expectedCaret == selStart) &&
        tapOwner != null && tapOwner === target.connectionToken && word?.standIn == false &&
        !word?.token.isNullOrEmpty()

    fun likelierLetter(hit: Char, near: Map<Char, Double>, keys: Collection<Char>): Char {
        val w = word ?: return hit
        if (!predictiveTapAllowed || near.isEmpty()) return hit
        return guard("likelier key", hit) {
            val letter = w.likelierKey(hit, near, keys)
            // With two languages both have to mean it.
            letter.takeIf { w.twin?.likelierKey(hit, near, keys).let { it == null || it == letter } } ?: hit
        }
    }
    /** Shift as the keys show it: letters type capitals while it is on or held. */
    val uppercase get() = shift.uppercase

    /** Labs › Keyboard › Emoji search's query while its field is open: every key types into it instead of the app's
     * field, and nothing typed there is suggested, corrected, learned or remembered ([searchEmoji]). */
    var emojiQuery: EmojiQuery? = null
        private set

    /** The emoji search opened ([query]) or closed (null): the word in progress ends, and shift follows the search
     * (no capital to start it) or the field again. */
    fun searchEmoji(query: EmojiQuery?) {
        emojiQuery = query
        adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList())
        refreshCaps(force = true)
    }

    /** A pick from the emoji search goes into the app's field, as a pick from the panel does. */
    fun typeIntoField(value: String) {
        val query = emojiQuery
        emojiQuery = null
        try { type(value) } finally { emojiQuery = query }
    }

    /** While the emoji search is open, [text] goes into its query: true when it did. */
    private fun searched(text: String): Boolean {
        val query = emojiQuery ?: return false
        query.type(text); inputDone()
        return true
    }

    /** Whether the keys' emoji key is there to open the panel: on the letters page only, never on the
     * symbol pages or a number, phone or date pad, where it is the pad key or absent. */
    val emojiAvailable get() = pad == null && !symbols

    /** The cursor stands right after a word written before: the letters go on from it, so it is completed as a whole. What was
     * there is not corrected, as its taps are long gone. */
    private fun resume(w: TypingWord, before: String): Boolean {
        val typed = before.takeLastWhile { it.isLetter() || it == '\'' || it == '’' }
        val rest = before.dropLast(typed.length)
        if (typed.length !in 1 until TypingWord.MAX_LENGTH || !typed.first().isLetter() || before.length >= 96 && rest.isEmpty() || !starts(w, rest)) return false
        w.restored(typed, rest); prefix = rest.takeLast(40)
        return true
    }

    private val spelling = SpellingSearch<WordOwner>(main, background, ::canLookAgain,
        pause = { surface?.pauseIdlePrediction() },
        resume = { if (wordOffer == null) surface?.resumeIdlePrediction() })
    internal val checkingWord get() = spelling.busy

    private inner class WordOwner(val connection: Any,val caret: Int) : SpellingSearch.Owner {
        override val generation = spelling.generation
        private val session = honeySession
        private val revision = edits
        private val active = word
        fun sameField() = session == honeySession && connection === target.connectionToken
        override fun valid() = generation == spelling.generation && sameField() && revision == edits &&
            active === word && caret == selStart && caret == selEnd
    }
    private fun ownerOfWord(): WordOwner? {
        if (selStart < 0 || selStart != selEnd) return null
        return WordOwner(target.connectionToken ?: return null,selStart)
    }
    private fun invalidateChoices() {
        middleUndo = null
        spelling.invalidate()
        liveSpelling = null
        cancelChip()
    }
    private fun surfaceHasDraft() = surface?.composingPreview == true
    private fun canLookAgain() = wordField && correctingField && !secure && !exactField && !keyEventEditor &&
        !japanese && !symbols && !swiping && swiped == null && takenBack == null && emojiQuery == null &&
        !literalLayout && !privately() && (!protectedDraft || !fieldLearns && location !in privateEditors) &&
        plainTextField() && target.connected &&
        selStart >= 0 && selStart == selEnd && surface?.correctionAllowed != false

    private inner class Instead(val words: List<String>,val before: String,val after: String,
                                val owner: WordOwner? = null,val range: EditorWord? = null,val middle: Boolean = false)
    private var instead: Instead? = null
    private var liveSpelling: Instead? = null
    internal val wordOffer get() = instead?.range ?: liveSpelling?.range
    internal val choiceRevision get() = spelling.generation
    var revisiting = false
        private set

    /** A host can commit its composition without moving the caret. Preserve
     * the live tap history if it still describes this word. */
    fun compositionEnded() {
        if(!telex.isEmpty){composing=false;composingStart=-1;telex.reset();telexOwner=null;return}
        if (!canLookAgain() || composing || marked) return
        afterRead = false
        val active = word ?: return
        if (wordOffer != null) { revisitSoon(); return }
        if (active.token.isNotEmpty() && wordBeforeCursorMatches(active) && canEndWord()) {
            showSuggestions(active)
        } else {
            if (active.token.isNotEmpty()) { resetTyping(); showStrip(emptyList()) }
            revisitSoon()
        }
    }

    private fun revisitSoon() {
        if (!canLookAgain() || word?.standIn != false || instead?.range == null && instead != null) return
        val owner = ownerOfWord() ?: return
        spelling.schedule(owner, ::lookAgain)
    }

    private var hostStart = -1
    private var hostEnd = -1
    fun hostComposition(start: Int, end: Int) {
        hostStart = start
        hostEnd = end
    }

    private fun middleAllowed() = canLookAgain() && learnsTyping && !exerciseField && !marked &&
        !surfaceHasDraft() && (hostStart < 0 || hostEnd <= hostStart ||
            composing && hostStart == composingStart && hostEnd == selStart)

    private fun completeMiddle(owner: WordOwner, range: EditorWord, active: TypingWord) {
        val offset = range.caret - range.start
        if (!middleAllowed() || offset !in 0..range.spelling.length ||
            range.spelling.isNotEmpty() && offset == 0 ||
            composing && (composingStart != range.start || active.token != range.spelling.take(offset))) return
        val models = listOfNotNull(active.decoder.model, active.twin?.decoder?.model)
        val swears = feedback.suggestSwearWords
        val token = active.token
        background.execute {
            fun current() = spelling.generation == owner.generation
            if (!current()) return@execute
            val results = guard("middle choices",emptyList()) { MiddleChoices.choices(range,models,swears,::current) }
            if (!current() || results.isEmpty()) return@execute
            val apply = Runnable {
                if (!owner.valid() || !middleAllowed() || active.token != token || wordOffer != null ||
                    instead != null || swept != null || undo != null) return@Runnable
                revisiting = true
                try {
                    offered = false
                    steady.forget()
                    instead = Instead(results,"","",owner,range,middle = true)
                    surface?.suggestions(results.map { Suggestion(it,Suggestion.Kind.Word) })
                } finally { revisiting = false }
            }
            main?.post(apply) ?: apply.run()
        }
    }

    private fun inspectMiddle(owner: WordOwner, receive: (EditorWord?) -> Unit) {
        val began = System.nanoTime()
        val models = listOfNotNull(word?.decoder?.model,word?.twin?.decoder?.model)
        background.execute {
            if (owner.generation != spelling.generation) return@execute
            val range = guard("cursor context",null as EditorWord?) {
                target.inspectWord(owner.connection,owner.caret) { text -> models.any { it.index(TypingWord.lookup(text)) >= 0 } }
            }
            val deliver = Runnable {
                if (owner.valid() && middleAllowed() && System.nanoTime() - began < 350_000_000L) receive(range)
                else spelling.finishRevisit(owner)
            }
            main?.post(deliver) ?: deliver.run()
        }
    }

    private fun lookAgain(owner: WordOwner): Boolean {
        if (!middleAllowed()) return revisit(owner,target.wordAt(owner.connection,owner.caret))
        inspectMiddle(owner) { range ->
            if (spelling.pending(owner) && !guard("cursor choices",false) { revisit(owner,range) }) spelling.finishRevisit(owner)
        }
        return true
    }

    private fun revisit(owner: WordOwner, range: EditorWord?): Boolean {
        val active = word ?: return false
        if (surfaceHasDraft() || anchors.heldAnchor != null || undo != null || middleUndo != null || swept != null) return false
        if (!owner.valid()) return false
        val old = wordOffer
        val hostChanged = old != null && old != range
        val live = active.token.isNotEmpty()
        val matches = range != null && active.token == range.spelling && range.caret == range.start+range.spelling.length
        if (range != null && !hostChanged && middleAllowed() && (range.spelling.isEmpty() ||
                range.caret in (range.start+1) until (range.start+range.spelling.length))) {
            if (!live || active.token == range.spelling.take(range.caret-range.start)) {
                completeMiddle(owner,range,active)
                if (range.spelling.isEmpty() || live) return false
            }
        }
        if (hostChanged || live && !matches) {
            // A paste or host-side replacement may keep the same caret.
            // Retire the action before showing anything for the new text.
            adaptive?.forget()
            resetTyping()
            clearSpaces()
            showStrip(emptyList())
            if (range != null) revisitSoon()
            return false
        }
        if (range == null || range.spelling.length < 2 || !starts(active,range.left)) return false
        if (matches) return false
        if (old == range) return false
        val whole = range.spelling
        val again = newWord(active.decoder.model.language,standIn = false)
        again.inspect(whole,range.left)
        val snapshot = strip(again,false,true)
        val accent = if (snapshot.requests.isEmpty() && range.caret <= range.start + whole.length)
            again.accentAlternative() else null
        // What the spelling check marked here comes first, with the word itself to keep it as it is.
        val spelled = surface?.spellingFixes(range.start, whole).orEmpty()
        if (snapshot.requests.isEmpty() && accent == null && spelled.isEmpty()) return false
        fun offer(extra: Map<TypingModel,List<SpellingChoices.Choice>>) {
            if (!owner.valid() || !canLookAgain() || surface?.composingPreview == true) return
            val ranked = if (accent != null) listOf(accent) else snapshot.rank(extra)
            val others = (spelled.map(::smartWord) + ranked.filter {
                it.kind != Suggestion.Kind.Typed && !it.text.equals(whole,true)
            }.map { smartWord(it.text) }).distinct().take(if (spelled.isEmpty()) Suggestion.SLOTS else Suggestion.SLOTS - 1)
            val itself = if (spelled.isEmpty()) emptyList() else listOf(whole)
            if (others.isEmpty()) return
            // Do not install replacement actions over a newer edit, even if
            // the app changed its text without a selection callback.
            if (extra.isNotEmpty() && target.wordAt(owner.connection,owner.caret) != range) {
                invalidateChoices()
                showStrip(emptyList())
                revisitSoon()
                return
            }
            if (!owner.valid()) return
            revisiting = true
            try {
                steady.forget()
                offered = false
                val held = instead?.takeIf { it.range == range && it.owner?.valid() == true }?.words.orEmpty()
                instead = Instead((itself+others+held).distinct(),"","",owner,range)
                surface?.suggestions(itself.map { Suggestion(it,Suggestion.Kind.Typed) } +
                    others.map { Suggestion(it,Suggestion.Kind.Word) })
            } finally { revisiting = false }
        }
        offer(emptyMap())
        if (snapshot.requests.isEmpty()) return false
        spelling.search(snapshot,owner,::offer)
        return true
    }
    /** The emoji for ":fire", once there are enough letters to tell. */
    private fun named(before: String): Boolean {
        if (secure || !correctingField || exactField || !feedback.emojiSuggestions) return false
        val name = EMOJI_NAME.find(before) ?: return false
        val found = emojiNamed(name.groupValues[1].replace('_', ' ')).take(3)
        if (found.isEmpty()) return false
        showStrip(found.map { Suggestion(it, Suggestion.Kind.Emoji) })
        instead = Instead(found, name.value.trimStart(), "")
        return true
    }
    private fun pickInstead(text: String): Boolean {
        val at = instead ?: return false
        if (text !in at.words) return true
        if (at.range != null && at.owner != null) {
            replaceEarlier(at.owner,at.range,text)
            return true
        }
        instead = null
        if (secure || hasSelection() || !endsWith(at.before) || target.after(at.after.length).orEmpty() != at.after) { showStrip(emptyList()); return true }
        edited(); resetTyping(); clearSpaces()
        val rest = before().dropLast(at.before.length)
        target.beginBatch()
        try { if (target.deleteAround(at.before.length, at.after.length)) target.commit(text) } finally { target.endBatch() }
        if (!exactField) guard("learning", Unit) { changed(at.before + at.after, text, rest) }; leaveAlone(text)
        showStrip(emptyList()); inputDone()
        return true
    }

    private fun replaceEarlier(owner: WordOwner,range: EditorWord,text: String) {
        if (!owner.valid() || !canLookAgain() || surface?.composingPreview == true) {
            showStrip(emptyList())
            return
        }
        val middle = instead?.middle == true || range.spelling.isEmpty()
        if (middle && !middleAllowed()) { showStrip(emptyList()); return }
        if (!middle && text == range.spelling) {
            // The marked word itself was tapped: it stays, and a search still under way offers nothing more for it.
            leaveAlone(text)
            invalidateChoices()
            showStrip(emptyList())
            surface?.keepSpelling(range.start, text)
            return
        }
        val sequence = selectionSeq
        val plan = range.pick(text)
        val success = guard("word replacement",false) {
            target.replaceWord(owner.connection,range,plan) { owner.valid() && (if (middle) middleAllowed() else canLookAgain()) }
        }
        if (owner.sameField()) tracePick(plan, success)
        if (success && owner.sameField()) {
            if (selectionSeq == sequence) {
                selStart = plan.caret(range.start)
                selEnd = selStart
            }
            // The editor ended any prior composition in the same batch.
            composing = false
            composingStart = -1
            edited()
            adaptive?.forget()
            resetTyping()
            clearSpaces()
            typedTail = ""
            recordExpectedCaret(plan.caret(range.start))
            val after = before()
            rememberPick(plan, after)
            if (middle) ownerOfWord()?.let { middleUndo = MiddleUndo(it,range,plan) }
            if (!middle && range.spelling.isNotEmpty() && ' ' !in text && learnsTyping && !privately()) guard("learning",Unit) {
                if (knownSpelling(range.spelling) || surface?.acceptedSpelling(range.spelling,text) != true)
                    changed(range.spelling,text,range.left)
                leaveAlone(text)
            }
            inputDone()
        }
        if (owner.sameField()) {
            showStrip(emptyList())
            if (success) showPredictions(before())
            if (!success && owner.valid()) {
                // A failed or queued write is never replayed. Only inspect the
                // resulting editor state after the batch has drained.
                invalidateChoices()
                revisitSoon()
            }
        }
    }

    /** A letter key typed [text] at (x, y) on [grid]'s keys; [explicit] when it was a held option, [aimed] false when the
     * touch slid onto the key, so where it went down says nothing of where you aim. */
    fun letter(text: String, x: Double, y: Double, grid: KeyGrid, explicit: Boolean = false, aimed: Boolean = true,
               comparison: ly.anoma.hex.typing.TapComparison? = null, calibrated: Boolean = !aimed && comparison != null) {
        val batch = surface?.composingPreview == true
        if (batch) target.beginBatch()
        try { writeLetter(text, x, y, grid, explicit, aimed, comparison, calibrated) } finally { if (batch) target.endBatch() }
    }

    private fun writeLetter(text: String, x: Double, y: Double, grid: KeyGrid, explicit: Boolean, aimed: Boolean,
                            comparison: ly.anoma.hex.typing.TapComparison?, calibrated: Boolean) {
        if (searched(text)) return
        if (!target.connected) return
        if (!explicit&&(vietnameseLetter(text)||japaneseRomajiLetter(text)))return
        if (hangulKey(text) && composeHangul(text[0])) return
        // A held punctuation key also ends an owned pending Japanese n; do
        // this before the ordinary key route clears the editing ownership.
        if(text.length==1&&text[0] in "。、.,!?！？")finishJapaneseBoundary()
        endComposing()
        val speed = keyIn()
        if (text.length == 1 && text[0].isLetter()) {
            if (!explicit) finishHint(text[0])
            surface?.beforePredictionKey(text)
        }
        val nextSeed=if(text.length==1&&text[0].isLetter())nextWordSeed()else null
        var carry=false
        edited(); kept.drop()
        val w = word
        if (w == null || symbols || !text.single().isLetter()) { type(text); return }
        undo = null
        if (w.token.isEmpty()) {
            val raw=before();val b=takeHeldSpace(raw)
            prefix = b.takeLast(40); w.reset(b)
            val boundary=starts(w,b)
            if (!canEndWord() || !boundary && !resume(w, b)) { type(text); return }
            carry=boundary&&nextSeedMatches(nextSeed,raw,b)
        }
        clearSpaces()
        if (w.token.length >= TypingWord.MAX_LENGTH) { type(text); return }
        val start = if (expectedCaret >= 0) expectedCaret else minOf(selStart, selEnd)
        recordExpectedCaret(if (start >= 0) start + text.length else -1)
        if (commitToTarget(text)) {
            noteTypingKey(letter=true)
            tapOwner = if (explicit) null else target.connectionToken
            if (explicit) { w.explicit(text); teacher?.untapped() }
            else {
                w.letter(text, x, y, grid, speed, calibrated)
                teacher?.typed(text.single(), x, y, grid, aimed && !calibrated,
                    comparison?.takeIf { canStudyFit })
            }
            if(carry&&nextSeed!=null&&nextCarryAllowed())steady.seedPredictions(w.token,nextSeed.visible)
            showSuggestions(w)
        } else resetTyping()
        inputDone()
    }
    /** Labs › Keyboard › Hardware keyboard: whether a physical keyboard's letters and spaces are typed through the word
     * model here — a plain word field whose language has a typing model of its own. A password field, an email, URL or
     * no-suggestion field, a terminal's own text, a number pad and a language English only stands in for all keep their
     * keys exactly as they were: Hex reads none of them. */
    val hardwareTyping get() = correctingField && !secure && !keyEventEditor && !symbols && !literalLayout &&
        word?.standIn == false && target.connected

    /** Labs › Keyboard › Hardware keyboard: [text] is one letter typed on a physical keyboard, as its layout made it (a
     * capital, an accent). It joins the word in progress as the editor's composing text, so the strip offers its fixes
     * and space or a mark puts one in. False when Hex must not type it — no model, no editor, or a caret inside a word
     * Hex didn't start — and the app's own key handling types it as it always did. */
    fun hardwareLetter(text: String): Boolean {
        if (!hardwareTyping || text.length != 1 || !text[0].isLetter()) return false
        val w = word ?: return false
        val nextSeed=nextWordSeed();var carry=false
        var b = ""
        if (w.token.isEmpty()) {
            b = before()
            if (!starts(w, b) || !canEndWord()) { resetTyping(); return false }
        } else if (!wordBeforeCursorMatches(w)) {
            resetTyping(); return false
        }
        edited(); kept.drop(); undo = null
        if (w.token.isEmpty()) {
            val raw=b;b=takeHeldSpace(b)
            carry=nextSeedMatches(nextSeed,raw,b)
            prefix = b.takeLast(40); w.reset(b)
        }
        clearSpaces()
        // Longer than the word the keys read: the letter goes in as text, and the word in progress is left as typed.
        if (w.token.length >= TypingWord.MAX_LENGTH) { type(text); return true }
        val at = when {
            composing && composingStart >= 0 -> composingStart
            expectedCaret >= 0 -> expectedCaret
            else -> minOf(selStart, selEnd)
        }
        // The editor never said where its cursor is: the letter is committed as text, and space still reads the spelling
        // from the text before it.
        // A token started by touch, or interrupted by an apostrophe, already exists as
        // ordinary text. Replaying the whole token here would duplicate that prefix.
        if (at < 0 || !composing && w.token.isNotEmpty()) {
            if (!commitToTarget(text)) { resetTyping(); return false }
            if (at >= 0) recordExpectedCaret(at + text.length)
        } else if (composeToTarget(w.token + text, at)) {
            composing = true; composingStart = at
            recordExpectedCaret(at + w.token.length + text.length)
        } else {
            resetTyping(); return false
        }
        w.hardwareLetter(text)
        if(carry&&nextSeed!=null&&nextCarryAllowed())steady.seedPredictions(w.token,nextSeed.visible)
        showSuggestions(w)
        inputDone()
        return true
    }

    /** Backspace on a physical keyboard: while a word is composing its last letter goes; otherwise it is the keys'
     * own Delete, which reverts a correction still right before the cursor first ("teh" comes back from "the "). */
    fun hardwareBackspace(): Boolean {
        if (!hardwareTyping) return false
        val w = word
        if (composing && w != null && w.token.isNotEmpty() && !hasSelection()) {
            edited(); kept.drop(); clearSpaces()
            w.pop()
            if (w.token.isEmpty()) {
                // Android excludes a composing word from surrounding-text deletion.
                endComposing()
                deleteBeforeTarget(1, codePoints = true)
                showStrip(emptyList())
            } else {
                composeToTarget(w.token, composingStart)
                recordExpectedCaret(composingStart + w.token.length)
                showSuggestions(w)
            }
            return true
        }
        delete()
        return true
    }

    /** A key that ends the word in progress (Enter, Tab, an arrow, a shortcut): its composing text is finished as typed —
     * never corrected — and the app takes the key as its own. */
    fun hardwareFinish() {
        if (!composing) return
        resetTyping(); clearSpaces(); showStrip(emptyList())
    }

    // A space a pick held goes in before the next word starts; returns the text before the cursor.
    private fun takeHeldSpace(before: String): String {
        val held = anchors.sameAnchor(anchors.heldAnchor, before)
        if (!held && !anchors.sameAnchor(anchors.swipeAnchor, before)) return before
        anchors.heldAnchor = null; anchors.swipeAnchor = null
        if (!commitToTarget(" ")) return before
        if (expectedCaret >= 0) recordExpectedCaret(expectedCaret + 1)
        return advanceBefore(before, 0, " ")
    }
    private val kanaEdits = KanaEdits(target)
    private var japanese = false

    fun japaneseInput(enabled: Boolean) {
        if (japanese == enabled) return
        japanese = enabled
        kanaEdits.clear()
        surface?.beforePredictionKey(null)
        resetTyping(); clearSpaces(); showStrip(emptyList())
    }

    fun flickLetter(value: String, kana: Boolean) {
        if (secure || !target.connected) return
        val connection = target.connectionToken ?: return
        val at = selStart
        val collapsed = at >= 0 && at == selEnd && !keyEventEditor
        if (kana) romaji(value) else type(value)
        if (collapsed && connection === target.connectionToken && selStart == at+value.length && selEnd == selStart) {
            if (!kana) kanaEdits.record(connection, at, selStart)
            kanaEdits.flickCaret = selStart
            kanaEdits.flickUndo = value
        }
    }
    fun undoFlick() {
        val last = kanaEdits.flickUndo
        if (!secure && !keyEventEditor && selStart == kanaEdits.flickCaret && selEnd == selStart &&
            last.isNotEmpty() && exchangeOwned(last,"")) pasted()
    }
    private fun exchangeOwned(old: String, replacement: String): Boolean {
        val connection = kanaEdits.ownedConnection ?: return false
        val caret = selStart
        if (secure || keyEventEditor || caret != selEnd || caret < old.length || old.isEmpty() ||
            connection !== target.connectionToken || !target.selected().isNullOrEmpty()) return false
        val ours = (caret == kanaEdits.flickCaret && old == kanaEdits.flickUndo) || (caret == kanaEdits.romanCaret && kanaEdits.romanTail.endsWith(old))
        if (!ours) return false
        unmark(); endComposing()
        if (connection !== kanaEdits.ownedConnection || selStart != caret || selEnd != caret) return false
        val seq = selectionSeq
        if (!target.replaceOwned(connection,caret,old,replacement) || connection !== target.connectionToken) {
            kanaEdits.clear()
            return false
        }
        val next = caret-old.length+replacement.length
        if (selectionSeq == seq) { selStart = next; selEnd = next }
        return selStart == next && selEnd == next
    }
    fun advanceFlick() {
        if (secure || keyEventEditor || hasSelection() || !target.connected) return
        kanaEdits.flickUndo = ""
        cursorSlide().moveTo(1)
    }
    /** This explicit layout uses the existing local kana route only in ordinary
     * text. Literal/held keys and protected address/password/terminal editors
     * never disappear into the roman conversion path. */
    internal val explicitKanaAvailable get()=layoutLanguage()==Spoken.Japanese&&!secure&&!keyEventEditor&&!exactField&&plainTextField()
    internal fun japaneseRomajiLetter(text:String):Boolean {
        if(!explicitKanaAvailable||!japanese||symbols||emojiQuery!=null||!target.connected)return false
        val c=text.singleOrNull()?:return false
        if(c=='\''){
            if(kanaEdits.romanCaret!=selStart||kanaEdits.ownedConnection!==target.connectionToken||!kanaEdits.romanTail.endsWith('n')||!endsWith("n"))return false
        }else if(c.lowercaseChar() !in 'a'..'z')return false
        romaji(text.lowercase(java.util.Locale.ROOT));return true
    }
    private fun finishJapaneseBoundary(){
        if(!explicitKanaAvailable||!japanese||!kanaEdits.romanTail.endsWith('n'))return
        val options=kanaChoices()
        if(options.isNotEmpty()&&options.first()!=options.last())convertKana(options.first(),options.last())
    }
    fun romaji(letter: String) {
        if (!japanese || secure || !target.connected) return
        val connection = target.connectionToken ?: return
        if (connection !== kanaEdits.ownedConnection) kanaEdits.clear()
        if (hasSelection() || keyEventEditor || selStart < 0) { type(letter); return }
        val owned = kanaEdits.romanTail.takeIf { kanaEdits.romanCaret == selStart }.orEmpty()
        val tail = owned.takeLastWhile { it in 'a'..'z' }.takeLast(3)
        // nn has already put ん in the editor. Its second n may be the onset
        // of the following vowel/y syllable (konnichiha), without deleting ん.
        val explicitKana=layoutLanguage()==Spoken.Japanese
        val carry=explicitKana&&kanaEdits.romanCarryN&&owned.endsWith('ん')&&endsWith("ん")&&(letter.singleOrNull()?.let{it in "aiueoy"}==true)
        val prior=if(carry) "" else tail
        val spokenTail=if(carry) "n" else tail
        val text=if(explicitKana&&spokenTail=="n"&&letter=="'")"ん" else if(letter.singleOrNull()?.isLowerCase()==true)Kana.roman(spokenTail+letter)else spokenTail+letter
        val nextCarry=explicitKana&&tail=="n"&&letter=="n"
        val prefix = owned.dropLast(prior.length)
        val at = selStart
        val append = text.startsWith(prior)
        val old = if (append) "" else prior
        val put = if (append) text.drop(prior.length) else text
        val inserted = if (old.isEmpty()) replace("",put) else exchangeOwned(old,put)
        if (inserted) {
            pasted()
            if (connection === target.connectionToken && selStart == at-old.length+put.length && selStart == selEnd) {
                kanaEdits.record(connection, at, selStart)
                kanaEdits.romanTail = (prefix+text).takeLast(32)
                kanaEdits.romanCarryN = nextCarry
                kanaEdits.romanCaret = selStart
            }
        }
    }

    fun kanaChoices() = if (!japanese || secure || keyEventEditor || hasSelection() || kanaEdits.romanCaret != selStart ||
        kanaEdits.ownedConnection !== target.connectionToken || kanaEdits.romanTail.isEmpty() || !endsWith(kanaEdits.romanTail)) emptyList() else Kana.choices(kanaEdits.romanTail)
    fun convertKana(reading: String, result: String) {
        val at = selStart
        val connection = kanaEdits.ownedConnection ?: return
        val options = kanaChoices()
        if (reading == options.firstOrNull() && result in options && reading != result && exchangeOwned(reading,result)) {
            pasted()
            kanaEdits.record(connection, at, selStart)
            kanaEdits.romanTail = result
            kanaEdits.romanCaret = selStart
        }
    }

    private fun replace(old: String, new: String): Boolean {
        if (secure || !target.connected) return false
        unmark()
        // A physical keyboard's word is composing text: it becomes plain text before it is replaced, so the delete and
        // the commit act on what the editor holds.
        endComposing()
        // With a non-empty selection deleteSurroundingText would remove text outside the selection.
        if (hasSelection() || (old.isNotEmpty() && !endsWith(old))) return false
        val seq = selectionSeq
        val hadKnown = selStart >= 0 && selEnd >= 0
        val base = selStart
        target.beginBatch()
        val ok = try {
            (old.isEmpty() || target.deleteBefore(old.length)) && target.commit(new)
        } finally { target.endBatch() }
        if (ok) {
            boundaryTicket?.takeIf{it.expected!=null&&it.owner===target.connectionToken&&edits>it.revision&&new.isNotEmpty()}?.subsequentCommit=true
            if (!typedTail.endsWith(old)) typedTail = ""
            else written(new, old.length)
        }
        if (ok && selectionSeq == seq && hadKnown) {
            val caret = (base - old.length).coerceAtLeast(0) + new.length
            selStart = caret; selEnd = caret
        }
        return ok
    }

    /** A strip slot was tapped. What was typed, a fix or a word goes in with its space, unless the text
     * after the cursor already starts with a space or closing mark: then the space waits for the next
     * key that starts a word. A space right after a picked word is swallowed (it still counts towards
     * double-space), and a closing mark takes its place (in a URL field, also / and the other joiners).
     * A next word picked right after a word with no space yet ("up to‸ best") puts that space in first,
     * where the strip offers next words ([showPredictions]: nothing letter-like after the cursor, so never
     * inside a word); and a word being typed with a letter after the cursor (Gmail's Smart Compose text)
     * goes in with its space before that text rather than a tap that does nothing. */
    /** Capture the action when the slot is painted. A stale correction is
     * never reinterpreted as insertion of an ordinary suggestion. */
    internal class SlotAction(val text: String,val valid: () -> Boolean,val pick: () -> Unit,private val impression:PackStripMeasurement.Slot?,
        private val nextImpression:StripMeasurement?,private val position:Int,private val canMeasure:()->Boolean) {
        val pendingImpression get()=impression!=null&&!impression.drawn&&!impression.owner.finished||nextImpression?.pendingDraw(position)==true
        fun drawn(){if(pendingImpression&&valid()&&canMeasure()){impression?.draw();nextImpression?.drawn(position)}}
    }
    internal fun bindSuggestion(text: String, position: Int, displayed:Suggestion?=null): SlotAction {
        val packMark=packSlot(position,displayed)
        val measured = offers.current?.takeIf { it.revision == edits && it.session === KeyboardStats.consent && measureField() &&
            displayed?.kind==Suggestion.Kind.Next&&diagnosticStrip.getOrNull(position-1)==displayed }
        val connection = target.connectionToken
        val session = honeySession
        val generation = spelling.generation
        val revision = edits
        val start = selStart
        val end = selEnd
        val correction = (instead ?: liveSpelling)?.takeIf { text in it.words && it.range != null }
        val range = correction?.range
        val owner = correction?.owner
        fun valid() = !secure && connection != null && connection === target.connectionToken &&
            session == honeySession && generation == spelling.generation && revision == edits &&
            start == selStart && end == selEnd && (owner == null || owner.valid() && wordOffer == range)
        return SlotAction(text,::valid,{
            if (valid()) {
                if (owner != null && range != null) replaceEarlier(owner,range,text)
                else if (wordOffer == null || liveSpelling?.words?.contains(text) == false) {
                    selectingPack=packMark;offers.beginPick(measured)
                    var accepted=false
                    try {accepted=chooseSuggestion(text,displayed,position,packMark)}
                    finally {
                        if(packMark!=null){packMark.owner.pick(packMark,accepted);if(packStrip===packMark.owner)packStrip=null}
                        selectingPack=null;offers.endPick(measured,position,accepted)
                    }
                    if (measured != null && measureField()&&accepted)lastPick = measured
                }
            }
        },packMark,measured,position,{measureField()})
    }

    fun pickSuggestion(text: String) { chooseSuggestion(text) }

    private fun rememberPick(plan: EditorWord.Pick, after: String) {
        when {
            plan.inserted -> anchors.pickedAnchor = after
            plan.advance > 0 -> if (after.endsWith(" ")) anchors.crossedAnchor = after
            else -> anchors.heldAnchor = after
        }
    }

    private fun chooseSuggestion(text: String,bound:Suggestion?=null,position:Int=0,packMark:PackStripMeasurement.Slot?=null): Boolean {
        if (pickInstead(text)) return false
        val spelling = liveSpelling
        if (spelling != null && text in spelling.words && spelling.owner != null && spelling.range != null) {
            liveSpelling = null
            replaceEarlier(spelling.owner,spelling.range,text)
            return false
        }
        val w = word ?: return false
        if (pickSwiped(text)) return false
        val visible=diagnosticShown()
        val rank=if(bound!=null&&position in 1..3&&sameSpelling(bound.text,text))position-1 else visible.indexOfFirst{it!=null&&sameSpelling(it.text,text)}
        val displayed=bound?.takeIf{sameSpelling(it.text,text)}?:visible.getOrNull(rank)
        val pickEpisode=if(displayed!=null&&(CorrectionTrace.active||TypingStats.enabled)&&measureField())ly.anoma.hex.own.KeyboardStats.id()else 0L
        val pickSource=when{displayed?.pack==true->"pack";displayed?.kind==Suggestion.Kind.Typed->"literal";displayed?.kind==Suggestion.Kind.Fix->"decoder_fix";displayed?.kind==Suggestion.Kind.Next->"next_word";else->"suggestion"}
        val exactPickSource=if(displayed?.kind==Suggestion.Kind.Fix&&(w.shortcut||w.twin?.shortcut==true))"shortcut" else pickSource
        val pickDetails=if(rank>=0)mapOf("rank" to rank+1,"visibleOptions" to visible.count{it!=null},"slotBound" to if(bound!=null)1 else 0)+
            (packMark?.let{mapOf("actualDraw" to if(it.drawn)1 else 0,"actualOfferedOptions" to it.owner.offeredCount(),"actualDrawnOptions" to it.owner.drawnCount())}?:emptyMap()) else emptyMap()
        val linkedOffer=packMark?.owner?.takeIf{it.session===KeyboardStats.consent}?.id?:offers.current?.takeIf{it.revision==edits&&it.session===KeyboardStats.consent&&bound?.kind==Suggestion.Kind.Next}?.id?:0L
        if(pickEpisode>0)trace(Reason.PICK_OPPORTUNITY,w.token,text,w.decoder.model.language,pickEpisode,pickSource,pickDetails,showCandidates=true,detailSource=exactPickSource,offerEpisode=linkedOffer)
        edited()
        if (secure || (symbols && w.token.isEmpty())) return false
        val old = w.token
        val b = before()
        if (old.isNotEmpty() && !wordBeforeCursorMatches(w, b)) { resetTyping(); showStrip(emptyList()); return false }
        val lead = old.isEmpty() && canEndWord() &&
            (anchors.sameAnchor(anchors.heldAnchor, b) || !starts(w, b) && TypingWord.endsBareWord(b))
        // A next word goes in only where the strip offers next words: never before a letter, as inside a word.
        if (old.isEmpty() && (!canEndWord() || (!lead && !starts(w, b)))) return false
        val committed = smartWord(text)
        if (hasSelection()) return false
        val anchored = old.isNotEmpty() && canLookAgain() && !surfaceHasDraft()
        val owner = if (anchored) ownerOfWord() ?: return false else null
        val range = owner?.let { target.liveWordAt(it.connection,it.caret) }
        // Part of a longer word. None at all is a word with a digit slipped in or a hyphen before it: [replace] checks it.
        if (owner != null && range != null && (range.spelling != old || range.start + old.length != owner.caret)) {
            showStrip(emptyList())
            return false
        }
        val plan = range?.pick(committed)
        val holds = SpaceRules.separates(afterOnce())
        clearSpaces()
        val inserted = plan?.written ?: ((if (lead) " " else "") + (if (holds) committed else "$committed "))
        if (owner != null && range != null && plan != null) {
            val ok = guard("word replacement",false) {
                target.replaceWord(owner.connection,range,plan) { owner.valid() && canLookAgain() }
            }
            if (owner.sameField()) tracePick(plan, ok)
            if (!ok || !owner.sameField()) { showStrip(emptyList()); return false }
            composing = false
            composingStart = -1
            selStart = plan.caret(range.start)
            selEnd = selStart
            recordExpectedCaret(selStart)
        } else if (!replace(old, inserted)) return false
        noteWord(committed)
        if(pickEpisode>0){
            trace(Reason.PICK_ACCEPTED,old,committed,w.decoder.model.language,pickEpisode,pickSource,pickDetails,detailSource=exactPickSource,offerEpisode=linkedOffer)
            if(displayed?.pack==true){
                trace(Reason.PACK_PICK,old,committed,w.decoder.model.language,pickEpisode,"pack",pickDetails,offerEpisode=linkedOffer)
                if(measureField()&&TypingStats.enabled)TypingStats.packSelection(packSources(displayed),TypingStats.consent)
            }
        }
        // Adaptive touch: a pick of the same length teaches the letters it changed, and tapping what was typed over the
        // fix space would make teaches all of them.
        teacher?.let { t ->
            if (old.isNotEmpty()) t.picked(old, text, overCorrection = text == old && feedback.autocorrect && correctingField &&
                w.replacement() != null, before = b)
        }
        // Labs › Keyboard › Learn new words: what was typed, tapped as typed, is a spelling you keep.
        val keptBefore = if (old.isNotEmpty() && sameSpelling(text, old)) b.dropLast(old.length) else null
        // Kept as typed over a correction: twice, and it is never made again.
        val over = if (keptBefore != null && learnsTyping && feedback.autocorrect && correctingField && !exactField)
            guard("fix", null) { corrector(w).let { by -> by.replacement()?.let { by.decoder.model.language to it } } } else null
        run {
            if (keptBefore != null) { learn(w, old, keptBefore); leaveAlone(old) }
            over?.let { (language, fix) -> if (!sameSpelling(fix, old)) {
                feedback.undo(language, old, fix)
                trace(Reason.TYPED_KEPT, old, fix, language,pickEpisode,pickSource)
            } }
            // A completion is no mistake; a spelling a letter or two away is one autocorrect left alone.
            if (keptBefore == null && old.isNotEmpty() && !plain(text).startsWith(plain(old)) &&
                ly.anoma.hex.own.SentenceCheck.near(plain(old), plain(text))) trace(Reason.FIXED_BY_HAND, old, text, w.decoder.model.language,pickEpisode,pickSource)
            if (old.isNotEmpty() && !exactField) guard("learning", Unit) { changed(old, text, b.dropLast(old.length)) }
            leaveAlone(text)
            // Looser fast taps: a correction picked for a fast word says its taps strayed further than they were read.
            if (old.isNotEmpty()) tuner?.picked(old, text, w.speed)
            resetTyping()
            val after = if (plan != null) before() else advanceBefore(b, old.length, inserted)
            if (plan != null) rememberPick(plan,after)
            else if (holds) anchors.heldAnchor = after else anchors.pickedAnchor = after
            wordEnded(after)
            showPredictions(after)
            inputDone()
            return true
        }
    }

    private fun sameSpelling(a: String, b: String) = a.replace('\u2019', '\'') == b.replace('\u2019', '\'')

    /** Labs › Keyboard › Learn new words: the word an undone autocorrection put back ends unchanged here, [b] the text
     * before the cursor as it ends: it is a spelling you kept. */
    private fun learnKept(b: String) {
        val w = word
        val not = refused; refused = null
        val k = kept.ended(b, w?.token, listOfNotNull(w, w?.twin).map { it.decoder.model.language }) ?: return
        // Undone and then kept: once is enough.
        if (not != null && learnsTyping && not.original == k.word && w?.knows(k.word) == false && w.twin?.knows(k.word) != true) {
            feedback.undo(not.language, not.original, not.replacement)
            habitsOf(not.replacement)?.unslipped(plain(not.original), plain(not.replacement))
        }
        val selected=listOfNotNull(w,w?.twin).firstOrNull{it.decoder.model.language==k.language}?:return
        learn(selected,k.word,k.before)
    }

    /** Labs › Keyboard › Learn new words: [typed], kept as typed after [before], joins the personal dictionary when no
     * dictionary knows it. Only in a field Hex may learn from that reads words with a model of its own: never a
     * password, URL or incognito field, nor a stand-in's keys. */
    private fun learn(w: TypingWord, typed: String, before: String) {
        val wanted = feedback.learnWords
        if(learnWord==null&&learnMeasured==null)return
        if (!LearnedWords.allowed(wanted, secure, exactField, keyEventEditor, learnsTyping, w.standIn)) {
            // In an eligible normal field only, explain why the preference/layout did not learn.
            // Never record an event when the field itself disallows measurement.
            if(!wanted||w.standIn)measureLearning(w.decoder.model.language,if(!wanted)"disabled" else "stand_in",null,null)
            return
        }
        val decision=LearnedWords.inspect(typed,before,{w.decoder.model.code(it)!=0},{w.knows(it)||w.twin?.knows(it)==true},
            blocked={w.decoder.model.neverSuggest.blocks(it,false,-1)})
        val measure=measureLearning(w.decoder.model.language,decision.reason.name.lowercase(),typed,decision.spelling)
        val spelling=decision.spelling?:return
        if(learnMeasured!=null)learnMeasured.invoke(spelling,w.decoder.model.language,measure) else learnWord?.invoke(spelling,w.decoder.model.language)
    }

    private fun measureLearning(language:String,outcome:String,typed:String?,spelling:String?):TypingStats.LearnOrigin? {
        if(!measureField()||!TypingStats.enabled&&KeyboardStats.consent==null)return null
        val stats=TypingStats.consent;val detail=TypingStats.detailConsent
        val episode=KeyboardStats.id();val packs=if(detail!=null)predictionSettings().packCount else 0
        KeyboardStats.event(KeyboardStats.consent,"Typing learning eligibility","kept word",outcome,language=language,id=episode,statsToken=stats)
        if(detail!=null)TypingStats.detail(detail,"learning_$outcome",language,"kept_word",packs,KeyboardStats.episode(episode),typed,spelling)
        return TypingStats.LearnOrigin(stats,detail,episode,packs)
    }

    /** A word a pick, autocorrection or swipe commits: with Labs › Keyboard › Smart quotes on, its
     * straight apostrophes go in as ’ ("don't" becomes "don’t"). Off, it is exactly the text offered. */
    private fun smartWord(text: String) = if (smartQuotesHere()) SmartQuotes.word(text) else text

    /** Whether Labs › Keyboard › Smart quotes applies at the cursor: its toggle on, in a plain text
     * field, and not in a password, email, URL or TYPE_NULL field (a terminal), whose text must keep
     * the straight quotes it has always taken. */
    private fun smartQuotesHere(): Boolean = feedback.smartQuotes && plainTextField()

    /** Labs › Keyboard › Closing quotes take the space (#3001): a " or ” typed while a quote is open in the
     * paragraph replaces the one space before the cursor, whoever typed it ("see you soon " then " gives
     * "see you soon"), going in as ” with Smart quotes. It reads only the text, so the space survives the
     * switch to ?123. Off, or outside a plain text field, the quote goes in as before. */
    private fun closeQuote(mark: Char): Boolean {
        val b = before()
        if (!feedback.closingQuoteTakesSpace || exactField || !plainTextField() || !b.endsWith(" ")) return false
        if (!SpaceRules.closingQuoteTakesSpace(target.before(SpaceRules.QUOTE_LOOKBACK).orEmpty())) return false
        edited()
        val placed = (if (mark == '"' && smartQuotesHere()) SmartQuotes.CLOSING_DOUBLE else mark).toString()
        clearSpaces()
        if (!replace(" ", placed)) return false
        val after = advanceBefore(b, 1, placed)
        resetTyping(); showPredictions(after); inputDone(after)
        return true
    }

    /** A plain text field: not a password, email, URL or TYPE_NULL field (a terminal). */
    private fun plainTextField(): Boolean {
        if (secure) return false
        val type = editor?.inputType ?: 0
        return (type and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT && FieldKind.of(type) == FieldKind.Text
    }

    /** A near miss can type a space. Only a deliberate Space press accepts an inline phrase. */
    fun space(point: KeyPoint? = null, grid: KeyGrid? = null, deliberate: Boolean = true) {
        if (searched(" ")) return
        if (!target.connected) return
        if (japanese && !secure && !keyEventEditor && !hasSelection()) {
            finishJapaneseBoundary()
            if (replace(""," ")) pasted()
            return
        }
        if (deliberate && surface?.acceptPrediction() == true) return
        if (deliberate) finishHint(' ')
        val batch = surface?.composingPreview == true
        if (batch) target.beginBatch()
        try {
            surface?.beforePredictionKey(" ")
            writeSpace(point, grid, deliberate)
        } finally { if (batch) target.endBatch() }
    }

    private fun writeSpace(point: KeyPoint?, grid: KeyGrid?, deliberate: Boolean) {
        keyIn()
        edited()
        // The word a physical keyboard typed is composing text: a space replaces it, so it becomes plain text first.
        endComposing()
        val now = clock()
        val b = before()
        when (anchors.press(b, now, deliberate, (word != null || (wordField && literalLayout)) && !exactField)) {
            // The text after the cursor already separates the picked word: the first space keeps the held
            // space for the next word, and a second one goes in.
            EditorAnchors.Press.Reserve -> {
                anchors.spaceAnchor = b; anchors.spaceAt = now; showPredictions(b); return
            }
            EditorAnchors.Press.Insert -> {
                clearSpaces(); resetTyping()
                if (commitToTarget(" ")) afterSpace(now, deliberate, advanceBefore(b, 0, " "))
                return
            }
            // Consuming an automatic or borrowed space is not the first
            // manual press of the double-space shortcut.
            EditorAnchors.Press.Consume -> {
                trace(Reason.ACCEPTED_SPACE_CONSUMED)
                clearSpaces(); showPredictions(b); return
            }
            EditorAnchors.Press.Continue -> Unit
            EditorAnchors.Press.Period -> {
                clearSpaces()
                if (replace(" ", ". ")) {
                    val after = advanceBefore(b, 1, ". ")
                    trace(Reason.MANUAL_PERIOD); resetTyping(); showPredictions(after); inputDone(after); sweepSoon(".", ". "); return
                }
            }
        }
        // Space never changes a swiped word: it is a reading, not a typo (iPhone Hex).
        val afterSwipe = anchors.sameAnchor(anchors.swipeAnchor, b)
        clearSpaces()
        val w = word
        if (w != null && !symbols && !exactField && canEndWord() && !afterSwipe) {
            val old = w.token
            // Your text replacements first, whatever autocorrect is set to; they never offer an undo.
            val swap = phrase(w, b)
            if (swap != null) {
                val inserted = smartWord(swap.replacement) + " "
                if (replace(swap.original, inserted)) {
                    teachEnd(b, swap); resetTyping()
                    afterSpace(now, deliberate, advanceBefore(b, swap.original.length, inserted),swap.replacement)
                    undo?.let(::underline)
                    if (feedback.marksTakeFixSpace) anchors.fixedAnchor = anchors.spaceAnchor
                    return
                }
            }
            if (feedback.autocorrect && correctingField && old.isNotEmpty() && wordBeforeCursorMatches(w, b)) {
                val speed = w.speed
                val by = guard("language", w) { corrector(w) }; val lang = by.decoder.model.language
                val tapped = guard("fix", null) { by.finish(' ', point, grid, ::smartWord) { orig, repl -> keeps(lang, orig, repl) } }
                val late = if (tapped == null) lateFix(w, b) else null
                val fix = tapped ?: late?.second
                val source=if(late!=null)"late_context" else by.correctionSource
                val episode=opportunity(late?.first?:lang,w.token,fix,source)
                if (fix != null && replace(fix.original, fix.replacement + " ")) {
                    cancelChip()
                    val tongue = late?.first ?: lang
                    undo = Undo(tongue, fix.original, fix.replacement, speed, caret = selStart,episode=episode,traceSource=source,detailToken=TypingStats.detailConsent?.takeIf{measureField()}).also { fixed(it, b.dropLast(fix.original.length)) }
                    dispatchBoundary(undo)
                    if (expectedCaret >= 0) recordExpectedCaret(expectedCaret + fix.replacement.length + 1 - fix.original.length)
                    if (late == null) teachEnd(b, fix) else adaptive?.forget()
                    w.reset()
                    trace(Reason.CORRECTION_ON_SPACE, fix.original, fix.replacement, tongue,undo?.episode?:0,source,detailToken=undo?.detailToken)
                    afterSpace(now, deliberate, advanceBefore(b, fix.original.length, fix.replacement + " "),fix.replacement)
                    undo?.let(::underline)
                    if (feedback.marksTakeFixSpace) anchors.fixedAnchor = anchors.spaceAnchor
                    if (feedback.keyboardTools) surface?.toolsChanged()
                    return
                }
                finishBoundary(if(fix==null)"no candidate" else "replacement dispatch failed",episode)
            }
        }
        val completed=statsWord(w,b)
        teachEnd(b); learnKept(b)
        val ok = commitToTarget(" ")
        resetTyping()
        if (ok) afterSpace(now, deliberate, advanceBefore(b, 0, " "),completed) else inputDone()
    }
    /** The word as its full stop would correct it ([mend]), already at its space: for one whose taps were lost, as when the app
     * moved the cursor in between, or say nothing. Only a spelling no dictionary has, and never one put back by hand. */
    private fun lateFix(w: TypingWord, before: String): Pair<String, Correction>? {
        val typed = w.token
        val rest = before.dropLast(typed.length)
        if (w.slipped || !wholeSentence() || !plainTextField() || w.standIn || knownSpelling(typed) ||
            corrected.any { (fix, stood) -> plain(fix.original) == plain(typed) && sameEnd(stood, rest) }) return null
        val (language, meant) = guard("late fix", null) { mend(w, typed, rest, null) } ?: return null
        return language to Correction(typed, meant)
    }
    private fun afterSpace(now: Long, deliberate: Boolean, after: String,completed:String?=null) {
        noteTypingKey();noteWord(completed)
        anchors.spaceAnchor = after.takeIf { deliberate }; anchors.spaceAt = now
        wordEnded(after)
        showPredictions(after); inputDone(after)
        if (undo == null) revisitSoon()
    }

    /** A quote key's own character (' or ") as it goes in: Labs › Keyboard › Smart quotes makes it
     * ’ or ‘ and “ or ” by the text before the cursor; off, and in a password field or an email or
     * URL field, it is exactly the key's character. The keys' long-press alternates never come here:
     * they type what they show. */
    fun quote(value: Char) {
        if (searched(value.toString())) return
        if (!target.connected) return
        endComposing()
        if (value == '"' && closeQuote(value)) return
        val b = before()
        val placed = if (smartQuotesHere()) SmartQuotes.typed(value, b.lastOrNull()) else value
        val w = word
        if (value == '\'' && w != null && w.token.isNotEmpty() && wordBeforeCursorMatches(w, b) &&
            canEndWord() && !guard("language", w) { corrector(w) }.startsWord(b + placed)) {
            keyIn(); edited(); kept.drop(); undo = null; clearSpaces()
            val str = placed.toString()
            val start = if (expectedCaret >= 0) expectedCaret else minOf(selStart, selEnd)
            recordExpectedCaret(if (start >= 0) start + str.length else -1)
            if (commitToTarget(str)) {
                noteTypingKey()
                w.apostrophe(str)
                teacher?.untapped()
                showSuggestions(w)
            } else resetTyping()
            inputDone()
            return
        }
        type(placed.toString())
    }

    // A following space already separates the suffix. Keep it there and
    // materialize the left separator only if another word actually starts.
    private fun punctuationSpace(mark: String, before: String): Boolean =
        feedback.marksKeepSpace && mark.length == 1 && pad == null && correctingField &&
            plainTextField() && (SpaceRules.bringsSpace(mark[0], before) ||
                anchors.sameAnchor(anchors.heldAnchor, before) && mark[0] in ".,!?" && before.lastOrNull()?.let { it in ".,!?" } == true)

    /** A digit from the letters page inside a word: most likely a slip on the way to a letter, so the word goes on with it
     * ([TypingWord.digit]). The digit itself is typed as ever. */
    private fun slipped(value: String): Boolean {
        val w = word ?: return false
        if (value.length != 1 || value[0] !in '0'..'9' || symbols || pad != null || japanese || !correctingField || secure || exactField ||
            keyEventEditor || hasSelection() || w.token.isEmpty() || !wordBeforeCursorMatches(w) || !canEndWord()) return false
        if (!w.digit(value[0])) return false
        undo = null; clearSpaces()
        val start = if (expectedCaret >= 0) expectedCaret else minOf(selStart, selEnd)
        recordExpectedCaret(if (start >= 0) start + 1 else -1)
        if (commitToTarget(value)) { teacher?.untapped(); showSuggestions(w) } else resetTyping()
        inputDone()
        return true
    }
    fun type(value: String, physical: Boolean = false) {
        if (searched(value)) return
        if (!target.connected) return
        if (value == " ") { space(); return }
        if(value.length==1&&value[0] in "。、.,!?！？")finishJapaneseBoundary()
        if (symbols && !physical && value.isNotBlank()) symbolTyped = true
        keyIn()
        edited()
        // A mark or digit committed over a physical keyboard's word would replace it, as commitText does.
        endComposing()
        if (!physical && slipped(value)) return
        if (value == SmartQuotes.CLOSING_DOUBLE.toString() && closeQuote(SmartQuotes.CLOSING_DOUBLE)) return
        val b = SmartQuotes.decade(value, before()) { old, new -> smartQuotesHere() && replace(old, new) } // "anni ‘" + "8"
        val mark = value.length == 1 && TypingWord.endsWord(value[0])
        // A clause-ending mark takes the space a picked suggestion, an autocorrection or a text replacement typed
        // ("Hello,", or "Hello, " with Space after punctuation); in a URL field, so does any mark that joins a word
        // ("github." and "github/", never "github /").
        val typedSpace = anchors.sameAnchor(anchors.pickedAnchor, b) || anchors.sameAnchor(anchors.fixedAnchor, b)
        // As Gboard, a mark also goes against the word past a space typed by hand. Over selected text it only takes that text's place.
        val strays = value.length == 1 && !hasSelection() && !typedSpace && !physical && feedback.marksTakeFixSpace && pad == null && correctingField && plainTextField() &&
            SpaceRules.takesTypedSpace(value[0], b, word?.decoder?.model?.language?.let { it == "fr" } ?: (layoutLanguage() == Spoken.French))
        // After a sentence or a corrected word these begin a smiley, which keeps its space.
        val smiley = value in ":;" && !exactField &&
            (value == ";" && anchors.sameAnchor(anchors.fixedAnchor, b) || b.dropLast(1).lastOrNull()?.let { it in ",.!?;" } == true)
        if (strays || value.length == 1 && SpaceRules.takesPickedSpace(value[0], exactField) && typedSpace && b.endsWith(" ") && !smiley) {
            clearSpaces()
            // Labs › Keyboard › Space after punctuation: the space goes after the mark instead ("here, "), and a space
            // typed next is swallowed as one after a pick is.
            val keep = feedback.marksKeepSpace && SpaceRules.movesPickedSpace(value[0], exactField)
            val right = if (keep) afterOnce() else null
            val moves = keep && !SpaceRules.separates(right)
            val inserted = if (moves) "$value " else value
            if (replace(" ", inserted)) {
                resetTyping()
                val after = advanceBefore(b, 1, inserted)
                if (moves) anchors.pickedAnchor = after
                else if (right?.startsWith(' ') == true) anchors.holdAfterMark(after)
                trace(when {
                    moves -> Reason.MARK_PAD
                    anchors.heldAnchor != null -> Reason.MARK_HOLD
                    else -> Reason.MARK_UNCHANGED
                })
                if (strays) anchors.pulledAnchor = after
                showPredictions(after); inputDone(after); sweepSoon(value, inserted); return
            }
            // The editor may have applied only part of the batch.
            resetTyping(); inputDone(); return
        }
        // Anything that starts another word puts a held space in first; marks go against the word.
        val afterSwipe = anchors.sameAnchor(anchors.swipeAnchor, b)
        val text = if (value.any { it in SpaceRules.JOINERS || it.isWhitespace() }) b else takeHeldSpace(b)
        val space = !physical && punctuationSpace(value, text)
        val right = if (space) afterOnce() else null
        clearSpaces()
        val w = word
        val put = if (space && !SpaceRules.separates(right)) "$value " else value
        fun rememberMark(after: String) {
            if (value.length == 1 && value[0] in SpaceRules.CLAUSE_MARKS) trace(when {
                put != value -> Reason.MARK_PAD
                right?.startsWith(' ') == true -> Reason.MARK_HOLD
                else -> Reason.MARK_UNCHANGED
            })
            if (put != value) anchors.pickedAnchor = after
            else if (right?.startsWith(' ') == true) anchors.holdAfterMark(after)
        }
        if (mark && w != null && pad == null && !exactField && canEndWord() && !afterSwipe) {
            val swap = phrase(w, text)
            if (swap != null) {
                val inserted = smartWord(swap.replacement) + put
                if (replace(swap.original, inserted)) {
                    noteTypingKey();noteWord(swap.replacement)
                    teachEnd(text, swap); resetTyping()
                    val after = advanceBefore(text, swap.original.length, inserted)
                    rememberMark(after)
                    showPredictions(after); inputDone(after); sweepSoon(value, put); return
                }
            }
            if (feedback.autocorrect && correctingField && w.token.isNotEmpty() && wordBeforeCursorMatches(w, text)) {
                val by = guard("language", w) { corrector(w) }; val lang = by.decoder.model.language
                val speed = w.speed
                val tapped = guard("fix", null) { by.finish(value[0], commit = ::smartWord) { orig, repl -> keeps(lang, orig, repl) } }
                // A full stop looks at the whole sentence a moment later anyway.
                val late = if (tapped == null && value[0] !in ".!?") lateFix(w, text) else null
                val fix = tapped ?: late?.second
                val source=if(late!=null)"late_context" else by.correctionSource
                val episode=opportunity(late?.first?:lang,w.token,fix,source)
                if (fix != null && replace(fix.original, fix.replacement + put)) {
                    cancelChip()
                    val caretBase = if (expectedCaret >= 0) expectedCaret else selStart
                    if (late == null) teachEnd(text, fix) else adaptive?.forget()
                    w.reset()
                    val tongue = late?.first ?: lang
                    undo = Undo(tongue, fix.original, fix.replacement, speed, trailing = put, caret = selStart,episode=episode,traceSource=source,detailToken=TypingStats.detailConsent?.takeIf{measureField()}).also { fixed(it, text.dropLast(fix.original.length)) }
                    dispatchBoundary(undo)
                    if (caretBase >= 0) recordExpectedCaret(caretBase + fix.replacement.length + put.length - fix.original.length)
                    val after = advanceBefore(text, fix.original.length, fix.replacement + put)
                    noteTypingKey();noteWord(fix.replacement)
                    trace(Reason.CORRECTION_ON_MARK, fix.original, fix.replacement, tongue,undo?.episode?:0,source,detailToken=undo?.detailToken)
                    rememberMark(after)
                    wordEnded(after)
                    showPredictions(after)
                    if (feedback.keyboardTools) surface?.toolsChanged()
                    inputDone(after)
                    sweepSoon(value, put, last = undo)
                    return
                }
                finishBoundary(if(fix==null)"no candidate" else "replacement dispatch failed",episode)
            }
        }
        // A mark, digit or Return ends the word as typed; a letter outside a word, or an emoji, is nothing to follow.
        if (value.length == 1 && !value[0].isLetter()) teachEnd(text) else adaptive?.forget()
        if (mark) learnKept(b)
        val completed=if(mark)statsWord(w,text)else null
        resetTyping()
        val ok = commitToTarget(put)
        if(ok&&value.length==1){noteTypingKey(value[0].isLetter());noteWord(completed)}
        val after = advanceBefore(text, 0, put)
        if (ok) rememberMark(after)
        if (mark && ok) wordEnded(after)
        showPredictions(if (w != null && ok) after else null)
        inputDone(after.takeIf { ok })
        if (ok) sweepSoon(value, put)
        // A letter inserted in the middle of an existing word comes through
        // type() without a tap sequence. Reconsider the complete edited word.
        if (ok && undo == null && (mark || value.singleOrNull()?.isLetter() == true)) revisitSoon()
    }
    private var honeyRemoved: HoneyRemoval? = null
    var honeySession = 0L
        private set

    fun honeyRange(): HoneyRange? {
        if (!previewsAllowed || emojiQuery != null || selStart < 0 || selStart != selEnd) return null
        return HoneyRange.read(target, selStart)
    }

    private fun matches(range: HoneyRange): Boolean {
        val now = honeyRange() ?: return false
        return range.connection === now.connection && range.caret == now.caret &&
            range.left == now.left && range.right == now.right && range.connection === target.connectionToken
    }

    fun honeyDelete(range: HoneyRange, count: Int) {
        val text = range.suffix(count)
        if (text.isEmpty() || !matches(range)) return
        surface?.beforePredictionKey(null)
        endComposing()
        if (!matches(range) || !target.replaceOwned(range.connection,range.caret,text,"")) return
        if (range.connection !== target.connectionToken) return
        tracker.keyboardRemoved();outcomes.deleteRequested()
        edited()
        adaptive?.forget()
        resetTyping()
        clearSpaces()
        selStart = range.caret - text.length
        selEnd = selStart
        typedTail = typedTail.dropLast(text.length)
        // A batched deletion may not be readable until the editor processes it.
        // Remember only the expected result and verify it when the user flicks back.
        honeyRemoved = HoneyRemoval(range.connection, selStart, range.left.dropLast(text.length), range.right, text)
        inputDone()
    }

    fun honeyRestore() {
        val removed = honeyRemoved ?: return
        honeyRemoved = null
        val after = honeyRange() ?: return
        if (after.connection !== removed.connection || after.caret != removed.caret ||
            after.right != removed.right || !after.left.endsWith(removed.left)) return
        endComposing()
        if (!matches(after)) return
        edited()
        if (commitToTarget(removed.text)) { resetTyping(); inputDone() }
    }

    fun delete() {
        lastPick?.let { if (measureField()) it.event("backspace after pick") }
        lastPick = null
        surface?.beforePredictionKey(null)
        surface?.clearEditFeedback()
        emojiQuery?.let { it.delete(); return }
        if (!target.connected) return
        if (composeHangul(null)) return
        if (composeVietnamese(null))return
        endComposing()
        keyIn(); kept.drop()
        // Hex's own Delete is the person removing text, so a field that then empties was cleared by them.
        tracker.keyboardRemoved();outcomes.deleteRequested()
        // A TYPE_NULL field's text can't be read back, and its editor takes no surrounding-text delete: a
        // delete is the key press itself, one per call, and a held key repeats the call as Gboard's does.
        if (keyEventEditor) {
            edited(); clearSpaces(); resetTyping(); adaptive?.forget(); showStrip(emptyList())
            target.sendKey(KeyEvent.KEYCODE_DEL)
            return
        }
        if (deleteSwiped()) return
        val sentence = swept
        edited()
        // The first Delete after a full stop that corrected something puts your words back.
        if (sentence != null && unsweep(sentence)) return
        val b = before()
        // Right after a pick held its space, delete takes that space back and deletes nothing.
        // Punctuation borrowed the suffix separator. Backspace must reach the visible mark.
        if (!anchors.heldAfterMark && anchors.sameAnchor(anchors.heldAnchor, b)) { clearSpaces(); showStrip(emptyList()); return }
        if (anchors.sameAnchor(anchors.pulledAnchor, b)) {
            val pulled = b.trimEnd().takeLast(1) + b.takeLastWhile { it == ' ' }
            clearSpaces()
            if (replace(pulled, " " + pulled.take(1))) {
                resetTyping(); showPredictions(null); capsAfter(advanceBefore(b, pulled.length, " " + pulled.take(1)))
                return
            }
        }
        clearSpaces()
        val last = undo
        undo = null
        if (last != null && revert(last)) {
            if (feedback.keyboardTools) surface?.toolsChanged()
            if (word?.token?.isNotEmpty() == true) showSuggestions(word) else {
                showStrip(listOf(Suggestion(last.original.substringAfterLast(' '), Suggestion.Kind.Typed)))
                revisitSoon()
            }
            return
        }
        val w = word
        /** What is left before the cursor, unless a selection was deleted. */
        var rest: String? = null
        var now: String? = null
        if (!hasSelection()) dropWord(b)
        val track = w != null && w.token.isNotEmpty() && !hasSelection() && wordBeforeCursorMatches(w, b)
        if (hasSelection()) { adaptive?.forget(); if (commitToTarget("")) now = b; resetTyping() }
        else {
            // Adaptive touch: a letter erased and retyped at the same place teaches where the first tap meant to go.
            teacher?.willDelete(b)
            // A whole character as people see it: 👍🏽, a flag or a family is one, as on Gboard.
            val cluster = if (track || secure) 1 else DeleteSlide.lastCharacter(b.takeLast(32))
            // Drop the letter before the editor does: an editor in Hex's own process reports the new
            // selection during the delete call, and that report must find the word already shorter.
            if (track) { w!!.pop(); if (expectedCaret >= 0) recordExpectedCaret(expectedCaret - 1) }
            val deleted = if (cluster > 1) deleteBeforeTarget(cluster) else deleteBeforeTarget(1, codePoints = true)
            if (!deleted) target.sendKey(KeyEvent.KEYCODE_DEL)
            if (deleted) now = b.dropLast(cluster)
            if (!track) { resetTyping(); rest = now }
        }
        if (w != null && w.token.isNotEmpty()) showSuggestions(w)
        else if (w == null || !goOn(w, rest.orEmpty())) { showStrip(emptyList()); revisitSoon() }
        now?.let(::capsAfter)
    }
    /** Delete reached into text typed earlier, which now ends in [rest]: a word is completed from there as while it was typed,
     * and after a space the next words come. False when there is nothing to offer. */
    private fun goOn(w: TypingWord, rest: String): Boolean {
        if (rest.isEmpty() || w.standIn || !canLookAgain() || !canEndWord()) return false
        if (TypingWord.boundary(rest.last())) { showPredictions(rest); revisitSoon(); return true }
        if (!resume(w, rest)) return false
        // The app reports this caret in a moment: it is ours, not a move away from the word.
        recordExpectedCaret(selStart)
        showSuggestions(w)
        return true
    }
    /** Text went in through the editor's own paste (the strip's Paste tool): the word in progress is not
     * what is before the cursor any more. */
    /** A model is about to change the text: the dictation in it is judged by what the person did, and followed no further. */
    fun settleDictation() {tracker.settle();outcomes.observe(selStart,selEnd)}
    fun pasted() { edited(); typedTail = ""; adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList()); revisitSoon() }

    fun enter() {
        emojiQuery?.let { it.enter(); return }
        finishJapaneseBoundary()
        edited()
        endComposing()
        val b = if (keyEventEditor) "" else before()
        // A text replacement that ends the text goes in before the line break or the editor's action;
        // teach adaptive touch before resetting the word in progress.
        val swap = word?.takeIf { !keyEventEditor && canEndWord() }?.let { phrase(it, b) }
        val afterSwap = if (swap != null && replace(swap.original, smartWord(swap.replacement))) {
            teachEnd(b, swap)
            advanceBefore(b, swap.original.length, smartWord(swap.replacement))
        } else {
            if (!keyEventEditor) teachEnd(b)
            b
        }
        if (!keyEventEditor) wordEnded(afterSwap, all = true)
        resetTyping(); clearSpaces(); showStrip(emptyList())
        val info = editor
        // Only a multi-line field takes "\n" as text; a one-line field without an action gets the Enter key (#2864).
        when (EnterPress.run(target, info?.inputType ?: (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE),
            info?.imeOptions ?: 0, info?.actionLabel, info?.actionId ?: 0)) {
            EnterPress.Action -> {tracker.sent();stopOutcome()}
            EnterPress.LineBreak -> {
                val broken = commitToTarget("\n")
                if (broken) { lineAt = clock(); lineEdits = edits }
                if (broken && word != null) showPredictions(advanceBefore(afterSwap, 0, "\n"))
                inputDone()
                // Asked again once the app has caught up, as after a sent message.
                if (broken) { refreshCaps(); capsSoon() }
            }
            EnterPress.Key -> if (!keyEventEditor) {
                showPredictions(if (word != null) advanceBefore(afterSwap, 0, "\n") else null); inputDone()
            }
        }
    }

    /** A space-bar slide starts moving the cursor: the word in progress stays as typed. A field whose text
     * isn't there to read, a password or a TYPE_NULL editor, steps with arrow keys instead. */
    fun cursorSlide(): CursorSlide {
        adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList())
        return CursorSlide(target, minOf(selStart, selEnd), maxOf(selStart, selEnd),
            readable = !secure && !keyEventEditor)
    }

    /** A slide left from delete: null where it can't run (a password or TYPE_NULL field, a selection, no known
     * cursor). */
    fun deleteSlide(): DeleteSlide? {
        if (emojiQuery != null || secure || keyEventEditor || selStart < 0 || selStart != selEnd || !target.connected) return null
        adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList())
        return DeleteSlide(target, selStart, target.before(2000).orEmpty())
    }
    /** Gestures › Hold and slide to delete: as [deleteSlide], by letters and then words, and only with text to mark. */
    fun deleteTrack(): DeleteSlide? {
        if (emojiQuery != null || secure || keyEventEditor || selStart < 0 || selStart != selEnd || !target.connected) return null
        if (!target.selected().isNullOrEmpty()) return null
        val before = target.before(DeleteSlide.READS)?.takeIf { it.isNotEmpty() } ?: return null
        val cut = before.length >= DeleteSlide.READS
        val lengths = if (feedback.slideWordSnap) DeleteSlide.wordTrack(before,cut) else DeleteSlide.trackLengths(before,cut)
        if (lengths.isEmpty()) return null
        adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList())
        return DeleteSlide(target, selStart, before, lengths)
    }
    /** @cc A whole-field wipe is opt-in. The same readable, unselected editor, caret and full draft must still match at lift. */
    fun previewFieldWipe(): FieldWipe? {
        fun eligible() = feedback.swipeClear && emojiQuery == null && !secure && learnsTyping && !privately() && !keyEventEditor && !exactField
        if (!eligible() || selStart < 0 || selStart != selEnd) return null
        val owner = target.connectionToken ?: return null
        val caret = selStart; val rev = edits
        val draft = target.wholeAt(owner, caret, 16_384)?.takeIf { it.isNotEmpty() } ?: return null
        return FieldWipe(caret) {
            // The live read in clearAt checks the actual caret; the IME may not yet have received the track's
            // own restore-to-anchor selection report. A stale report alone neither grants nor denies a wipe.
            if (!eligible() || edits != rev || target.connectionToken !== owner) false
            else target.clearAt(owner, caret, draft, 16_384).also { cleared ->
                if (cleared) { tracker.keyboardRemoved();outcomes.deleteRequested();outcomes.observe(0,0,explicitDelete=true); edited(); adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList()); refreshCaps() }
            }
        }
    }
    /** The track lifted: its text goes if the field still has exactly that selected. */
    fun deleteMarked(slide: DeleteSlide): Boolean {
        if (emojiQuery != null || secure || !slide.intact()) return false
        return deleteSelection()
    }
    /** Labs › Keyboard › Delete words when held: a held Delete takes the word before the cursor (what a delete slide
     * would select first). Returns the UTF-16 length removed, 0 with nothing before the cursor, or -1 where words
     * can't be read (the lab off, a password or TYPE_NULL field, a selection, no known cursor), so the held key
     * repeats letters as before. */
    fun deleteWord(): Int {
        if (emojiQuery != null || !feedback.deleteWords || secure || keyEventEditor || selStart < 0 || selStart != selEnd || !target.connected) return -1
        val before = target.before(2000) ?: return -1
        val length = DeleteSlide.lastWordLength(before)
        if (length == 0) return 0
        tracker.keyboardRemoved();outcomes.deleteRequested(); dropWord(before)
        edited(); adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList())
        if (!deleteBeforeTarget(length)) return -1
        capsAfter(before.dropLast(length).takeLast(96))
        return length
    }
    /** The delete slide lifted with words selected: they go. */
    private fun deleteSelection(): Boolean {
        if (emojiQuery != null || !target.connected) return false
        tracker.keyboardRemoved();outcomes.deleteRequested()
        edited(); adaptive?.forget()
        val deleted = commitToTarget(""); resetTyping(); showStrip(emptyList())
        return deleted
    }

    /** The word lists that are loaded. */
    val lists get() = models.values.map { it.model }
    /** The language that is typed now, as far as Hex knows. */
    val writes: String? get() = word?.decoder?.model?.language ?: leaning ?: typingLanguage()
    /** Dictation starts: the word in progress is left as typed. The signed dictation before still makes this
     * one stand alone, so its continuation is kept. The dictation before is judged now, before this one's text
     * reaches the field. */
    fun clearForDictation() {
        tracker.settle();scheduleDictationCheck()
        offerUndo(null); adaptive?.forget(); resetTyping(); clearSpaces(); showStrip(emptyList())
    }

    /** The editor or the keyboard went away: forget the word, never carry it to the next field. */
    fun leave() {
        statsKeyAt=0L;statsKeyToken=null
        TypingStats.flushSoon()
        retireHints()
        finishBoundary("field hidden; later outcome unknown")
        retirePack("field hidden");priorPackEpisode=0;packSettings=null;offers.retire("terminal field hidden")
        honeySession++
        honeyRemoved = null
        kanaEdits.clear()
        invalidateChoices()
        tracker.finish();stopOutcome();main?.removeCallbacks(checkDictation)
        adaptive?.forget(); adaptive?.save()
        shift.reset()
        edited(); resetTyping(); clearSpaces(); word = null; forgetFieldWords(); showStrip(emptyList())
    }

    private fun replaceSpoken(previous: String?, text: String, remember: Boolean = false, observed:((Boolean)->Unit)?=null): Boolean {
        if (previous == null || secure || !target.connected) return false
        unmark(); endComposing(); swept = null
        val at = if (hasSelection()) minOf(selStart, selEnd) else selStart - previous.length
        val seq = selectionSeq
        val result = target.exchangeAt(at, previous, text, selStart, selEnd)
            // The field doesn't say where its text starts. A fallback only acknowledges dispatch: never offer an unverified undo.
            ?: return (if (previous.isEmpty() || hasSelection()) commitToTarget(text) else replace(previous, text)).also{if(it)observed?.invoke(false)}
        if (result) {
            observed?.invoke(true)
            typedTail = ""
            if (seq == selectionSeq) { selStart = at + text.length; selEnd = selStart }
            // exchangeAt confirmed the text and adjacent content outside the batch.
            if (remember && selStart == at + text.length && selEnd == selStart) {
                offerUndo(Dictated(selStart, text, target.after(16).orEmpty(), previous))
            }
        }
        return result
    }

    /** Dictated text with only the separators missing at the cursor; mid-sentence its first word loses
     * the capital Whisper gave it ([SpokenText.continuing], [language] as dictated or "en" translated).
     * [signature] says a signature was appended (Labs › Signature): it joins the text at the cursor as
     * usual, with the signature on a line of its own. The next dictation starts on a new line below that
     * signature while the signed text is still right before the cursor, so it is never lowercased or
     * spaced onto the signature line. */
    fun insertDictation(text: String, language: String?, signature: Boolean = false, heard: String? = null,
                        learn: Boolean = false, measurement:ly.anoma.hex.speech.SpeechMeasurement?=null): Boolean {
        if (!target.connected) return false
        endComposing()
        val before = if (secure) null else target.before(maxOf(64, continuation.reach))
        // The lab's anchors; off, the single character spacing has always read.
        val after = target.after(if (learn) DictationTracker.anchorLength else 1)
        val standalone = continuation.standalone(before)
        val joinable = !signature && !standalone
        val shaped = if (!joinable) text else {
            // The keyboard's own word list for that language, when loaded, knows far more ordinary words than
            // the speech side's short list: a word it has in lowercase and the books rarely capitalise
            // loses Whisper's capital; a name, or a word with a spelling of its own ("ChatGPT"), keeps it (iOS asks
            // UITextChecker the same).
            val model = models[if (language == "no") "nb" else language]?.model
            if (model == null) SpokenText.continuing(text, before, language)
            else SpokenText.continuing(text, before, language) {
                model.index(it) >= 0 && (model.capitals?.percent(it) ?: -1) < 50 && model.spellings?.of(it) == null
            }
        }
        // Spacing is decided on the straight quotes, as it always was, so a dictation's spacing is
        // unchanged: the same smart quotes as the keys and the strip then go in with their spacing.
        val spaced = dictationInsertion(shaped, before, after?.firstOrNull(), standalone, language == "es")
        val said = if (smartQuotesHere()) SmartQuotes.text(spaced, before?.lastOrNull()) else spaced
        // At the end of the text a space follows, as after a picked word: the next word stands apart, and a mark takes the space.
        val apart = before != null && !signature && (after == "" || after?.startsWith("\n") == true) && correctingField && plainTextField() &&
            said.lastOrNull()?.let { (it.isLetterOrDigit() || it in ".,!?…") && !joinsWithoutSpace(it, it) } == true
        val result = if (apart) "$said " else said
        // The dictation before is judged against the field as it is now, never the one this call is about to add.
        tracker.settle()
        // "Question mark" said alone goes against the word before, as it does typed.
        val pulls = before != null && feedback.marksTakeFixSpace && correctingField && plainTextField() && !hasSelection() && result.firstOrNull()?.let { SpaceRules.takesTypedSpace(it, before, language == "fr") } == true
        // Keep only the displaced text for the lifetime of this field’s undo offer. Some
        // editors refuse selected text or return a truncated selection. Never offer an
        // undo that would erase the replacement without restoring the original.
        val displaced = when {
            secure -> null
            pulls -> " "
            !hasSelection() -> ""
            else -> target.selected()?.takeIf {
                it.isNotEmpty() && (selStart < 0 || selEnd < 0 || it.length == kotlin.math.abs(selEnd - selStart))
            }
        }
        outcomes.observe(selStart,selEnd);stopOutcome()
        val outcome=measurement?.outcome
        if(!measureField())outcome?.finish(ly.anoma.hex.speech.SpeechOutcomeMetrics.End.Protected)
        var verified=false
        val observed:((Boolean)->Unit)?=measurement?.takeIf{measureField()}?.let{seen->{confirmed->verified=confirmed;seen.event(if(confirmed)"editor readback verified" else "editor dispatch only")}}
        val outcomeOwner=target.connectionToken
        if (result.isNotEmpty() && replaceSpoken(displaced, result, remember = true,observed=observed)) {
            if(outcome!=null&&measureField()){
                if(verified)outcomes.inserted(outcome,result,heard,selStart,outcomeOwner,signature)
                else outcome.finish(ly.anoma.hex.speech.SpeechOutcomeMetrics.End.DispatchOnly)
                main?.removeCallbacks(checkOutcome)
                if(outcomes.watching)main?.postDelayed(checkOutcome,DictationOutcomeTracker.CHECK_MS)
            }
            adaptive?.forget()
            continuation.record(if (signature) result else null)
            typedTail = ""
            // What is typed next goes on in the language that was spoken.
            if (language != null) lean(if (language == "no") "nb" else language)
            val now = advanceBefore(before.orEmpty(), if (pulls) 1 else 0, result)
            if (apart) { clearSpaces(); anchors.pickedAnchor = now }
            // A word that was being typed ends here, before the app tells that the cursor moved.
            if (expectedCaret >= 0) { resetTyping(); showStrip(emptyList()) }
            lineEdits = -1
            capsAfter(now)
            // A signed dictation carries a line Hex added, not just what was said: it is never tracked.
            if (learn && !signature && heard != null && !secure && wordField && !keyEventEditor && learnsTyping &&
                DictationText.wordCount(result, DictationEdits.maxWords + 1) in 1..DictationEdits.maxWords) tracker.inserted(heard, result, if (pulls) before?.dropLast(1) else before, after)
            scheduleDictationCheck()
            return true
        }
        return false
    }

    /** An address that was said goes in as it is written. */
    fun typeAddress(address: String): Boolean {
        edited(); resetTyping(); clearSpaces()
        val previous = when {
            secure -> null
            !hasSelection() -> ""
            else -> target.selected()?.takeIf { it.length == kotlin.math.abs(selStart - selEnd) }
        }
        if (!replaceSpoken(previous, address, remember = true)) return false
        showStrip(emptyList())
        return true
    }

    /** Keeps the tracker's clock while it follows a dictation or holds one for a redictation. */
    private fun scheduleDictationCheck() {
        main?.removeCallbacks(checkDictation)
        if (tracker.isTracking) main?.postDelayed(checkDictation, DictationTracker.checkInterval)
    }

    /** Whether the strip's Undo tool can revert the last autocorrection: it is still right before the
     * cursor with nothing selected. */
    private inner class MiddleUndo(val owner: WordOwner, val range: EditorWord, val plan: EditorWord.Pick)
    private var middleUndo: MiddleUndo? = null
    val canUndoAutocorrection get() = middleUndo?.owner?.valid() == true && middleAllowed() || swept?.let { it.caret >= 0 && it.caret == selStart && !secure && target.connected && !hasSelection() && endsWith(it.new) } == true || undo?.let {
        !secure && target.connected && it.caret >= 0 && it.caret == selStart && !hasSelection() && endsWith(it.committed)
    } == true

    /** The strip's Undo tool: the last autocorrection goes back to exactly what was typed, as Delete
     * right after it does, and what was typed shows as the literal chip. */
    fun undoAutocorrection() {
        if (!canUndoAutocorrection) { surface?.toolsChanged(); return }
        middleUndo?.let { action ->
            middleUndo = null
            val owner = action.owner
            val old = action.range
            val plan = action.plan
            val around = target.honeyContext(owner.connection,owner.caret) ?: return
            val expected = old.left + plan.written + old.right.take(plan.advance)
            val remaining = old.right.drop(plan.advance)
            if (!around.first.endsWith(expected.takeLast(96)) || !around.second.startsWith(remaining.take(32)) ||
                remaining.length < 32 && around.second != remaining || !owner.valid() || !middleAllowed()) return
            val seq = selectionSeq
            val ok = target.exchangeAt(old.start,plan.written,old.spelling,owner.caret,owner.caret)
            if (ok == true && owner.sameField()) {
                if (old.caret != old.start + old.spelling.length) target.setSelection(old.caret,old.caret)
                if (seq == selectionSeq) { selStart = old.caret; selEnd = old.caret }
                pasted()
            } else surface?.toolsChanged()
            return
        }
        val sentence = swept
        edited()
        if (sentence != null && unsweep(sentence)) return
        clearSpaces()
        val last = undo ?: return
        undo = null
        if (!revert(last)) { surface?.toolsChanged(); return }
        surface?.toolsChanged()
        if (word?.token?.isNotEmpty() == true) showSuggestions(word) else {
            showStrip(listOf(Suggestion(last.original.substringAfterLast(' '),Suggestion.Kind.Typed)))
            revisitSoon()
        }
    }
    /** Puts back what an autocorrection replaced, with its space or mark, if it is still right before the cursor. */
    private fun revert(last: Undo): Boolean {
        val b = before()
        if (last.caret < 0 || last.caret != selStart || !endsWith(last.committed) || !replace(last.committed, last.original)) return false
        trace(Reason.CORRECTION_UNDONE, last.original, last.replacement, last.language,last.episode,last.traceSource,detailToken=last.detailToken)
        finishBoundary("undo dispatched",last.episode)
        // A no-learning field still takes the undo; only the rejection is not remembered for next time.
        if (learnsTyping) {
            feedback.undo(last.language, last.original, last.replacement)
            habitsOf(last.replacement)?.unslipped(plain(last.original), plain(last.replacement))
        }
        corrected.removeAll { it.first == last }; refused = last; leaveAlone(last.original.substringAfterLast(' '))
        // Adaptive touch: the word kept as typed over the fix teaches where its taps meant to go.
        teacher?.undone(last.original)
        // Looser fast taps: an undone correction of a fast word says its taps were read too loosely.
        tuner?.undone(last.original, last.replacement, last.speed)
        val typed = last.original.substringAfterLast(' ')
        val after = advanceBefore(b, last.committed.length, last.original)
        prefix = after.dropLast(typed.length).takeLast(40); word?.restored(typed, prefix)
        // Labs › Keyboard › Learn new words: kept only once the word ends unchanged ([learnKept]); one of two words a
        // missed space joined is not a word the person kept.
        kept.undone(last.original, typed, last.language, prefix, after)
        if (expectedCaret >= 0) recordExpectedCaret(expectedCaret + last.original.length - last.committed.length)
        capsAfter(after)
        return true
    }

    /** Undo dictation: the last dictation goes, if it is still right before the cursor with nothing selected. */
    fun undoDictation() {
        val d = dictated ?: return
        offerUndo(null)
        var verified=false
        if (undoable(d) && replaceSpoken(d.text, d.original,observed={verified=it})) {
            tracker.undone()
            if(verified)outcomes.undone()
            resetTyping(); clearSpaces()
            before().let { showPredictions(it); capsAfter(it) }
        }
    }
    private fun undoable(d: Dictated): Boolean {
        if (secure || !target.connected || d.caret < 0 || selStart != d.caret || hasSelection() || !endsWith(d.text)) return false
        val after = target.after(d.after.length).orEmpty()
        return after == d.after && (d.after.isNotEmpty() || target.after(1) == "")
    }
    private fun offerUndo(next: Dictated?) {
        main?.removeCallbacks(dropDictation)
        val shown = dictated != null
        dictated = next
        if (next != null) main?.postDelayed(dropDictation, UNDO_MS)
        if (shown || next != null) { surface?.undoDictation(next != null); undoOffered(next != null) }
    }
    /** Any edit through the keys ends the Undo dictation offer, a signed dictation's effect on the next, and the
     * last key press's read of the text after the cursor. */
    private fun edited() {
        nextWordAnchor=null
        forgetNextKey()
        priorPackEpisode=retirePack("edited")
        offers.retire("terminal edited")
        lastPick = null
        invalidateChoices()
        instead = null
        honeyRemoved = null
        kanaEdits.romanTail = ""; kanaEdits.romanCarryN = false; kanaEdits.flickUndo = ""
        surface?.clearEditFeedback()
        afterRead = false
        edits++
        unmark(); swept = null
        if (dictated != null) offerUndo(null); continuation.clear(); forgetSwipe(); retries.forget()
    }

    // MARK: Swipe typing (Keyboard › Swipe typing; SwipeTyping.kt and KeyPlaneView)

    /** What a swipe here is read with: the layout's reader and the word before. */
    class SwipeContext(val reader: SwipeReader, val previous: String?, private val second: SwipeReader? = null) {
        /** The words the whole swipe reads as, best first, the second language's among them when they fit clearly better. */
        fun read(xs: DoubleArray, ys: DoubleArray, times: DoubleArray, count: Int, grid: ly.anoma.hex.typing.KeyGrid, limit: Int): List<String> {
            fun by(one: SwipeReader, after: String?) = guard("swipe", emptyList()) { one.priced(one.decode(xs, ys, times, count, grid, after, limit).candidates) }
            val own = by(reader, previous)
            val others = second?.let { by(it, null) }.orEmpty().map { it.copy(cost = it.cost + OTHER_LANGUAGE) }
            return (own + others).sortedBy { it.cost }.map { it.text }.distinct().take(limit)
        }
        private companion object { const val OTHER_LANGUAGE = 3.0 }
    }

    /** Whether a letter touch may become a swipe now: the setting on, on the letters page of a word field
     * (not a password, email address or number, where Hex reads no words), with its typing model loaded and not
     * English's list standing in for a language without one. */
    val swipes get() = emojiQuery == null && feedback.swipe && !secure && word?.standIn == false && !symbols && pad == null && target.connected
    /** Where [swipes] would be but English's list only stands in for the dictation language's words, or the layout has
     * no model yet: a swipe types nothing, as before, and the strip says so ([swipeUnavailable]). */
    val swipeUnreadable get() = emojiQuery == null && feedback.swipe && !secure && (word?.standIn == true || (wordField && literalLayout)) &&
        !symbols && pad == null && target.connected
    /** The layout has keys but no typing model yet (Русский): no word is read, so taps type as tapped. */
    private var literalLayout = false

    /** Words were taken out of the suggestions, or let back in. */
    fun unwanted(words: Set<String>) {
        models.values.forEach { it.model.leaveOut(words) }
        word?.let { if (it.token.isNotEmpty()) showSuggestions(it) else if (!secure) showPredictions(before()) }
    }

    /** A letter touch became a swipe: its key no longer types. Null when it can't be one here. */
    fun beginSwipe(): SwipeContext? {
        if (!swipes) {
            if (swipeUnreadable && !toldSwipe) { toldSwipe = true; swipeUnavailable() }
            return null
        }
        val w = word ?: return null
        // A word delete took back stays remembered for this swipe; anything else ends the Undo dictation offer.
        if (dictated != null) offerUndo(null)
        continuation.clear(); cancelChip(); forgetSwipe(); adaptive?.forget()
        val reader = w.decoder.swipe.also { it.prepare(feedback.suggestSwearWords) }
        swiping = true
        showStrip(emptyList())
        val b = before()
        val second = other(w)?.swipe?.also { it.prepare(feedback.suggestSwearWords) }
        return SwipeContext(reader, TypingWord.previousWord(if (SwipeText.needsSpace(b)) "$b " else b).takeIf { it.isNotEmpty() }, second)
    }

    /** The swipe under way reads as [readings] so far, best first: the strip shows the first, as it would go in. */
    fun swipePreview(readings: List<String>) {
        if (!swiping) return
        val b = before()
        val first = retries.reordered(readings, b).firstOrNull() ?: return
        showStrip(listOf(Suggestion(smartWord(swipeCased(first, swipeCapital(b, SwipeText.needsSpace(b)))),
            Suggestion.Kind.Word)))
    }

    /** The swipe ended: its best reading goes in (none when [readings] is empty, as for a cancelled swipe), after a
     * space unless the text before ends in one or in opening punctuation, with a capital from shift or the sentence,
     * and the strip offers the next three. The next tapped letter goes in after a space; a closing mark against it. */
    fun endSwipe(readings: List<String>) {
        if (!swiping) return
        swiping = false
        val w = word
        if (!target.connected || w == null || readings.isEmpty()) { showStrip(emptyList()); return }
        val b = before()
        val ordered = retries.typing(readings, b)
        val space = SwipeText.needsSpace(b)
        val capital = swipeCapital(b, space)
        val text = smartWord(swipeCased(ordered.first(), capital, b))
        val alternatives = swipeAlternatives(w, ordered, capital, b).map(::smartWord)
        val inserted = if (space) " $text" else text
        clearSpaces(); resetTyping()
        if (!commitToTarget(inserted)) return
        noteTypingKey();noteWord(text)
        swiped = Swiped(text, alternatives); takenBack = null; leaveAlone(text)
        anchors.swipeAnchor = advanceBefore(b, 0, inserted)
        wordEnded(anchors.swipeAnchor.orEmpty()); listen("${anchors.swipeAnchor} ")
        showStrip(alternatives.map { Suggestion(it, Suggestion.Kind.Word) })
        inputDone()
    }

    /** A swipe that read as nothing, was cancelled, or was a tap that slid: nothing goes in. */
    fun cancelSwipe() {
        if (!swiping) return
        swiping = false
        showStrip(emptyList())
    }

    /** Whether a swiped word starts with a capital: shift (one-shot, held, caps lock, or the field's own capital at
     * the cursor), or the capital the space the swipe adds brings to a sentence ("Hi." then a swipe types " There"). */
    private fun swipeCapital(before: String, space: Boolean): Boolean {
        if (shift.uppercase) return true
        if (!space || !feedback.autoCapitalize) return false
        val mask = capsMask()
        if (mask == 0) return false
        return mask != InputType.TYPE_TEXT_FLAG_CAP_SENTENCES || TypingWord.startsSentence("$before ")
    }

    /** A reading as it goes in: all capitals with caps lock, a capital first letter with [capital] unless it has
     * internal capitals ("iPhone", "ChatGPT"), else as the word list writes it mid-sentence. */
    private fun swipeCased(reading: String, capital: Boolean, beforeText: String = before()): String {
        if (shift.locked) return reading.uppercase(java.util.Locale.ROOT)
        val by = word?.let { w -> w.twin?.takeIf { !w.knows(reading) && it.knows(reading) } ?: w }
        val shown = by?.swiped(reading, TypingWord.previousWord(beforeText).takeIf { it.isNotEmpty() }) ?: reading
        return if (capital && shown.drop(1).none { it.isUpperCase() })
            shown.replaceFirstChar { it.uppercase(java.util.Locale.ROOT) }
        else shown
    }

    /** The strip's other readings after a swipe, cased as its word is; a reading that is one of your shortcuts shows
     * as its phrase (the swiped word's first), which space never puts in. */
    private fun swipeAlternatives(w: TypingWord, readings: List<String>, capital: Boolean, beforeText: String): List<String> {
        val out = ArrayList<String>(3)
        fun phrase(reading: String) = w.decoder.personal?.shortcut(
            if (capital) reading.replaceFirstChar { it.uppercase(java.util.Locale.ROOT) } else reading)
        phrase(readings.first())?.let(out::add)
        for (r in readings.drop(1)) {
            val item = phrase(r) ?: swipeCased(r, capital, beforeText)
            if (out.none { it == item }) out.add(item)
            if (out.size == 3) break
        }
        return out
    }

    /** The strip tapped right after a swipe: another reading takes the swiped word's place, or a word delete took
     * back goes in again. False when [text] isn't one of them. */
    private fun pickSwiped(text: String): Boolean {
        val back = takenBack
        if (back != null && back.first == text) {
            val b = before()
            if (!anchors.sameAnchor(back.second, b) || !commitToTarget(text)) { forgetSwipe(); return false }
            takenBack = null
            swiped = Swiped(text, emptyList()); anchors.swipeAnchor = advanceBefore(b, 0, text)
            showStrip(emptyList()); inputDone(); return true
        }
        val s = swiped ?: return false
        if (text !in s.alternatives) return false
        val b = before()
        if (!anchors.sameAnchor(anchors.swipeAnchor, b) || !replace(s.word, text)) { forgetSwipe(); return false }
        val alternatives = (listOf(s.word) + s.alternatives.filter { it != text }).take(3)
        swiped = Swiped(text, alternatives); anchors.swipeAnchor = advanceBefore(b, s.word.length, text); leaveAlone(text)
        showStrip(alternatives.map { Suggestion(it, Suggestion.Kind.Word) })
        return true
    }

    /** Right after a swipe, delete takes back its whole word, as Gboard's does: the space before it stays, the strip
     * offers the word again, and the next swipe there types its next reading. */
    private fun deleteSwiped(): Boolean {
        val s = swiped ?: return false
        val b = before()
        if (!SwipeText.takesBack(b, anchors.swipeAnchor, s.word, feedback.swipeDeleteLetters) || !replace(s.word, "")) return false
        trace(Reason.SWIPE_TAKEN_BACK)
        adaptive?.forget()
        if (dictated != null) offerUndo(null)
        continuation.clear(); clearSpaces(); resetTyping()
        val left = advanceBefore(b, s.word.length, "")
        swiped = null
        retries.tookBack(s.word, left)
        takenBack = s.word to left
        showStrip(listOf(Suggestion(s.word, Suggestion.Kind.Word)))
        refreshCaps()
        return true
    }
}
