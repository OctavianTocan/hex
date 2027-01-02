package ly.anoma.hex.own

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import ly.anoma.hex.R
import ly.anoma.hex.speech.SpeechPhase
import kotlin.math.min
import kotlin.math.sin

/** Shared vector mic art. The six creatures are the microphone head, not a
 * clipped portrait nested in a generic capsule. The actual controls remain owned by the caller. */
internal class BuddyMicrophonePainter {
    private val portrait = BuddyPainter()
    fun draw(canvas:Canvas,buddy:TypingBuddy,x:Float,y:Float,side:Float,ink:Int,sheet:Int,
             listening:Boolean=false,reaction:Float=0f,blink:Float=0f,phase:Float=0f) {
        portrait.microphone(canvas,buddy,x,y,side,ink,sheet,listening,reaction,blink,phase)
    }
}

/** A decoration inside an existing button. The caller owns its gesture, semantic label, privacy
 * eligibility and normal progress glyph. No key identities or captured samples reach this view. */
internal class BuddyMicrophoneView(context:Context):View(context) {
    private val look=KeyLook(context)
    private val painter by lazy(LazyThreadSafetyMode.NONE){BuddyMicrophonePainter()}
    private var buddy=TypingBuddy.Off
    private var listening=false
    private var typing=false
    private var pulseFrom=0L
    private var pulseStart=0f
    private var pulseUntil=0L
    private var motionChoice=true
    private var level=0f
    private var levelAt=0L
    private var blinkAt=0L
    private var requestedAt=Long.MAX_VALUE
    private var drawnAt=0L
    private var motion=false
    private var observing=false
    private var aggregated=false
    private val frame=Runnable { requestedAt=Long.MAX_VALUE;invalidate() }
    private val policy by lazy(LazyThreadSafetyMode.NONE){SceneMotionSetting(context){
        motion=motionChoice&&SceneMotionSetting.enabled(context);clearMotion();invalidate()
    }}
    init { visibility=GONE;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable=false;isFocusable=false }

    /** True means the ordinary idle/check icon can be replaced. Transcribing always uses its real spinner. */
    fun present(phase:SpeechPhase,allowed:Boolean):Boolean {
        val next=look.typingBuddy.takeIf{allowed&&look.buddyMicrophone&&phase!=SpeechPhase.Transcribing}?:TypingBuddy.Off
        val active=phase==SpeechPhase.Opening||phase==SpeechPhase.Listening
        val effects=next!=TypingBuddy.Off&&look.buddyTypingEffects
        val animate=look.buddyMicrophoneMotion
        val changed=next!=buddy||active!=listening||typing!=effects||animate!=motionChoice
        buddy=next;listening=active;typing=effects
        if(animate!=motionChoice){motionChoice=animate;motion=animate&&SceneMotionSetting.enabled(context)}
        if(changed)clearMotion()
        val visible=buddy!=TypingBuddy.Off
        visibility=if(visible)VISIBLE else GONE
        observe()
        if(changed)invalidate()
        return visible
    }
    fun typed() {
        if(!typing||listening||!motion||!observing)return
        val now=SystemClock.uptimeMillis()
        pulseStart=if(pulseUntil>now)BuddyMicArt.pulse(pulseStart,now-pulseFrom,pulseUntil-pulseFrom)else 0f
        pulseFrom=now;pulseUntil=now+(buddy.artwork?.let(BuddyMicArt::typingMillis)?:260L)
        schedule((drawnAt+40L-SystemClock.uptimeMillis()).coerceAtLeast(0L))
    }
    fun level(value:Float) {
        if(!listening||!motion||!observing)return
        // The existing waveform loudness conversion, not audio bytes. Coalesce to a 25fps bound.
        val now=SystemClock.uptimeMillis();val prior=level*(1f-(now-levelAt)/180f).coerceIn(0f,1f)
        level=prior*.34f+Heard.loudness(value)*.66f;levelAt=now
        schedule(40L)
    }
    private fun schedule(delay:Long){
        val at=SystemClock.uptimeMillis()+delay
        if(requestedAt<=at)return
        removeCallbacks(frame);requestedAt=at;postDelayed(frame,delay)
    }
    private fun clearMotion(){removeCallbacks(frame);requestedAt=Long.MAX_VALUE;pulseFrom=0L;pulseStart=0f;pulseUntil=0L;level=0f;levelAt=0L;blinkAt=SystemClock.uptimeMillis()+(buddy.artwork?.let(BuddyMicArt::idleMillis)?:4200L)}
    private fun observe(){
        val visible=isAttachedToWindow&&aggregated&&buddy!=TypingBuddy.Off
        if(visible&&!observing){observing=true;policy.start()}
        else if(!visible&&observing){observing=false;policy.stop();clearMotion()}
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();observe()}
    override fun onDetachedFromWindow(){if(observing)policy.stop();observing=false;aggregated=false;clearMotion();super.onDetachedFromWindow()}
    override fun onVisibilityAggregated(isVisible:Boolean){super.onVisibilityAggregated(isVisible);aggregated=isVisible;observe()}
    override fun onDraw(canvas:Canvas){
        if(buddy==TypingBuddy.Off)return
        val now=SystemClock.uptimeMillis();drawnAt=now
        val kind=buddy.artwork?:return
        val duration=(pulseUntil-pulseFrom).coerceAtLeast(1L)
        val typingPhase=((now-pulseFrom).toFloat()/duration).coerceIn(0f,1f)
        val typingPulse=if(motion&&!listening&&pulseUntil>now)BuddyMicArt.pulse(pulseStart,now-pulseFrom,duration) else 0f
        val voicePulse=if(motion&&listening)(level*(1f-(now-levelAt)/180f).coerceIn(0f,1f))else 0f
        val blinkWindow=BuddyMicArt.idleWindow(kind)
        val blink=if(motion&&now in blinkAt until blinkAt+blinkWindow)sin((now-blinkAt).toFloat()/blinkWindow*Math.PI).toFloat()else 0f
        val reactionPhase=if(listening)(now%520L)/520f else typingPhase
        val side=min(width,height)*.94f
        painter.draw(canvas,buddy,width*.5f,height*.5f,side,PhoneLook.color(context,R.color.ink),PhoneLook.color(context,R.color.sheet),
            listening,maxOf(typingPulse,voicePulse),blink,reactionPhase)
        if(!motion||!observing)return
        if(blinkAt+blinkWindow<=now)blinkAt=now+BuddyMicArt.idleMillis(kind)
        if(pulseUntil>now||voicePulse>0f||now in blinkAt until blinkAt+blinkWindow)schedule(40L)
        else schedule((blinkAt-now).coerceAtLeast(1L))
    }
}
