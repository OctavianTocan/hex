package ly.anoma.hex.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityManager
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.own.EditActions
import ly.anoma.hex.own.hexColor
import kotlin.math.hypot
import kotlin.math.min

/** Optional dot in the actual G/H/B face gap. Until an intentional short pause
 * and modest push, every original MotionEvent reaches the existing keyboard unchanged. */
internal class CursorNub(private val plane:KeyPlaneView,private val cancelChild:(MotionEvent)->Unit){
    private val density get()=plane.metrics.density
    private val g=Rect();private val h=Rect();private val b=Rect()
    private var cx=0f;private var cy=0f;private var pitch=0f
    private var pointer=MotionEvent.INVALID_POINTER_ID
    private var originX=0f;private var originY=0f;private var began=0L
    private var owner=-1;private var connection:android.view.inputmethod.InputConnection?=null
    private var consuming=false;private var moving=false
    private var leanX=0f;private var leanY=0f
    private val motion=CursorNubMotion()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val accessibility=plane.context.getSystemService(AccessibilityManager::class.java)
    private val accent=plane.context.hexColor(R.color.accent)
    private val nav=object:EditActions(plane.ime){
        fun begin(){input?.finishComposingText();ime.engine.pasted()}
        fun move(dir:CursorNubMotion.Direction){
            selected=ime.engine.selectionStart!=ime.engine.selectionEnd
            arrow(when(dir){CursorNubMotion.Direction.Left->KeyEvent.KEYCODE_DPAD_LEFT;CursorNubMotion.Direction.Right->KeyEvent.KEYCODE_DPAD_RIGHT;
                CursorNubMotion.Direction.Up->KeyEvent.KEYCODE_DPAD_UP;CursorNubMotion.Direction.Down->KeyEvent.KEYCODE_DPAD_DOWN})
        }
    }
    private val repeat=Runnable{step()}
    private fun supported()=plane.ime.feedback.cursorNub&&plane.isShown&&plane.current?.symbols==false&&plane.splitTotal==null&&
        plane.honey==null&&!plane.emojiOpen&&!plane.searching&&!plane.host.talking&&!plane.feedback.choosing&&
        accessibility?.isTouchExplorationEnabled!=true&&plane.ime.engine.companionField()&&pitch>0f
    private fun valid()=supported()&&connection!=null&&plane.ime.currentInputConnection===connection&&plane.ime.acceptsPaste(owner)
    fun layout(){
        val priorX=cx;val priorY=cy;val priorPitch=pitch
        val keys=plane.letters
        fun face(c:Char,out:Rect):Boolean {val view=keys[c]?.face?:return false;if(view.visibility!=android.view.View.VISIBLE||view.width<=0||view.height<=0)return false;view.getDrawingRect(out);plane.offsetDescendantRectToMyCoords(view,out);return true}
        pitch=0f
        if(plane.ime.feedback.cursorNub&&face('g',g)&&face('h',h)&&face('b',b)){
            val dx=(h.exactCenterX()-g.exactCenterX())
            if(dx>0&&b.exactCenterY()>g.exactCenterY()){
                cx=(g.right+h.left)/2f;cy=(min(g.bottom,h.bottom)+b.top)/2f
                if(kotlin.math.abs(b.exactCenterX()-cx)<dx*.55f)pitch=dx
            }
        }
        if((moving||pointer!=MotionEvent.INVALID_POINTER_ID)&&(pitch==0f||kotlin.math.abs(cx-priorX)>1f||kotlin.math.abs(cy-priorY)>1f||kotlin.math.abs(pitch-priorPitch)>1f))cancel()
    }
    fun draw(canvas:Canvas){
        if(!supported())return
        val radius=min(4.3f*density,pitch*.095f)
        val x=cx+leanX*radius*.45f;val y=cy+leanY*radius*.45f
        val ink=ColorUtils.setAlphaComponent(plane.ink,255)
        val bright=ColorUtils.setAlphaComponent(accent,255)
        paint.color=ColorUtils.setAlphaComponent(ink,if(moving)245 else 195)
        canvas.drawCircle(x,y,radius,paint)
        paint.color=if(ColorUtils.calculateContrast(bright,ink)>=3.0)bright else if(ColorUtils.calculateContrast(android.graphics.Color.WHITE,ink)>=3.0)android.graphics.Color.WHITE else android.graphics.Color.BLACK
        canvas.drawCircle(x,y,radius*.61f,paint)
    }
    /** true only for the already claimed stream; normal taps, swipes and multi-touch remain unmodified. */
    fun touch(event:MotionEvent):Boolean {
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{
                consuming=false;cancel()
                if(!supported()||hypot(event.x-cx,event.y-cy)>min(11f*density,pitch*.21f))return false
                pointer=event.getPointerId(0);originX=event.x;originY=event.y;began=event.eventTime
                owner=plane.ime.editorSession;connection=plane.ime.currentInputConnection
                return false
            }
            MotionEvent.ACTION_MOVE->{
                if(consuming&&!moving)return true
                if(pointer==MotionEvent.INVALID_POINTER_ID)return false
                if(!valid()){val handled=consuming;cancel();return handled}
                val i=event.findPointerIndex(pointer);if(i<0){val handled=consuming;cancel();return handled}
                val x=(event.getX(i)-originX)/pitch;val y=(event.getY(i)-originY)/pitch
                if(!moving){
                    val arm=(plane.ime.feedback.holdKeysMillis-30L).coerceIn(70L,135L)
                    fun decision(at:Long,dx:Float,dy:Float)=CursorNubMotion.decide(at-began,arm,hypot(dx,dy))
                    for(j in 0 until event.historySize)if(decision(event.getHistoricalEventTime(j),(event.getHistoricalX(i,j)-originX)/pitch,(event.getHistoricalY(i,j)-originY)/pitch)==CursorNubMotion.Decision.Pass){cancel();return false}
                    when(decision(event.eventTime,x,y)){
                        CursorNubMotion.Decision.Pass->{cancel();return false}
                        CursorNubMotion.Decision.Wait->return false
                        CursorNubMotion.Decision.Claim->{
                            consuming=true;moving=true
                            val cancellation=MotionEvent.obtain(event);cancellation.action=MotionEvent.ACTION_CANCEL
                            try{cancelChild(cancellation)}finally{cancellation.recycle()}
                            if(!moving||!valid()){cancel();return true}
                            nav.begin()
                        }
                    }
                }
                leanX=x.coerceIn(-1f,1f);leanY=y.coerceIn(-1f,1f);motion.aim(x,y);step();plane.invalidate();return true
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP->{val handled=consuming;cancel();return handled}
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{val handled=consuming;cancel();consuming=false;return handled}
        }
        return consuming
    }
    private fun step(){
        plane.removeCallbacks(repeat)
        if(!moving||!valid()){cancel();return}
        val now=SystemClock.uptimeMillis();motion.step(now)?.let{nav.move(it)}
        motion.untilNext(now)?.let{plane.postDelayed(repeat,it.coerceAtLeast(16L))}
    }
    fun cancel(){
        val changed=moving
        moving=false;pointer=MotionEvent.INVALID_POINTER_ID;connection=null;owner=-1
        leanX=0f;leanY=0f;motion.reset();plane.removeCallbacks(repeat)
        if(changed)plane.invalidate()
    }
}
