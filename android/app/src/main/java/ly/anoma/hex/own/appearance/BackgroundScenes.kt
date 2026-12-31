package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/** A living layer, independent of the selected theme, photo and gradient. Names, not ordinals, are saved. */
internal enum class BackgroundScene(val title: Int, val first: Int, val second: Int) {
    Off(R.string.scene_off, 0, 0),
    Koi(R.string.scene_koi, 0xffed835f.toInt(), 0xff5eafc5.toInt()),
    Aurora(R.string.scene_aurora, 0xff71c8b3.toInt(), 0xffbd9ee4.toInt()),
    Rain(R.string.scene_rain, 0xff79b8f2.toInt(), 0xffb3d4ff.toInt()),
    Fireflies(R.string.scene_fireflies, 0xffecd86b.toInt(), 0xff9fc977.toInt()),
    Ink(R.string.scene_ink, 0xff8476bc.toInt(), 0xffbc8ea8.toInt()),
    Ocean(R.string.scene_ocean, 0xff52b6cb.toInt(), 0xff779bed.toInt()),
    Orbit(R.string.scene_orbit, 0xffb1a1e7.toInt(), 0xff82b6e4.toInt()),
    Petals(R.string.scene_petals, 0xffe6a3bd.toInt(), 0xfff0c4ae.toInt()),
    Dunes(R.string.scene_dunes, 0xffd5a77c.toInt(), 0xffad8794.toInt()),
    Stars(R.string.scene_stars, 0xffb2c0f7.toInt(), 0xffd7b8d5.toInt()),
    Bubbles(R.string.scene_bubbles, 0xff86d4c8.toInt(), 0xffa0b7ea.toInt()),
    Embers(R.string.scene_embers, 0xffec9161.toInt(), 0xffe5c074.toInt()),
    Circuit(R.string.scene_circuit, 0xff93c79d.toInt(), 0xff8fbada.toInt()),
    Snow(R.string.scene_snow, 0xffb8d9ef.toInt(), 0xffe4e6f4.toInt()),
    Clouds(R.string.scene_clouds, 0xff9fbacd.toInt(), 0xffcbb9e0.toInt());

    companion object {
        fun stored(name: String?) = entries.firstOrNull { it.name == name } ?: Off
    }
}

/** The contrast floor is the existing theme's when it is below 4.5, otherwise 4.5. Never lower custom-key contrast by
 * making a previously opaque key more transparent than the worst black/white scene behind it will allow. */
internal object SceneContrast {
    private fun channel(c: Int, shift: Int) = (c ushr shift) and 255
    private fun rgb(r: Int, g: Int, b: Int) = 0xff000000.toInt() or (r shl 16) or (g shl 8) or b
    private fun linear(c: Int): Double { val s=c/255.0; return if(s<=.04045) s/12.92 else Math.pow((s+.055)/1.055,2.4) }
    private fun luminance(c: Int) = .2126*linear(channel(c,16))+.7152*linear(channel(c,8))+.0722*linear(channel(c,0))
    fun contrast(a: Int,b: Int): Double { val x=luminance(a)+.05;val y=luminance(b)+.05;return maxOf(x,y)/minOf(x,y) }
    fun composite(fill: Int, under: Int, alpha: Int) = rgb(
        (channel(fill,16)*alpha+channel(under,16)*(255-alpha))/255,
        (channel(fill,8)*alpha+channel(under,8)*(255-alpha))/255,
        (channel(fill,0)*alpha+channel(under,0)*(255-alpha))/255)
    private fun floor(ink: Int, base: Int) = min(4.5, contrast(ink,base))
    /** Contrast is monotone on either side of the ink luminance. Do not accept endpoint colours straddling that luminance. */
    private fun safeRange(ink: Int, dark: Int, light: Int, needed: Double): Boolean {
        val mark=luminance(ink)
        return (mark<=luminance(dark)||mark>=luminance(light)||needed<=1.00001)&&
            contrast(ink,dark)+.00001>=needed&&contrast(ink,light)+.00001>=needed
    }
    fun cap(fill: Int, ink: Int, quiet: Int, minimum: Int = 224): Int {
        val normal=floor(ink,fill);val soft=floor(quiet,fill)
        for(a in minimum.coerceIn(224,255)..255) {
            val black=composite(fill,0,a); val white=composite(fill,-1,a)
            if(safeRange(ink,black,white,normal)&&safeRange(quiet,black,white,soft)) return a
        }
        return 255
    }
    fun capFor(scene: BackgroundScene, strength: Int, through: Boolean, photo: Boolean, fill: Int, ink: Int, quiet: Int): Int = when {
        scene != BackgroundScene.Off && strength > 0 -> if(through)cap(fill,ink,quiet)else 255
        photo -> 0xd0 // The original photo setting is unchanged when no scene is visible.
        else -> 255
    }
    /** All scene pigments share one safe per-channel interval with the plain theme background, including overlapping fills.
     * It is stricter than checking each colour separately. A photo/gradient already has its own contrast limitations. */
    fun palette(base: Int, ink: Int, wanted: IntArray, strength: Int): IntArray {
        val needed=floor(ink,base);val colours=IntArray(wanted.size)
        for(high in strength.coerceIn(0,100) downTo 0) {
            var loR=channel(base,16);var loG=channel(base,8);var loB=channel(base,0)
            var hiR=loR;var hiG=loG;var hiB=loB
            for(i in wanted.indices){val c=composite(wanted[i],base,high*255/100);colours[i]=c
                loR=minOf(loR,channel(c,16));loG=minOf(loG,channel(c,8));loB=minOf(loB,channel(c,0))
                hiR=maxOf(hiR,channel(c,16));hiG=maxOf(hiG,channel(c,8));hiB=maxOf(hiB,channel(c,0))}
            if(safeRange(ink,rgb(loR,loG,loB),rgb(hiR,hiG,hiB),needed))return colours
        }
        return IntArray(wanted.size){base or 0xff000000.toInt()}
    }
    fun tint(base: Int, ink: Int, wanted: Int, strength: Int) = palette(base,ink,intArrayOf(wanted),strength)[0]
}

/** A pure decision shared by the real keyboard and the settings preview. */
internal fun backgroundMoves(scene: BackgroundScene, paused: Boolean, visible: Boolean, animations: Boolean, saving: Boolean) =
    scene != BackgroundScene.Off && !paused && visible && animations && !saving

/** Single inexpensive frame driver for the entire keyboard. Hidden views, disabled animation, and power saver post no frames.
 * Choosing a scene still shows its still image there. No worker, timer, camera or live wallpaper service. */
internal class BackgroundFrames(private val view: View, private val scene: BackgroundScene, private val paused: Boolean) {
    private val power = view.context.getSystemService(PowerManager::class.java)
    private var attached = false
    private var visible = false
    private var running = false
    private val tick = object : Runnable {
        override fun run() {
            if (!eligible()) { running = false; view.background?.invalidateSelf(); return }
            view.background?.invalidateSelf()
            view.postDelayed(this, FRAME_MS)
        }
    }
    private fun eligible() = backgroundMoves(scene, paused, attached && visible && view.isShown && view.windowVisibility == View.VISIBLE,
        ValueAnimator.areAnimatorsEnabled(), power?.isPowerSaveMode == true)
    fun attach() { attached = true; visibility(view.isShown) }
    fun visibility(shown: Boolean) {
        visible = shown
        if (!eligible()) { running = false; view.removeCallbacks(tick); view.background?.invalidateSelf() }
        else if (!running) { running = true; view.post(tick) }
    }
    fun detach() { attached = false; visible = false; running = false; view.removeCallbacks(tick) }
    companion object {
        const val FRAME_MS = 34L
        fun moving(context: Context, scene: BackgroundScene, paused: Boolean) = backgroundMoves(scene, paused, true,
            ValueAnimator.areAnimatorsEnabled(), context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true)
        fun time(context: Context, scene: BackgroundScene, paused: Boolean, speed: Int): Float =
            if (moving(context, scene, paused)) (SystemClock.uptimeMillis() % 3_600_000L / FRAME_MS * FRAME_MS) / 1000f * speed.coerceIn(25, 200) / 100f else 4f
    }
}

/** Procedural, original scenes. Geometry works in dp-independent local units; there is one paint/path, no frame bitmaps,
 * random allocations, shaders or textures. Particle counts are fixed. Every scene has its own motion and silhouette. */
internal class BackgroundPainter(private val scene: BackgroundScene, base: Int, ink: Int, accent: Int, strength: Int, bare: Boolean) {
    private val amount = strength.coerceIn(0, 100) / 100f
    private val tint = if (bare) 54 else 88
    private val light = SceneContrast.contrast(base, Color.BLACK) > SceneContrast.contrast(base, Color.WHITE)
    // Pale pigments on a pale keyboard disappear. Give them a deeper pigment first, then enforce the same ink floor.
    private fun pigment(wanted: Int) = if (light) SceneContrast.composite(Color.BLACK, wanted, 75) else wanted
    private val colours = SceneContrast.palette(base,ink,intArrayOf(pigment(scene.first),pigment(scene.second),pigment(accent)),tint)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var w = 1f; private var h = 1f; private var unit = 1f; private var t = 0f
    // Independent deterministic streams, not a linear diagonal of identical-looking particles.
    private fun seed(i: Int, n: Int = 0): Float {
        var hash = i * 0x45d9f3b + n * 0x119de1f3 + 0x2d0bff
        hash = ((hash ushr 16) xor hash) * 0x45d9f3b
        hash = ((hash ushr 16) xor hash) * 0x45d9f3b
        return (((hash ushr 16) xor hash) ushr 8) / 16777216f
    }
    private fun wrap(x: Float) = x - floor(x)
    private fun wave(x: Float) = sin(x * TAU)
    private fun colour(i: Int, alpha: Float) {
        paint.style = Paint.Style.FILL; paint.color = ColorUtils.setAlphaComponent(colours[i % colours.size], (alpha.coerceIn(0f,1f) * amount * 255).toInt())
    }
    private fun stroke(i: Int, alpha: Float, width: Float) { colour(i, alpha); paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(1f, width); paint.strokeCap = Paint.Cap.ROUND }
    fun draw(canvas: Canvas, left: Float, top: Float, width: Float, height: Float, time: Float) {
        if (scene == BackgroundScene.Off || width <= 0f || height <= 0f || amount <= 0f) return
        w = width; h = height; unit = min(w,h); t = time
        val save = canvas.save(); canvas.translate(left,top); canvas.clipRect(0f,0f,w,h)
        when (scene) {
            BackgroundScene.Koi -> koi(canvas)
            BackgroundScene.Aurora -> ribbons(canvas, 0.15f, true)
            BackgroundScene.Ocean -> ribbons(canvas, 0.3f, false)
            BackgroundScene.Dunes -> dunes(canvas)
            BackgroundScene.Rain -> rain(canvas)
            BackgroundScene.Fireflies -> fireflies(canvas)
            BackgroundScene.Ink -> ink(canvas)
            BackgroundScene.Orbit -> orbit(canvas)
            BackgroundScene.Petals -> petals(canvas)
            BackgroundScene.Stars -> stars(canvas)
            BackgroundScene.Bubbles -> bubbles(canvas)
            BackgroundScene.Embers -> embers(canvas)
            BackgroundScene.Circuit -> circuit(canvas)
            BackgroundScene.Snow -> snow(canvas)
            BackgroundScene.Clouds -> clouds(canvas)
            BackgroundScene.Off -> Unit
        }
        canvas.restoreToCount(save)
    }
    private fun koi(canvas: Canvas) {
        // A pond with ripples and seven little fish. The tail and curved spine move with each independent trajectory.
        for (i in 0 until 6) {
            val f = wrap(seed(i,2) + t*.035f); val x = seed(i,3)*w; val y = seed(i,4)*h
            stroke(1,(1f-f)*.32f,unit*.006f); canvas.drawCircle(x,y,unit*(.06f+f*.42f),paint)
        }
        for (i in 0 until 7) {
            val u = wrap(seed(i,1)+t*(.022f+seed(i,4)*.014f))*TAU
            val radius = .22f+.19f*seed(i,8)
            val x = w*(.5f+radius*cos(u)); val y = h*(.5f+.35f*sin(u*1.65f+seed(i,6)*TAU))
            val angle = kotlin.math.atan2((.5775f*h*cos(u*1.65f+seed(i,6)*TAU)),(-radius*w*sin(u))) * 180f/PI.toFloat()
            val s = unit*(.072f+seed(i,3)*.035f); val flutter = wave(t*.9f+seed(i,7)) * .33f*s
            val saved=canvas.save(); canvas.translate(x,y); canvas.rotate(angle)
            colour(i%2,.87f); path.rewind(); path.moveTo(s*1.45f,0f); path.cubicTo(s*.8f,-s*.75f,-s*.85f,-s*.58f,-s*1.3f,0f); path.cubicTo(-s*.85f,s*.58f,s*.8f,s*.75f,s*1.45f,0f); path.close(); canvas.drawPath(path,paint)
            colour(1-i%2,.77f); path.rewind(); path.moveTo(-s*1.05f,0f); path.quadTo(-s*1.78f,-s*.95f+flutter,-s*2.08f,-s*.75f+flutter); path.lineTo(-s*1.7f,flutter); path.lineTo(-s*2.08f,s*.75f+flutter); path.quadTo(-s*1.7f,s*.87f+flutter,-s*1.05f,0f); path.close(); canvas.drawPath(path,paint)
            colour(1-i%2,.9f); canvas.drawOval(-s*.8f,-s*.38f,-s*.12f,s*.25f,paint); canvas.drawOval(s*.25f,-s*.25f,s*.7f,s*.35f,paint)
            colour(2,.52f); canvas.drawOval(-s*.3f,-s*.8f,s*.28f,-s*.16f,paint); canvas.drawOval(-s*.3f,s*.16f,s*.28f,s*.8f,paint)
            colour(2,.95f); canvas.drawCircle(s*.9f,-s*.32f,s*.063f,paint); canvas.drawCircle(s*.9f,s*.32f,s*.063f,paint); canvas.restoreToCount(saved)
        }
    }
    private fun ribbons(canvas: Canvas, drift: Float, aurora: Boolean) {
        val count = if (aurora) 4 else 6
        for (i in 0 until count) {
            path.rewind(); val head=h*(.12f+i*(if (aurora) .23f else .15f)); val amplitude=h*(if(aurora) .17f else .09f)
            for (p in 0..28) { val x=w*p/28f; val y=head+amplitude*wave(p/28f*(if(aurora) 1.15f else 2f)+t*drift+i*.13f); if(p==0)path.moveTo(x,y) else path.lineTo(x,y) }
            if (aurora) { for (p in 28 downTo 0) path.lineTo(w*p/28f,head+amplitude*wave(p/28f*1.15f+t*drift+i*.13f)+h*.20f); path.close(); colour(i,.20f); canvas.drawPath(path,paint) }
            else { stroke(i,.65f,unit*(.009f+i*.001f)); canvas.drawPath(path,paint) }
        }
    }
    private fun dunes(canvas: Canvas) {
        for(i in 0..4) { path.rewind(); path.moveTo(0f,h); for(p in 0..24) path.lineTo(w*p/24f,h*(.18f+i*.15f+.07f*wave(p/24f+t*.035f+i*.19f)+.04f*wave(p/12f-t*.04f))); path.lineTo(w,h); path.close(); colour(i,.25f);canvas.drawPath(path,paint) }
    }
    private fun rain(canvas: Canvas) { for(i in 0 until 48) { val f=wrap(seed(i)+t*(.32f+seed(i,4)*.45f)); val x=w*wrap(seed(i,2)+f*.065f);val y=h*f;stroke(i,.72f,unit*(.003f+seed(i,3)*.004f));canvas.drawLine(x,y,x+unit*.035f,y+unit*(.06f+seed(i,5)*.11f),paint) } }
    private fun fireflies(canvas: Canvas) { for(i in 0 until 30) { val x=w*wrap(seed(i,2)+.04f*wave(t*.06f+seed(i)));val y=h*wrap(seed(i,3)+.09f*wave(t*.09f+seed(i,4)));val f=.25f+.75f*abs(wave(t*.16f+seed(i,7)));val r=unit*(.008f+seed(i)*.016f);colour(i,.18f*f);canvas.drawCircle(x,y,r*3.1f,paint);colour(i,.50f*f);canvas.drawCircle(x,y,r*1.65f,paint);colour(i,.95f*f);canvas.drawCircle(x,y,r*.58f,paint) } }
    private fun ink(canvas: Canvas) { for(i in 0 until 8) { val x=w*(.5f+.45f*wave(t*.023f+seed(i,1)));val y=h*(.5f+.39f*wave(t*.032f+seed(i,5)));val r=unit*(.2f+.17f*abs(wave(t*.05f+seed(i,2))));for(j in 4 downTo 1){colour(i,.085f);canvas.drawCircle(x,y,r*j/3f,paint)} } }
    private fun orbit(canvas: Canvas) { for(i in 0 until 5) { val x=w*(.18f+i*.165f);val y=h*(.45f+.16f*wave(t*.05f+i*.22f));val r=unit*(.11f+i*.016f);val ry=r*.54f;val q=t*(.10f+i*.01f)+i*.27f;stroke(i,.33f,unit*.007f);canvas.drawOval(x-r,y-ry,x+r,y+ry,paint);colour(i,.85f);canvas.drawCircle(x+r*wave(q),y+ry*cos(q*TAU),unit*.017f,paint);colour(i,.20f);canvas.drawCircle(x,y,r*.32f,paint) } }
    private fun petals(canvas: Canvas) { for(i in 0 until 27) { val f=wrap(seed(i,6)+t*(.042f+seed(i)*.04f));val x=w*wrap(seed(i,2)+.11f*f+.03f*wave(t*.2f+seed(i,4)));val y=h*f;val r=unit*(.020f+seed(i,3)*.018f);val s=canvas.save();canvas.translate(x,y);canvas.rotate((t*28f+seed(i,7)*360f)%360f);colour(i,.78f);path.rewind();path.moveTo(0f,-r*1.8f);path.cubicTo(r*1.8f,-r*.6f,r*.9f,r*.9f,0f,r*1.4f);path.cubicTo(-r*.8f,r*.9f,-r*1.55f,-r*.45f,0f,-r*1.8f);canvas.drawPath(path,paint);canvas.restoreToCount(s) } }
    private fun stars(canvas: Canvas) { for(i in 0 until 42) { val x=w*wrap(seed(i,3)+t*(.002f+seed(i)*.004f));val y=h*seed(i,4);val f=.3f+.7f*abs(wave(t*.085f+seed(i,2)));val r=unit*(.003f+seed(i,5)*.011f);colour(i,.95f*f);canvas.drawCircle(x,y,r,paint);if(i%8==0){stroke(i,.47f*f,unit*.003f);canvas.drawLine(x-r*2.5f,y,x+r*2.5f,y,paint);canvas.drawLine(x,y-r*2.5f,x,y+r*2.5f,paint)} } }
    private fun bubbles(canvas: Canvas) { for(i in 0 until 22) { val f=wrap(seed(i)+t*(.035f+.042f*seed(i,4)));val x=w*wrap(seed(i,2)+.025f*wave(t*.13f+i*.19f));val y=h*(1-f);val r=unit*(.016f+seed(i,3)*.055f);stroke(i,.65f,unit*.006f);canvas.drawCircle(x,y,r,paint);colour(i,.42f);canvas.drawCircle(x-r*.43f,y-r*.43f,r*.18f,paint) } }
    private fun embers(canvas: Canvas) { for(i in 0 until 28) { val f=wrap(seed(i,3)+t*(.09f+seed(i,4)*.13f));val x=w*wrap(seed(i,2)+f*.08f+.024f*wave(t*.16f+i*.17f));val y=h*(1f-f);val r=unit*(.006f+.018f*seed(i));colour(i,.14f*(1-f));canvas.drawCircle(x,y,r*3f,paint);stroke(i,.42f*(1-f),r);canvas.drawLine(x,y,x-unit*.014f,y+unit*.035f,paint);colour(i,.85f*(1-f));canvas.drawCircle(x,y,r*.5f,paint) } }
    private fun circuit(canvas: Canvas) { for(i in 0 until 12) { val x=w*seed(i,2);val y=h*seed(i,3);val end=x+w*(.10f+seed(i,5)*.2f);val bend=y+h*(if(i%2==0) .17f else -.17f);path.rewind();path.moveTo(x,y);path.lineTo((x+end)/2,y);path.lineTo((x+end)/2,bend);path.lineTo(end,bend);stroke(i,.40f,unit*.004f);canvas.drawPath(path,paint);val p=wrap(t*.27f+seed(i));val xx=if(p<.4f)x+(end-x)*p/.8f else if(p<.65f)(x+end)/2 else (x+end)/2+(end-x)*(p-.65f)/.7f;val yy=when{p<.4f->y;p<.65f->y+(bend-y)*(p-.4f)/.25f;else->bend};colour(i,.9f);canvas.drawCircle(xx,yy,unit*.012f,paint);stroke(i,.48f,unit*.005f);canvas.drawCircle(end,bend,unit*.022f,paint) } }
    private fun snow(canvas: Canvas) { for(i in 0 until 36) { val f=wrap(seed(i,4)+t*(.035f+.035f*seed(i,2)));val x=w*wrap(seed(i,3)+.05f*wave(t*.11f+i*.11f));val y=h*f;val r=unit*(.004f+seed(i,5)*.011f);colour(i,.72f);canvas.drawCircle(x,y,r,paint);if(i%7==0){stroke(i,.46f,unit*.003f);for(j in 0..2){val q=j*TAU/6+t*.1f;canvas.drawLine(x+r*2*cos(q),y+r*2*sin(q),x-r*2*cos(q),y-r*2*sin(q),paint)}} } }
    private fun clouds(canvas: Canvas) { for(i in 0 until 7) { val x=w*(wrap(seed(i,2)+t*.008f)*1.5f-.25f);val y=h*(.14f+seed(i,3)*.73f);val r=unit*(.07f+seed(i,5)*.09f);colour(i,.24f);for(j in 0..3)canvas.drawOval(x+r*(j*.62f-1.6f),y-r*(.55f+seed(i,j)*.4f),x+r*(j*.62f+.25f),y+r*.6f,paint) } }
    private companion object { const val TAU = 6.2831855f }
}
