package ly.anoma.hex.own

import ly.anoma.hex.typing.TypingModel
import kotlin.math.exp
import kotlin.math.ln

/** Only the next-word strip uses these scores. A projected first token can
 * stand for many words, so weak evidence must leave room for local context. */
internal object WordBlend {
    class Ranking(val scores: FloatArray, val share: Double, val source: String,
                  val baseline: Ranking? = null, val usesDownload: Boolean = false) {
        fun cost(word: Int, base: Double) = -ln((1 - share) * exp(-base) + share * scores[word])
    }

    // Preserve the published winner. Let local context break a close contest for the
    // last slot, but never reserve it at the expense of a clearly stronger alternative.
    fun alternatives(ordered: List<Pair<Int, Double>>, local: Int?): List<Int> {
        val top = ordered.take(3).map { it.first }
        if (local == null || top.size < 3 || local in top) return top
        val candidate = ordered.firstOrNull { it.first == local } ?: return top
        return if (candidate.second - ordered[2].second < ln(1.5)) top.take(2) + local else top
    }

    fun rank(model: TypingModel, near: FloatArray?, far: FloatArray, local: DraftNetwork.Choice?): Ranking {
        val winner = local?.takeIf { it.best >= .04f && it.best > it.second * 1.2f }
            ?.let { model.index(it.word) } ?: -1
        val peak = far.maxOrNull() ?: 0f
        val weight = when {
            peak <= 0f -> 0f
            near == null -> 1f
            else -> .25f + .45f * (peak / .15f).coerceAtMost(1f)
        }
        val scores = FloatArray(model.words) { i ->
            (near?.get(i) ?: 0f) * (1 - weight) + far[i] * weight
        }
        if (winner >= 0 && local != null) scores[winner] += local.best
        val share = if (weight == 0f) .55 else .55 + .20 * (peak / .15f).coerceAtMost(1f)
        return Ranking(scores, share, if (weight > 0) "LFM2.5 + local" else "Built-in",
            near?.let { Ranking(it, .55, "Built-in") }, usesDownload = weight > 0)
    }
}
