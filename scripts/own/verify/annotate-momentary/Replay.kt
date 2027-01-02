package ly.anoma.hex.verify

import ly.anoma.hex.own.MomentaryPen
import ly.anoma.hex.own.CaptionLifetime
import ly.anoma.hex.own.InkPressure
import kotlin.math.abs

/** Actual compiled production gesture/lifetime/pressure state. Synthetic clock
 * and pointers, no OS window, microphone, projection or physical stylus. */
object AnnotateMomentaryReplay {
    @JvmStatic fun main(args:Array<String>){
        var checks=0
        fun witness(value:Boolean){check(value);checks++}
        val waits=listOf(300L,500L,700L)
        for(wait in waits)for(slop in listOf(4f,8f,16f))for(id in listOf(0,3,17)){
            val g=MomentaryPen(slop,wait)
            witness(!g.down(id,0f,0f,100,false)&&!g.down(-1,0f,0f,100,true))
            witness(g.down(id,100f,200f,100,true)&&g.pressed&&!g.armed)
            witness(!g.down(id+1,100f,200f,101,true)&&!g.owner(id+1))
            witness(!g.hold(100+wait-1,true)&&g.pressed&&!g.moved(id+1,500f,600f))
            witness(g.up(id+1,100f,200f,true,true)==MomentaryPen.Release.Ignore&&g.owned)
            witness(g.up(id,100f+slop,200f,true,true)==MomentaryPen.Release.Tap&&!g.owned)
            witness(g.up(id,100f,200f,true,true)==MomentaryPen.Release.Ignore)
            witness(g.down(id,100f,200f,100,true))
            witness(!g.moved(id,100f+slop+1,200f)&&!g.pressed&&!g.hold(100+wait,true))
            witness(g.up(id,100f,200f,true,true)==MomentaryPen.Release.Ignore&&!g.owned)
            witness(g.down(id,100f,200f,100,true)&&g.hold(100+wait,true)&&g.armed)
            witness(!g.hold(100+wait+1,true))
            witness(g.moved(id,300f,600f)&&!g.moved(id+1,300f,600f))
            witness(g.up(id+1,300f,600f,false,false)==MomentaryPen.Release.Ignore&&g.armed)
            witness(g.up(id,300f,600f,false,true)==MomentaryPen.Release.PutAway&&!g.owned&&!g.armed)
            witness(!g.reset()&&!g.hold(100+wait+100,true))
            witness(g.down(id,100f,200f,100,true)&&g.hold(100+wait,true))
            witness(g.reset()&&!g.reset()&&!g.owner(id)&&!g.armed)
            witness(g.up(id,100f,200f,true,true)==MomentaryPen.Release.Ignore)
            witness(g.down(id,100f,200f,100,true)&&!g.hold(100+wait,false))
            witness(g.up(id,100f,200f,true,true)==MomentaryPen.Release.Ignore)
            witness(g.down(id,100f,200f,100,true)&&g.up(id,100f,200f,false,true)==MomentaryPen.Release.Ignore)
            witness(g.down(id,100f,200f,100,true)&&!g.reset()&&!g.hold(100+wait,true))
        }
        // Hold age alone never turns a cancelled or stale pointer into ink.
        val canceled=MomentaryPen(8f,500)
        witness(canceled.down(1,0f,0f,0,true)&&!canceled.moved(1,Float.NaN,0f))
        witness(!canceled.hold(1000,true)&&canceled.up(1,0f,0f,true,true)==MomentaryPen.Release.Ignore)
        val caption=CaptionLifetime()
        witness(caption.text(0)==null&&caption.alpha(0)==0f)
        witness(caption.update("synthetic caption",100)&&caption.text(100)=="synthetic caption")
        witness(caption.alpha(3099)==1f&&caption.alpha(3100)==1f)
        witness(!caption.update("synthetic caption",3200)&&caption.fadeAt==3100L)
        witness(abs(caption.alpha(3425)-.5f)<.00001f)
        witness(caption.text(3749)!=null&&caption.text(3750)==null&&caption.alpha(3750)==0f)
        witness(!caption.update("synthetic caption",4000)&&caption.text(4000)==null)
        witness(caption.update("new synthetic words",4100)&&caption.alpha(4100)==1f&&caption.expiresAt==7750L)
        caption.clear();witness(caption.text(4101)==null&&caption.alpha(4101)==0f)
        witness(caption.update("new synthetic words",4200)&&caption.text(4200)!=null)
        // The same actually used stylus pressure curve remains responsive.
        val pressure=InkPressure(0f,1f,4f)
        val light=pressure.read(.02f,100);var firm=light
        for(i in 1..30)firm=pressure.read(1f,100+i*16L)
        witness(firm.width>=light.width*3&&firm.pressure==1000)
        val release=pressure.read(0f,600,released=true)
        witness(release.pressure==1000&&release.width>=firm.width)
        println("Actual compiled annotation momentary pen/caption/pressure state: $checks witnesses. Original pointer tap vs hold, movement/other owner/physical cancellation model, one release/retraction, no stale arming; caption full 3000ms then 650ms fade, unchanged words no renewal, fresh words reset; actual variable-pressure curve. No Android split-touch, rendering, recording or physical S Pen claim.")
    }
}
