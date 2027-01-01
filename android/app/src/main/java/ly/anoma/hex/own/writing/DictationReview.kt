package ly.anoma.hex.own

import android.content.Context
import android.os.Handler
import android.view.inputmethod.InputConnection
import ly.anoma.hex.speech.SpeechOptions

/** The raw and formatted transcript stay in memory. An incomplete chain never becomes an insertable candidate. */
internal class DictationReview(private val context:Context,private val main:Handler,private val changed:()->Unit){
    enum class State { Waiting,Working,Ready,Failed,Stopped }
    class Take(val original:String,val raw:String,val options:SpeechOptions,val app:String?,val owner:Int,val connection:InputConnection?,val plan:DictationPlan,val anywhere:Boolean=false){
        val steps=plan.active
        var state=State.Waiting;internal set
        var at=0;internal set
        var result:String?=null;internal set
        var revision=-1
        var start=-1
        var end=-1
    }
    var current:Take?=null;private set
    private var turn:Int?=null
    private val timeout=Runnable{current?.takeIf{it.state==State.Working}?.let{finish(it,State.Stopped)}}
    fun offer(take:Take):Boolean{if(current!=null)return false;current=take;return true}
    fun begin(take:Take){
        if(current!==take||take.state!=State.Waiting)return
        take.state=State.Working;main.postDelayed(timeout,take.plan.deadline*1000L)
        next(take,take.original)
    }
    private fun next(take:Take,text:String){
        if(current!==take||take.state!=State.Working)return
        if(take.at==take.steps.size){take.result=text;finish(take,State.Ready);return}
        if(text.length>Rewriter.LONGEST){finish(take,State.Failed);return}
        val step=take.steps[take.at];changed();var answer=""
        // Rewriter only opens a verified already-downloaded GGUF model or the already-ready on-device AICore writer.
        // A named model must exist and never silently falls back. No nearby app context, clipboard or typed history is sent.
        turn=Rewriter.start(context.applicationContext,step.prompt,text,longer=1.8f,preferredWriter=take.plan.writer,
            tell={answer=it}){end->main.post{
                if(current!==take||take.state!=State.Working)return@post
                turn=null
                if(end!=Rewriter.End.Done||answer.isBlank()||answer.length>Rewriter.LONGEST){finish(take,if(end==Rewriter.End.Stopped)State.Stopped else State.Failed)}
                else {take.at++;next(take,answer)}
            }}
    }
    private fun finish(take:Take,state:State){
        if(current!==take)return
        main.removeCallbacks(timeout);take.state=state
        turn?.let(Rewriter::cancelIfCurrent);turn=null
        if(state!=State.Ready)take.result=null
        changed()
    }
    fun stop(){current?.takeIf{it.state==State.Working||it.state==State.Waiting}?.let{finish(it,State.Stopped)}}
    fun retire():Take?{
        val take=current?:return null;current=null;main.removeCallbacks(timeout)
        turn?.let(Rewriter::cancelIfCurrent);turn=null;take.result=null
        return take
    }
}
