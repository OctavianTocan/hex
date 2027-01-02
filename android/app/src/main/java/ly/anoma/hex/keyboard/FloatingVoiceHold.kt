package ly.anoma.hex.keyboard

import ly.anoma.hex.own.FloatingStartGesture
import kotlin.math.hypot

/** A deliberate opt-in mic stream. Early drag is movement, a still hold can
 * start one ordinary dictation, and only its own release chooses finish/cancel.
 * Nothing in this pure classifier can open or stop the microphone. */
internal class FloatingVoiceHold {
    enum class State { Idle, Pending, Moving, Starting, Recording, Rejected }
    enum class Release { Tap, Move, Finish, Cancel, None }
    var state=State.Idle;private set
    var style=FloatingStartGesture.Move;private set
    var armed=false;private set
    var direction=-1;private set
    private var x0=0f;private var y0=0f;private var began=0L;private var pointer=-1
    val inFlight get()=state==State.Starting||state==State.Recording
    val active get()=state!=State.Idle
    fun down(mode:FloatingStartGesture,x:Float,y:Float,at:Long,id:Int,cancelDirection:Int){
        clear();if(mode==FloatingStartGesture.Move||!x.isFinite()||!y.isFinite()||id<0)return
        style=mode;x0=x;y0=y;began=at;pointer=id;direction=if(cancelDirection>0)1 else -1;state=State.Pending
    }
    fun due(at:Long,wait:Long):Boolean {
        if(state!=State.Pending||at<began||at-began<wait)return false
        state=State.Starting;return true
    }
    fun motion(x:Float,y:Float,at:Long,id:Int,wait:Long,slop:Int,cancelDistance:Int,allowStart:Boolean=true):Boolean {
        if(!active)return false
        if(id!=pointer||at<began||!x.isFinite()||!y.isFinite()){clear();return false}
        if(state==State.Pending&&at-began<wait&&hypot(x-x0,y-y0)>slop.coerceAtLeast(1)){state=State.Moving;return false}
        if(state==State.Recording)armed=style==FloatingStartGesture.SlideCancel&&(x-x0)*direction>=cancelDistance.coerceAtLeast(1)
        return allowStart&&due(at,wait)
    }
    fun started(accepted:Boolean){if(state==State.Starting)state=if(accepted)State.Recording else State.Rejected}
    fun release(at:Long,id:Int,wait:Long):Release {
        val result=if(id!=pointer||at<began)Release.None else when(state){
            State.Pending->if(at-began<wait)Release.Tap else Release.None
            State.Moving->Release.Move
            State.Recording->if(armed)Release.Cancel else Release.Finish
            else->Release.None
        }
        clear();return result
    }
    fun clear(){state=State.Idle;armed=false;pointer=-1;style=FloatingStartGesture.Move}
}
