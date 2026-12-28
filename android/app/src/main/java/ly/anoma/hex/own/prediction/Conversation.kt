package ly.anoma.hex.own

import java.nio.ByteBuffer
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.tableValue

/** A conversational completion competes with shorter and longer continuations.
 * Measure agreement across context lengths instead of trusting a single lookup. */
internal class Conversation(private val table: ByteBuffer, private val model: TypingModel) {
    private data class Evidence(val depth: Int, val samples: Int, val hits: Int, val runner: Int, val words: List<String>)
    class Option(val words: List<String>, val features: FloatArray)

    fun options(before: String, typed: String, limit: Int): List<Option> {
        val token = typed.lowercase().replace('’', '\'')
        if (token.length > 9 || token.any { !it.isLetter() && it != '\'' }) return emptyList()
        val history = before.trimEnd(' ', '\t').takeLastWhile {
            it.isLetter() || it == ' ' || it == '\'' || it == '’'
        }.lowercase().replace('’', '\'').split(' ').filter(String::isNotEmpty).takeLast(3)
        if (history.isEmpty()) return emptyList()
        val rows = ArrayList<Evidence>(8)
        for (n in history.size downTo if (token.length < 3) 1 else 0) {
            val key = if (n == 0) token else history.takeLast(n).joinToString(" ", postfix = " ") + token
            val row = tableValue(table, key)?.split('\t') ?: continue
            val samples = row.first().toInt()
            for (value in row.drop(1)) {
                val parts = value.split(' ')
                if (parts.size - 2 > limit) continue
                rows.add(Evidence(n, samples, parts[0].toInt(), parts[1].toInt(), parts.drop(2)))
            }
        }
        if (rows.isEmpty()) return emptyList()
        val options = ArrayList<Option>(rows.size)
        val seen = HashSet<List<String>>()
        for (r in rows) {
            if (!seen.add(r.words) || !r.words[0].startsWith(token) || r.words[0].length <= token.length) continue
            val remain = r.words.sumOf { it.length + 1 } - 1 - token.length
            if (remain < 4) continue
            val match = rows.filter { it.words == r.words }
            val support = match.maxBy { it.hits }
            val strongest = rows.firstOrNull { it.words.size == r.words.size } ?: continue
            val f = floatArrayOf(
                token.length.toFloat(), r.depth.toFloat(), history.size.toFloat(), r.words.size.toFloat(),
                remain.toFloat(), (r.words[0].length - token.length).toFloat(), r.words.last().length.toFloat(),
                r.hits.toFloat(), r.samples.toFloat(), r.hits.toFloat()/r.samples, r.runner.toFloat()/r.hits,
                (r.hits-1f)/(r.samples+8), match.size.toFloat(),
                support.hits.toFloat(), support.hits.toFloat()/support.samples, support.runner.toFloat()/support.hits,
                (strongest.depth-r.depth).toFloat(), strongest.hits.toFloat()/strongest.samples,
                rows.count { it.words[0] == r.words[0] }.toFloat(),
                rows.count { it.words.take(2) == r.words.take(2) }.toFloat(),
                rows.count { it.depth > r.depth && it.words[0] != r.words[0] }.toFloat(),
                if (history.last() in r.words) 1f else 0f,
                if (history.size == 1 && before.trim().length == history.last().length) 1f else 0f,
                model.unigramCostSafe(r.words.first()), model.unigramCostSafe(r.words.last()),
            )
            options.add(Option(r.words, f))
        }
        return options
    }

    private fun TypingModel.unigramCostSafe(word: String) = index(word).let { if (it < 0) 30f else unigramCost(it).toFloat() }
}
