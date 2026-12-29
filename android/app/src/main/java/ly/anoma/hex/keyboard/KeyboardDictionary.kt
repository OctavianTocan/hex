package ly.anoma.hex.keyboard

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.UserDictionary
import java.util.concurrent.Executor
import ly.anoma.hex.R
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
    fun learnWord(word: String, language: String) {
        val owner = ime.editorSession
        words.execute {
            if (!ime.feedback.learnWords || PrivateTyping.on(ime)) return@execute
            // The same word kept twice before the dictionary is read back (its chip tapped again) is added once.
            val key = "$language:${word.lowercase()}"
            if (!added.add(key)) return@execute
            if (!PersonalDictionary.add(ime, word, language)) { added.remove(key); return@execute }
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

    private fun show(strip: KeyboardView, note: StripNotice) {
        strip.notice(note)
        main.postDelayed({ if (view()?.shownNotice === note) view()?.notice(null) }, LEARNED_NOTICE_MS)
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
    }
}
