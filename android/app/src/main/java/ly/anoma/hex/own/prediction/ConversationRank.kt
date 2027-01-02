package ly.anoma.hex.own

import java.nio.ByteBuffer
import ly.anoma.hex.typing.TypingModel
import kotlin.math.exp

/** Shallow decision trees fitted to candidate outcomes. The model never reads the editor. */
internal class ConversationRank(table: ByteBuffer, weights: ByteBuffer, private val model: TypingModel) {
    private val source = Conversation(table, model)
    private val ranker = PhraseForest(weights)
    private val normal = ranker.normal

    fun alternatives(context: String, typed: String, limit: Int): List<Conversation.Option> {
        val token = typed.lowercase().replace('’', '\'')
        if (token.isNotEmpty() && (model.index(token) >= 0 || model.known(token))) return emptyList()
        return source.options(context.takeLast(280), typed, minOf(3, limit))
    }

    fun suggest(gate: PhraseGate, context: String, typed: String, limit: Int, threshold: Int,
                swears: Boolean, candidates: List<Conversation.Option> = alternatives(context, typed, limit),current:()->Boolean={true},probe:PhraseProbe?=null): String? {
        val token = typed.lowercase().replace('’', '\'')
        val minimum = when (threshold) { 0 -> normal * .72; 1 -> normal.toDouble(); else -> normal + 170.0 }
        var best = 0.0
        var offer: String? = null
        for (c in candidates) {
            if(!current()){probe?.note(PhraseProbe.Step.Cancelled);return null}
            val probability = ranker.probability(c.features)
            val length = c.features[4].toInt()
            if (probability * minOf(1000, 720 + 40 * length) < minimum) {probe?.note(PhraseProbe.Step.ConversationBelowFloor);continue}
            val saving = probability * (length - 1)
            if (saving <= best) continue
            val full = gate.validate(context, c.words, swears) ?: run{probe?.note(PhraseProbe.Step.ConversationGateRejected);null} ?: continue
            if (full.length - typed.length != length || !full.replace('’', '\'').startsWith(token, true)) continue
            best = saving
            offer = full.drop(typed.length)
        }
        return offer
    }
}

internal class PhraseForest(weights: ByteBuffer) {
    val normal = weights.int
    private val bias = weights.float
    private class Tree(data: ByteBuffer) {
        private val nodes = IntArray(data.int * 4) { data.int }
        fun score(features: FloatArray): Float {
            var i = 0
            while (nodes[i] >= 0) {
                val left = features[nodes[i]] <= Float.fromBits(nodes[i + 1])
                i = 4 * nodes[i + if (left) 2 else 3]
            }
            return Float.fromBits(nodes[i + 1])
        }
    }
    private val trees = Array(weights.int) { Tree(weights) }

    fun probability(features: FloatArray): Double {
        var logit = bias
        for (tree in trees) logit += tree.score(features)
        return 1.0 / (1.0 + exp(-logit.toDouble()))
    }
}
