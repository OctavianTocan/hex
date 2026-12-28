package ly.anoma.hex.own

import ly.anoma.hex.typing.TypingModel
import java.util.Locale
import kotlin.math.exp

/** Translate token probabilities to dictionary scores, using the same weights on either
 * side of the process boundary. Phrase decoding only consumes the top two scores. */
internal class WordProjection private constructor(
    private val small: IntArray, private val large: IntArray,
    private val smallPart: FloatArray, private val largePart: FloatArray
) {
    private fun score(i: Int, chances: FloatArray): Float {
        val a = small[i]
        val b = large[i]
        return (if (a in chances.indices) chances[a] * smallPart[i] else 0f) +
            if (b != a && b in chances.indices) chances[b] * largePart[i] else 0f
    }

    fun all(chances: FloatArray) = FloatArray(small.size) { score(it, chances) }

    /** Preserve vocabulary order on ties. Integer bits keep the scores lossless in the reply. */
    fun pair(chances: FloatArray): IntArray {
        var winner = -1
        var first = 0f
        var second = 0f
        for (i in small.indices) {
            val p = score(i, chances)
            if (p > first) {
                second = first
                first = p
                winner = i
            } else if (p > second) second = p
        }
        return intArrayOf(winner, first.toRawBits(), second.toRawBits())
    }

    companion object {
        fun build(model: TypingModel, starts: (List<String>) -> IntArray?): WordProjection? {
            val words = List(model.words, model::text)
            val small = starts(words) ?: return null
            val large = starts(words.map { word -> word.replaceFirstChar { it.titlecase(Locale.ROOT) } }) ?: return null
            if (small.size != words.size || large.size != words.size) return null
            fun parts(tokens: IntArray): FloatArray {
                val whole = HashMap<Int, Double>()
                for (i in tokens.indices) whole.merge(tokens[i], exp(-model.unigramCost(i)), Double::plus)
                return FloatArray(tokens.size) { (exp(-model.unigramCost(it)) / whole.getValue(tokens[it])).toFloat() }
            }
            return WordProjection(small, large, parts(small), parts(large))
        }
    }
}
