package ly.anoma.hex.own

import ly.anoma.hex.typing.tableValue
import java.nio.ByteBuffer

/** Variable-order language model. Scores apply to a pair of words together, including the
 * chance the writer would stop instead. Training prunes ties and unsupported extensions. */
internal class PhraseModel(private val data: ByteBuffer) {
    fun predict(text: String, limit: Int, threshold: Int): List<String>? {
        val prior = text.trimEnd(' ', '\t').takeLastWhile {
            it.isLetter() || it == ' ' || it == '\'' || it == '’'
        }.trimStart().lowercase().replace('’', '\'')
        if (prior.isEmpty()) return null
        val history = prior.split(' ').filter(String::isNotEmpty).takeLast(5)
        val minimum = when (threshold) { 0 -> 45; 1 -> 115; 2 -> 240; else -> 360 }
        var words: List<String>? = null
        for (n in history.size downTo 1) {
            val row = tableValue(data, history.takeLast(n).joinToString(" ")) ?: continue
            val confidence = row.substringBefore('\t').toInt()
            // Respect contradictory evidence from a longer context. Never turn a weak
            // match into a confident one by simply forgetting the start of the phrase.
            if (confidence < minimum || (n == 1 && confidence < 230)) break
            val answer = row.substringAfter('\t').split(' ').take(limit)
            if (words == null || answer.take(words.size) == words) words = answer else break
            if (answer.size == limit) break
        }
        return words
    }
}
