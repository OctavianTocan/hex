package ly.anoma.hex.keyboard

import ly.anoma.hex.speech.SpeechOutcomeMetrics
import ly.anoma.hex.speech.OutcomeWords

/** Independent of the optional learning tracker. Same verified connection and bounded readback only.
 * Keep just the inserted text and two short anchors in memory, never the surrounding draft. */
internal class DictationOutcomeTracker(private val target: KeyboardTextTarget,private val now:()->Long,
    private val eligible:()->Boolean) {
    companion object { const val WINDOW_MS=20_000L;const val CHECK_MS=1_000L;private const val ANCHOR=32 }
    private data class Take(val event:SpeechOutcomeMetrics,val owner:Any,val text:String,val left:String,val right:String,val at:Long,val reach:Int,
        var last:OutcomeWords.Change?=null,var lastAt:Long=0,var lastAttempt:Long=0,var checks:Long=0,var missed:Long=0,var emptied:Boolean=false,
        var firstChange:Long=-1,var maxChanged:Long=0,var deleteRequestAt:Long=-1,var verifiedUndo:Boolean=false)
    private var take:Take?=null
    val watching get()=take!=null
    /** Call only after exchangeAt returned verified, with its exact new caret. */
    fun inserted(event:SpeechOutcomeMetrics,expected:String,heard:String?,caret:Int,owner:Any?,signed:Boolean) {
        finish(SpeechOutcomeMetrics.End.Partial)
        if(!eligible()||!event.active){event.finish(SpeechOutcomeMetrics.End.Protected);return}
        if(owner==null||owner!==target.connectionToken||caret<0||expected.length>OutcomeWords.MAX_CHARS){
            event.stage(SpeechOutcomeMetrics.Stage.Commit,mapOf("verifiedCommit" to 1L,"committedWords" to OutcomeWords.count(expected)))
            event.finish(SpeechOutcomeMetrics.End.Unknown);return
        }
        val reach=minOf(OutcomeWords.MAX_CHARS,expected.length+ANCHOR+200)
        val view=target.dictationOutcomeWindow(owner,caret,reach)
        if(view==null){event.stage(SpeechOutcomeMetrics.Stage.Commit,mapOf("verifiedCommit" to 1L,"committedWords" to OutcomeWords.count(expected)));event.finish(SpeechOutcomeMetrics.End.Unknown);return}
        val start=caret-expected.length
        val draft=view.text.toString()
        val at=start-view.offset
        val end=view.selectionStart
        val actual=if(at in 0..end&&end<=draft.length)draft.substring(at,end)else null
        if(owner!==target.connectionToken||actual==null||actual!=expected&&actual!=expected.uppercase()){
            event.stage(SpeechOutcomeMetrics.Stage.Commit,mapOf("verifiedCommit" to 1L,"committedWords" to OutcomeWords.count(expected)))
            event.finish(SpeechOutcomeMetrics.End.Unknown);return
        }
        val commit=mapOf("verifiedCommit" to 1L,"committedWords" to OutcomeWords.count(actual),
            "signaturePresent" to if(signed)1L else 0L)
        event.stage(SpeechOutcomeMetrics.Stage.Commit,commit+
            (if(!signed&&heard!=null)OutcomeWords.compare(heard,actual)?.fields("immediate").orEmpty()else emptyMap()))
        // A signature is app-added, not dictated. Do not attribute edits to that combined range.
        if(signed||OutcomeWords.compare(actual,actual)==null){event.finish(SpeechOutcomeMetrics.End.Unknown);return}
        val left=draft.substring(0,at).takeLast(ANCHOR)
        val right=draft.substring(end).take(ANCHOR)
        if((left.isEmpty()&&view.offset!=0)||(right.isEmpty()&&end==draft.length&&
                target.after(1)!="")){event.finish(SpeechOutcomeMetrics.End.Unknown);return}
        val current=Take(event,owner,actual,left,right,now(),reach)
        current.last=OutcomeWords.compare(actual,actual)
        take=current
    }
    /** A reported editor selection, or the periodic deadline check. No read on owner loss, privacy change or after expiry. */
    fun observe(caret:Int,end:Int,explicitDelete:Boolean=false){
        val t=take?:return
        val elapsed=(now()-t.at).coerceAtLeast(0)
        if(!eligible()||!t.event.active){discard();return}
        if(t.owner!==target.connectionToken){finish(SpeechOutcomeMetrics.End.Partial);return}
        if(elapsed>WINDOW_MS){finish(if(t.lastAt>=WINDOW_MS-CHECK_MS&&t.missed==0L)SpeechOutcomeMetrics.End.Observed else SpeechOutcomeMetrics.End.Partial);return}
        if(caret<0||caret!=end){t.missed++;return}
        // Bound even failed read attempts: do not make a synchronous editor call on each fast key.
        if(elapsed<t.lastAttempt+250&&!explicitDelete)return
        t.lastAttempt=elapsed
        val view=target.dictationOutcomeWindow(t.owner,caret,t.reach)
        if(t.owner!==target.connectionToken||!eligible()){discard();return}
        t.checks++
        val value=view?.text?.toString()
        val candidates=if(view==null||value==null) null else locate(value,view.offset==0,
            value.length-view.selectionEnd<t.reach,t.left,t.right)
        if(candidates==null){t.missed++;return}
        if(candidates.isEmpty()&&t.text.isNotEmpty()&&!explicitDelete&&!t.emptied&&
            (t.deleteRequestAt<0||elapsed-t.deleteRequestAt>1500)){
            // A host can clear a sent message. An empty field is not evidence that the user deleted it.
            finish(SpeechOutcomeMetrics.End.Partial);return
        }
        val delta=OutcomeWords.compare(t.text,candidates)
        if(delta==null){t.missed++;return}
        // With neither anchor, replacing the whole visible draft between samples is indistinguishable
        // from the host sending/reusing it. Do not invent a full-word edit when the original has no witness.
        if(t.left.isEmpty()&&t.right.isEmpty()&&candidates.isNotEmpty()&&delta.retained==0L&&
            OutcomeWords.count(t.text)>0L&&delta.removed+delta.replaced>0L){
            t.missed++;finish(SpeechOutcomeMetrics.End.Partial);return
        }
        t.emptied=candidates.isEmpty()
        if(delta.textChanged>0&&t.firstChange<0)t.firstChange=elapsed
        t.maxChanged=maxOf(t.maxChanged,delta.removed+delta.replaced)
        t.last=delta;t.lastAt=elapsed
        if(t.emptied||elapsed>=WINDOW_MS)finish(if(t.missed==0L)SpeechOutcomeMetrics.End.Observed else SpeechOutcomeMetrics.End.Partial)
    }
    /** A delete request is not counted. Only a subsequent actual readback can report removed words. */
    fun deleteRequested(){take?.let{it.deleteRequestAt=(now()-it.at).coerceAtLeast(0)}}
    /** Undo has its own verified exchangeAt readback; not merely an editor dispatch. */
    fun undone(){
        val t=take?:return
        if(!eligible()||!t.event.active){discard();return}
        if(t.owner!==target.connectionToken||now()-t.at>WINDOW_MS){finish(SpeechOutcomeMetrics.End.Partial);return}
        val elapsed=(now()-t.at).coerceAtLeast(0)
        t.last=OutcomeWords.compare(t.text,"");t.lastAt=elapsed;t.emptied=true;t.checks++;t.verifiedUndo=true
        if(t.firstChange<0)t.firstChange=elapsed
        t.maxChanged=maxOf(t.maxChanged,t.last?.removed?:0)
        // The restored displaced text is not part of this dictated span.
        finish(SpeechOutcomeMetrics.End.Observed)
    }
    fun discard(){val t=take;take=null;t?.event?.finish(SpeechOutcomeMetrics.End.Protected)}
    fun finish(end:SpeechOutcomeMetrics.End=SpeechOutcomeMetrics.End.Partial){
        val t=take?:return;take=null
        val observation=t.last
        t.event.finish(if(observation==null)SpeechOutcomeMetrics.End.Unknown else end,
            mapOf("windowMs" to WINDOW_MS,"coverageMs" to t.lastAt,"readbackChecks" to t.checks,"unavailableChecks" to t.missed,
                "firstObservedChangeMs" to t.firstChange,"maxObservedChangedWords" to t.maxChanged,
                "verifiedUndo" to if(t.verifiedUndo)1L else 0L,
                "fullWindow" to if(t.lastAt>=WINDOW_MS-CHECK_MS&&t.missed==0L)1L else 0L,
                "changeBefore2s" to if(t.firstChange in 0..1999)1L else 0L,
                "change2to5s" to if(t.firstChange in 2000..4999)1L else 0L,
                "change5to10s" to if(t.firstChange in 5000..9999)1L else 0L,
                "change10to20s" to if(t.firstChange in 10000..20000)1L else 0L)+observation?.fields("after").orEmpty())
    }
    /** Unique anchors only. A short ambiguous anchor or a shortened host window is unknown, not a heuristic match. */
    private fun locate(value:String,startEdge:Boolean,endEdge:Boolean,left:String,right:String):String? {
        fun match(anchor:String,from:Int=0):Int? {
            val first=value.indexOf(anchor,from)
            return first.takeIf{it>=0&&value.indexOf(anchor,first+1)<0}
        }
        val start=if(left.isEmpty()){if(startEdge)0 else return null}else (match(left)?:return null)+left.length
        val end=if(right.isEmpty()){if(endEdge)value.length else return null}else match(right,start)?:return null
        return value.substring(start,end).takeIf{it.length<=OutcomeWords.MAX_CHARS}
    }
}
