package ly.anoma.hex.keyboard

import android.os.Handler
import java.util.concurrent.Executor
import ly.anoma.hex.own.Crashes
import ly.anoma.hex.own.Nearby
import ly.anoma.hex.own.PrivateTyping
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.FieldWords
import ly.anoma.hex.speech.SpeechOptions

/** Typing context and per-take speech hints have separate permissions and stale-work checks. */
internal class KeyboardHints(private val ime: HexKeyboard, private val words: Executor, private val main: Handler) {
    /** Typing only. Dictation never consumes this cache. */
    fun lookAround() {
        if (ime.engine.secure || !ime.engine.learnsTyping || PrivateTyping.on(ime)) { Nearby.forget(); return }
        val models = ime.engine.lists
        val input = ime.currentInputConnection ?: return
        val at = Nearby.session
        // Away from the main thread, as the app may still be opening.
        words.execute { Crashes.guard("nearby", Unit) {
            val text = input.getTextBeforeCursor(1_000, 0)?.toString().orEmpty() + input.getTextAfterCursor(300, 0)?.toString().orEmpty()
            Nearby.read(at, listOf(text), models, fromScreen = false)
        } }
    }
    /** Take-local hints. A late or unavailable editor never delays opening the microphone. */
    fun dictationOptions(command: Boolean): SpeechOptions {
        val options = ime.preferences.options(ime.nextEnglish).copy(mayLearn = ime.engine.learnsTyping && !PrivateTyping.on(ime))
        if (command || options.translate || !options.mayLearn || ime.engine.exerciseField || ime.engine.secure) return options
        val editor = ime.currentInputEditorInfo ?: return options
        val kind = FieldTyping.of(editor.inputType, editor.imeOptions)
        if (!kind.corrects || !FieldWords.allowed(kind.secure, kind.words, kind.keyEvents, kind.learns)) return options
        val input = ime.currentInputConnection ?: return options
        val session = Nearby.session
        val screen = Nearby.screenHintsForSession()
        val terms = java.util.concurrent.atomic.AtomicReference(emptyList<String>())
        val grant = ime.preferences.fieldGrant
        fun granted() = ime.preferences.fieldWords && ime.preferences.fieldGrant == grant
        val revision = ime.engine.editRevision
        val start = ime.engine.selectionStart
        val end = ime.engine.selectionEnd
        val began = android.os.SystemClock.elapsedRealtime()
        if (granted() && start >= 0 && end >= 0 && kotlin.math.abs(end - start) <= FieldWords.BEFORE) {
            words.execute { Crashes.guard("field hints", Unit) {
                if (session !== Nearby.session || !granted() || PrivateTyping.on(ime)) return@guard
                val around = input.readWindow(FieldWords.BEFORE, FieldWords.AFTER, 0, start, end, legacyPrefixLimit = FieldWords.BEFORE) ?: return@guard
                if (around.offset < 0 || around.offset + around.selectionStart != start ||
                    around.offset + around.selectionEnd != end) return@guard
                val l = minOf(around.selectionStart, around.selectionEnd)
                val r = maxOf(around.selectionStart, around.selectionEnd)
                val text = around.text.toString()
                val found = FieldWords.extract(FieldWords.around(text.take(l), text.substring(l, r), text.drop(r)),
                    options.recognitionHints, DictationLanguage.German !in options.languages)
                main.post {
                    if (session === Nearby.session && input === ime.currentInputConnection && revision == ime.engine.editRevision &&
                        start == ime.engine.selectionStart && end == ime.engine.selectionEnd && granted() &&
                        android.os.SystemClock.elapsedRealtime() - began <= 350) terms.set(found)
                }
            } }
        }
        return options.copy(nearby = {
            if (session !== Nearby.session || PrivateTyping.on(ime)) emptyList()
            else (if (granted()) terms.get() else emptyList()) +
                (if (ly.anoma.hex.own.PictureNames.allowed(ime)) screen() else emptyList())
        })
    }
}
