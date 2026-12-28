package ly.anoma.hex.own

import java.io.InputStream

/** Frequent openings for a prefix with no meaningful left context. Loaded on the prediction worker. */
internal class FirstWords(stream: InputStream) {
    private val entries = stream.bufferedReader().useLines { lines ->
        lines.associate {
            val (key, phrase, share) = it.split('\t')
            key to (phrase.split(' ') to share.toInt())
        }
    }

    fun complete(gate: PhraseGate, context: String, typed: String, level: Int, swears: Boolean): String? {
        val (words, share) = entries[typed.lowercase()] ?: return null
        if (share < when (level) { 0 -> 38; 1 -> 58; else -> 80 }) return null
        val phrase = gate.validate(context, words, swears) ?: return null
        if (!phrase.startsWith(typed, ignoreCase = true)) return null
        return phrase.drop(typed.length).takeIf { it.length >= 4 }
    }
}
