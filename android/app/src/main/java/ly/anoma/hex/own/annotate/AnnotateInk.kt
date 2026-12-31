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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** What is drawn while the pen is out, in places on the whole screen. More than one [AnnotateSheet] can show it. [clock] gives the
 * annotation's own time. */
internal class AnnotateInk(private val screen: Rect, private val density: Float, private val clock: () -> Long,
                           private val told: AnnotatePen.Told, private val look: () -> InkStyle, private val nextPin: () -> Int) {
    private data class Point(val x: Float,val y: Float,val at: Long)
    private data class Line(val style: InkStyle,val path: Path,val samples: ArrayList<Point>,val pin: Int?,var ended: Long = Long.MAX_VALUE)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
    val sheets=LinkedHashSet<View>()
    private val drawn=ArrayList<Line>()
    private var line: Line?=null
    private var points=JSONArray()
    private var began=0L
    private var finger=-1
    private var x=0f;private var y=0f

    fun undo() {if(drawn.isEmpty())return;drawn.removeAt(drawn.lastIndex);show();told.undo()}
    /** Clear the visible canvas, not the previously recorded marks in the handoff. */
    fun clear(){cancelStroke();drawn.clear();show()}
    fun cancelStroke(){if(line!=null){line=null;finger=-1;told.drawing(false);show()}}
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
                        paint.strokeWidth=maxOf(.5f,width*weight*(if(layer==0)2.2f else if(layer==1).85f else .25f))
                        canvas.drawLine(last.x,last.y,here.x,here.y,paint)
                        if(i==trail.lastIndex)canvas.drawPoint(here.x,here.y,paint)
                    }
                }
            }
            else -> canvas.drawPath(one.path,paint)
        }
    }

    fun touch(event:MotionEvent) {
        val left=event.rawX-event.x;val top=event.rawY-event.y
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelStroke();finger=event.getPointerId(event.actionIndex);points=JSONArray();began=time(event.eventTime)
                x=event.rawX;y=event.rawY;val style=look()
                line=Line(style,Path().apply{moveTo(x,y);lineTo(x+.1f,y)},ArrayList(),if(style.mode==InkMode.Pin)nextPin()else null)
                put(event.eventTime);told.drawing(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val index=event.findPointerIndex(finger)
                if(line!=null&&index>=0&&line?.style?.mode!=InkMode.Pin){
                    for(i in 0 until event.historySize)to(event.getHistoricalX(index,i)+left,event.getHistoricalY(index,i)+top,event.getHistoricalEventTime(i))
                    to(event.getX(index)+left,event.getY(index)+top,event.eventTime)
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> if(event.getPointerId(event.actionIndex)==finger) {
                val done=line?:return
                if(done.style.mode!=InkMode.Pin)to(event.getX(event.actionIndex)+left,event.getY(event.actionIndex)+top,event.eventTime)
                done.ended=maxOf(began,time(event.eventTime));drawn+=done;line=null;finger=-1
                // Lifting faded ink/laser changes only visibility. The normalized path stays in the annotation bundle.
                val style=done.style
                val record=JSONObject().put("t0",began).put("t1",done.ended).put("fw",(screen.width()/density).roundToInt())
                    .put("fh",(screen.height()/density).roundToInt()).put("pts",points)
                    .put("inkColor",JSONArray(listOf(Color.red(style.color),Color.green(style.color),Color.blue(style.color))))
                    .put("inkWidth",style.thickness).put("inkFades",style.mode==InkMode.Fade)
                if(style.mode==InkMode.Laser)record.put("laser",true)
                done.pin?.let{record.put("pin",it)}
                told.stroke(record)
            }
            MotionEvent.ACTION_CANCEL -> cancelStroke()
        }
        show()
    }
    private fun to(nextX:Float,nextY:Float,at:Long) {
        if(abs(nextX-x)<1&&abs(nextY-y)<1)return
        line?.takeIf{it.style.mode!=InkMode.Laser}?.path?.quadTo(x,y,(x+nextX)/2,(y+nextY)/2)
        x=nextX;y=nextY;put(at)
    }
    private fun put(at:Long) {
        val whenAt=time(at)
        fun part(of:Float,all:Int)=(of/all.coerceAtLeast(1)*10_000).roundToInt().coerceIn(0,10_000)
        points.put(part(x,screen.width())).put(part(y,screen.height())).put((whenAt-began).coerceAtLeast(0L))
        val now=line?:return
        if(now.style.mode==InkMode.Laser){
            now.samples.removeAll {whenAt-it.at>InkMotion.LASER_MS+40}
            now.samples.add(Point(x,y,whenAt))
        }else if(now.style.mode==InkMode.Pin&&now.samples.isEmpty())now.samples.add(Point(x,y,whenAt))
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
