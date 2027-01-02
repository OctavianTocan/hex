package ly.anoma.hex.keyboard

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.UserDictionary
import java.util.concurrent.Executor
import ly.anoma.hex.R
import ly.anoma.hex.own.PersonalFixes
import ly.anoma.hex.own.PrivateTyping
import ly.anoma.hex.own.Unwanted
import ly.anoma.hex.typing.PersonalDictionary

internal class KeyboardDictionary(
    private val ime: HexKeyboard,
    private val words: Executor,
    private val main: Handler,
    private val viewing: () -> Boolean,
    private val view: () -> KeyboardView?,
) {
    private val dictionaryChanged = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            ime.engine.personalWordsChanged()
            // Labs › Keyboard › Learn new words: once the dictionary is read back (the reloads above run first on the
            // same thread), what it holds decides; a word removed in Android's settings can be learned again.
            words.execute { added.clear() }
        }
    }
    // Labs › Keyboard › Learn new words: what this process added, touched only on the words thread.
    private val added = HashSet<String>()
    /** Labs › Keyboard › Learn new words: [word] joins Android's personal dictionary off the main thread (the content
     * observer then reads it back), and the strip says so until typing starts; a tap on the line takes it out again. */
    fun learnWord(word: String, language: String, measure:ly.anoma.hex.own.TypingStats.LearnOrigin?) {
        val owner = ime.editorSession
        val session=ly.anoma.hex.own.KeyboardStats.consent.takeIf{ime.engine.measureField()}
        val episode=measure?.episode?:ly.anoma.hex.own.KeyboardStats.id()
        words.execute {
            fun report(outcome:String) {
                ly.anoma.hex.own.KeyboardStats.event(session,"typing-learning","Personal dictionary",outcome,language=language,id=episode,statsToken=measure?.stats)
                // A field switch may finish a previously eligible write. Its outcome is useful, but
                // never record text from the now-current (possibly protected) editor.
                measure?.detail?.let{ly.anoma.hex.own.TypingStats.detail(it,"dictionary_$outcome",language,"personal_dictionary",measure.packs,ly.anoma.hex.own.KeyboardStats.episode(episode))}
            }
            if (!ime.feedback.learnWords || PrivateTyping.on(ime) || !ime.acceptsPaste(owner) || !ime.engine.learnsTyping) {report("field_changed");return@execute}
            // The same word kept twice before the dictionary is read back (its chip tapped again) is added once.
            val key = "$language:${word.lowercase()}"
            if (!added.add(key)) {report("duplicate");return@execute}
            report("attempt")
            when(PersonalDictionary.write(ime,word,language)){
                PersonalDictionary.Write.SAVED->report("persisted")
                PersonalDictionary.Write.ALREADY_PRESENT->{report("already_present");return@execute}
                PersonalDictionary.Write.UNAVAILABLE->{added.remove(key);report("unavailable");return@execute}
            }
            main.post {
                // Another notice (Hex Preview's update line) keeps the line, and this one gives the strip back to its
                // suggestions after a few seconds if no key took it away first.
                if (!ime.acceptsPaste(owner) || !viewing() ||
                    !ime.engine.learnsTyping || PrivateTyping.on(ime)) return@post
                val strip = view() ?: return@post
                if (strip.shownNotice != null) return@post
                val note = StripNotice(ime.getString(R.string.keyboard_note_learned, word), ime.getString(R.string.keyboard_note_dismiss),
                    tap = { words.execute { PersonalDictionary.remove(ime.contentResolver, word, language); added.remove(key) } },
                    dismiss = {})
                show(strip, note)
            }
        }
    }
    /** The ones the loaded models know of. */
    private var unwanted: Set<String>? = null
    /** A word held in the strip is never suggested again, unless the line that says so is tapped. */
    internal fun leaveOut(word: String) {
        Unwanted.change(ime, word, true); ime.engine.unwanted(Unwanted.all(ime))
        val note = StripNotice(ime.getString(R.string.own_unwanted_note, word), ime.getString(R.string.keyboard_note_dismiss),
            tap = { Unwanted.change(ime, word, false); ime.engine.unwanted(Unwanted.all(ime)) }, dismiss = {})
        view()?.let { show(it, note) }
    }

    /** An explicit reversible display preference, separate from the existing permanent blacklist. */
    internal fun suggestLessOften(word:String){
        if(!ime.engine.mayReduceSuggestions())return
        val already=SuggestionFeedback.key(word) in ly.anoma.hex.own.LessOften.all(ime)
        if(!ly.anoma.hex.own.LessOften.change(ime,word,true)){
            android.widget.Toast.makeText(ime,R.string.suggestion_feedback_full,android.widget.Toast.LENGTH_SHORT).show();return
        }
        ime.engine.lessOftenChanged(word)
        val note=StripNotice(ime.getString(if(already)R.string.suggestion_feedback_already else R.string.suggestion_feedback_done,word),ime.getString(R.string.keyboard_note_dismiss),
            tap={ly.anoma.hex.own.LessOften.change(ime,word,false);ime.engine.lessOftenChanged(word)},dismiss={})
        view()?.let{show(it,note)}
    }

    /** The person asked for [word] in Android's personal dictionary, whatever Learn new words is set to. */
    internal fun addWord(word: String, language: String) = words.execute {
        if (!PersonalDictionary.add(ime, word, language)) main.post {
            android.widget.Toast.makeText(ime, R.string.own_dictionary_failed, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    /** A marked word was kept: a tap on the line adds it to the dictionary too. */
    internal fun offerWord(word: String, language: String) = ask(ime.getString(R.string.spelling_kept, word),
        tap = { addWord(word, language) }, dismiss = {})
    /** The same fix was accepted three times: a tap on the line makes it automatic, closing the line never asks again. */
    internal fun askAlways(typed: String, meant: String) = ask(ime.getString(R.string.spelling_always_line, typed, meant),
        tap = {
            if (ime.engine.alwaysFix(typed, meant)) PersonalFixes.settled(ime, typed, meant)
            else PersonalFixes.declined(ime, typed, meant)
        },
        dismiss = { PersonalFixes.declined(ime, typed, meant) })
    private fun ask(line: String, tap: () -> Unit, dismiss: () -> Unit) {
        val strip = view() ?: return
        if (!viewing() || strip.shownNotice != null || !ime.engine.grammarAllowed) return
        val owner = ime.editorSession
        show(strip, StripNotice(line, ime.getString(R.string.keyboard_note_dismiss),
            tap = { if (ime.editorSession == owner) tap() }, dismiss = dismiss), QUESTION_MS)
    }

    private fun show(strip: KeyboardView, note: StripNotice, time: Long = LEARNED_NOTICE_MS) {
        strip.notice(note)
        main.postDelayed({ if (view()?.shownNotice === note) view()?.notice(null) }, time)
    }

    fun start() = ime.contentResolver.registerContentObserver(UserDictionary.Words.CONTENT_URI, true, dictionaryChanged)
    fun close() = ime.contentResolver.unregisterContentObserver(dictionaryChanged)

    fun refresh() {
        val current = Unwanted.all(ime)
        if (current === unwanted) return
        val first = unwanted == null
        unwanted = current
        if (!first) ime.engine.unwanted(current)
    }

    private companion object {
        /** Labs › Keyboard › Learn new words' line gives the strip back after this long. */
        const val LEARNED_NOTICE_MS = 4_000L
        /** A question needs longer to be read. */
        const val QUESTION_MS = 8_000L
    }
}
