package ly.anoma.hex.own

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.speech.SpeechPhase
import kotlin.math.min
import kotlin.math.sin

/** The original companion portrait lives inside the microphone's silhouette. In listening mode the
 * finish badge stays distinct from the expressive face. No new input surface or recorder. */
internal class BuddyMicrophonePainter {
    private val portrait = BuddyPainter()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND }
    private val cradle = RectF()
    private val capsule=Path()
    fun draw(canvas:Canvas,buddy:TypingBuddy,x:Float,y:Float,side:Float,ink:Int,sheet:Int,
             listening:Boolean=false,reaction:Float=0f,mood:Float=0f) {
        val kind=buddy.artwork?:return
        if(side<=0f)return
        val save=canvas.save()
        canvas.translate(x-side/2,y-side/2); canvas.scale(side,side)
        val energy=reaction.coerceIn(0f,1f)
        val shift=if(listening)-.09f else 0f
        val center=.5f+shift
        val top=.08f-.025f*energy;val bottom=.676f
        val half=.27f+.035f*energy
        paint.style=Paint.Style.FILL
        paint.color=ColorUtils.blendARGB(sheet,buddy.tint,.38f)
        canvas.drawRoundRect(center-half,top,center+half,bottom,.27f,.27f,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=.045f;paint.color=ink
        canvas.drawRoundRect(center-half,top,center+half,bottom,.27f,.27f,paint)
        // Fit each species' original silhouette; the cradle remains legible around the portrait.
        val inside=half*1.82f;val height=(bottom-top)*.90f
        val radius=BuddyArt.restRadius(kind,inside,height)
        val portraitClip=canvas.save();capsule.rewind()
        capsule.addRoundRect(center-half,top,center+half,bottom,.27f,.27f,Path.Direction.CW)
        canvas.clipPath(capsule)
        portrait.perch(canvas,buddy,center-half,top,center+half,bottom,center,
            BuddyArt.restCenterY(kind,top+(bottom-top-height)/2,height,radius)-.018f*energy,radius,mood)
        canvas.restoreToCount(portraitClip)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=.055f;paint.color=ink
        cradle.set(center-half-.07f,.27f,center+half+.07f,.81f)
        canvas.drawArc(cradle,0f,180f,false,paint)
        canvas.drawLine(center,.81f,center,.91f,paint)
        canvas.drawLine(center-.13f,.91f,center+.13f,.91f,paint)
        if(listening) {
            // High-contrast check badge preserves the existing Finish action while the face reacts.
            paint.style=Paint.Style.FILL;paint.color=sheet;canvas.drawCircle(.78f,.76f,.204f,paint)
            paint.color=ink;canvas.drawCircle(.78f,.76f,.175f,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=.052f;paint.color=sheet
            canvas.drawLine(.696f,.76f,.754f,.817f,paint);canvas.drawLine(.754f,.817f,.863f,.702f,paint)
        }
        canvas.restoreToCount(save)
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
    private var pulseUntil=0L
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
        motion=SceneMotionSetting.enabled(context);clearMotion();invalidate()
    }}
    init { visibility=GONE;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable=false;isFocusable=false }

    /** True means the ordinary idle/check icon can be replaced. Transcribing always uses its real spinner. */
    fun present(phase:SpeechPhase,allowed:Boolean):Boolean {
        val next=look.typingBuddy.takeIf{allowed&&look.buddyMicrophone&&phase!=SpeechPhase.Transcribing}?:TypingBuddy.Off
        val active=phase==SpeechPhase.Opening||phase==SpeechPhase.Listening
        val effects=next!=TypingBuddy.Off&&look.buddyTypingEffects
        val changed=next!=buddy||active!=listening||typing!=effects
        buddy=next;listening=active;typing=effects
        if(changed)clearMotion()
        val visible=buddy!=TypingBuddy.Off
        visibility=if(visible)VISIBLE else GONE
        observe()
        if(changed)invalidate()
        return visible
    }
    fun typed() {
        if(!typing||listening||!motion||!observing)return
        pulseUntil=SystemClock.uptimeMillis()+210L
        schedule((drawnAt+40L-SystemClock.uptimeMillis()).coerceAtLeast(0L))
    }
    fun level(value:Float) {
        if(!listening||!motion||!observing)return
        // The existing waveform loudness conversion, not audio bytes. Coalesce to a 25fps bound.
        level=Heard.loudness(value);levelAt=SystemClock.uptimeMillis()
        schedule(40L)
    }
    private fun schedule(delay:Long){
        val at=SystemClock.uptimeMillis()+delay
        if(requestedAt<=at)return
        removeCallbacks(frame);requestedAt=at;postDelayed(frame,delay)
    }
    private fun clearMotion(){removeCallbacks(frame);requestedAt=Long.MAX_VALUE;pulseUntil=0L;level=0f;levelAt=0L;blinkAt=SystemClock.uptimeMillis()+4200L}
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
        val typingPulse=if(motion&&!listening&&pulseUntil>now)sin((1f-(pulseUntil-now)/210f)*Math.PI).toFloat() else 0f
        val voicePulse=if(motion&&listening)(level*(1f-(now-levelAt)/180f).coerceIn(0f,1f))else 0f
        val blink=if(motion&&!listening&&now in blinkAt until blinkAt+200L)sin((now-blinkAt)/200f*Math.PI).toFloat()else 0f
        val side=min(width,height)*.94f
        painter.draw(canvas,buddy,width*.5f,height*.5f,side,PhoneLook.color(context,R.color.ink),PhoneLook.color(context,R.color.sheet),
            listening,maxOf(typingPulse,voicePulse),maxOf(blink,typingPulse*.4f,voicePulse*.52f))
        if(!motion||!observing)return
        if(blinkAt+200L<=now)blinkAt=now+4200L
        if(pulseUntil>now||voicePulse>0f||now in blinkAt until blinkAt+200L)schedule(40L)
        else if(!listening)schedule((blinkAt-now).coerceAtLeast(1L))
    }
}
