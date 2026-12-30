package ly.anoma.hex.typing

/** One snapshot per pass. The editor decides which fix Space is allowed to
 * make. Ranking and the additional spelling search never authorize a fix. */
internal class JointStrip private constructor(
    private val typed: Suggestion?,
    private val candidates: List<TypingWord.Ranked>,
    private val sources: List<Source>,
    val requests: List<SpellingChoices.Request>
) {
    private class Source(val word: TypingWord, val penalty: Double)

    /** No second language-model or context lookup when the worker replies.
     * Only recheck output restrictions and apply display casing to new words. */
    fun rank(extra: Map<TypingModel,List<SpellingChoices.Choice>> = emptyMap()): List<Suggestion> {
        val added = if (extra.isEmpty()) emptyList() else sources.flatMap { source ->
            val model = source.word.decoder.model
            val limit = requests.firstOrNull { it.model === model }?.limit ?: return@flatMap emptyList()
            extra[model].orEmpty().filter { it.cost <= limit }.take(3).mapNotNull { choice ->
                val slot = source.word.spellingSlot(choice.text) ?: return@mapNotNull null
                TypingWord.Ranked(slot,choice.cost+source.penalty,alternative = true)
            }
        }
        return merge(typed,candidates + added)
    }

    companion object {
        const val OTHER = 3.0
        private const val MAX_PENALTY = 6.0

        fun prepare(word: TypingWord, autocorrect: Boolean, nearWords: Boolean,
                    carried: String? = null, allowFix: (TypingWord,String) -> Boolean): JointStrip {
            val twin = word.twin?.takeIf { it.token == word.token }
            val both = listOfNotNull(word,twin)
            val costs = if (twin == null) listOf(0.0) else listOf(
                word.fit(unfinished = true,near = nearWords),
                twin.fit(unfinished = true,near = nearWords) + OTHER)
            val best = costs.minOrNull() ?: 0.0
            val sources = both.mapIndexed { i,one ->
                // A damaged ending often has no exact match in either model.
                // Preserve the current language preference when neither has a score.
                val penalty = when {
                    !best.isFinite() -> if (i == 0) 0.0 else OTHER
                    !costs[i].isFinite() -> MAX_PENALTY
                    else -> (costs[i]-best).coerceIn(0.0,MAX_PENALTY)
                }
                Source(one,penalty)
            }
            val ranked = sources.flatMap { source ->
                source.word.rankedStrip(autocorrect,nearWords,carried) { allowFix(source.word,it) }
                    .map { it.copy(cost = it.cost+source.penalty) }
            }
            val literal = ranked.firstOrNull { it.slot.kind == Suggestion.Kind.Typed }?.slot
            val alternatives = ranked.filter { it.slot.kind != Suggestion.Kind.Typed }
            val requests = if (nearWords && alternatives.none { it.slot.kind == Suggestion.Kind.Fix })
                requests(both) else emptyList()
            return JointStrip(literal,alternatives,sources,requests)
        }

        private fun requests(both: List<TypingWord>): List<SpellingChoices.Request> {
            var limit = Double.POSITIVE_INFINITY
            for (one in both) limit = minOf(limit,one.spellingLimit() ?: return emptyList())
            return both.map { it.spellingRequest(limit) }
        }

        /** Pure merge shared by live words and the word under the caret. */
        fun merge(typed: Suggestion?, entries: List<TypingWord.Ranked>): List<Suggestion> {
            val fixed = entries.firstOrNull { it.slot.kind == Suggestion.Kind.Fix }?.slot
            val ordered = entries.sortedBy { it.cost }.distinctBy { TypingWord.lookup(it.slot.text.lowercase()) }
            val result = ordered.take(if (typed == null) Suggestion.SLOTS else Suggestion.SLOTS-1)
                .map { it.slot }.toMutableList()
            if (fixed != null && result.isNotEmpty()) {
                val same = result.indexOfFirst { TypingWord.lookup(it.text).equals(TypingWord.lookup(fixed.text),true) }
                result[if (same >= 0) same else result.lastIndex] = fixed
                // A real completion can lead while the word is unfinished.
                // Among corrections, put the one Space will use in the center.
                if (typed != null && result.none { it.text.length > typed.text.length && it.text.startsWith(typed.text,true) }) {
                    result.remove(fixed)
                    result.add(0,fixed)
                }
            }
            return listOfNotNull(typed)+result
        }
    }
}
