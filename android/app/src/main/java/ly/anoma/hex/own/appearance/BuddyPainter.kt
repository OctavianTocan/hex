package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.IdentityHashMap

/** Draws the exact shared vector/animation stage. The Android adapter reuses its paint, dynamic path,
 * and static gradient/path caches; geometry/clock have no access to the editor or characters typed. */
internal class BuddyPainter {
    private val stage by lazy(LazyThreadSafetyMode.NONE){BuddyMotion()}
    private val habitat by lazy(LazyThreadSafetyMode.NONE){BuddyHabitat()}
    private val mic by lazy(LazyThreadSafetyMode.NONE){BuddyMicArt()}
    private val adapter=AndroidBuddySurface()
    fun tapKey(buddy:TypingBuddy,x:Float,y:Float,markY:Float,halfWidth:Float,homeX:Float,homeY:Float,radius:Float,now:Long,keyTop:Float) {
        buddy.artwork?.let { stage.tapKey(it,x,y,markY,halfWidth,homeX,homeY,radius,now,keyTop) }
    }
    fun beginDelete(buddy:TypingBuddy,x:Float,y:Float,markY:Float,halfWidth:Float,homeX:Float,homeY:Float,radius:Float,now:Long,keyTop:Float){
        buddy.artwork?.let{stage.beginDelete(it,x,y,markY,halfWidth,homeX,homeY,radius,now,keyTop)}
    }
    fun repeatDelete(buddy:TypingBuddy,x:Float,y:Float,markY:Float,halfWidth:Float,homeX:Float,homeY:Float,radius:Float,now:Long,keyTop:Float)=
        buddy.artwork?.let{stage.repeatDelete(it,x,y,markY,halfWidth,homeX,homeY,radius,now,keyTop)}?:false
    fun releaseDelete(now:Long)=stage.releaseDelete(now)
    fun drawKeyboard(canvas:Canvas,buddy:TypingBuddy,left:Float,top:Float,right:Float,bottom:Float,keysTop:Float,perchLeft:Float,perchRight:Float,
                     homeX:Float,homeY:Float,radius:Float,now:Long,animate:Boolean,layer:BuddyMotion.Layer=BuddyMotion.Layer.ALL){
        val kind=buddy.artwork?:return
        val saved=adapter.begin(canvas)
        try { stage.drawKeyboardLayer(adapter,kind,left,top,right,bottom,keysTop,perchLeft,perchRight,homeX,homeY,radius,now,animate,layer) }
        finally { adapter.end(canvas,saved) }
    }
    fun perch(canvas:Canvas,buddy:TypingBuddy,left:Float,top:Float,right:Float,bottom:Float,homeX:Float,homeY:Float,radius:Float,mood:Float){
        val kind=buddy.artwork?:return;val saved=adapter.begin(canvas)
        try {adapter.clip(left,top,right,bottom);stage.perch(adapter,kind,homeX,homeY,radius,mood)}
        finally {adapter.end(canvas,saved)}
    }
    fun microphone(canvas:Canvas,buddy:TypingBuddy,x:Float,y:Float,side:Float,ink:Int,sheet:Int,listening:Boolean,reaction:Float,blink:Float,phase:Float){
        val kind=buddy.artwork?:return;val saved=adapter.begin(canvas)
        try {mic.draw(adapter,kind,x,y,side,ink,sheet,listening,reaction,blink,phase)}
        finally {adapter.end(canvas,saved)}
    }
    fun greet(canvas:Canvas,buddy:TypingBuddy,left:Float,top:Float,right:Float,bottom:Float,homeX:Float,homeY:Float,radius:Float,progress:Float){
        val kind=buddy.artwork?:return
        val saved=adapter.begin(canvas)
        try {stage.wakeKeyboard(adapter,kind,homeX,homeY,radius,progress,top,bottom,left,right)}
        finally {adapter.end(canvas,saved)}
    }
    fun habitat(canvas:Canvas,buddy:TypingBuddy,wide:Float,high:Float,time:Long,selected:Boolean,animate:Boolean,restSleep:Float,restBlink:Float,base:Int,quiet:Int,accent:Int) {
        val kind=buddy.artwork?:return
        val saved=adapter.begin(canvas)
        try {habitat.draw(adapter,kind,wide,high,time,selected,animate,restSleep,restBlink,base,quiet,accent)}
        finally {adapter.end(canvas,saved)}
    }
    fun markRevision(now:Long,moving:Boolean)=stage.markRevision(now,moving)
    fun actorRevision(buddy:TypingBuddy,now:Long,moving:Boolean)=buddy.artwork?.let{stage.actorRevision(it,now,moving)}?:0L
    fun nextFrame(buddy:TypingBuddy,now:Long)=buddy.artwork?.let{stage.delay(it,now)}?:-1L
    fun clear(){stage.clear();adapter.clearGeometry()}
    companion object { const val PREVIEW_MS=BuddyMotion.SETTLE_MS;const val FRAME=20L }
}

private class AndroidBuddySurface:BuddyArt.Surface {
    private var target:Canvas?=null
    private val canvas get()=checkNotNull(target)
    fun begin(canvas:Canvas):Int{val saved=canvas.save();target=canvas;return saved}
    fun end(canvas:Canvas,saved:Int){target=null;canvas.restoreToCount(saved)}
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND }
    private val dynamic=Path()
    private val keyboardClip=Path()
    fun clearGeometry(){dynamic.rewind();keyboardClip.rewind()}
    private val paths=IdentityHashMap<BuddyArt.Vector,Path>()
    private val shaders=IdentityHashMap<BuddyArt.Brush,Shader>()
    override fun save(){canvas.save()}
    override fun restore(){canvas.restore()}
    override fun translate(x:Float,y:Float)=canvas.translate(x,y)
    override fun scale(x:Float,y:Float)=canvas.scale(x,y)
    override fun rotate(degrees:Float)=canvas.rotate(degrees)
    override fun clip(l:Float,t:Float,r:Float,b:Float){canvas.clipRect(l,t,r,b)}
    override fun clipKeyboard(l:Float,top:Float,r:Float,bottom:Float,keyTop:Float,perchLeft:Float,perchRight:Float){
        keyboardClip.rewind()
        // One contiguous contour: no internal clip edge where the tiny perch meets the key plane.
        keyboardClip.moveTo(perchLeft,top);keyboardClip.lineTo(perchRight,top)
        keyboardClip.lineTo(perchRight,keyTop);keyboardClip.lineTo(r,keyTop)
        keyboardClip.lineTo(r,bottom);keyboardClip.lineTo(l,bottom)
        keyboardClip.lineTo(l,keyTop);keyboardClip.lineTo(perchLeft,keyTop);keyboardClip.close()
        canvas.clipPath(keyboardClip)
    }
    private fun path(vector:BuddyArt.Vector):Path {
        if(vector.immutable) paths[vector]?.let{return it}
        val result=if(vector.immutable)Path()else dynamic.also{it.rewind()}
        val d=vector.data;var i=0
        while(i<vector.size)when(d[i++].toInt()){
            BuddyArt.Vector.MOVE->result.moveTo(d[i++],d[i++])
            BuddyArt.Vector.LINE->result.lineTo(d[i++],d[i++])
            BuddyArt.Vector.QUAD->result.quadTo(d[i++],d[i++],d[i++],d[i++])
            BuddyArt.Vector.CUBIC->result.cubicTo(d[i++],d[i++],d[i++],d[i++],d[i++],d[i++])
            BuddyArt.Vector.CLOSE->result.close()
        }
        if(vector.immutable)paths[vector]=result
        return result
    }
    private fun shade(brush:BuddyArt.Brush):Shader=shaders.getOrPut(brush){
        if(brush.kind==BuddyArt.Brush.LINEAR)LinearGradient(brush.x1,brush.y1,brush.x2,brush.y2,brush.colours,brush.stops,Shader.TileMode.CLAMP)
        else RadialGradient(brush.x1,brush.y1,brush.x2,brush.colours,brush.stops,Shader.TileMode.CLAMP)
    }
    private fun solid(colour:Int,alpha:Float){
        paint.style=Paint.Style.FILL;paint.shader=null;paint.color=colour
        paint.alpha=(android.graphics.Color.alpha(colour)*alpha.coerceIn(0f,1f)).toInt()
    }
    private fun paintBrush(brush:BuddyArt.Brush,alpha:Float){
        if(brush.kind==BuddyArt.Brush.SOLID)solid(brush.colours[0],alpha)else{
            paint.style=Paint.Style.FILL;paint.color=android.graphics.Color.WHITE;paint.shader=shade(brush)
            paint.alpha=(255*alpha.coerceIn(0f,1f)).toInt()
        }
    }
    private fun pen(colour:Int,width:Float,alpha:Float){solid(colour,alpha);paint.style=Paint.Style.STROKE;paint.strokeWidth=width}
    override fun fill(p:BuddyArt.Vector,brush:BuddyArt.Brush,alpha:Float){paintBrush(brush,alpha);canvas.drawPath(path(p),paint)}
    override fun stroke(p:BuddyArt.Vector,colour:Int,width:Float,alpha:Float){pen(colour,width,alpha);canvas.drawPath(path(p),paint)}
    override fun oval(x:Float,y:Float,rx:Float,ry:Float,brush:BuddyArt.Brush,alpha:Float){paintBrush(brush,alpha);canvas.drawOval(x-rx,y-ry,x+rx,y+ry,paint)}
    override fun ovalSolid(x:Float,y:Float,rx:Float,ry:Float,colour:Int,alpha:Float){solid(colour,alpha);canvas.drawOval(x-rx,y-ry,x+rx,y+ry,paint)}
    override fun ovalStroke(x:Float,y:Float,rx:Float,ry:Float,colour:Int,width:Float,alpha:Float){pen(colour,width,alpha);canvas.drawOval(x-rx,y-ry,x+rx,y+ry,paint)}
    override fun dot(x:Float,y:Float,r:Float,colour:Int,alpha:Float){solid(colour,alpha);canvas.drawCircle(x,y,r,paint)}
    override fun line(x1:Float,y1:Float,x2:Float,y2:Float,colour:Int,width:Float,alpha:Float){pen(colour,width,alpha);canvas.drawLine(x1,y1,x2,y2,paint)}
    override fun rounded(left:Float,top:Float,right:Float,bottom:Float,corner:Float,colour:Int,alpha:Float){
        solid(colour,alpha);canvas.drawRoundRect(left,top,right,bottom,corner,corner,paint)
    }
}
