package ly.anoma.hex.own

import ly.anoma.hex.typing.TypingModel

/** Same editor dictionary, rejection and grammar rules at every character. */
internal class PhraseGate(private val model: TypingModel) {
    fun validate(text: String, words: List<String>, swears: Boolean, allowSingle: Boolean = false): String? {
        fun safe(phrase: String): Boolean {
            val prefix = text.takeLast(120)
            return model.language != "en" || Grammar.check(prefix + phrase).none { it.end > prefix.length }
        }
        var previous = model.context(ly.anoma.hex.typing.TypingWord.previousWord(text).lowercase().replace('’', '\''))
        for (word in words) {
            val id = model.index(word)
            if (id < 0 || id == previous || model.neverSuggest.blocks(id, swears, previous)) return null
            previous = id
        }
        if (words.distinct().size != words.size) return null
        return finish(text, words, allowSingle)?.takeIf(::safe)
    }
    fun finish(text: String, words: List<String>, allowSingle: Boolean = false): String? {
        val english = model.language == "en"
        val kept = if (english) words.dropLastWhile { it.lowercase() in UNFINISHED } else words
        if (kept.isEmpty() || kept.size == 1 && !allowSingle) return null
        val phrase = kept.joinToString(" ") { word ->
            val capital = english && (word == "i" || word.startsWith("i'")) ||
                model.language == "de" && (model.capitals?.percent(word) ?: 0) >= 80
            if (capital) word.replaceFirstChar { it.uppercase() } else word
        }
        // Reject echoes, including a loop starting with the last two words of the draft.
        val tail = text.trimEnd().replace('’', '\'')
        if (tail.endsWith(phrase, ignoreCase = true) ||
            tail.endsWith(kept.take(2).joinToString(" "), ignoreCase = true)) return null
        return phrase
    }

    companion object {
        private val UNFINISHED = setOf("the", "a", "an", "if", "and", "or", "that", "but", "of", "my", "your", "our",
            "their", "its", "his", "her", "because", "which", "whether", "than", "with", "for", "from", "at", "into", "by")
    }
}
