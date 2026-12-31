package ly.anoma.hex.own

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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
    fun cap(fill: Int, ink: Int, quiet: Int, minimum: Int = 112): Int {
        val normal=floor(ink,fill);val soft=floor(quiet,fill)
        fun safe(a:Int):Boolean {val black=composite(fill,0,a);val white=composite(fill,-1,a)
            return safeRange(ink,black,white,normal)&&safeRange(quiet,black,white,soft)}
        // Both extreme backing colors move towards the same opaque fill; safe contrast is monotonic in alpha.
        var low=minimum.coerceIn(112,255);var high=255
        while(low<high){val middle=(low+high)/2;if(safe(middle))high=middle else low=middle+1}
        return low
    }
    fun capFor(scene: BackgroundScene, strength: Int, through: Boolean, photo: Boolean, fill: Int, ink: Int, quiet: Int): Int = when {
        scene != BackgroundScene.Off && strength > 0 -> if(through)cap(fill,ink,quiet)else 255
        photo -> 0xd0 // The original photo setting is unchanged when no scene is visible.
        else -> 255
    }
    /** All scene pigments share one safe per-channel interval with the plain theme background, including overlapping fills.
     * It is stricter than checking each colour separately. A photo/gradient already has its own contrast limitations. */
    fun palette(base: Int, ink: Int, wanted: IntArray, strength: Int): IntArray {
        val needed=floor(ink,base)
        fun fit(pigments:IntArray):IntArray {
            val colours=IntArray(pigments.size)
            for(high in strength.coerceIn(0,100) downTo 0) {
                var loR=channel(base,16);var loG=channel(base,8);var loB=channel(base,0)
                var hiR=loR;var hiG=loG;var hiB=loB
                for(i in pigments.indices){val c=composite(pigments[i],base,high*255/100);colours[i]=c
                    loR=minOf(loR,channel(c,16));loG=minOf(loG,channel(c,8));loB=minOf(loB,channel(c,0))
                    hiR=maxOf(hiR,channel(c,16));hiG=maxOf(hiG,channel(c,8));hiB=maxOf(hiB,channel(c,0))}
                if(safeRange(ink,rgb(loR,loG,loB),rgb(hiR,hiG,hiB),needed))return colours
            }
            return IntArray(pigments.size){base or 0xff000000.toInt()}
        }
        fun distance(values:IntArray)=values.sumOf { c -> abs(channel(c,16)-channel(base,16))+abs(channel(c,8)-channel(base,8))+abs(channel(c,0)-channel(base,0)) }
        val direct=fit(wanted)
        if(strength==0||distance(direct)>=wanted.size*40)return direct
        // A custom background already near its contrast floor cannot tolerate inkward pigments: nudge the chromatic
        // palette towards the other end of luminance rather than collapsing every animation to the base color.
        val away=if(luminance(base)>=luminance(ink))-1 else 0xff000000.toInt()
        val fallback=fit(IntArray(wanted.size){composite(away,wanted[it],128)})
        return if(distance(fallback)>distance(direct))fallback else direct
    }
    fun tint(base: Int, ink: Int, wanted: Int, strength: Int) = palette(base,ink,intArrayOf(wanted),strength)[0]
}

/** A pure decision shared by the real keyboard and the settings preview. */
internal fun backgroundMoves(scene: BackgroundScene, paused: Boolean, visible: Boolean, animations: Boolean, saving: Boolean) =
    scene != BackgroundScene.Off && !paused && visible && animations && !saving

/** Decorative animation is sampled independently of key feedback. A redraw between scene frames cannot advance time.
 * The touch burst is transient and deliberately never recorded. Idle scenes remain lively; typing gets priority. */
internal class BackgroundFrameClock {
    var moving = false; private set
    var sampledAt = 0L; private set
    var revision = 0L; private set
    private var lastTouch = -1L
    fun touched(at: Long) { lastTouch = at }
    fun advance(now: Long) { moving = true; sampledAt = now; revision++ }
    fun stop(): Boolean {
        lastTouch = -1L
        if (!moving) return false
        moving = false; sampledAt = 0; revision++
        return true
    }
    fun delay(now: Long) = if (lastTouch >= 0 && now - lastTouch in 0..BURST_MS) TYPING_MS else IDLE_MS
    fun time(speed: Int) = if (moving) sceneTime(sampledAt,speed) else 4f
    companion object {
        const val IDLE_MS = 34L
        const val TYPING_MS = 68L
        const val BURST_MS = 220L
        fun sceneTime(at: Long, speed: Int) = (at % 3_600_000L) / 1000f * speed.coerceIn(25,200)/100f
    }
}

/** Vsync-aligned frame requests, not a second render loop for key feedback. Hidden or motion-disabled views stop posting. */
internal class BackgroundFrames(private val view: View, private val scene: BackgroundScene, private val paused: Boolean,
                                private val clock: BackgroundFrameClock) {
    private var attached = false
    private var visible = true
    private var running = false
    private var permitted = false
    private var policyChecked = -1L
    private val policy = SceneMotionSetting(view.context) { refresh(true) }
    private fun readPolicy(now: Long, force: Boolean = false) {
        // The observer refreshes on system changes; poll at most once a second while visible as a fallback.
        if (force || policyChecked < 0 || now - policyChecked >= 1_000L) {
            permitted = SceneMotionSetting.enabled(view.context); policyChecked = now
        }
    }
    private fun redraw() { view.background?.invalidateSelf(); view.invalidate() }
    private val tick = object: Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            readPolicy(now)
            if (!eligible()) { running = false; if (clock.stop()) redraw(); return }
            clock.advance(now)
            redraw()
            view.postOnAnimationDelayed(this,clock.delay(now))
        }
    }
    private fun eligible() = backgroundMoves(scene, paused,
        attached && visible && view.isShown && view.windowVisibility == View.VISIBLE && view.width > 0 && view.height > 0,
        permitted, false)
    fun attach() { attached = true; visible = true; policy.start(); view.post { refresh() } }
    fun visibility(shown: Boolean) { val changed = visible != shown; visible = shown; refresh(changed && shown); if (shown) view.post { refresh() } }
    fun layout() { if (attached) { visible = view.isShown && view.windowVisibility == View.VISIBLE; refresh() } }
    fun touched(at: Long) { clock.touched(at); if (!running) refresh() }
    fun refresh(forcePolicy: Boolean = false) {
        readPolicy(SystemClock.uptimeMillis(),forcePolicy)
        if (!eligible()) {
            if (running) { running = false; view.removeCallbacks(tick) }
            if (clock.stop()) redraw()
        } else if (!running) { running = true; view.postOnAnimation(tick) }
    }
    fun detach() { attached = false; visible = false; running = false; policy.stop(); view.removeCallbacks(tick); clock.stop() }
    companion object {
        // Preview independently shares motion policy, but not the typing-specific frame cadence.
        const val FRAME_MS = BackgroundFrameClock.IDLE_MS
        fun moving(context: Context, scene: BackgroundScene, paused: Boolean) = scene != BackgroundScene.Off && !paused && SceneMotionSetting.enabled(context)
        fun time(context: Context, scene: BackgroundScene, paused: Boolean, speed: Int): Float = if (moving(context,scene,paused))
            BackgroundFrameClock.sceneTime(SystemClock.uptimeMillis()/FRAME_MS*FRAME_MS,speed) else 4f
    }
}

/** Procedural, original scenes. Geometry works in dp-independent local units; there is one paint/path, no frame bitmaps,
 * random allocations, shaders or textures. Particle counts are fixed. Every scene has its own motion and silhouette. */
internal class BackgroundPainter(private val scene: BackgroundScene, base: Int, ink: Int, accent: Int, strength: Int, bare: Boolean,
                                 vivid: Boolean = false) {
    private val amount = strength.coerceIn(0, 100) / 100f
    private val tint = if (bare) 54 else 88
    private val light = SceneContrast.contrast(base, Color.BLACK) > SceneContrast.contrast(base, Color.WHITE)
    // Pale pigments on a pale keyboard disappear. Give them a deeper pigment first, then enforce the same ink floor.
    private fun pigment(wanted: Int) = if (light) SceneContrast.composite(Color.BLACK, wanted, 75) else wanted
    private val wanted=if(scene==BackgroundScene.Koi)intArrayOf(0xfffaf0df.toInt(),0xffef6a32.toInt(),0xff202a36.toInt(),0xffe6be65.toInt(),0xff8fcdd2.toInt(),accent) else intArrayOf(scene.first,scene.second,accent)
    // Vivid art is confined to the actual bordered key plane; its keycaps enforce the worst-case foreground contrast.
    private val colours=if(vivid&&!bare)IntArray(wanted.size){SceneContrast.composite(wanted[it],base,238)}
        else SceneContrast.palette(base,ink,IntArray(wanted.size){pigment(wanted[it])},tint)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var w=1f;private var h=1f;private var unit=1f;private var t=0f
    private var interaction:BackgroundTouch?=null;private var now=0L
    private fun energy(x:Float,y:Float)=interaction?.energy(x/w,y/h,now)?:0f
    private fun dx(x:Float,y:Float)=(interaction?.driftX(x/w,y/h,now)?:0f)*w
    private fun dy(x:Float,y:Float)=(interaction?.driftY(x/w,y/h,now)?:0f)*h
    private inline fun pulses(draw:(Float,Float,Float)->Unit){val touches=interaction?:return;for(i in 0 until BackgroundTouch.SLOTS){val age=touches.age(i,now);if(age<1f)draw(touches.x(i)*w,touches.y(i)*h,age)}}
    // Fixed deterministic particle streams. Shared once, not rehashed for every key-triggered draw.
    private fun seed(i: Int, n: Int = 0): Float = if (i in 0 until SEED_ROWS && n in 0 until SEED_COLUMNS)
        seeds[i * SEED_COLUMNS + n] else seedValue(i,n)
    private fun wrap(x: Float) = x - floor(x)
    private fun wave(x: Float) = sin(x * TAU)
    private fun colour(i: Int, alpha: Float) {
        paint.style = Paint.Style.FILL; paint.color = ColorUtils.setAlphaComponent(colours[i % colours.size], (alpha.coerceIn(0f,1f) * amount * 255).toInt())
    }
    private fun stroke(i: Int, alpha: Float, width: Float) { colour(i, alpha); paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(1f, width); paint.strokeCap = Paint.Cap.ROUND }
    fun draw(canvas:Canvas,left:Float,top:Float,width:Float,height:Float,time:Float,touches:BackgroundTouch?=null,nowMs:Long=0L) {
        if (scene == BackgroundScene.Off || width <= 0f || height <= 0f || amount <= 0f) return
        w=width;h=height;unit=min(w,h);t=time;interaction=touches;now=nowMs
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
    private fun koi(canvas:Canvas) {
        for(i in 0 until 6){val f=wrap(seed(i,2)+t*.045f);val x=seed(i,3)*w;val y=seed(i,4)*h
            stroke(4,(1f-f)*.20f,unit*.006f);canvas.drawOval(x-unit*f*.36f,y-unit*f*.28f,x+unit*f*.36f,y+unit*f*.28f,paint)}
        pulses {x,y,a->stroke(4,(1f-a)*.64f,unit*.009f);val r=unit*(.035f+a*.40f);canvas.drawOval(x-r,y-r*.72f,x+r,y+r*.72f,paint)
            stroke(4,(1f-a)*.32f,unit*.004f);canvas.drawOval(x-r*.74f,y-r*.52f,x+r*.74f,y+r*.52f,paint)}
        for(i in 0 until 7){
            val u=wrap(seed(i,1)+t*(.035f+seed(i,4)*.016f))*TAU
            val radius=.22f+.19f*seed(i,8);val px=w*(.5f+radius*cos(u));val py=h*(.5f+.35f*sin(u*1.65f+seed(i,6)*TAU))
            val x=(px+dx(px,py)*.34f).coerceIn(0f,w);val y=(py+dy(px,py)*.50f).coerceIn(0f,h)
            val angle=kotlin.math.atan2((.5775f*h*cos(u*1.65f+seed(i,6)*TAU)),(-radius*w*sin(u)))*180f/PI.toFloat()+25f*energy(px,py)*wave(t*.5f+i)
            val s=unit*(.063f+seed(i,3)*.045f);val flutter=wave(t*1.35f+seed(i,7))*.40f*s
            val saved=canvas.save();canvas.translate(x,y);canvas.rotate(angle)
            // Rounded head, curved dorsal body, tapering peduncle, translucent bilateral fins, forked swimming tail.
            colour(2,.20f);canvas.drawOval(-s*1.3f,-s*.55f,s*1.4f,s*.70f,paint)
            colour(if(i%4==0)3 else 0,.66f);path.rewind();path.moveTo(-s*.95f,0f);path.cubicTo(-s*1.55f,-s*.65f+flutter,-s*2.15f,-s*.91f+flutter,-s*2.0f,-s*.20f+flutter);path.lineTo(-s*1.5f,flutter);path.cubicTo(-s*2.0f,s*.20f+flutter,-s*2.15f,s*.91f+flutter,-s*.95f,0f);path.close();canvas.drawPath(path,paint)
            colour(0,.60f);canvas.drawOval(-s*.43f,-s*.93f,s*.47f,-s*.12f,paint);canvas.drawOval(-s*.43f,s*.12f,s*.47f,s*.93f,paint)
            colour(if(i%4==0)3 else 0,.99f);path.rewind();path.moveTo(s*1.42f,0f);path.cubicTo(s*1.24f,-s*.58f,s*.55f,-s*.70f,-s*.35f,-s*.45f);path.quadTo(-s*1.01f,-s*.20f,-s*1.35f,flutter*.12f);path.quadTo(-s*.96f,s*.18f,-s*.35f,s*.43f);path.cubicTo(s*.55f,s*.70f,s*1.27f,s*.57f,s*1.42f,0f);path.close();canvas.drawPath(path,paint)
            if(i%4!=0){colour(1,.98f);canvas.drawOval(s*.60f,-s*.38f,s*1.27f,s*.30f,paint);canvas.drawOval(-s*.68f,-s*.27f,-s*.12f,s*.31f,paint)}
            colour(2,.90f);canvas.drawOval(s*.03f,-s*.39f,s*.47f,s*.10f,paint);if(i%3==0)canvas.drawOval(-s*.84f,-s*.15f,-s*.40f,s*.19f,paint)
            colour(0,.55f);canvas.drawOval(-s*.52f,-s*.09f,s*.72f,s*.09f,paint)
            colour(2,.93f);canvas.drawCircle(s*1.08f,-s*.27f,s*.067f,paint);canvas.drawCircle(s*1.08f,s*.27f,s*.067f,paint);canvas.restoreToCount(saved)
        }
    }
    private fun ribbons(canvas:Canvas,drift:Float,aurora:Boolean){
        val count=if(aurora)4 else 6
        for(i in 0 until count){path.rewind();val head=h*(.12f+i*(if(aurora).23f else .15f));val amplitude=h*(if(aurora).17f else .09f)
            fun at(p:Int):Float{val x=w*p/28f;val y=head+amplitude*wave(p/28f*(if(aurora)1.15f else 2f)+t*drift+i*.13f)
                return y+energy(x,y)*h*(if(aurora).15f else .20f)*wave(t*.75f+p*.08f+i*.17f)}
            for(p in 0..28){val x=w*p/28f;val y=at(p);if(p==0)path.moveTo(x,y)else path.lineTo(x,y)}
            if(aurora){for(p in 28 downTo 0)path.lineTo(w*p/28f,at(p)+h*.18f);path.close();colour(i,.33f);canvas.drawPath(path,paint)}
            else{stroke(i,.82f,unit*(.009f+i*.001f));canvas.drawPath(path,paint)}
        }
    }
    private fun dunes(canvas:Canvas){for(i in 0..4){path.rewind();path.moveTo(0f,h);for(p in 0..24){val x=w*p/24f;val y=h*(.18f+i*.15f+.07f*wave(p/24f+t*.05f+i*.19f)+.04f*wave(p/12f-t*.05f));path.lineTo(x,y-energy(x,y)*h*.11f)};path.lineTo(w,h);path.close();colour(i,.35f);canvas.drawPath(path,paint)}}
    private fun rain(canvas:Canvas){for(i in 0 until 48){val f=wrap(seed(i)+t*(.32f+seed(i,4)*.45f));val px=w*wrap(seed(i,2)+f*.065f);val y=h*f;val x=px+dx(px,y)*.3f;stroke(i,.82f,unit*(.003f+seed(i,3)*.004f));canvas.drawLine(x,y,x+unit*.035f,y+unit*(.06f+seed(i,5)*.11f),paint)}
        pulses{x,y,a->for(j in 0..4){val q=j*TAU/5f;stroke(j,(1-a)*.8f,unit*.005f);val r=unit*(.02f+.13f*a);canvas.drawLine(x+r*cos(q),y+r*sin(q),x+(r+unit*.035f)*cos(q),y+(r+unit*.035f)*sin(q),paint)}}}
    private fun fireflies(canvas:Canvas){for(i in 0 until 30){val px=w*wrap(seed(i,2)+.04f*wave(t*.13f+seed(i)));val py=h*wrap(seed(i,3)+.09f*wave(t*.16f+seed(i,4)));val x=px-dx(px,py)*.4f;val y=py-dy(px,py)*.68f;val f=(.35f+.65f*abs(wave(t*.22f+seed(i,7)))+energy(px,py)*.5f).coerceAtMost(1f);val r=unit*(.008f+seed(i)*.016f);colour(i,.24f*f);canvas.drawCircle(x,y,r*3.1f,paint);colour(i,.55f*f);canvas.drawCircle(x,y,r*1.65f,paint);colour(i,.99f*f);canvas.drawCircle(x,y,r*.58f,paint)}}
    private fun ink(canvas:Canvas){for(i in 0 until 8){val x=w*(.5f+.45f*wave(t*.035f+seed(i,1)));val y=h*(.5f+.39f*wave(t*.043f+seed(i,5)));val r=unit*(.2f+.17f*abs(wave(t*.06f+seed(i,2))));for(j in 4 downTo 1){colour(i,.12f);canvas.drawCircle(x,y,r*j/3f,paint)}};pulses{x,y,a->for(j in 3 downTo 1){colour(j,(1f-a)*.27f);canvas.drawCircle(x,y,unit*(.025f+a*.33f)*j/3f,paint)}}}
    private fun orbit(canvas:Canvas){for(i in 0 until 5){val px=w*(.18f+i*.165f);val py=h*(.45f+.16f*wave(t*.065f+i*.22f));val x=px-dx(px,py)*.25f;val y=py-dy(px,py)*.4f;val r=unit*(.11f+i*.016f);val ry=r*.54f;val q=t*(.16f+i*.01f)+i*.27f+energy(px,py)*.34f;stroke(i,.48f,unit*.007f);canvas.drawOval(x-r,y-ry,x+r,y+ry,paint);colour(i,.96f);canvas.drawCircle(x+r*wave(q),y+ry*cos(q*TAU),unit*.017f,paint);colour(i,.30f);canvas.drawCircle(x,y,r*.32f,paint)}}
    private fun petals(canvas:Canvas){for(i in 0 until 27){val f=wrap(seed(i,6)+t*(.065f+seed(i)*.045f));val px=w*wrap(seed(i,2)+.11f*f+.03f*wave(t*.26f+seed(i,4)));val py=h*f;val x=px+dx(px,py)*.45f;val y=py+dy(px,py)*.60f;val r=unit*(.020f+seed(i,3)*.018f);val s=canvas.save();canvas.translate(x,y);canvas.rotate((t*32f+seed(i,7)*360f+energy(px,py)*90f)%360f);colour(i,.88f);path.rewind();path.moveTo(0f,-r*1.8f);path.cubicTo(r*1.8f,-r*.6f,r*.9f,r*.9f,0f,r*1.4f);path.cubicTo(-r*.8f,r*.9f,-r*1.55f,-r*.45f,0f,-r*1.8f);canvas.drawPath(path,paint);canvas.restoreToCount(s)}}
    private fun stars(canvas:Canvas){for(i in 0 until 42){val x=w*wrap(seed(i,3)+t*(.006f+seed(i)*.006f));val y=h*seed(i,4);val touch=energy(x,y);val f=(.35f+.65f*abs(wave(t*.14f+seed(i,2)))+touch*.5f).coerceAtMost(1f);val r=unit*(.004f+seed(i,5)*.014f+touch*.008f);colour(i,.99f*f);canvas.drawCircle(x,y,r,paint);if(i%8==0||touch>.45f){stroke(i,.65f*f,unit*.004f);canvas.drawLine(x-r*2.5f,y,x+r*2.5f,y,paint);canvas.drawLine(x,y-r*2.5f,x,y+r*2.5f,paint)}}}
    private fun bubbles(canvas:Canvas){for(i in 0 until 22){val f=wrap(seed(i)+t*(.05f+.055f*seed(i,4)));val x=w*wrap(seed(i,2)+.025f*wave(t*.16f+i*.19f));val y=h*(1-f);val touch=energy(x,y);val r=unit*(.016f+seed(i,3)*.055f)*(1f-.4f*touch);stroke(i,.82f*(1f-.5f*touch),unit*.006f);canvas.drawCircle(x,y,r,paint);colour(i,.55f);canvas.drawCircle(x-r*.43f,y-r*.43f,r*.18f,paint)};pulses{x,y,a->stroke(1,(1f-a)*.82f,unit*.009f);canvas.drawCircle(x,y,unit*(.03f+a*.28f),paint)}}
    private fun embers(canvas:Canvas){for(i in 0 until 28){val f=wrap(seed(i,3)+t*(.13f+seed(i,4)*.14f));val x=w*wrap(seed(i,2)+f*.08f+.024f*wave(t*.16f+i*.17f));val y=h*(1f-f);val touch=energy(x,y);val r=unit*(.006f+.018f*seed(i)+touch*.009f);colour(i,.22f*(1-f));canvas.drawCircle(x,y,r*3f,paint);stroke(i,.55f*(1-f),r);canvas.drawLine(x,y,x-unit*.014f,y+unit*.035f,paint);colour(i,.99f*(1-f));canvas.drawCircle(x,y,r*.5f,paint)};pulses{x,y,a->for(j in 0..3){colour(j,(1f-a)*.96f);canvas.drawCircle(x+unit*wave(j*.25f+a)*a*.18f,y-unit*a*.48f*(.65f+j*.14f),unit*.012f,paint)}}}
    private fun circuit(canvas:Canvas){for(i in 0 until 12){val x=w*seed(i,2);val y=h*seed(i,3);val end=x+w*(.10f+seed(i,5)*.2f);val bend=y+h*(if(i%2==0).17f else -.17f);val touch=energy(x,y);path.rewind();path.moveTo(x,y);path.lineTo((x+end)/2,y);path.lineTo((x+end)/2,bend);path.lineTo(end,bend);stroke(i,.52f+touch*.4f,unit*.004f+unit*touch*.005f);canvas.drawPath(path,paint);val p=wrap(t*.35f+seed(i)+touch*.4f);val xx=if(p<.4f)x+(end-x)*p/.8f else if(p<.65f)(x+end)/2 else (x+end)/2+(end-x)*(p-.65f)/.7f;val yy=when{p<.4f->y;p<.65f->y+(bend-y)*(p-.4f)/.25f;else->bend};colour(i,.98f);canvas.drawCircle(xx,yy,unit*.015f,paint);stroke(i,.65f,unit*.005f);canvas.drawCircle(end,bend,unit*.022f,paint)};pulses{x,y,a->val run=w*a*.24f;stroke(2,(1f-a)*.92f,unit*.008f);canvas.drawLine(x,y,x+run,y,paint);canvas.drawLine(x+run,y,x+run,y-unit*a*.17f,paint);colour(2,(1f-a)*.87f);canvas.drawCircle(x+run,y-unit*a*.17f,unit*.013f,paint)}}
    private fun snow(canvas:Canvas){for(i in 0 until 36){val f=wrap(seed(i,4)+t*(.052f+.04f*seed(i,2)));val px=w*wrap(seed(i,3)+.05f*wave(t*.11f+i*.11f));val py=h*f;val x=px+dx(px,py)*.5f;val y=py+dy(px,py)*.66f;val r=unit*(.006f+seed(i,5)*.012f);colour(i,.86f);canvas.drawCircle(x,y,r,paint);if(i%7==0){stroke(i,.64f,unit*.003f);for(j in 0..2){val q=j*TAU/6+t*.1f+energy(px,py);canvas.drawLine(x+r*2*cos(q),y+r*2*sin(q),x-r*2*cos(q),y-r*2*sin(q),paint)}}}}
    private fun clouds(canvas:Canvas){for(i in 0 until 7){val px=w*(wrap(seed(i,2)+t*.018f)*1.5f-.25f);val y=h*(.14f+seed(i,3)*.73f);val x=px+dx(px,y)*.30f;val touch=energy(px,y);val r=unit*(.07f+seed(i,5)*.09f+touch*.03f);colour(i,.28f+touch*.12f);for(j in 0..3)canvas.drawOval(x+r*(j*.62f-1.6f),y-r*(.55f+seed(i,j)*.4f),x+r*(j*.62f+.25f),y+r*.6f,paint)}}
    private companion object {
        private const val SEED_ROWS = 48
        private const val SEED_COLUMNS = 10
        private val seeds = FloatArray(SEED_ROWS * SEED_COLUMNS) { seedValue(it / SEED_COLUMNS,it % SEED_COLUMNS) }
        private fun seedValue(i: Int, n: Int): Float {
            var hash = i * 0x45d9f3b + n * 0x119de1f3 + 0x2d0bff
            hash = ((hash ushr 16) xor hash) * 0x45d9f3b
            hash = ((hash ushr 16) xor hash) * 0x45d9f3b
            return (((hash ushr 16) xor hash) ushr 8) / 16777216f
        }
        const val TAU = 6.2831855f
    }
}
