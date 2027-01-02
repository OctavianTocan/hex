package ly.anoma.hex.own

/** Optional aggregate trace of actual local context candidate construction/ranking.
 * No context, prefix, words, hashes, dictionary IDs or editor identity are retained. */
internal class PhraseProbe {
    enum class Step { ConversationUnavailable, ContextUnavailable, ConversationCandidates, ConversationBelowFloor,
        ConversationGateRejected, ContextKnownToken, ContextUnsupportedToken, ContextRows, ContextRecall,
        ContextGateRejected, ContextCandidates, ContextBelowFloor, ContextRankerUnavailable, ClassicUnavailable,
        ClassicNoCandidate, ClassicGateRejected, Cancelled, CarryAccepted, FirstWordsAccepted, ContextModelAccepted }
    private val counts=LongArray(Step.entries.size)
    private val observed=BooleanArray(Step.entries.size)
    @Synchronized fun note(step:Step,amount:Int=1){observed[step.ordinal]=true;counts[step.ordinal]+=amount.coerceAtLeast(0).toLong()}
    @Synchronized fun snapshot():Map<String,Long> = Step.entries.mapNotNull{step->counts[step.ordinal].takeIf{observed[step.ordinal]}?.let{"phrase_${step.name}" to it}}.toMap()
}
