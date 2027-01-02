package ly.anoma.hex.speech

import ly.anoma.hex.own.KeyboardStats

/** Per-original-eligible keyboard take, never a permission to insert or persist content.
 * Export only fixed stage names and bounded aggregate timings/counters; no words/audio/editor. */
internal class SpeechMeasurement(private val session:KeyboardStats.Session?,val id:Long=KeyboardStats.id(), val outcome:SpeechOutcomeMetrics?=null, private val keyboard:Boolean=true) {
    enum class Stop { Unspecified, ExplicitFinish, SpeechEnd, AudioReadEnded, AudioReadError, Limit, Muted, ModelUnavailable, PermissionDenied, CaptureFailure, Canceled, ServiceInterrupted }
    enum class Work { PreviewQueued, PreviewStarted, PreviewComputeMs, PreviewObsolete, PreviewEmpty, PreviewFailed, PrefixSettled, ExactPreviewPrepared, ExactPreviewReused, FinalFullDecode, FinalTailDecode, FinalTailRejected }
    private val work=LongArray(Work.entries.size)
    @Synchronized fun note(step:Work,amount:Long=1){work[step.ordinal]+=amount.coerceAtLeast(0)}
    private val began=System.nanoTime()
    private var ended=false
    private var outcomeStopped=false
    @Volatile var stop=Stop.Unspecified
        private set
    @Synchronized fun stopped(reason:Stop){if(stop==Stop.Unspecified)stop=reason}
    fun memoryConsent()=session.takeIf{keyboard&&it===KeyboardStats.consent}
    fun event(result:String,details:Map<String,Long> = emptyMap()){
        if(keyboard&&session!=null&&session===KeyboardStats.consent)KeyboardStats.event(session,"Dictation lineage","Keyboard",result,
            (System.nanoTime()-began)/1_000_000L,id=id,details=details)
    }
    @Synchronized fun outcomeStop(details:Map<String,Long> = emptyMap()){
        if(outcomeStopped)return
        outcomeStopped=true
        outcome?.stage(SpeechOutcomeMetrics.Stage.CaptureStopped,details+("stop_${stop.name}" to 1L))
    }
    @Synchronized fun terminal(result:String,details:Map<String,Long> = emptyMap()){
        if(ended)return;ended=true
        outcomeStop(details)
        when(result){
            "failed"->outcome?.finish(SpeechOutcomeMetrics.End.Failed)
            "no speech"->outcome?.finish(SpeechOutcomeMetrics.End.Empty)
            "canceled","canceled pending decode"->outcome?.finish(SpeechOutcomeMetrics.End.Canceled)
            "service interrupted"->outcome?.finish(SpeechOutcomeMetrics.End.RecordingInterrupted)
        }
        event("capture terminal $result",details+("stop_${stop.name}" to 1L)+Work.entries.associate{"work_${it.name}" to work[it.ordinal]})
    }
}
