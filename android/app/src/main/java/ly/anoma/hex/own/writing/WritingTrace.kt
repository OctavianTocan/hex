package ly.anoma.hex.own

import ly.anoma.hex.keyboard.HexKeyboard

/** An ephemeral, local writing attempt. Only fixed labels, counts and timings leave this object;
 * neither the draft, a replacement, an editor ID nor the user's prompt is measured. */
internal class WritingTrace private constructor(
    private val session: KeyboardStats.Session, val trigger: Trigger, val entered: Long,
    private val id: Long = KeyboardStats.id()
) {
    enum class Trigger { Live, ManualReview, ManualModel }
    enum class Cancel { NewRequest, NewEdit, SurfaceHidden, FieldEnded, ReviewClosed, Other }
    enum class Phase { Queued, Nano, Load, Prefill, Decode, Complete }
    @Volatile var canceled: Cancel? = null
        private set
    @Synchronized fun cancel(reason: Cancel) { if (canceled == null) canceled = reason }
    fun elapsed() = (KeyboardStats.now() - entered).coerceAtLeast(0)
    fun event(result: String, details: Map<String,Long> = emptyMap(), model: String = "review", ms:Long=elapsed()) {
        if (session === KeyboardStats.consent) KeyboardStats.event(session,"Grammar lineage",model,result,ms,id=id,
            details=details + ("trigger_${trigger.name}" to 1L))
    }
    companion object {
        fun begin(ime: HexKeyboard, trigger: Trigger, details: Map<String,Long> = emptyMap()): WritingTrace? {
            val session=KeyboardStats.consent?.takeIf{ime.engine.grammarAllowed&&ime.engine.measureField()}?:return null
            return WritingTrace(session,trigger,KeyboardStats.now()).also{it.event("request",details)}
        }
    }
}
