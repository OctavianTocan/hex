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
                TypingWord.Ranked(slot,choice.cost+source.penalty,alternative = true,protectedChoice=source.word.decoder.personal?.owns(slot.text)==true)
            }
        }
        return merge(typed,candidates + added)
    }

    /** Existing leading chips are supplied separately by the actual painted strip.
     * This is the ranked pool of the same words, ordered and deduplicated across languages. */
    fun expanded(limit:Int=24):List<Suggestion>{
        val firstFix=candidates.firstOrNull{!it.reserveOnly&&it.slot.kind==Suggestion.Kind.Fix}?.slot
        val ordered=listOfNotNull(typed,firstFix)+candidates.filterNot{it.reserveOnly}.sortedBy{it.cost}.map{
            if(it.slot.kind==Suggestion.Kind.Fix&&it.slot!=firstFix)it.slot.copy(kind=Suggestion.Kind.Word)else it.slot
        }
        return ordered.distinctBy{TypingWord.lookup(it.text.lowercase())}.take(limit.coerceIn(1,24))
    }
    companion object {
        const val OTHER = 3.0
        private const val MAX_PENALTY = 6.0

        fun prepare(word: TypingWord, autocorrect: Boolean, nearWords: Boolean,
                    carried: String? = null, packTrace: ((String,Map<String,Long>)->Unit)? = null,
                    nextCarried:List<String> = emptyList(),keepPrefix:Boolean=false,expanded:Boolean=false,
                    allowFix: (TypingWord,String) -> Boolean): JointStrip {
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
                source.word.rankedStrip(autocorrect,nearWords,carried,packTrace?.let{report->{counts->report(source.word.decoder.model.language,counts)}},
                    nextCarried,keepPrefix,expanded) { allowFix(source.word,it) }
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
            val limit = if (typed == null) Suggestion.SLOTS else Suggestion.SLOTS - 1
            val best = ArrayList<TypingWord.Ranked>(limit)
            val keys = ArrayList<String>(limit)
            var firstFix: Suggestion? = null
            for (entry in entries) {
                if(entry.reserveOnly)continue
                // The fix actually chosen by Space remains the first fix in encounter order,
                // regardless of the visible shortlist's ranking.
                if (firstFix == null && entry.slot.kind == Suggestion.Kind.Fix) firstFix = entry.slot
                if (best.size == limit && entry.cost.compareTo(best.last().cost) >= 0) continue
                val key = TypingWord.lookup(entry.slot.text.lowercase())
                val duplicate = keys.indexOf(key)
                if (duplicate >= 0) {
                    if (best[duplicate].cost.compareTo(entry.cost) <= 0) continue
                    best.removeAt(duplicate); keys.removeAt(duplicate)
                }
                var at = 0
                while (at < best.size && best[at].cost.compareTo(entry.cost) <= 0) at++
                if (best.size == limit) { best.removeAt(limit - 1); keys.removeAt(limit - 1) }
                best.add(at, entry); keys.add(at, key)
            }
            val result = ArrayList<Suggestion>(Suggestion.SLOTS)
            for (one in best) result.add(one.slot)
            val fixed = firstFix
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
            preserveContinuation(result,entries,limit)
            if (typed != null) result.add(0, typed)
            return result
        }

        /** Preserve one actually offered prediction continuing the letters, or one real
         * prefix match if correction alternatives otherwise crowd them all out. Only use
         * an ordinary spare word slot. Never replace the actual Space fix, a personal
         * or pack option, or the literal typed word. The first two candidates are the
         * ones that also survive the immediate display's literal reservation. */
        private fun preserveContinuation(result:MutableList<Suggestion>,entries:List<TypingWord.Ranked>,limit:Int){
            val candidates=entries.filter{it.completion&&it.slot.kind==Suggestion.Kind.Word}
            if(candidates.isEmpty())return
            fun same(a:Suggestion,b:Suggestion)=TypingWord.lookup(a.text).equals(TypingWord.lookup(b.text),true)
            fun match(slot:Suggestion,entry:TypingWord.Ranked)=same(slot,entry.slot)
            val carried=candidates.filter{it.carryRank!=Int.MAX_VALUE}
                .minWithOrNull(compareBy<TypingWord.Ranked>{it.carryRank}.thenBy{it.cost})
            val wanted=carried?:candidates.minByOrNull{it.cost}?:return
            val visible=minOf(2,limit)
            val earlier=result.take(visible)
            val hasWanted=if(carried!=null)earlier.any{s->candidates.any{it.carryRank!=Int.MAX_VALUE&&match(s,it)}}else
                earlier.any{s->candidates.any{match(s,it)}}
            if(hasWanted)return
            if(result.size<visible){result.add(wanted.slot);return}
            val at=(minOf(visible,result.size)-1 downTo 0).firstOrNull{i->
                val slot=result[i]
                slot.kind==Suggestion.Kind.Word&&!slot.pack&&entries.none{it.protectedChoice&&match(slot,it)}
            }?:return
            val existing=result.indexOfFirst{match(it,wanted)}
            if(existing>=0){val prior=result[at];result[at]=result[existing];result[existing]=prior}
            else result[at]=wanted.slot
        }
    }
}
