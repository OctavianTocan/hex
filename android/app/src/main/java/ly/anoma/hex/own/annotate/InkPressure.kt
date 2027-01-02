package ly.anoma.hex.own

import android.view.InputDevice
import android.view.MotionEvent
import kotlin.math.pow
import kotlin.math.roundToInt

/** Per-pointer, per-stroke pressure. The selected logical brush remains the
 * reference; the stylus modulates it from a fine 0.45x to a firm 2x line.
 * Finger, mouse and devices lacking a genuine pressure axis use legacy ink. */
internal class InkPressure(private val min:Float,private val max:Float,private val brush:Float) {
    data class Sample(val pressure:Int,val width:Float)
    private var filtered:Float?=null
    private var previousAt=0L
    private var previousRaw=0f
    fun read(raw:Float,at:Long,released:Boolean=false):Sample {
        val next=if(!raw.isFinite()||released&&raw<=min&&filtered!=null)previousRaw else ((raw-min)/(max-min)).coerceIn(0f,1f)
        previousRaw=next
        val prior=filtered
        val alpha=(.28f+(at-previousAt).coerceIn(0L,40L).toFloat()*.012f).coerceAtMost(.76f)
        val smooth=if(prior==null)next else prior+(next-prior)*alpha
        filtered=smooth;previousAt=maxOf(previousAt,at)
        val width=(brush*(.45f+1.55f*smooth.pow(1.25f))).coerceIn(.75f,24f)
        return Sample((next*1000f).roundToInt(),(width*100f).roundToInt()/100f)
    }
    companion object {
        fun forPointer(event:MotionEvent,index:Int,brush:Float):InkPressure? {
            val tool=event.getToolType(index)
            if(tool!=MotionEvent.TOOL_TYPE_STYLUS||!event.getPressure(index).isFinite())return null
            val device=event.device?:return null
            val range=device.getMotionRange(MotionEvent.AXIS_PRESSURE,event.source)
                ?:device.getMotionRange(MotionEvent.AXIS_PRESSURE,InputDevice.SOURCE_STYLUS)?:return null
            if(!eligible(tool,range.min,range.max))return null
            return InkPressure(range.min,range.max,brush)
        }
        fun eligible(tool:Int,min:Float,max:Float)=tool==MotionEvent.TOOL_TYPE_STYLUS&&min.isFinite()&&max.isFinite()&&max-min>=.01f
    }
}
