package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import ly.anoma.hex.R
import kotlin.math.PI
import kotlin.math.sin

/** Optional original vector companions. No sound, assets, text, history or editor contents are needed. */
internal enum class TypingBuddy(val title: Int, val description: Int, val tint: Int, val shade: Int) {
    Off(R.string.buddy_off, R.string.buddy_off_help, 0, 0),
    Ripple(R.string.buddy_ripple, R.string.buddy_ripple_help, 0xff70d4ee.toInt(), 0xff347caf.toInt()),
    Hops(R.string.buddy_hops, R.string.buddy_hops_help, 0xffa0d879.toInt(), 0xff527e42.toInt()),
    Coral(R.string.buddy_coral, R.string.buddy_coral_help, 0xfff78eac.toInt(), 0xffaa496b.toInt()),
    Nimbus(R.string.buddy_nimbus, R.string.buddy_nimbus_help, 0xffd0d5ee.toInt(), 0xff6873a2.toInt()),
    Pollen(R.string.buddy_pollen, R.string.buddy_pollen_help, 0xffffce64.toInt(), 0xff976323.toInt()),
    Glimmer(R.string.buddy_glimmer, R.string.buddy_glimmer_help, 0xffc7b3ff.toInt(), 0xff7963bc.toInt());

    companion object {
        fun stored(name: String?) = entries.firstOrNull { it.name == name } ?: Off
    }
}

/** A short, one-target reaction. All drawing uses the same local geometry in settings and the actual keyboard.
 * It is deliberately cheap: a handful of paths, no bitmaps, particles or idle frame clock. */
internal class BuddyPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private fun fill(color: Int, opacity: Float = 1f) { paint.style = Paint.Style.FILL; paint.color = color; paint.alpha = (255 * opacity).toInt().coerceIn(0,255) }
    private fun stroke(color: Int, width: Float, opacity: Float = 1f) { fill(color,opacity); paint.style = Paint.Style.STROKE; paint.strokeWidth = width }
    private fun oval(canvas: Canvas, color: Int, x: Float, y: Float, w: Float, h: Float) { fill(color); canvas.drawOval(x-w,y-h,x+w,y+h,paint) }
    private fun eye(canvas: Canvas, x: Float, y: Float, awake: Boolean) {
        if (awake) { oval(canvas,Color.rgb(53,42,66),x,y,.105f,.145f); oval(canvas,Color.WHITE,x-.035f,y-.05f,.036f,.044f) }
        else { stroke(Color.rgb(53,42,66),.045f); canvas.drawArc(x-.12f,y-.05f,x+.12f,y+.09f,10f,160f,false,paint) }
    }
    private fun face(canvas: Canvas, awake: Boolean, y: Float = 0f) {
        eye(canvas,-.25f,y,awake);eye(canvas,.25f,y,awake)
        stroke(Color.rgb(53,42,66),.04f);canvas.drawArc(-.105f,y+.1f,.105f,y+.27f,5f,170f,false,paint)
        oval(canvas,0xffffa7ba.toInt(),-.42f,y+.15f,.085f,.047f);oval(canvas,0xffffa7ba.toInt(),.42f,y+.15f,.085f,.047f)
    }
    private fun body(canvas: Canvas, buddy: TypingBuddy, x: Float, y: Float, half: Float, awake: Boolean, tilt: Float = 0f) {
        if (buddy == TypingBuddy.Off) return
        canvas.save();canvas.translate(x,y);canvas.rotate(tilt);canvas.scale(half,half)
        when (buddy) {
            TypingBuddy.Ripple -> {
                path.reset();path.moveTo(0f,-.89f);path.cubicTo(.13f,-.62f,.72f,-.23f,.72f,.24f);path.cubicTo(.72f,.94f,-.72f,.94f,-.72f,.24f);path.cubicTo(-.72f,-.23f,-.13f,-.62f,0f,-.89f);path.close()
                fill(buddy.tint);canvas.drawPath(path,paint);stroke(buddy.shade,.055f,.85f);canvas.drawPath(path,paint)
                oval(canvas,0xffd8f6ff.toInt(),-.32f,-.22f,.13f,.24f);face(canvas,awake,.16f)
            }
            TypingBuddy.Hops -> {
                oval(canvas,buddy.shade,0f,.2f,.77f,.54f);oval(canvas,buddy.tint,0f,.12f,.72f,.53f)
                for(i in -1..1 step 2){oval(canvas,buddy.shade,i*.42f,-.35f,.3f,.33f);oval(canvas,buddy.tint,i*.42f,-.37f,.25f,.28f);eye(canvas,i*.42f,-.37f,awake);oval(canvas,buddy.tint,i*.56f,.59f,.25f,.13f)}
                oval(canvas,0xffe6f4a8.toInt(),0f,.31f,.39f,.27f);stroke(0xff455740.toInt(),.04f);canvas.drawArc(-.22f,.09f,.22f,.32f,5f,170f,false,paint)
            }
            TypingBuddy.Coral -> {
                oval(canvas,buddy.shade,0f,-.08f,.75f,.63f);oval(canvas,buddy.tint,0f,-.13f,.71f,.6f)
                for(i in -2..2)oval(canvas,buddy.tint,i*.25f,.48f,.19f,.24f)
                oval(canvas,0xffffbed1.toInt(),-.33f,-.46f,.16f,.09f);face(canvas,awake,-.05f)
            }
            TypingBuddy.Nimbus -> {
                oval(canvas,buddy.shade,0f,.17f,.9f,.46f)
                oval(canvas,buddy.tint,-.48f,.11f,.41f,.4f);oval(canvas,buddy.tint,.48f,.1f,.42f,.42f);oval(canvas,buddy.tint,0f,-.25f,.55f,.52f);oval(canvas,buddy.tint,0f,.2f,.75f,.4f);face(canvas,awake,.12f)
            }
            TypingBuddy.Pollen -> {
                oval(canvas,0xffecfaff.toInt(),-.47f,-.33f,.36f,.42f);oval(canvas,0xffecfaff.toInt(),.47f,-.33f,.36f,.42f)
                stroke(buddy.shade,.056f);canvas.drawLine(-.25f,-.45f,-.37f,-.77f,paint);canvas.drawLine(.25f,-.45f,.37f,-.77f,paint);oval(canvas,buddy.shade,-.37f,-.77f,.08f,.08f);oval(canvas,buddy.shade,.37f,-.77f,.08f,.08f)
                oval(canvas,buddy.shade,0f,.1f,.66f,.62f);oval(canvas,buddy.tint,0f,.01f,.62f,.56f);stroke(buddy.shade,.14f);canvas.drawArc(-.55f,-.19f,.55f,.47f,15f,150f,false,paint);face(canvas,awake,-.1f)
            }
            TypingBuddy.Glimmer -> {
                path.reset();path.moveTo(-.69f,.5f);path.lineTo(-.69f,-.18f);path.cubicTo(-.69f,-1f,.69f,-1f,.69f,-.18f);path.lineTo(.69f,.5f);path.quadTo(.45f,.81f,.23f,.53f);path.quadTo(0f,.82f,-.23f,.53f);path.quadTo(-.46f,.81f,-.69f,.5f);path.close()
                fill(buddy.tint);canvas.drawPath(path,paint);stroke(buddy.shade,.05f);canvas.drawPath(path,paint);oval(canvas,0xffe9e1ff.toInt(),-.32f,-.35f,.12f,.21f);face(canvas,awake,-.04f)
            }
            TypingBuddy.Off -> Unit
        }
        canvas.restore()
    }
    private fun sparkle(canvas: Canvas,x:Float,y:Float,r:Float,color:Int,alpha:Float) {
        path.reset();path.moveTo(x,y-r);path.quadTo(x+r*.16f,y-r*.16f,x+r,y);path.quadTo(x+r*.16f,y+r*.16f,x,y+r);path.quadTo(x-r*.16f,y+r*.16f,x-r,y);path.quadTo(x-r*.16f,y-r*.16f,x,y-r);path.close();fill(color,alpha);canvas.drawPath(path,paint)
    }
    fun portrait(canvas:Canvas,buddy:TypingBuddy,x:Float,y:Float,half:Float) = body(canvas,buddy,x,y,half,true)

    /** The home perch at the upper-right margin stays out of the key's central letter. [progress] less than 1 is active. */
    fun draw(canvas:Canvas,buddy:TypingBuddy,width:Float,height:Float,half:Float,targetX:Float,targetY:Float,progress:Float,homeX:Float=width-half*1.2f,homeY:Float=half*1.08f) {
        if(buddy==TypingBuddy.Off||width<half*3||height<half*3)return
        val t=progress.coerceIn(0f,1f);val flight=sin(t*PI).toFloat().coerceAtLeast(0f)
        val x=targetX.coerceIn(half,width-half);val y=targetY.coerceIn(half,height-half)
        val arc=sin(t*PI).toFloat();val alpha=(1-t).coerceIn(0f,1f)
        canvas.save();canvas.clipRect(0f,0f,width,height)
        if(t<1f)when(buddy){
            TypingBuddy.Coral->{
                val reach=(flight*1.5f).coerceAtMost(1f);val ex=homeX+(x-homeX)*reach;val ey=homeY+(y-homeY)*reach
                path.reset();path.moveTo(homeX,homeY+half*.45f);path.cubicTo(homeX-half*3*reach,(homeY+ey)/2,ex+half*2*reach,ey-half*2*reach,ex,ey)
                stroke(buddy.shade,half*.29f,.92f);canvas.drawPath(path,paint);stroke(buddy.tint,half*.19f,.95f);canvas.drawPath(path,paint)
                fill(buddy.tint,.9f);canvas.drawCircle(ex,ey,half*.24f,paint)
            }
            TypingBuddy.Ripple->{
                val advance=(t*2.7f).coerceAtMost(1f);val dx=homeX+(x-homeX)*advance;val dy=homeY+(y-homeY)*advance-half*2*sin(advance*PI).toFloat()
                if(advance<1f)oval(canvas,buddy.tint,dx,dy,half*.2f,half*.32f)
                else for(i in 0..5){val angle=(i*PI/3).toFloat();val r=half*(.4f+t*1.3f);fill(buddy.tint,alpha);canvas.drawCircle(x+kotlin.math.cos(angle)*r,y+kotlin.math.sin(angle)*r,half*.12f,paint)}
                stroke(buddy.shade,half*.065f,alpha);canvas.drawCircle(x,y,half*(.5f+t),paint)
            }
            TypingBuddy.Nimbus->{
                if(t<.68f){val ex=homeX+(x-homeX)*(flight*1.6f).coerceAtMost(1f);val ey=homeY+(y-homeY)*(flight*1.6f).coerceAtMost(1f)
                    path.reset();path.moveTo(homeX,homeY+half*.45f);for(i in 1..5){val q=i/6f;path.lineTo(homeX+(ex-homeX)*q+(if(i%2==0)half*.43f else -half*.43f),homeY+(ey-homeY)*q)};path.lineTo(ex,ey)
                    stroke(buddy.shade,half*.19f,alpha);canvas.drawPath(path,paint);stroke(0xffffef9a.toInt(),half*.09f,alpha);canvas.drawPath(path,paint)}
                sparkle(canvas,x,y,half*.63f,buddy.tint,alpha)
            }
            TypingBuddy.Hops->{
                // A frog catches a key with a quick straight tongue flick, rather than a travelling body.
                val reach=(sin(t*PI).toFloat()*1.75f).coerceIn(0f,1f)
                val ex=homeX+(x-homeX)*reach;val ey=homeY+(y-homeY)*reach
                stroke(0xffa74475.toInt(),half*.27f,.92f);canvas.drawLine(homeX,homeY+half*.20f,ex,ey,paint)
                stroke(0xfff78aad.toInt(),half*.17f,.98f);canvas.drawLine(homeX,homeY+half*.20f,ex,ey,paint)
                fill(0xfff78aad.toInt(),.95f);canvas.drawCircle(ex,ey,half*.25f,paint)
                if(reach>=.98f)sparkle(canvas,x,y,half*.55f,buddy.tint,alpha)
            }
            TypingBuddy.Pollen->{
                val reach=(flight*1.15f).coerceAtMost(1f);val bx=homeX+(x-homeX)*reach;val by=homeY+(y-homeY)*reach-arc*half*.9f
                sparkle(canvas,x,y,half*.63f,buddy.tint,alpha*.8f)
                body(canvas,buddy,bx.coerceIn(half,width-half),by.coerceIn(half,height-half),half,true,arc*-14f)
                canvas.restore();return
            }
            TypingBuddy.Glimmer->{
                for(i in 0..3){val p=(t*1.8f-i*.12f).coerceIn(0f,1f);if(p>0f){val sx=homeX+(x-homeX)*p;val sy=homeY+(y-homeY)*p-half*1.3f*sin(p*PI).toFloat();sparkle(canvas,sx,sy,half*(.22f+i*.05f),buddy.tint,alpha)}}
            }
            TypingBuddy.Off -> Unit
        }
        body(canvas,buddy,homeX,homeY,half,t<1f,if(t<1f)flight*5f else 0f)
        canvas.restore()
    }
    companion object { const val DURATION=560L; const val FRAME=42L }
}
