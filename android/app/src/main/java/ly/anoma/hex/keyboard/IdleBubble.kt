package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.View
import android.view.animation.PathInterpolator
import ly.anoma.hex.own.SceneMotionSetting

/** Optional visual shrink only. Nothing here changes a window, pointer target, anchor or recorder. */
internal data class IdleBubbleLook(val enabled:Boolean=false,val size:Int=40,val seconds:Int=3) {
    fun scale(faceDp:Int)=maxOf(size.coerceIn(SIZE)/100f,24f/faceDp.coerceAtLeast(24)).coerceAtMost(1f)
    val delay get()=seconds.coerceIn(SECONDS)*1000L
    companion object { val SIZE=25..70;val SECONDS=1..10;const val DEFAULT_SIZE=40;const val DEFAULT_SECONDS=3 }
}

/** A bounded visual timer owned by the one attached control. Hold/drag/menus/capture do not idle.
 * Initial appearance may be small; finishing an interaction remains expanded for the requested interval. */
internal class IdleBubbleClock {
    var visible=false;private set
    private var held=false
    private var focused=false
    private var last:Long?=null
    fun appear(now:Long,initial:Boolean){visible=true;held=false;last=if(initial)null else now}
    fun engage(now:Long){if(visible){held=true;last=now}}
    fun release(now:Long){if(visible){held=false;last=now}}
    fun focus(on:Boolean,now:Long){if(visible){focused=on;last=now}}
    fun hide(){visible=false;held=false;focused=false;last=null}
    fun remaining(look:IdleBubbleLook,now:Long):Long? {
        if(!visible||!look.enabled||held||focused)return null
        return last?.let{(look.delay-(now-it).coerceAtLeast(0)).coerceAtLeast(0)}?:0L
    }
    fun target(look:IdleBubbleLook,faceDp:Int,now:Long)=if(remaining(look,now)==0L)look.scale(faceDp)else 1f
}

/** Draw-only controller. One timer and one interruptible animator; no background loop or wake while detached. */
internal class IdleBubble(private val host:View,private val draw:(Float)->Unit) {
    private val clock=IdleBubbleClock()
    private var look=IdleBubbleLook();private var faceDp=48;private var visual=1f
    private var animation:ValueAnimator?=null
    private val access=host.context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
    private var watching=false
    private val exploration=android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener{if(clock.visible)refresh(false)}
    private val wake=Runnable{refresh(true)}
    fun configure(next:IdleBubbleLook,expandedFaceDp:Int){
        if(next==look&&faceDp==expandedFaceDp)return
        look=next;faceDp=expandedFaceDp
        watchAccessibility()
        if(clock.visible)refresh(true)
    }
    fun appear(initial:Boolean,fromScale:Float?=null){
        fromScale?.let{visual=it.coerceIn(0f,1f)}
        clock.appear(SystemClock.uptimeMillis(),initial)
        watchAccessibility()
        refresh(!initial)
    }
    fun focus(on:Boolean){clock.focus(on,SystemClock.uptimeMillis());if(clock.visible)refresh(true)}
    fun engage(){clock.engage(SystemClock.uptimeMillis());if(clock.visible)refresh(true)}
    fun release(){clock.release(SystemClock.uptimeMillis());if(clock.visible)refresh(true)}
    fun leave(reset:Boolean=true){
        clock.hide();host.removeCallbacks(wake);stop()
        watchAccessibility()
        if(reset){visual=1f;draw(1f)}
    }
    private fun watchAccessibility(){
        val needed=clock.visible&&look.enabled
        if(needed&&!watching){access?.addTouchExplorationStateChangeListener(exploration);watching=true}
        else if(!needed&&watching){access?.removeTouchExplorationStateChangeListener(exploration);watching=false}
    }
    private fun stop(){val old=animation;animation=null;old?.cancel()}
    private fun refresh(animate:Boolean){
        host.removeCallbacks(wake)
        val now=SystemClock.uptimeMillis();val exploring=access?.isTouchExplorationEnabled==true
        val target=if(exploring)1f else clock.target(look,faceDp,now)
        val remaining=if(exploring)null else clock.remaining(look,now)
        if(remaining!=null&&remaining>0)host.postDelayed(wake,remaining)
        stop()
        if(kotlin.math.abs(visual-target)<.005f){if(visual!=target){visual=target;draw(target)};return}
        if(!animate||!SceneMotionSetting.enabled(host.context)){visual=target;draw(target);return}
        val run=ValueAnimator.ofFloat(visual,target).apply{
            duration=if(target>visual)130L else 180L;interpolator=PathInterpolator(.2f,.75f,.2f,1f)
            addUpdateListener{if(clock.visible){visual=it.animatedValue as Float;draw(visual)}}
            addListener(object:android.animation.AnimatorListenerAdapter(){override fun onAnimationEnd(anim:android.animation.Animator){if(animation===anim){animation=null;visual=target;draw(target)}}})
        }
        animation=run;run.start()
    }
}
