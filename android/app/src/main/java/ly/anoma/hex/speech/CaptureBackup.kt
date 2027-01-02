package ly.anoma.hex.speech

/** Per-take explicit fallback identity. Claim once, never change the user's primary preference.
 * The candidate is the original unresolved language/formatting choice, not a primary model's
 * narrowed language hints. No PCM or transcript is owned/persisted by this state. */
internal class CaptureBackup(candidate:SpeechOptions?,initiallyUsing:Boolean=false,val initialReason:String?=null){
    private enum class Phase { Available,Claimed,Used,Closed }
    private var phase=if(initiallyUsing)Phase.Used else if(candidate!=null)Phase.Available else Phase.Closed
    private var candidate=candidate.takeUnless{initiallyUsing}
    val pending get()=synchronized(this){phase==Phase.Available&&candidate!=null}
    val used get()=synchronized(this){phase==Phase.Used}
    val choice get()=synchronized(this){candidate.takeIf{phase==Phase.Available}}
    @Synchronized fun claim(primary:String):SpeechOptions?{
        val next=candidate?.takeIf{phase==Phase.Available&&it.modelId!=primary}?:return null
        phase=Phase.Claimed;candidate=null;return next
    }
    @Synchronized fun activate():Boolean{
        if(phase!=Phase.Claimed)return false
        phase=Phase.Used;return true
    }
    @Synchronized fun close(){phase=Phase.Closed;candidate=null}
}
