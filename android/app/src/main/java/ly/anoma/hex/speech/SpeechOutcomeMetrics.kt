package ly.anoma.hex.speech

import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.own.TypingStats

/** One bounded, content-free local outcome stream. A session is captured at the original request,
 * never re-acquired later. Only enum names, numeric counts and catalog model/language labels leave it. */
internal class SpeechOutcomeMetrics(
    private val performance: KeyboardStats.Session?,
    private val stats: TypingStats.Consent?,
    val id: Long = KeyboardStats.id(),
    val route: Route,
) {
    enum class Route { Keyboard, Compact, VoiceBar, Floating, Anywhere, Detached, Annotate, Meeting }
    enum class End { Observed, Partial, Unknown, DispatchOnly, Refused, RecoveryRetained, RecoveryRequested,
        RecoveryUnavailable, ReviewCanceled, Canceled, Failed, Empty, VoiceEditDispatched, Protected, Copied, Closed,
        RecordingSaved, RecordingPartial, RecordingDiscarded, RecordingInterrupted, ShareChooser }
    enum class Stage { Request, Decoded, Commit, Review, CaptureStarted, CaptureStopped, SegmentSaved, SharedChooser, Recovery, Pause, Resume, VideoUnavailable }
    private val began = KeyboardStats.now()
    @Volatile private var ended = false
    private var model = "Unknown"
    private var language = ""
    private val privacyRevision=privacyEpoch.get()
    val active: Boolean get() = !ended&&consented
    private val consented: Boolean get() = privacyRevision==privacyEpoch.get()&&(performance != null && performance === KeyboardStats.consent ||
        stats != null && stats === TypingStats.consent)
    @Synchronized fun model(model: String, language: String) {
        this.model = model.ifEmpty { "Unknown" }
        this.language = language
    }
    private fun emit(result: String, details: Map<String, Long>) {
        if (!consented) return
        val runtime = Runtime.getRuntime()
        KeyboardStats.event(performance,"Dictation outcome",model,result,KeyboardStats.now()-began,language,id,
            details + mapOf("route_${route.name}" to 1L,"javaHeapMiB" to (runtime.totalMemory()-runtime.freeMemory())/1048576L),
            statsToken=stats)
    }
    @Synchronized fun stage(stage: Stage, details: Map<String, Long> = emptyMap()) {
        if (!ended) emit("stage ${stage.name}",details)
    }
    @Synchronized fun finish(end: End, details: Map<String, Long> = emptyMap()) {
        if (ended) return
        ended = true
        // A protected transition must retire the measurement without inspecting or recording that field.
        if (end != End.Protected) emit("terminal ${end.name}",details)
    }
    companion object {
        private val privacyEpoch=java.util.concurrent.atomic.AtomicLong()
        fun privacyChanged(){privacyEpoch.incrementAndGet()}
        fun start(route: Route, id: Long = KeyboardStats.id()): SpeechOutcomeMetrics? =
            SpeechOutcomeMetrics(KeyboardStats.consent,TypingStats.consent,id,route).takeIf { it.active }?.also { it.stage(Stage.Request) }
    }
}

/** Fixed bounded whole-word alignment. No text leaves the caller; punctuation/case and word changes
 * are separate, and an over-budget comparison is unknown rather than a made-up replacement count. */
internal object OutcomeWords {
    private const val MAX_WORDS = 400
    const val MAX_CHARS = 4096
    fun count(text: String) = DictationText.wordCount(text).toLong()
    data class Change(val removed: Long, val replaced: Long, val added: Long, val retained: Long, val textChanged: Long) {
        fun fields(prefix: String) = mapOf("${prefix}RemovedWords" to removed,"${prefix}ReplacedWords" to replaced,
            "${prefix}AddedWords" to added,"${prefix}RetainedWords" to retained,"${prefix}TextChanged" to textChanged)
    }
    fun compare(original: String, actual: String): Change? {
        if (original.length > MAX_CHARS || actual.length > MAX_CHARS ||
            DictationText.wordCount(original,MAX_WORDS+1)>MAX_WORDS || DictationText.wordCount(actual,MAX_WORDS+1)>MAX_WORDS) return null
        val a=DictationText.words(original).map{it.text}
        val b=DictationText.words(actual).map{it.text}
        var removed=0L;var replaced=0L;var added=0L
        for(hunk in DictationWordDiff.hunks(a,b)){
            val swap=minOf(hunk.oldCount,hunk.newCount)
            replaced+=swap;removed+=hunk.oldCount-swap;added+=hunk.newCount-swap
        }
        return Change(removed,replaced,added,a.size-removed-replaced,if(original==actual)0L else 1L)
    }
}
