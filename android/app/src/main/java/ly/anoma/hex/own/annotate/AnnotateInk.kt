package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** What is drawn while the pen is out, in places on the whole screen. More than one [AnnotateSheet] can show it. [clock] gives the
 * annotation's own time. */
internal class AnnotateInk(private val screen: Rect, private val density: Float, private val clock: () -> Long,
                           private val told: AnnotatePen.Told, private val look: () -> InkStyle, private val nextPin: () -> Int) {
    private data class Point(val x: Float,val y: Float,val at: Long,val width:Float)
    private data class Line(val style: InkStyle,val path: Path,val samples: ArrayList<Point>,val pin: Int?,
                            val pressure:InkPressure?,val inkPressure:JSONArray=JSONArray(),val inkWidths:JSONArray=JSONArray(),
                            val outline:Path=Path(),var last:Point?=null,var ended: Long = Long.MAX_VALUE)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
    val sheets=LinkedHashSet<View>()
    private val drawn=ArrayList<Line>()
    private var line: Line?=null
    private var points=JSONArray()
    private var began=0L
    private var finger=-1
    private var fromHold=false
    private var x=0f;private var y=0f

    fun undo() {if(drawn.isEmpty())return;drawn.removeAt(drawn.lastIndex);show();told.undo()}
    /** Clear the visible canvas, not the previously recorded marks in the handoff. */
    fun clear(){cancelStroke();drawn.clear();show()}
    fun cancelStroke(){if(line!=null){line=null;finger=-1;fromHold=false;told.drawing(false);show()}}
    private fun show()=sheets.forEach {it.invalidate()}

    /** Returns true only while a visible fade or laser tail needs another frame. */
    fun draw(canvas:Canvas):Boolean {
        val now=clock();var moving=false
        for(one in drawn) {
            val age=(now-one.ended).coerceAtLeast(0L)
            render(canvas,one,now,InkMotion.opacity(one.style.mode,age))
            if(InkMotion.animated(one.style.mode,age))moving=true
        }
        line?.let{render(canvas,it,now,1f);if(it.style.mode==InkMode.Laser)moving=true}
        return moving
    }
    private fun render(canvas:Canvas,one:Line,now:Long,alpha:Float) {
        if(alpha<=0f)return
        val style=one.style;val width=style.thickness*density
        paint.color=style.color;paint.alpha=(alpha*255).roundToInt();paint.style=Paint.Style.STROKE;paint.strokeWidth=width
        when(style.mode) {
            InkMode.Pin -> one.samples.firstOrNull()?.let { pos ->
                val r=(12+style.thickness/2f)*density
                paint.style=Paint.Style.FILL;canvas.drawCircle(pos.x,pos.y,r,paint)
                paint.color=if(Color.red(style.color)*.299+Color.green(style.color)*.587+Color.blue(style.color)*.114>160)Color.BLACK else Color.WHITE
                paint.textAlign=Paint.Align.CENTER;paint.textSize=13*density
                canvas.drawText(one.pin.toString(),pos.x,pos.y-(paint.ascent()+paint.descent())/2,paint)
            }
            InkMode.Laser -> {
                // The live laser's recent 420ms tail has a soft colored glow, a tapering body and a bright core.
                val trail=one.samples;val start=trail.indexOfFirst {now-it.at<InkMotion.LASER_MS}.takeIf{it>=0}?:return
                for(layer in 0..2) {
                    paint.color=if(layer==2)Color.WHITE else style.color
                    for(i in start until trail.size) {
                        val here=trail[i];val last=trail[maxOf(start,i-1)]
                        val weight=InkMotion.opacity(InkMode.Laser,now-here.at)
                        paint.alpha=((if(layer==0)64 else if(layer==1)220 else 250)*weight).roundToInt()
                        paint.strokeWidth=maxOf(.5f,(if(one.pressure==null)width else (last.width+here.width)*.5f*density)*weight*(if(layer==0)2.2f else if(layer==1).85f else .25f))
                        canvas.drawLine(last.x,last.y,here.x,here.y,paint)
                        if(i==trail.lastIndex)canvas.drawPoint(here.x,here.y,paint)
                    }
                }
            }
            else -> if(one.pressure==null)canvas.drawPath(one.path,paint)else{
                paint.style=Paint.Style.FILL;canvas.drawPath(one.outline,paint)
            }
        }
    }

    /** The on-screen sheet receives its own real pointer stream. A pen-button
     * hold may also trace its original pointer; neither may steal the other's stroke. */
    fun touch(event:MotionEvent) {
        if(fromHold)return
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelStroke()
                val i=event.actionIndex
                start(event,i,event.getRawX(i),event.getRawY(i),event.eventTime,event.getPressure(i),false)
            }
            MotionEvent.ACTION_MOVE -> {
                val index=event.findPointerIndex(finger)
                if(line!=null&&index>=0&&line?.style?.mode!=InkMode.Pin) samples(event,index,false){px,py,at,pressure,release->to(px,py,at,pressure,release)}
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> if(event.getPointerId(event.actionIndex)==finger) {
                val done=line?:return
                if(done.pressure!=null&&Build.VERSION.SDK_INT>=33&&event.flags and MotionEvent.FLAG_CANCELED!=0){cancelStroke();return}
                if(done.style.mode!=InkMode.Pin)samples(event,event.actionIndex,true){px,py,at,pressure,release->to(px,py,at,pressure,release)}
                finishStroke(time(event.eventTime))
            }
            MotionEvent.ACTION_CANCEL -> cancelStroke()
        }
        show()
    }

    private fun start(event:MotionEvent,index:Int,px:Float,py:Float,at:Long,rawPressure:Float,held:Boolean){
        if(line!=null)return
        finger=event.getPointerId(index);fromHold=held;points=JSONArray();began=time(at)
        x=px;y=py;val style=look()
        val pressure=if(style.mode==InkMode.Pin)null else InkPressure.forPointer(event,index,style.thickness.toFloat())
        line=Line(style,Path().apply{moveTo(x,y);lineTo(x+.1f,y)},ArrayList(),if(style.mode==InkMode.Pin)nextPin()else null,pressure)
        put(at,pressure?.read(rawPressure,at));told.drawing(true)
    }
    private inline fun samples(event:MotionEvent,index:Int,released:Boolean,one:(Float,Float,Long,Float,Boolean)->Unit){
        val left=event.getRawX(index)-event.getX(index);val top=event.getRawY(index)-event.getY(index)
        for(i in 0 until event.historySize)one(event.getHistoricalX(index,i)+left,event.getHistoricalY(index,i)+top,event.getHistoricalEventTime(i),event.getHistoricalPressure(index,i),false)
        one(event.getRawX(index),event.getRawY(index),event.eventTime,event.getPressure(index),released)
    }
    private fun finishStroke(at:Long){
        val done=line?:return
        done.ended=maxOf(began,done.last?.at?:began,at);drawn+=done;line=null;finger=-1;fromHold=false
        // Recorded marks remain in the annotation bundle when the visible pen is put away.
        val style=done.style
        val record=JSONObject().put("t0",began).put("t1",done.ended).put("fw",(screen.width()/density).roundToInt())
            .put("fh",(screen.height()/density).roundToInt()).put("pts",points)
            .put("inkColor",JSONArray(listOf(Color.red(style.color),Color.green(style.color),Color.blue(style.color))))
            .put("inkWidth",style.thickness).put("inkFades",style.mode==InkMode.Fade)
        if(done.pressure!=null)record.put("inkPressure",done.inkPressure).put("inkWidths",done.inkWidths)
        if(style.mode==InkMode.Laser)record.put("laser",true)
        done.pin?.let{record.put("pin",it)}
        told.stroke(record);show()
    }

    /** Follow only actual samples of the held control pointer after it leaves
     * the recorder; never draw a synthetic line across its controls or system edges.
     * A separately delivered sheet pointer (for example an S Pen) may draw first. */
    fun heldMove(event:MotionEvent,index:Int,allowed:(Float,Float)->Boolean,released:Boolean=false){
        if(line!=null&&(!fromHold||finger!=event.getPointerId(index)))return
        if(released&&Build.VERSION.SDK_INT>=33&&event.flags and MotionEvent.FLAG_CANCELED!=0){cancelStroke();return}
        samples(event,index,released){px,py,at,pressure,release->
            if(!allowed(px,py)){
                if(fromHold)finishStroke(line?.last?.at?:began)
            }else if(line==null&&!released){
                start(event,index,px,py,at,pressure,true)
            }else if(fromHold&&line?.style?.mode!=InkMode.Pin)to(px,py,at,pressure,release)
        }
        show()
    }
    /** An ordinary owner release commits only the already observed line, even
     * when another pointer is still down. Cancel never commits an unfinished line. */
    fun finishHeld(){
        if(line!=null)finishStroke(line?.last?.at?:began)
    }
    private fun to(nextX:Float,nextY:Float,at:Long,rawPressure:Float,released:Boolean=false) {
        val drawing=line?:return;val sample=drawing.pressure?.read(rawPressure,at,released)
        val moved=abs(nextX-x)>=1||abs(nextY-y)>=1
        val changed=sample!=null&&abs(sample.width-(drawing.last?.width?:sample.width))>=.04f
        if(!moved&&!changed)return
        if(drawing.pressure==null&&drawing.style.mode!=InkMode.Laser)drawing.path.quadTo(x,y,(x+nextX)/2,(y+nextY)/2)
        x=nextX;y=nextY;put(at,sample)
    }
    private fun put(at:Long,sample:InkPressure.Sample?) {
        val whenAt=time(at)
        fun part(of:Float,all:Int)=(of/all.coerceAtLeast(1)*10_000).roundToInt().coerceIn(0,10_000)
        points.put(part(x,screen.width())).put(part(y,screen.height())).put((whenAt-began).coerceAtLeast(0L))
        val now=line?:return
        val here=Point(x,y,whenAt,sample?.width?:now.style.thickness.toFloat())
        if(sample!=null){now.inkPressure.put(sample.pressure);now.inkWidths.put(sample.width.toDouble())}
        if(now.style.mode==InkMode.Laser){
            now.samples.removeAll {whenAt-it.at>InkMotion.LASER_MS+40};now.samples.add(here)
        }else if(now.style.mode==InkMode.Pin&&now.samples.isEmpty())now.samples.add(here)
        else if(now.pressure!=null){
            // Rounded variable-width swept outline is also reconstructed from
            // these exact points and widths by the native contact sheet.
            val r=here.width*density*.5f
            now.last?.let{a->
                val dx=here.x-a.x;val dy=here.y-a.y;val length=hypot(dx,dy)
                if(length>.001f){val nx=-dy/length;val ny=dx/length;val before=a.width*density*.5f
                    now.outline.moveTo(a.x-nx*before,a.y-ny*before);now.outline.lineTo(here.x-nx*r,here.y-ny*r)
                    now.outline.lineTo(here.x+nx*r,here.y+ny*r);now.outline.lineTo(a.x+nx*before,a.y+ny*before);now.outline.close()
                }
            }
            now.outline.addCircle(here.x,here.y,r,Path.Direction.CW)
        }
        now.last=here
    }
    /** Touches come with the time since the phone started, without its sleep. */
    private fun time(at:Long)=(clock()-(SystemClock.uptimeMillis()-at)).coerceAtLeast(0L)
}

/** A sheet to draw on, wherever it lies on the screen. It is there only with [ink]. */
internal class AnnotateSheet(context: Context) : View(context) {
    private val at = IntArray(2)
    var ink: AnnotateInk? = null
        set(now) {
            field?.let { it.sheets -= this }
            field = now
            now?.let { it.sheets += this }
            visibility = if (now == null) GONE else VISIBLE
            invalidate()
        }
    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    /** As large as the window is without it. */
    override fun onMeasure(wide: Int, high: Int) = setMeasuredDimension(resolveSize(0, wide), resolveSize(0, high))
    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(at)
        canvas.translate(-at[0].toFloat(), -at[1].toFloat())
        if (ink?.draw(canvas)==true && isShown && isAttachedToWindow) {
            if(android.animation.ValueAnimator.areAnimatorsEnabled())postInvalidateOnAnimation()else postInvalidateDelayed(200)
        }
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean { ink?.touch(event); return true }
}

/** The keyboard's part in an annotation. Android keeps every keyboard above what lies over the apps, so this one carries a sheet of
 * its own while the pen is out, and says how much room it takes, so that the pill stays in sight. */
internal class AnnotateKeyboard(private val service: InputMethodService, private val secret: () -> Boolean) {
    private val window get() = service.window?.window
    private var sheet: AnnotateSheet? = null
    private var hidden = false
    private val changed: () -> Unit = { look() }
    init { AnnotateLink.heard += changed }

    /** Also for a new field: what is typed as a password is kept out of the pictures, which show the keys as they are pressed. */
    fun look() {
        val over = window?.decorView as? ViewGroup ?: return
        val hide = secret() && AnnotateLink.live?.writing == false
        if (hide != hidden) { hidden = hide; window?.setFlags(if (hide) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE) }
        val ink = AnnotateLink.ink
        if (ink === sheet?.ink) return
        (sheet ?: AnnotateSheet(service).also { sheet = it; over.addView(it, MATCH_PARENT, MATCH_PARENT) }).ink = ink
    }
    /** [top] is where the keyboard begins in its window, which stands at the bottom of the screen. */
    fun covers(top: Int) = AnnotateLink.covers(((window?.decorView?.height ?: 0) - top).coerceAtLeast(0))
    fun leave() = AnnotateLink.covers(0)
    fun close() { AnnotateLink.heard -= changed; sheet?.ink = null; leave() }
}
