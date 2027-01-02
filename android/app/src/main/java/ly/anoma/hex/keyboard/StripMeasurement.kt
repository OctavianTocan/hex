package ly.anoma.hex.keyboard

import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.own.NextWordTrace
import ly.anoma.hex.own.PredictionSettings

/** A strip publication is not proof of a displayed frame. A backspace is not
 * proof that the word was wrong. Keep both observations literal. */
internal class StripMeasurement(val trace:NextWordTrace,val source:String,val slotCount:Int,val generation:Int) {
    val session get()=trace.session
    val revision get()=trace.revision
    val settings get()=trace.settings
    val id get()=trace.id
    private var drawn=0
    fun event(result:String,details:Map<String,Long> = emptyMap())=trace.strip(source,result,details)
    fun pendingDraw(position:Int)=position in 1..3&&(drawn and (1 shl(position-1)))==0&&trace.live()
    fun drawn(position:Int){
        if(!pendingDraw(position))return
        val first=drawn==0;drawn=drawn or (1 shl(position-1))
        event(if(first)"first actual draw" else "slot drawn",mapOf("slot" to position.toLong(),"publication" to generation.toLong(),"drawnSlots" to Integer.bitCount(drawn).toLong(),"offeredSlots" to slotCount.toLong()))
    }
    fun pick(position:Int,confirmed:Boolean){
        val details=mapOf("slot" to position.toLong(),"publication" to generation.toLong(),"actualDraw" to if(position in 1..3&&(drawn and (1 shl(position-1)))!=0)1L else 0L)
        event(if(confirmed)"picked slot $position" else "unconfirmed",details)
        trace.finish(source,if(confirmed)"terminal picked" else "terminal unconfirmed",details)
    }
}

/** A revision can publish a replacement source without starting a second offer. */
internal class StripOffers {
    var current:StripMeasurement?=null;private set
    private var pending:NextWordTrace?=null
    private var selecting:NextWordTrace?=null
    fun request(session:KeyboardStats.Session,edits:Int,predictionSettings:()->PredictionSettings):NextWordTrace {
        pending?.takeIf{it.revision==edits&&it.session===session&&it.live()}?.let{return it}
        retire("terminal replaced")
        return NextWordTrace(session,edits,predictionSettings()).also{pending=it;it.stage("local","request")}
    }
    fun publish(request:NextWordTrace,source:String,slots:Int,changed:Boolean):StripMeasurement {
        val same=current?.takeIf{it.trace===request}
        if(same!=null&&same.source==source&&!changed)return same
        return StripMeasurement(request,source,slots,(same?.generation?:0)+1).also{
            current=it;it.event(if(same==null)"offered" else "updated",mapOf("publication" to it.generation.toLong(),"offeredSlots" to slots.toLong()))
        }
    }
    fun beginPick(measure:StripMeasurement?){selecting=measure?.trace}
    fun endPick(measure:StripMeasurement?,position:Int,confirmed:Boolean){
        measure?.pick(position,confirmed);if(pending===selecting){pending=null;current=null};selecting=null
    }
    fun retire(reason:String){val old=pending;val source=current?.source?:"not offered";pending=null;current=null;if(old!==selecting)old?.finish(source,reason)}
    fun discard(){pending?.discard();selecting?.discard();pending=null;current=null;selecting=null}
}
