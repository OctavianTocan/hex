package ly.anoma.hex.keyboard

import android.content.Context
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import ly.anoma.hex.R
import ly.anoma.hex.own.FloatingStartGesture
import ly.anoma.hex.own.Moves
import ly.anoma.hex.speech.SpeechPhase
import kotlin.math.roundToInt

/** Same FloatingSurface, actual hold/drag classifiers and synthetic actions.
 * This view has no IME/session, microphone, permission or recorder access. */
internal class FloatingGesturePreviewHost(context:Context,private val outcome:(Int)->Unit):FrameLayout(context){
    private val moves=Moves.of(context);private val drag=FloatingDrag();private val voice=FloatingVoiceHold()
    private var style=moves.floatingStartGesture;private var recording=false
    private var anchor=FloatingAnchor(500,500);private var placed:PillPlacement.Box?=null;private var area:PillPlacement.Area?=null
    private val where=IntArray(2);private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private val wait=FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong());private val voiceWait=maxOf(350L,ViewConfiguration.getLongPressTimeout().toLong().takeIf{it>500L}?:350L)
    private val sample=FloatingSurface(context,FloatingSurface.Actions(
        mic=::start,cancel={finish(true)},finish={finish(false)},touch=::touch,canMove={true},reset={anchor=FloatingAnchor(500,500);place()},
        nudge=::nudge,canFinish={recording},finishChange={finish(false)},canCollapse={false},collapse={},retainMic={style!=FloatingStartGesture.Move}),buddyAllowed={false})
    private fun dp(value:Int)=(value*resources.displayMetrics.density).roundToInt()
    private val hold=Runnable{if(voice.active){if(voice.due(SystemClock.uptimeMillis(),voiceWait))holdStart()}else drag.hold(SystemClock.uptimeMillis(),wait)}
    init{addView(sample,LayoutParams(dp(48),dp(52),Gravity.CENTER))}
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){super.onSizeChanged(w,h,oldw,oldh);place()}
    override fun onDetachedFromWindow(){retire();recording=false;sample.clear();super.onDetachedFromWindow()}
    fun refresh(next:FloatingStartGesture){if(style!=next){retire();recording=false;sample.clear();style=next};place()}
    private fun place(){
        if(width<=dp(8)||height<=dp(8))return
        val a=PillPlacement.Area(dp(4),dp(4),width-dp(8),height-dp(8));area=a
        val size=moves.floatingSize;val wanted=dp(FloatingLook.wanted(size,moves.floatingWidth,recording));val h=dp(FloatingLook.height(size,recording));val min=dp(FloatingLook.minimum(size,recording))
        val b=(drag.draft?:anchor).fit(a,wanted,h,min)?:return;placed=b
        sample.setLook(size,moves.floatingOpacity);sample.layoutParams=LayoutParams(b.w,b.h,Gravity.TOP or Gravity.LEFT).apply{leftMargin=b.x;topMargin=b.y}
    }
    private fun nudge(x:Int,y:Int){val a=area?:return;val b=placed?:return;anchor=FloatingAnchor.from(a,b,(b.x+dp(x)).toFloat(),(b.y+dp(y)).toFloat(),anchor);place()}
    private fun start(){if(recording)return;recording=true;sample.status(SpeechPhase.Listening);sample.heard(context.getString(R.string.floating_gesture_demo_words));sample.level(.48f);place();outcome(R.string.floating_gesture_demo_started)}
    private fun holdStart(){drag.cancel();voice.started(true);start();cue()}
    private fun cue(){val hint=if(voice.armed)R.string.floating_release_cancel else if(style==FloatingStartGesture.SlideCancel){if(voice.direction<0)R.string.floating_slide_cancel_left else R.string.floating_slide_cancel_right}else R.string.floating_release_finish;sample.heldCue(hint,voice.armed)}
    private fun finish(cancel:Boolean){if(!recording)return;recording=false;retire();sample.clear();place();outcome(if(cancel)R.string.floating_gesture_demo_canceled else R.string.floating_gesture_demo_finished)}
    private fun retire(){removeCallbacks(hold);voice.clear();drag.cancel();sample.heldCue(null)}
    private fun touch(view:View,e:MotionEvent,mic:Boolean):Boolean {
        getLocationOnScreen(where);val x=e.rawX-where[0];val y=e.rawY-where[1];val id=e.getPointerId(e.actionIndex);val a=area?:return false
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{retire();drag.down(placed,x,y,e.eventTime,mic&&!recording)
                if(mic&&!recording&&style!=FloatingStartGesture.Move)voice.down(style,x,y,e.eventTime,id,if(x-a.x>=dp(64))-1 else 1)
                postDelayed(hold,if(voice.active)voiceWait else wait)}
            MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP->{
                val up=e.actionMasked==MotionEvent.ACTION_UP
                if(voice.active){val before=voice.armed
                    if(voice.motion(x,y,e.eventTime,id,voiceWait,slop,dp(56),!up))holdStart()
                    if(voice.state==FloatingVoiceHold.State.Moving){removeCallbacks(hold);drag.move(a,x,y,e.eventTime,wait,slop,anchor);if(drag.draft!=null)place()}
                    if(before!=voice.armed)cue()
                    if(up){val release=voice.release(e.eventTime,id,voiceWait);removeCallbacks(hold)
                        when(release){FloatingVoiceHold.Release.Tap->start();FloatingVoiceHold.Release.Move->saveMove(e.eventTime);FloatingVoiceHold.Release.Finish->finish(false);FloatingVoiceHold.Release.Cancel->finish(true);else->retire()}
                    }
                }else{drag.move(a,x,y,e.eventTime,wait,slop,anchor);if(drag.draft!=null)place()
                    if(up){removeCallbacks(hold);when(val result=drag.up(e.eventTime,wait)){FloatingDrag.Release.Tap->if(mic)start();is FloatingDrag.Release.Save->{anchor=result.anchor;place();outcome(R.string.floating_gesture_demo_moved)};else->place()}}
                }
            }
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP->{if(voice.inFlight&&recording)finish(true)else{retire();place()}}
        }
        return true
    }
    private fun saveMove(at:Long){val result=drag.up(at,wait);retire();if(result is FloatingDrag.Release.Save){anchor=result.anchor;outcome(R.string.floating_gesture_demo_moved)};place()}
}
