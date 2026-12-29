package ly.anoma.hex.own

import android.os.Handler
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.speech.SpeechOptions

/** "See you Saturday. Make it more formal." The words go in and the change is made to the whole text at once, as it is said.
 * Undo takes the change back and types what was said instead, because it may have been meant for the reader. */
internal class VoiceEdit(private val ime: HexKeyboard, private val main: Handler, private val show: (Now, String?) -> Unit) {
    enum class Now { Working, Done, Changed, NoModel, Over }
    private var turn = 0
    /** A model is at work on the field, so nothing else may ask one about it. */
    var working = false; private set
    private var back: (() -> Unit)? = null
    val canUndo get() = back != null

    /** Takes a finished dictation if it ends in a change of the text. False: it is to be typed as it is. */
    fun take(said: String, options: SpeechOptions, type: (String) -> Boolean): Boolean {
        val field = now() ?: return false
        if (field.long) return false
        val (words, asks) = SpokenEdit.asks(said, field.text)
        if (asks.isEmpty()) return false
        val mine = begin()
        if (words.isNotEmpty() && !type(words)) return true
        main.post { change(mine, asks, type, 0, words) }
        return true
    }

    private fun now() = ime.currentInputConnection?.let { Written.of(it, ime.engine.selectionStart, ime.engine.selectionEnd) }
    private fun begin(): Int { stop(); return ++turn }

    /** The app may take a moment to say where the cursor is after the words went in. */
    private fun change(mine: Int, asks: List<String>, type: (String) -> Boolean, tries: Int, words: String) {
        if (mine != turn) return
        val field = now()?.takeIf { it.text.isNotEmpty() && (words.isEmpty() || words.takeLast(12) in it.text) }
        if (field == null) {
            if (tries < 10) main.postDelayed({ change(mine, asks, type, tries + 1, words) }, 60L) else literal(mine, asks, type)
            return
        }
        var text = field.text
        val open = asks.filter { ask -> SpokenEdit.apply(text, ask) { name -> ime.emojiSearchIndex.index?.search(name, 1)?.firstOrNull() }?.also { text = it } == null }
        if (open.isEmpty()) return put(mine, field, text, asks, type)
        if (!PhoneWriter.available(ime) || field.long) { literal(mine, asks, type); show(Now.NoModel, null); return }
        working = true
        show(Now.Working, null)
        var answer = ""
        val what = open.joinToString(" ") { if (SpokenEdit.wantsEmoji(it)) Way.Emoji.asks else it }
        Rewriter.start(ime, what, text, longer = 1.8f, tell = { answer = it }, done = { end ->
            main.post {
                if (mine != turn) return@post
                working = false
                Language.leaveWriters()
                when {
                    end == Rewriter.End.Done && answer.isNotBlank() -> put(mine, field, answer, asks, type)
                    end == Rewriter.End.Stopped -> { turn++; show(Now.Over, null) }
                    else -> { literal(mine, asks, type); show(Now.NoModel, null) }
                }
            }
        })
    }

    private fun put(mine: Int, field: Written, text: String, asks: List<String>, type: (String) -> Boolean) {
        val input = ime.currentInputConnection
        ime.engine.settleDictation()
        val undo = if (input == null) null else if (text == field.text) ({ true }) else field.replace(input, text, ime.engine.selectionStart, ime.engine.selectionEnd)
        if (undo == null) { turn++; show(Now.Changed, null); return }
        ime.engine.pasted()
        back = {
            back = null
            if (undo()) { ime.engine.pasted(); literal(mine, asks, type) }
        }
        show(Now.Done, null)
    }

    private fun literal(mine: Int, asks: List<String>, type: (String) -> Boolean) {
        if (mine == turn) turn++
        val said = asks.joinToString(" ")
        // The field has to know about what just changed before anything is typed into it.
        main.postDelayed({ type(said) }, 90L)
    }

    fun undo() { back?.invoke() }
    /** A new field, another dictation or the person's own page: whatever was going on is not wanted any more. */
    fun stop() {
        if (working) Rewriter.stop()
        working = false; back = null; turn++
    }
}
