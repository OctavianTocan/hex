package ly.anoma.hex.own

import android.os.Handler
import ly.anoma.hex.keyboard.HexKeyboard

/** "See you Saturday. No, change Saturday to Sunday. Bring wine. Make it more formal." Changes to what is being said are made
 * while it is said ([live]); what is about the field or needs a model is done to the whole text as soon as the words are in.
 * Undo takes the change back and types what was said instead, because it may have been meant for the reader. */
internal class VoiceEdit(private val ime: HexKeyboard, private val main: Handler, private val show: (Now, String?) -> Unit) {
    enum class Now { Working, Done, Changed, NoModel, Over }
    private var turn = 0
    /** A model is at work on the field, so nothing else may ask one about it. */
    var working = false; private set
    private var back: (() -> Unit)? = null
    /** Types what is being worked on as it was said, for when the change will not come. */
    private var spoken: (() -> Unit)? = null
    val canUndo get() = back != null
    /** What was said is neither done nor typed yet. */
    val pending get() = spoken != null || tidying
    private var tidying = false

    private fun emoji(name: String) = ime.emojiSearchIndex.index?.search(name, 1)?.firstOrNull()
    /** The live words with the changes said so far made in them. */
    fun live(said: String) = SpokenEdit.fold(said, "", ::emoji).let { said -> (listOf(said.words) + said.late).filter(String::isNotEmpty).joinToString(" ") }

    /** Takes a finished dictation if it changes itself or the text. False: it is to be typed as it is. */
    fun take(said: String, lost: (String) -> Unit, type: (String) -> Boolean): Boolean {
        val field = now()
        val read = field?.takeIf { !it.long }
        val made = SpokenEdit.fold(said, read?.text.orEmpty(), ::emoji)
        val words = made.words; val asks = made.late
        if (asks.isEmpty()) {
            val doubts = read != null && SpokenEdit.doubts(words) && PhoneWriter.available(ime)
            if (!made.changed && !doubts) return false
            val mine = begin()
            // Everything was taken back: there is nothing to type.
            if (words.isEmpty()) { show(Now.Over, null); return true }
            if (!type(words)) { turn++; return true }
            tidying = doubts
            main.post { settle(mine, words, said.takeIf { made.changed }, doubts, 0, read?.text) }
            return true
        }
        if (read == null) return false
        val mine = begin()
        // Refused: those words are kept to be offered, so the rest joins them.
        if (words.isNotEmpty() && !type(words)) { turn++; lost(asks.joinToString(" ")); return true }
        val session = ime.editorSession
        // Only ever into the field it was said in. Without that field it is kept to be offered, as any dictation.
        val typed = { what: String -> if (ime.acceptsPaste(session)) type(what) else { lost(what); false } }
        spoken = { typed(asks.joinToString(" ")) }
        main.post { change(mine, asks, typed, 0, field.text.takeIf { words.isNotEmpty() }) }
        return true
    }

    private fun now() = ime.currentInputConnection?.let { Written.of(it, ime.engine.selectionStart, ime.engine.selectionEnd) }
    private fun begin(): Int { stop(); return ++turn }

    /** The words are in the field as they were meant. Undo puts [said] there, as it was said, and a correction no rule knew is
     * read by the model, which may only leave words out. If it can't, the words stay as they are. */
    private fun settle(mine: Int, words: String, said: String?, doubts: Boolean, tries: Int, before: String?) {
        if (mine != turn) return
        val field = now()?.takeIf { it.text.isNotEmpty() && it.text != before }
        val at = field?.text?.lastIndexOf(words, ignoreCase = true) ?: -1
        if (field == null || at < 0 || field.long) {
            if (tries < 10) main.postDelayed({ settle(mine, words, said, doubts, tries + 1, before) }, 60L) else { tidying = false; show(Now.Over, null) }
            return
        }
        fun with(new: String) = field.text.replaceRange(at, at + words.length, new)
        fun offer() {
            if (said == null) { show(Now.Over, null); return }
            back = {
                back = null
                val input = ime.currentInputConnection; val now = now()
                if (input != null && now != null && now.text == field.text) {
                    ime.engine.settleDictation()
                    if (now.replace(input, with(said), ime.engine.selectionStart, ime.engine.selectionEnd) != null) ime.engine.pasted()
                }
            }
            show(Now.Done, null)
        }
        if (!doubts) return offer()
        working = true
        show(Now.Working, null)
        var answer = ""
        Rewriter.start(ime, SpokenEdit.TIDY, words, longer = 1.1f, tell = { answer = it }, done = { end ->
            main.post {
                if (mine != turn) return@post
                working = false; tidying = false
                Language.leaveWriters()
                val tidied = answer.trim()
                val input = ime.currentInputConnection
                if (end != Rewriter.End.Done || input == null || tidied == words || !SpokenEdit.onlyLess(words, tidied)) return@post offer()
                ime.engine.settleDictation()
                val undo = field.replace(input, with(tidied), ime.engine.selectionStart, ime.engine.selectionEnd)
                if (undo == null) { show(Now.Over, null); return@post }
                ime.engine.pasted()
                back = { back = null; if (undo()) ime.engine.pasted() }
                show(Now.Done, null)
            }
        })
    }

    /** The app may take a moment to say where the cursor is after the words went in. */
    private fun change(mine: Int, asks: List<String>, type: (String) -> Boolean, tries: Int, before: String?) {
        if (mine != turn) return
        val field = now()?.takeIf { it.text.isNotEmpty() && it.text != before }
        if (field == null) {
            if (tries < 10) main.postDelayed({ change(mine, asks, type, tries + 1, before) }, 60L) else { literal(mine, asks, type); show(Now.Over, null) }
            return
        }
        var text = field.text
        val open = asks.filter { ask -> SpokenEdit.apply(text, ask) { name -> emoji(name) }?.also { text = it } == null }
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
                    // Something else took the model.
                    end == Rewriter.End.Stopped -> { literal(mine, asks, type); show(Now.Over, null) }
                    else -> { literal(mine, asks, type); show(Now.NoModel, null) }
                }
            }
        })
    }

    private fun put(mine: Int, field: Written, text: String, asks: List<String>, type: (String) -> Boolean) {
        val input = ime.currentInputConnection
        ime.engine.settleDictation()
        spoken = null
        val undo = if (input == null) null else if (text == field.text) ({ true }) else field.replace(input, text, ime.engine.selectionStart, ime.engine.selectionEnd, mayEmpty = true)
        if (undo == null) { literal(mine, asks, type); show(Now.Changed, null); return }
        ime.engine.pasted()
        back = {
            back = null
            if (undo()) { ime.engine.pasted(); literal(mine, asks, type) }
        }
        show(Now.Done, null)
    }

    private fun literal(mine: Int, asks: List<String>, type: (String) -> Boolean) {
        if (mine == turn) turn++
        spoken = null
        val said = asks.joinToString(" ")
        // The field has to know about what just changed before anything is typed into it.
        main.postDelayed({ type(said) }, 90L)
    }

    fun undo() { back?.invoke() }
    /** A new field, another dictation or the person's own page ends it. What was said and not done yet is typed first. */
    fun stop() {
        val said = spoken
        val told = working || back != null
        if (working) Rewriter.stop()
        working = false; tidying = false; back = null; spoken = null; turn++
        if (told) show(Now.Over, null)
        said?.invoke()
    }
}
