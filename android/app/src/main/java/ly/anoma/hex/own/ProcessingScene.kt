package ly.anoma.hex.own

import android.graphics.Canvas
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val radialScenes = setOf(Scene.Ripples, Scene.Radar, Scene.Eclipse, Scene.Shield,
    Scene.Loot, Scene.Sparks, Scene.Glow)

/** Loading is cyclic, never a percentage. The stage, palette and motifs belong
 * to the selected scene. Narrow bars use fewer marks, not a smaller clock. */
internal fun Scene.processing(canvas: Canvas, stage: Stage, ms: Long, blend: Float, motion: Boolean) = with(stage) {
    if (wide <= 0f || high <= 0f) return@with
    val center = wide/2
    val half = wide*.45f
    val radius = minOf(half*.78f,middle*.68f)
    val cycle = (ms % 1600L)/1600f
    val turn = cycle * (2*PI).toFloat()
    val breath = .5f-.5f*cos(turn)
    val n = (half/(3.6f*dp)).toInt().coerceIn(4,72)
    val step = half*2/n
    val dot = minOf(1.7f*dp,step*.26f)
    fun light(u: Float): Float {
        val d = abs(u-cycle)
        return (1f-minOf(d,1f-d)*5f).coerceIn(0f,1f)
    }
    fun point(x: Float,y: Float,r: Float,shine: Float) {
        fill(between(shine),(.32f+.68f*shine)*blend)
        canvas.drawCircle(x,y,r,paint)
    }
    if (!motion) {
        // A fixed ellipsis reads as processing even on the smallest voice bar.
        for (i in -1..1) point(center+i*dot*3.5f,middle,dot*1.25f,1f)
        line(ink,.55f*blend,dp)
        if (half > dot*6) for (sign in listOf(-1,1))
            canvas.drawLine(center+sign*dot*6,middle,center+sign*half,middle,paint)
        return@with
    }
    val shape = canvas.save()
    if (this@processing in radialScenes) {
        for (i in 0..n) {
            val u = i.toFloat()/n
            val offset = half*(2*u-1)
            if (abs(offset) > radius+3*dot) point(center+offset,middle,dot*(.6f+light(u)),light(u))
        }
    }
    when (this@processing) {
        Scene.Ripples, Scene.Radar, Scene.Eclipse, Scene.Shield -> {
            line(accent,.86f*blend,1.55f*dp)
            when (this@processing) {
                Scene.Ripples -> for (i in 0..2) {
                    val age = (cycle+i/3f)%1f
                    line(accent,(1f-age)*blend,dp*1.4f)
                    canvas.drawCircle(center,middle,radius*age,paint)
                }
                Scene.Radar -> {
                    canvas.drawCircle(center,middle,radius,paint)
                    for (i in 0..7) {
                        val angle = turn-i*.09f
                        line(accent,blend*(1-i/8f),dp)
                        canvas.drawLine(center,middle,center+cos(angle)*radius,middle+sin(angle)*radius,paint)
                    }
                }
                Scene.Eclipse -> {
                    canvas.drawArc(center-radius,middle-radius,center+radius,middle+radius,
                        360f*cycle,230f+60f*breath,false,paint)
                    point(center+radius*.55f*cos(turn),middle+radius*.55f*sin(turn),dot*1.25f,1f)
                }
                else -> for (i in 0 until 6) {
                    val a = i*PI.toFloat()/3
                    val b = a+PI.toFloat()/3
                    line(accent,blend*(.3f+.7f*light(i/6f)),dp*1.8f)
                    canvas.drawLine(center+radius*sin(a),middle-radius*cos(a),
                        center+radius*sin(b),middle-radius*cos(b),paint)
                }
            }
        }
        Scene.Waves, Scene.Tide, Scene.Silk, Scene.Strings, Scene.Laser, Scene.Pulse, Scene.Ridge -> {
            val strands = when (this@processing) {
                Scene.Silk -> 4
                Scene.Strings, Scene.Tide -> 3
                else -> 1
            }
            for (j in 0 until strands) {
                path.rewind()
                for (i in 0..48) {
                    val u = i/48f
                    val x = center+half*(2*u-1)
                    val angle = u*2*PI.toFloat()-turn
                    val y = middle+radius*when (this@processing) {
                        Scene.Silk -> .28f*sin(angle+j*.6f)+.12f*sin(2*angle+j*.35f)
                        Scene.Strings -> (j-1)*.32f+.09f*light(u)
                        Scene.Tide -> .22f*sin(angle+j*.6f)+j*.16f
                        Scene.Waves -> -.42f*light(u)*light(u)
                        Scene.Pulse -> .31f*sin(2*angle)*(.25f+.75f*breath)
                        Scene.Ridge -> -.24f*abs(sin(u*15.7f))*(.2f+.8f*light(u))
                        else -> 0f
                    }
                    if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                line(between(1f-j*.22f),blend*(.88f-j*.12f),dp*if (this@processing == Scene.Silk) 2.4f else 1.5f)
                canvas.drawPath(path,paint)
            }
            if (this@processing == Scene.Laser || this@processing == Scene.Strings || this@processing == Scene.Ridge) {
                val x = center-half+2*half*cycle
                point(x,middle,dot*1.55f,1f)
                if (this@processing == Scene.Laser) point(x,middle,dot*2.7f,.32f)
            }
        }
        Scene.Loot, Scene.Sparks, Scene.Glow -> {
            if (this@processing == Scene.Glow) {
                for (i in 6 downTo 1) {
                    line(accent,blend*(.15f+.11f*breath)/i,dp*i*2)
                    canvas.drawLine(center-half,middle,center+half,middle,paint)
                }
                point(center+cos(turn)*half*.78f,middle,dot*1.5f,1f)
            } else for (i in 0..6) {
                val a = turn+i*2*PI.toFloat()/7
                val distance = radius*(.48f+.28f*breath)
                val x = center+cos(a)*distance
                val y = middle+sin(a)*distance
                if (this@processing == Scene.Sparks) point(x,y,dot*(.6f+i*.08f),light(i/7f))
                else {
                    val r = dot*(.8f+.5f*breath)
                    fill(between(i/7f),blend*.85f)
                    val tile = canvas.save()
                    canvas.rotate(45f,x,y)
                    canvas.drawRect(x-r,y-r,x+r,y+r,paint)
                    canvas.restoreToCount(tile)
                }
            }
        }
        else -> for (i in 0..n) {
            val u = i.toFloat()/n
            val x = center+half*(2*u-1)
            val shine = light(u)
            val y = radius*.5f*sin(u*12.56637f-turn)
            val alpha = (.3f+.7f*shine)*blend
            when (this@processing) {
                Scene.Dots -> point(x,middle,dot,shine)
                Scene.Beads -> point(x,middle,dot*(1.15f+.8f*shine),shine)
                Scene.Bars, Scene.Butterfly -> {
                    val h = if (this@processing == Scene.Bars) radius*.32f
                        else dot+abs(u-.5f)*radius*(.35f+breath)
                    line(between(shine),alpha,dot*1.4f)
                    canvas.drawLine(x,middle-h,x,middle+h,paint)
                }
                Scene.Helix, Scene.Loom -> {
                    line(between(shine),alpha,dp)
                    val weave = if (this@processing == Scene.Loom) step*.34f*cos(u*12.56637f-turn) else 0f
                    canvas.drawLine(x-weave,middle-y,x+weave,middle+y,paint)
                    if (this@processing == Scene.Helix) {
                        point(x,middle-y,dot,1f-shine)
                        point(x,middle+y,dot,shine)
                    }
                }
                Scene.Lanterns -> {
                    point(x,middle,dot*1.8f,shine*.4f)
                    point(x,middle,dot,shine)
                }
                Scene.Stars -> {
                    val r = dot*(.85f+shine)
                    line(between(shine),alpha,dp)
                    canvas.drawLine(x-r,middle,x+r,middle,paint)
                    canvas.drawLine(x,middle-r,x,middle+r,paint)
                }
                Scene.Blocks, Scene.Pixels, Scene.Meter -> {
                    val w = minOf(step*.34f,middle*.31f)
                    val h = if (this@processing == Scene.Meter) radius*.44f else w
                    val yy = if (this@processing == Scene.Pixels) middle+(if (i%2 == 0) -w else w) else middle
                    fill(between(shine),alpha)
                    canvas.drawRoundRect(x-w,yy-h,x+w,yy+h,dp*.5f,dp*.5f,paint)
                }
                else -> Unit
            }
        }
    }
    canvas.restoreToCount(shape)
}
