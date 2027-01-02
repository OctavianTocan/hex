package ly.anoma.hex.own

import kotlin.math.abs

/** The deliberate pen target, never the timer, Stop or draggable body.
 * One original pointer may tap to toggle, or hold to arm until release.
 * This state owns neither another window's touches nor any recorder. */
internal class MomentaryPen(private val slop:Float,private val holdMs:Long){
    private enum class Phase { Idle, Pressed, Armed, Canceled }
    enum class Release { Ignore, Tap, PutAway }
    private var phase=Phase.Idle
    private var pointer=-1
    private var startAt=0L
    private var x=0f
    private var y=0f
    val armed get()=phase==Phase.Armed
    val pressed get()=phase==Phase.Pressed
    val owned get()=pointer>=0
    fun down(id:Int,px:Float,py:Float,at:Long,allowed:Boolean):Boolean{
        if(owned||!allowed||id<0||!px.isFinite()||!py.isFinite())return false
        pointer=id;x=px;y=py;startAt=at;phase=Phase.Pressed
        return true
    }
    fun moved(id:Int,px:Float,py:Float):Boolean{
        if(id!=pointer||!owned)return false
        if(phase==Phase.Pressed&&(!px.isFinite()||!py.isFinite()||abs(px-x)>slop||abs(py-y)>slop))phase=Phase.Canceled
        return armed
    }
    fun hold(at:Long,allowed:Boolean):Boolean{
        if(phase!=Phase.Pressed||at-startAt<holdMs)return false
        if(!allowed){phase=Phase.Canceled;return false}
        phase=Phase.Armed;return true
    }
    fun up(id:Int,px:Float,py:Float,inside:Boolean,allowed:Boolean):Release{
        if(!owned||id!=pointer)return Release.Ignore
        moved(id,px,py)
        val result=when{
            armed->Release.PutAway
            pressed&&inside&&allowed->Release.Tap
            else->Release.Ignore
        }
        reset();return result
    }
    /** Returns true exactly when a temporary pen needs retirement. */
    fun reset():Boolean{
        val retract=armed
        phase=Phase.Idle;pointer=-1;startAt=0L
        return retract
    }
    fun owner(id:Int)=owned&&id==pointer
}
