package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import ly.anoma.hex.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min

/** An optional, original mechanical appearance. The selected theme, colours,
 * font, shape, layout and other preferences remain stored underneath this preset. */
internal enum class KnobPalette(val title:Int,val colors:KnobColors?) {
    Off(R.string.knob_off,null),
    Stone(R.string.knob_stone,KnobColors(0xe4e1d7,0xd1cec4,0xe27549,0x262724,0x282926,0x29221e,0xe6764b,0xf2e5cb)),
    Ink(R.string.knob_ink,KnobColors(0x343737,0x404443,0xd6e74e,0xf4f3ea,0xf4f3ea,0x252b13,0xc0dc3d,0xf2e8c9)),
    Ember(R.string.knob_ember,KnobColors(0xa84631,0x94402e,0xeee2ca,0xfff3e5,0xfff3e5,0x402c23,0xe56c4a,0xffe6c1)),
    Moss(R.string.knob_moss,KnobColors(0x425847,0x374b3c,0xeee1ad,0xf3f1df,0xf3f1df,0x30351e,0x436751,0xf4e8c1)),
    Frost(R.string.knob_frost,KnobColors(0xccdfe5,0xb8cdd5,0x244665,0x26343e,0x26343e,0xffffff,0x6799cf,0xf3fcff));
    companion object { fun read(value:String?)=entries.firstOrNull{it.name==value}?:Off }
}

private fun opaque(rgb:Int)=rgb or 0xff000000.toInt()
internal fun knobMix(a:Int,b:Int,amount:Float):Int {
    val t=amount.coerceIn(0f,1f)
    fun v(shift:Int)=(((a ushr shift and 255)*(1-t)+(b ushr shift and 255)*t)+.5f).toInt().coerceIn(0,255)
    return opaque((v(16) shl 16) or (v(8) shl 8) or v(0))
}

/** Separate letter, modifier, return/delete and rail inks: pale caps on a
 * dark chassis must not reuse a pale text colour from the inset toolbar. */
internal class KnobColors(cap:Int,modifier:Int,accent:Int,ink:Int,modifierInk:Int,accentInk:Int,displayStart:Int,displayEnd:Int) {
    val cap=opaque(cap);val modifier=opaque(modifier);val accent=opaque(accent)
    val ink=opaque(ink);val modifierInk=opaque(modifierInk);val accentInk=opaque(accentInk)
    val quiet=knobMix(this.ink,this.cap,.04f)
    val chassis=opaque(0x777a76);val chassisLight=opaque(0xa6a7a0);val chassisDark=opaque(0x434744)
    val plate=opaque(0x333735);val well=opaque(0x1e2220);val switch=opaque(0xc8783e)
    val displayStart=opaque(displayStart);val displayEnd=opaque(displayEnd)
    val rail=Palette(plate,opaque(0x252a28),opaque(0xf4f4ed),opaque(0xc6cdc7),opaque(0x58605b),plate,
        opaque(0x404744),opaque(0x49524e),opaque(0x616d66),this.accent,this.accentInk)
    fun previousFill(currentFill:Int,previous:KnobColors)=when(currentFill or 0xff000000.toInt()) {
        accent->previous.accent;modifier->previous.modifier;else->previous.cap
    }
}

/** Reflect only the controls that the mechanical finish actually masks.
 * The legacy inferred font can still depend on action rounding; the separate
 * editing keyboard retains its saved corner radius. */
internal data class KnobAvailability(val active:Boolean,val phone:PhoneControlAvailability){
    val capStyle get()=!active&&phone.capStyle
    val finish get()=!active&&phone.finish
    val actionRounding get()=if(active)phone.legacyFont&&phone.savedIcons==Icons.Google else phone.actionRounding
    val customPhoneFinish get()=!active&&phone.uniform
    val sceneThrough get()=!active
}
internal fun knobSceneInk(colors:KnobColors?,ordinary:Int)=colors?.rail?.ink?:ordinary

internal data class KnobBox(val left:Float,val top:Float,val right:Float,val bottom:Float) {
    val width get()=right-left;val height get()=bottom-top
    val cx get()=(left+right)*.5f;val cy get()=(top+bottom)*.5f
    fun inset(x:Float,y:Float=x)=KnobBox(left+x,top+y,right-x,bottom-y)
}
internal data class KnobFrame(val well:KnobBox,val shadow:KnobBox,val wall:KnobBox,val rim:KnobBox,val face:KnobBox,
                             val corner:Float,val labelShift:Float,val scale:Float,val reveal:Boolean)

/** One bound-relative geometry shared by the actual drawables and all previews.
 * It never changes the measured/touch bounds of a key. The switch is only
 * exposed during a palette change; a normal key depresses into its well. */
internal object KnobGeometry {
    const val RELEASE_MS=105L
    const val WAVE_MS=460L
    fun frame(box:KnobBox,down:Float=0f,flip:Float=0f):KnobFrame {
        val q=min(box.width,box.height).coerceAtLeast(.01f)
        val press=down.coerceIn(0f,1f)
        val well=box.inset(q*.016f)
        val shadow=KnobBox(well.left+q*.018f,well.top+q*.064f,well.right-q*.018f,well.bottom-q*.012f)
        val wall=KnobBox(well.left+q*.035f,well.top+q*(.020f+.075f*press),well.right-q*.035f,well.bottom-q*.040f)
        val rim=wall.copy(bottom=wall.bottom-q*(.115f-.073f*press))
        val face=rim.inset(q*.10f,q*.105f)
        val part=flip.coerceIn(0f,1f)
        val scale=if(part==0f||part==1f)1f else abs(cos(part*Math.PI)).toFloat().coerceAtLeast(.075f)
        return KnobFrame(well,shadow,wall,rim,face,q*.105f,face.cy-box.cy,scale,scale<.86f)
    }
    /** Right-to-left diagonal reseat; purely visual, no new action or hit box. */
    fun wave(elapsed:Long,x:Float,y:Float):Float {
        if(elapsed==Long.MAX_VALUE)return 1f
        val delay=(1f-x.coerceIn(0f,1f))*124f+y.coerceIn(0f,1f)*76f
        return ((elapsed-delay)/260f).coerceIn(0f,1f)
    }
}

internal data class KnobLayer(val box:KnobBox,val radius:Float,val start:Int,val end:Int=start,val honey:Boolean=false,val moving:Boolean=false)
internal fun knobLayers(frame:KnobFrame,fill:Int,colors:KnobColors,honey:Boolean):List<KnobLayer>{
    val q=min(frame.well.width,frame.well.height)
    return buildList{
        add(KnobLayer(frame.well,frame.corner,colors.well,colors.plate,honey))
        if(frame.reveal){
            val cx=frame.well.cx;val cy=frame.well.cy
            add(KnobLayer(KnobBox(cx-q*.145f,cy-q*.145f,cx+q*.145f,cy+q*.145f),q*.04f,colors.chassisDark,colors.well))
            add(KnobLayer(KnobBox(cx-q*.09f,cy-q*.028f,cx+q*.09f,cy+q*.028f),q*.012f,colors.switch))
            add(KnobLayer(KnobBox(cx-q*.028f,cy-q*.09f,cx+q*.028f,cy+q*.09f),q*.012f,colors.switch))
        }
        add(KnobLayer(frame.shadow,frame.corner,opaque(0x161a17),colors.well,honey,true))
        add(KnobLayer(frame.wall,frame.corner,knobMix(fill,Color.BLACK,.23f),knobMix(fill,Color.BLACK,.40f),honey,true))
        add(KnobLayer(frame.rim,frame.corner,knobMix(fill,Color.WHITE,.23f),knobMix(fill,Color.BLACK,.17f),honey,true))
        add(KnobLayer(frame.face,frame.corner*.61f,knobMix(fill,Color.WHITE,.047f),knobMix(fill,Color.BLACK,.034f),honey,true))
    }
}

/** Original vector finish. No images, font or audio from the reference. The
 * geometry stays within the cap's original rectangle, including tiny/Fold cells. */
internal class KnobPainter {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect=RectF()
    private val path=Path()
    private fun face(canvas:Canvas,box:KnobBox,corner:Float,a:Int,b:Int=a,honey:Boolean=false,stroke:Float=0f) {
        if(box.width<=0f||box.height<=0f)return
        rect.set(box.left,box.top,box.right,box.bottom)
        paint.style=if(stroke>0f)Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth=stroke;paint.color=a;paint.shader=if(a!=b)LinearGradient(0f,box.top,0f,box.bottom,a,b,Shader.TileMode.CLAMP)else null
        if(honey){Silhouette.Hexagon.trace(path,box.left,box.top,box.width,box.height,detail=-1);canvas.drawPath(path,paint)}
        else canvas.drawRoundRect(rect,corner.coerceAtMost(min(box.width,box.height)*.5f),corner.coerceAtMost(min(box.width,box.height)*.5f),paint)
        paint.shader=null;paint.style=Paint.Style.FILL
    }
    fun cap(canvas:Canvas,frame:KnobFrame,fill:Int,colors:KnobColors,honey:Boolean) {
        var moving=false
        for(layer in knobLayers(frame,fill,colors,honey)){
            if(layer.moving&&!moving){
                canvas.save();moving=true
                if(frame.scale!=1f)canvas.scale(1f,frame.scale,frame.well.cx,frame.well.cy)
            }
            face(canvas,layer.box,layer.radius,layer.start,layer.end,layer.honey)
        }
        if(moving)canvas.restore()
    }
    /** An anodized edge surrounds the real keyboard, without inset padding or clipping keys. */
    fun panel(canvas:Canvas,box:KnobBox,colors:KnobColors,density:Float) {
        val line=(1.65f*density).coerceAtMost(min(box.width,box.height)*.035f)
        if(line<=0f)return
        face(canvas,box.inset(line*.5f),14f*density,colors.chassisLight,colors.chassisDark,stroke=line)
        face(canvas,box.inset(line*1.6f),12f*density,colors.chassisDark,colors.well,stroke=(line*.65f).coerceAtLeast(.5f))
    }
    /** A recessed display beneath the *actual* suggestion/tool row. The line
     * is decorative only: no fake status text, value, knob or input control. */
    fun display(canvas:Canvas,box:KnobBox,colors:KnobColors,density:Float) {
        val h=box.height
        if(box.width<=8*density||h<=8*density)return
        val body=box.inset(2*density,2.4f*density)
        face(canvas,body,8*density,colors.well,colors.chassisDark)
        val inner=body.inset(1.15f*density)
        face(canvas,inner,6.5f*density,colors.rail.sheet,colors.well)
        val line=KnobBox(inner.left+2*density,inner.bottom-1.6f*density,inner.right-2*density,inner.bottom)
        if(line.width>0f){
            paint.style=Paint.Style.FILL;paint.shader=LinearGradient(line.left,0f,line.right,0f,colors.displayStart,colors.displayEnd,Shader.TileMode.CLAMP)
            canvas.drawRoundRect(line.left,line.top,line.right,line.bottom,.8f*density,.8f*density,paint);paint.shader=null
        }
    }
}

/** The actual key's visual state. Pressed draws immediately; release is a
 * short return to the same well. Other existing key motion/sound settings still run. */
internal class KnobFace(private val fill:Int,private val colors:KnobColors,private val honey:Boolean):Drawable(){
    private val painter=KnobPainter()
    private var down=false;private var lifted=-KnobGeometry.RELEASE_MS
    private var area=KnobBox(0f,0f,0f,0f)
    private var resting=KnobGeometry.frame(area)
    private var pressed=KnobGeometry.frame(area,1f)
    private fun progress()=if(down)1f else (1f-(SystemClock.uptimeMillis()-lifted)/KnobGeometry.RELEASE_MS.toFloat()).coerceIn(0f,1f)
    internal fun labelShift():Float { val p=progress();return resting.labelShift+(pressed.labelShift-resting.labelShift)*p }
    override fun isStateful()=true
    override fun onStateChange(state:IntArray):Boolean{
        val now=android.R.attr.state_pressed in state
        if(now==down)return false
        down=now;lifted=if(now||!ValueAnimator.areAnimatorsEnabled())-KnobGeometry.RELEASE_MS else SystemClock.uptimeMillis()
        invalidateSelf();return true
    }
    override fun jumpToCurrentState(){lifted=-KnobGeometry.RELEASE_MS;invalidateSelf()}
    override fun onBoundsChange(bounds:Rect){area=KnobBox(bounds.left.toFloat(),bounds.top.toFloat(),bounds.right.toFloat(),bounds.bottom.toFloat());resting=KnobGeometry.frame(area);pressed=KnobGeometry.frame(area,1f)}
    override fun draw(canvas:Canvas){
        if(area.width<=0f||area.height<=0f)return
        val p=progress();painter.cap(canvas,when(p){0f->resting;1f->pressed;else->KnobGeometry.frame(area,p)},fill,colors,honey)
        if(!down&&p>0f)invalidateSelf()
    }
    @Suppress("DEPRECATION")
    override fun getOutline(outline:Outline){
        if(honey){
            val path=Path();Silhouette.Hexagon.trace(path,area.left,area.top,area.width,area.height,detail=-1)
            if(android.os.Build.VERSION.SDK_INT>=30)outline.setPath(path)else outline.setConvexPath(path)
        }else outline.setRoundRect(bounds,resting.corner)
    }
    override fun setAlpha(alpha:Int)=Unit
    override fun setColorFilter(filter:ColorFilter?)=Unit
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

internal class KnobPanel(private val content:Drawable,private val colors:KnobColors,private val density:Float):Drawable(),Drawable.Callback{
    private val painter=KnobPainter()
    init{content.callback=this}
    override fun onBoundsChange(bounds:Rect){content.bounds=bounds}
    override fun draw(canvas:Canvas){content.draw(canvas);painter.panel(canvas,KnobBox(bounds.left.toFloat(),bounds.top.toFloat(),bounds.right.toFloat(),bounds.bottom.toFloat()),colors,density)}
    override fun getOutline(outline:Outline){content.getOutline(outline)}
    override fun setAlpha(alpha:Int){content.alpha=alpha}
    override fun setColorFilter(filter:ColorFilter?){content.colorFilter=filter}
    override fun invalidateDrawable(who:Drawable){invalidateSelf()}
    override fun scheduleDrawable(who:Drawable,what:Runnable,whenAt:Long){scheduleSelf(what,whenAt)}
    override fun unscheduleDrawable(who:Drawable,what:Runnable){unscheduleSelf(what)}
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
internal class KnobDisplay(private val colors:KnobColors,private val density:Float):Drawable(){
    private val painter=KnobPainter()
    override fun draw(canvas:Canvas){painter.display(canvas,KnobBox(bounds.left.toFloat(),bounds.top.toFloat(),bounds.right.toFloat(),bounds.bottom.toFloat()),colors,density)}
    override fun setAlpha(alpha:Int)=Unit
    override fun setColorFilter(filter:ColorFilter?)=Unit
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
