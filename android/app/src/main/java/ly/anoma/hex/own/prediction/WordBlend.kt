package ly.anoma.hex.own

import ly.anoma.hex.typing.TypingModel
import kotlin.math.exp
import kotlin.math.ln

/** Only the next-word strip uses these scores. Projected first tokens can represent
 * many words. Require a clear winner before letting them displace local context. */
internal object WordBlend {
    class Ranking(val scores: FloatArray, val share: Double, val source: String,
                  val baseline: Ranking? = null, val usesDownload: Boolean = false) {
        fun cost(word: Int, base: Double) = -ln((1 - share) * exp(-base) + share * scores[word])
    }

    private const val MINIMUM = .04f
    private const val MARGIN = 1.2f

    fun rank(model: TypingModel, near: FloatArray?, far: FloatArray, local: DraftNetwork.Choice?): Ranking {
        val baseline = near?.let { Ranking(it, .55, "Built-in") }
        var first = -1
        var peak = 0f
        var second = 0f
        for (i in far.indices) {
            val score = far[i]
            if (score > peak) {
                second = peak
                peak = score
                first = i
            } else if (score > second) second = score
        }
        val localWinner = local?.takeIf { it.best >= MINIMUM && it.best > it.second * MARGIN }
            ?.let { model.index(it.word) } ?: -1
        val clear = peak >= MINIMUM && peak > second * MARGIN
        val nearPeak = if (clear) near?.maxOrNull() ?: 0f else 0f
        val supported = clear && (near == null || first == localWinner ||
            near[first] == nearPeak || peak > nearPeak * MARGIN)
        if (!supported) return baseline ?: Ranking(FloatArray(model.words), 0.0, "Built-in")

        val strength = (peak / .15f).coerceAtMost(1f)
        val weight = if (near == null) 1f else .25f + .45f * strength
        val scores = FloatArray(model.words) { i ->
            (near?.get(i) ?: 0f) * (1 - weight) + far[i] * weight
        }
        if (first == localWinner && local != null) scores[first] += local.best
        val source = if (near != null || first == localWinner) "LFM2.5 + local" else "LFM2.5"
        return Ranking(scores, .55 + .20 * strength, source, baseline, usesDownload = true)
    }
}
