package ly.anoma.hex.own

/** Same random local episode from editor context acquisition through both rankers
 * and the actual strip. Never contains editor text, a word, keycode, app or account.
 * Stage events from a canceled request keep their literal cause; the strip has
 * a separate, once-only terminal (chosen, replaced, hidden, etc.). */
internal class NextWordTrace(val session:KeyboardStats.Session,val revision:Int,val settings:PredictionSettings,
                             val id:Long=KeyboardStats.id(),val started:Long=KeyboardStats.now()) {
    @Volatile private var canceled=false
    private var finished=false
    fun live() = !canceled&&session===KeyboardStats.consent
    fun elapsed()=(KeyboardStats.now()-started).coerceAtLeast(0)
    fun stage(model:String,result:String,language:String="",ms:Long=-1,details:Map<String,Long> = emptyMap()){
        if(live())KeyboardStats.event(session,"Next word",model,result,ms,language,id,details,settings)
    }
    fun strip(source:String,result:String,details:Map<String,Long> = emptyMap()){
        if(live())KeyboardStats.event(session,"Next-word strip",source,result,elapsed(),id=id,details=details,settings=settings)
    }
    @Synchronized fun finish(source:String,reason:String,details:Map<String,Long> = emptyMap()){
        if(finished)return;finished=true;strip(source,reason,details)
    }
    fun discard(){canceled=true}
}
