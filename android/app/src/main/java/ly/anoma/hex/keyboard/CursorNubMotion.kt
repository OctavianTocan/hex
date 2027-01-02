package ly.anoma.hex.keyboard

import kotlin.math.abs
import kotlin.math.max

/** Own, normalized cursor nub controller. Deliberate acquisition is separate from movement.
 * Never emit a tap, two-axis diagonal, or accumulated burst after the main thread stalled. */
internal class CursorNubMotion {
    enum class Direction { Left, Right, Up, Down }
    private var direction:Direction?=null
    private var strength=0f
    private var lastAt=0L
    private var firstRepeat=true
    private var immediate=false
    fun reset(){direction=null;strength=0f;lastAt=0L;firstRepeat=true;immediate=false}
    /** [x] and [y] in actual key pitch units, relative to the original touch. */
    fun aim(x:Float,y:Float){
        val horizontal=direction==Direction.Left||direction==Direction.Right
        val vertical=direction==Direction.Up||direction==Direction.Down
        val ax=abs(x);val ay=abs(y)
        val next=when{
            max(ax,ay)<.10f->null
            horizontal&&ax>=.10f&&ay<ax*1.35f+.05f->if(x<0)Direction.Left else Direction.Right
            vertical&&ay>=.10f&&ax<ay*1.35f+.05f->if(y<0)Direction.Up else Direction.Down
            max(ax,ay)<.17f->null
            ax>=ay->if(x<0)Direction.Left else Direction.Right
            else->if(y<0)Direction.Up else Direction.Down
        }
        if(next!=direction){direction=next;immediate=next!=null;firstRepeat=true}
        strength=(if(next==Direction.Left||next==Direction.Right)ax else if(next!=null)ay else 0f)
    }
    private fun interval():Long {
        val push=((strength-.17f)/.85f).coerceIn(0f,1f)
        return (340f-285f*push*push).toLong().coerceIn(55L,340L)
    }
    /** One actual step, never a burst. Immediate on deliberate direction changes. */
    fun step(now:Long):Direction? {
        val dir=direction?:return null
        if(immediate){immediate=false;lastAt=now;return dir}
        if(now-lastAt<(if(firstRepeat)185L else interval()))return null
        firstRepeat=false;lastAt=now;return dir
    }
    fun untilNext(now:Long):Long?=direction?.let{if(immediate)0L else ((if(firstRepeat)185L else interval())-(now-lastAt)).coerceAtLeast(1L)}
    /** An unclaimed contact must have paused near the dot before a modest push; a fast glide is never claimed. */
    enum class Decision { Wait, Pass, Claim }
    companion object {
        fun decide(elapsed:Long,arm:Long,travel:Float):Decision=when{
            travel>.48f||elapsed<arm&&travel>.27f->Decision.Pass
            elapsed>=arm&&travel>=.16f->Decision.Claim
            else->Decision.Wait
        }
    }
}
