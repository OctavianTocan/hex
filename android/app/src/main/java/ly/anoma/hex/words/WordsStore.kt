package ly.anoma.hex.words

import android.content.Context
import ly.anoma.hex.speech.DictationFixes
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.WordReplacement

/** What Undo puts back: both lists as they were before Add, and whether Custom vocabulary was on. Never the file. */
internal data class WordsUndo(val lists: WordsLists, val customVocabulary: Boolean) {
    /** A first line "on" or "off", then "t" and a term, or "r", heard and output, a line each, tab-separated and
     * escaped as the learned fixes are. */
    fun encode() = buildString {
        append(if (customVocabulary) "on" else "off")
        for (term in lists.terms) DictationFixes.appendEscaped(append("\nt\t"), term)
        for (entry in lists.replacements) {
            DictationFixes.appendEscaped(append("\nr\t"), entry.heard).append('\t')
            DictationFixes.appendEscaped(this, entry.write)
        }
    }

    companion object {
        fun decode(text: String): WordsUndo? {
            val first = text.indexOf('\n')
            val header = if (first < 0) text else text.substring(0, first)
            val on = when (header) { "on" -> true; "off" -> false; else -> return null }
            val terms = ArrayList<String>()
            val replacements = ArrayList<WordReplacement>()
            if (first >= 0) {
                var start = first + 1
                while (start <= text.length) {
                    val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
                    // Search only inside this row. An empty row (including a
                    // trailing newline) still invalidates the entire Undo.
                    val line = text.substring(start, end)
                    if (line.length < 2 || line[1] != '\t') return null
                    val nextTab = line.indexOf('\t', 2)
                    when (line[0]) {
                        't' -> {
                            if (nextTab >= 0) return null
                            terms += DictationFixes.unescape(line.substring(2))
                        }
                        'r' -> {
                            if (nextTab < 0 || line.indexOf('\t', nextTab + 1) >= 0) return null
                            replacements += WordReplacement(DictationFixes.unescape(line.substring(2, nextTab)),
                                DictationFixes.unescape(line.substring(nextTab + 1)))
                        }
                        else -> return null
                    }
                    if (end == text.length) break
                    start = end + 1
                }
            }
            return WordsUndo(WordsLists(terms, replacements), on)
        }
    }
}

/** The two lists an import changes, in the `speech` preferences, and the Undo copy kept beside them until either
 * list is edited or another file is imported. Only these keys and the Custom vocabulary switch the sheet turned
 * on are ever written. */
internal class WordsStore(context: Context) {
    private val speech = SpeechPreferences(context)
    private val prefs = context.getSharedPreferences("speech", Context.MODE_PRIVATE)

    fun lists() = WordsLists(speech.vocabularyTerms, speech.wordReplacements)

    val customVocabulary get() = speech.customVocabulary

    /** Saves [merged], keeping [before] for Undo. [turnOn] is the sheet's own Custom vocabulary switch. */
    fun add(before: WordsLists, merged: WordsMerged, turnOn: Boolean) {
        prefs.edit().putString(UNDO, WordsUndo(before, speech.customVocabulary).encode()).putInt(IMPORTS, imports + 1).apply()
        speech.vocabularyTerms = merged.after.terms
        speech.wordReplacements = merged.after.replacements
        if (turnOn) speech.customVocabulary = true
    }

    val canUndo get() = prefs.contains(UNDO)

    /** Puts both lists and the switch back exactly as they were before the last Add. */
    fun undo(): Boolean {
        val undo = prefs.getString(UNDO, null)?.let(WordsUndo::decode)
        prefs.edit().remove(UNDO).putInt(IMPORTS, imports + 1).apply()
        if (undo == null) return false
        speech.vocabularyTerms = undo.lists.terms
        speech.wordReplacements = undo.lists.replacements
        speech.customVocabulary = undo.customVocabulary
        return true
    }

    /** The person edited a list by hand: the last import can no longer be undone. */
    fun edited() { if (canUndo) prefs.edit().remove(UNDO).apply() }

    /** Counts imports and undos, so Settings reloads an editor's text after one. */
    val imports get() = prefs.getInt(IMPORTS, 0)

    companion object {
        const val UNDO = "wordsUndo"
        const val IMPORTS = "wordsImports"
    }
}
