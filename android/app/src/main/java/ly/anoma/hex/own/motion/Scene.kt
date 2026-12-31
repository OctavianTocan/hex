package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** What is heard, made smooth enough to be drawn: loudness comes in a dozen times a second, and pictures sixty times. */
internal class Heard {
    private val levels = FloatArray(MOST)
    private var fraction = 0f
    private var last = 0L
    private var target = 0f
    /** Seconds since it began, for whatever moves by itself. */
    var time = 0f
        private set
    /** How loud it is now. It rises fast and falls slowly, as sound feels. */
    var level = 0f
        private set
    /** What was said is being written down: nothing is heard any more, and a quiet wave goes through instead. */
    var speed = 1f
    var decay = 1f
    var scale = 1f
    var mirror = false
    var processingMs = 0L
        private set
    private var acceptedAt = 0L
    var thinking = false
        set(value) {
            if (field == value) return
            field = value
            acceptedAt = if (value) android.os.SystemClock.uptimeMillis() else 0L
            processingMs = 0L
        }

    fun clear() { levels.fill(0f); level = 0f; target = 0f; time = 0f; fraction = 0f; last = 0L; thinking = false }
    fun push(loud: Float, now: Long) {
        if (thinking) return
        if (last == 0L) last = now
        target = loud.coerceIn(0f, 1f)
    }
    /** The picture for [now] comes next. */
    fun step(now: Long) {
        // The last real samples are frozen at Accept. Processing has a
        // separate clock and never synthesizes microphone input.
        if (thinking) {
            processingMs = (now-acceptedAt).coerceAtLeast(0L)
            return
        }
        val passed = if (last == 0L) 0f else ((now - last) / 1000f).coerceIn(0f, .1f)
        last = now; time += passed * speed
        val to = target
        level += (to - level) * (1 - exp(-passed * if (to > level) 24f else 7f / decay))
        // A fixed time base keeps the chain moving independently of audio callbacks or refresh rate.
        fraction += passed * speed * 1000f / EVERY
        while (fraction >= 1f) {
            levels.copyInto(levels, 1, 0, MOST - 1)
            levels[0] = level
            fraction--
        }
    }
    fun ago(steps: Float): Float {
        val at = (steps + 1 - fraction).coerceIn(0f, MOST - 2f)
        val whole = at.toInt()
        return levels[whole] + (levels[whole + 1] - levels[whole]) * (at - whole)
    }
    fun at(x: Float) = ago(32f * (1f - x.coerceIn(0f, 1f)))
    /** This picture, to leave with after the next dictation has begun. */
    fun still() = Heard().also {
        levels.copyInto(it.levels); it.fraction = fraction; it.time = time; it.level = level
        it.speed = speed; it.decay = decay; it.scale = scale; it.mirror = mirror
        it.thinking = thinking; it.processingMs = processingMs
    }
    companion object {
        const val EVERY = 75
        private const val MOST = 128
        /** From the microphone's own measure. */
        fun loudness(rms: Float) = (sqrt(rms.coerceAtLeast(0f)) * 3.2f).coerceIn(0f, 1f)
    }
}

/** The surface a [Scene] is drawn on. [ink] and [accent] are the same where the theme's colour is not wanted. */
internal class Stage(val dp: Float) {
    var previewSweep = 0f
    /** Radiance's lower corners in pixels, or 0 for its usual contour. */
    var corner = 0f
    val radiance by lazy { RadianceScene() }
    val motion by lazy { SceneMotion() }
    private val tones = IntArray(TONES)
    var wide = 0f
    var high = 0f
    var ink = Color.BLACK
    var accent = Color.BLACK
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    val path = Path()
    val middle get() = high / 2
    fun fill(colour: Int, alpha: Float) { paint.shader = null; paint.style = Paint.Style.FILL; paint.color = colour; paint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt() }
    fun line(colour: Int, alpha: Float, width: Float) { fill(colour, alpha); paint.style = Paint.Style.STROKE; paint.strokeWidth = width }
    fun between(share: Float) = ColorUtils.blendARGB(ink, accent, share.coerceIn(0f, 1f))
    /** A line whose colour follows [motion] along the bar. Plain, it needs no gradient. */
    fun strand(colour: Int, alpha: Float, width: Float) {
        line(colour, alpha, width)
        if ((0 until TONES).none { motion.hue(it / (TONES - 1f)) > .02f }) return
        for (i in 0 until TONES) tones[i] = motion.colour(colour, i / (TONES - 1f)) or 0xff000000.toInt()
        paint.shader = LinearGradient(0f, 0f, wide, 0f, tones, null, Shader.TileMode.CLAMP)
    }
    private companion object { const val TONES = 13 }
}

/** What is to be seen in the bar while somebody speaks. */
internal enum class Scene(val title: Int) {
    Dots(R.string.own_scene_dots),
    Bars(R.string.own_scene_bars),
    Butterfly(R.string.own_scene_butterfly),
    Waves(R.string.own_scene_waves),
    Silk(R.string.own_scene_silk),
    Strings(R.string.own_scene_string),
    Ripples(R.string.own_scene_ripples),
    Sparks(R.string.own_scene_sparks),
    Meter(R.string.own_scene_meter),
    Pulse(R.string.own_scene_pulse),
    Tide(R.string.own_scene_tide),
    Stars(R.string.own_scene_stars),
    Beads(R.string.own_scene_beads),
    Helix(R.string.own_scene_helix),
    Glow(R.string.own_scene_glow),
    Lanterns(R.string.own_scene_lanterns),
    Eclipse(R.string.own_scene_eclipse),
    Ridge(R.string.own_scene_ridge),
    Loom(R.string.own_scene_loom),
    Blocks(R.string.chain_blocks),
    Radar(R.string.chain_radar),
    Loot(R.string.chain_loot),
    Laser(R.string.chain_laser),
    Pixels(R.string.chain_pixels),
    Shield(R.string.chain_shield),
    Radiance(R.string.own_scene_radiance);

    /** These reach the field's own edges. A margin would cut them off beside it. */
    val fills get() = this == Radiance || this == Tide

    fun render(canvas: Canvas, stage: Stage, heard: Heard) {
        if (this == Radiance) return stage.radiance.render(canvas, stage, heard)
        if (heard.thinking && stage.previewSweep > 0f) return leave(canvas, stage, heard, stage.previewSweep, false)
        stage.motion.listen(heard)
        draw(canvas, stage, heard)
    }

    /** The last picture going away, [sweep] from 0 to 1. */
    fun leave(canvas: Canvas, stage: Stage, heard: Heard, sweep: Float, cancelled: Boolean) {
        if (this == Radiance) return stage.radiance.draw(canvas, stage, sweep, cancelled)
        stage.motion.leave(heard, sweep, cancelled)
        draw(canvas, stage, heard)
    }

    /** How much of what lies behind shows at [x] while the scene leaves. All of it once [sweep] is 1. */
    fun uncovered(x: Float, sweep: Float, cancelled: Boolean): Float = RadianceScene.smooth(when {
        cancelled -> (kotlin.math.abs(x - .5f) * 2f - (1f - 1.35f * RadianceScene.smooth(sweep))) / .35f
        this == Radiance -> (RadianceScene.tail(sweep) + .18f - x) / .24f
        else -> (SceneMotion.front(sweep) - .14f - x) / .24f
    })

    private fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
        if (stage.wide <= 0f || stage.high <= 0f) return
        stage.motion.fit(stage.wide, stage.dp)
        val saved = canvas.save()
        canvas.clipRect(0f, 0f, stage.wide, stage.high)
        canvas.scale(1f, if (heard.mirror) -heard.scale else heard.scale, stage.wide / 2f, stage.middle)
        when (this) {
            Waves, Silk, Strings, Pulse, Ridge, Laser -> line(canvas, stage)
            Tide -> tide(canvas, stage)
            Dots, Bars, Butterfly, Helix, Loom -> columns(canvas, stage)
            Meter, Blocks, Pixels -> stacks(canvas, stage)
            else -> pieces(canvas, stage)
        }
        canvas.restoreToCount(saved)
    }

    /** One thread or several, each a little behind the one before. The tips are always on the middle line, so a thread that is
     * still growing or already being reeled in ends as a thread does. */
    private fun line(canvas: Canvas, stage: Stage) = with(stage) {
        val m = motion
        val from = m.from; val to = m.to
        val strands = when (this@Scene) { Silk -> 5; Waves, Strings -> 3; else -> 2 }
        val inset = 4f * dp
        val span = wide - 2 * inset
        val steps = (span * (to - from) / (2.5f * dp)).toInt().coerceIn(1, 176)
        for (layer in strands - 1 downTo 0) {
            path.rewind()
            for (i in 0..steps) {
                val x = from + (to - from) * i / steps
                val tip = RadianceScene.smooth(minOf(x - from, to - x) / .12f)
                val a = m.level(x, layer * 2.2f)
                val h = middle * (.04f + .8f * a) * tip
                val age = x + m.time / 2.4f
                val wave = age * 22f
                val y = when (this@Scene) {
                    Waves -> (.95f - layer * .2f) * sin(age * (12 + layer * 5) + layer)
                    Silk -> .5f * sin(wave * .52f + layer * .22f) + .38f * sin(wave * .8f + layer * .5f)
                    // Plucked: they swing where they are and never slide.
                    Strings -> (layer - 1) * .5f + .55f * sin(x * 21f + layer) * sin(m.time * (11f + layer * 2f))
                    Pulse -> { val beat = abs(sin(wave * .42f)); -1.25f * exp(-9f * beat) * sin(wave * 2.3f) + .05f * sin(wave) }
                    Ridge -> (if (layer == 0) -1f else 1f) * (.16f + .8f * abs(sin(wave * 1.05f))) * (if (layer == 0) 1f else .45f)
                    else -> .62f * (sin(wave * .8f) + .2f * sin(wave * 5f))
                }
                val at = inset + x * span
                if (i == 0) path.moveTo(at, middle + h * y) else path.lineTo(at, middle + h * y)
            }
            if (to - from < .004f) continue
            val lead = layer == 0
            // The light around a laser is a wider, fainter stroke of the same path.
            if (this@Scene == Laser && lead) { strand(accent, .2f, 6.5f * dp); canvas.drawPath(path, paint) }
            strand(if (lead) accent else ink, if (lead) .95f else .42f - .06f * layer, dp * when (this@Scene) {
                Silk -> 2.6f - layer * .25f; Laser -> if (lead) 1.8f else 1f; else -> 1.9f - layer * .4f
            })
            canvas.drawPath(path, paint)
        }
        paint.shader = null
    }

    /** Water: it fills the bar, sloshes, and drains. */
    private fun tide(canvas: Canvas, stage: Stage) = with(stage) {
        val m = motion
        // It stands in the field's own round vessel.
        val round = if (corner > 0f) minOf(corner, middle) else RadianceScene.corner(wide, high, dp)
        path.rewind(); path.addRoundRect(0f, -2f * round, wide, high, round, round, Path.Direction.CW)
        canvas.clipPath(path)
        val steps = (wide / (3f * dp)).toInt().coerceIn(8, 176)
        for (layer in 2 downTo 0) {
            path.rewind()
            path.moveTo(0f, high + dp)
            for (i in 0..steps) {
                val x = i.toFloat() / steps
                val fill = (if (m.leaving && m.cancelled) 1f - RadianceScene.smooth(m.sweep * 1.1f) else 1f - m.gone(x)) * m.come(.5f + (x - .5f) * .55f)
                val wave = (x + m.time / 2.4f) * 12f
                val deep = high * (.16f + .1f * layer) + middle * .85f * m.level(x, layer * 3f) * (.62f + .38f * sin(wave + layer * 1.7f)) + dp * 1.5f * sin(wave * 1.6f + layer)
                path.lineTo(x * wide, high + dp - (deep + dp) * fill)
            }
            path.lineTo(wide, high + dp); path.close()
            strand(between(1f - layer * .4f), .62f - layer * .16f, 0f)
            paint.style = Paint.Style.FILL
            canvas.drawPath(path, paint)
        }
        paint.shader = null
    }

    /** Upright things in a row. Each grows out of the middle line and goes back into it in its turn. */
    private fun columns(canvas: Canvas, stage: Stage) = with(stage) {
        val m = motion
        val count = (wide / (when (this@Scene) { Dots -> 5f; Bars, Butterfly -> 5.5f; else -> 9f } * dp)).toInt().coerceIn(5, 120)
        for (i in 0 until count) {
            val x = (i + .5f) / count
            val at = x * wide
            val size = m.size(x)
            if (size <= .01f) continue
            val a = m.level(x)
            val wave = (x + m.time / 2.4f) * 22f
            val h = middle * (.05f + .78f * a)
            when (this@Scene) {
                Dots -> for (j in -3..3) {
                    val lit = (1 - abs(j - sin(wave) * a * 2.7f)).coerceIn(0f, 1f)
                    fill(m.colour(between(lit), x), .13f + .85f * lit)
                    canvas.drawCircle(at, middle + j * minOf(3.6f * dp, middle / 4f), dp * (.75f + .5f * lit) * size, paint)
                }
                Bars, Butterfly -> {
                    // Behind each bar stands where it was a moment ago, so a loud word leaves a trace as it sinks.
                    val wing = if (this@Scene == Butterfly) .25f + .75f * abs(sin(wave * .42f)) else 1f
                    val past = middle * (.05f + .78f * maxOf(a, m.level(x, 4f)))
                    val thick = dp * if (this@Scene == Bars) 2.8f else 1.9f
                    line(m.colour(ink, x), .2f, thick); canvas.drawLine(at, middle - past * wing * size, at, middle + past * wing * size, paint)
                    line(m.colour(between(.15f + a), x), .55f + .45f * a, thick * minOf(1f, size * 1.6f))
                    canvas.drawLine(at, middle - h * wing * size, at, middle + h * wing * size, paint)
                }
                Loom -> {
                    val lean = sin(wave + 1) * dp * 3.4f * size
                    val dy = maxOf(h * .8f, 2f * dp) * size
                    line(m.colour(between(.15f + a), x), .5f + .5f * a, dp * 1.6f)
                    canvas.drawLine(at - lean, middle - dy, at + lean, middle + dy, paint)
                }
                else -> {
                    // A turning ladder: the nearer strand is larger and drawn last.
                    val turn = wave * .8f
                    val dy = sin(turn) * h * .85f * size
                    val near = .5f + .5f * kotlin.math.cos(turn)
                    line(m.colour(ink, x), .3f, dp); canvas.drawLine(at, middle - dy, at, middle + dy, paint)
                    fun end(y: Float, close: Float, colour: Int) {
                        fill(m.colour(colour, x), .45f + .55f * close); canvas.drawCircle(at, y, dp * (1.2f + 1.5f * close) * size, paint)
                    }
                    if (near > .5f) { end(middle + dy, 1 - near, ink); end(middle - dy, near, accent) }
                    else { end(middle - dy, near, accent); end(middle + dy, 1 - near, ink) }
                }
            }
        }
    }

    /** Blocks on blocks. They are set down and taken away one at a time. */
    private fun stacks(canvas: Canvas, stage: Stage) = with(stage) {
        val m = motion
        val count = (wide / ((if (this@Scene == Pixels) 5.5f else 8f) * dp)).toInt().coerceIn(5, 100)
        val pitch = wide / count
        val block = minOf(dp * 4.4f, high / 7f)
        for (i in 0 until count) {
            val x = (i + .5f) / count
            val size = m.size(x)
            if (size <= .01f) continue
            val tall = m.level(x) * 4.4f * size
            val wave = (x + m.time / 2.4f) * 22f
            for (j in 0..4) {
                // The top block grows into its place instead of blinking on.
                val here = if (j == 0) size else (tall - j + .6f).coerceIn(0f, 1f)
                if (here <= .02f) break
                val side = pitch * .38f * minOf(1f, here)
                val tip = block * .4f * minOf(1f, here)
                val y = when (this@Scene) {
                    Meter -> middle + 2f * block - j * block
                    Blocks -> middle - 1.5f * block + j * block + dp * 1.2f * sin(wave)
                    else -> middle + (if (j % 2 == 0) 1 else -1) * ((j + 1) / 2) * block
                }
                fill(m.colour(between(j / 3f), x), .5f + .5f * here)
                canvas.drawRoundRect(minOf(wide, i * pitch + pitch / 2f - side), y - tip, i * pitch + pitch / 2f + side, y + tip, dp * .6f, dp * .6f, paint)
            }
        }
    }

    /** Single things, each with its own way to go. */
    private fun pieces(canvas: Canvas, stage: Stage) = with(stage) {
        val m = motion
        val pitchDp = when (this@Scene) { Sparks, Stars -> 9f; Beads, Loot -> 10f; else -> 16f }
        val count = (wide / (pitchDp * dp)).toInt().coerceIn(4, 80)
        val pitch = wide / count
        val rolls = this@Scene == Beads || this@Scene == Loot
        fun height(x: Float, a: Float) = middle + sin((x + m.time / 2.4f) * 22f) * middle * (.04f + .58f * a)
        if (this@Scene == Beads || this@Scene == Lanterns) thread(canvas, stage, ::height)
        for (i in 0 until count) {
            val home = (i + .5f) / count
            // Beads roll out of the middle, and off to the right or back into it.
            val x = when {
                !rolls -> home
                m.leaving && m.cancelled -> home + (.5f - home) * RadianceScene.smooth(m.sweep)
                m.leaving -> home + 1.25f * (m.sweep - .22f * (1f - home)).coerceAtLeast(0f).let { it * it * 1.5f }
                else -> .5f + (home - .5f) * m.come(home)
            }
            if (x >= 1f) continue
            val gone = if (rolls) (if (m.cancelled) RadianceScene.smooth((m.sweep - .55f) / .45f) else 0f) else m.gone(home)
            val come = m.come(home)
            val size = (if (rolls) come * m.rim(x) * (1 - gone) else m.size(home))
            val a = m.level(x.coerceIn(0f, 1f))
            val at = x * wide
            val wave = (x + m.time / 2.4f) * 22f
            val colour = m.colour(between(.15f + a), x)
            val strong = .5f + .5f * a
            when (this@Scene) {
                Ripples, Radar, Eclipse -> {
                    // Rings open to go: wider and thinner until nothing is left of the stroke.
                    val open = come * m.rim(home)
                    val most = minOf(pitch * .56f, middle * .86f)
                    val r = (1.6f * dp + (most - 1.6f * dp) * a) * open
                    val thin = (1 - gone) * open
                    if (thin <= .02f) continue
                    val wide = minOf(r * (1 + .7f * gone), most)
                    when (this@Scene) {
                        Ripples -> {
                            val late = minOf(1.6f * dp + (most - 1.6f * dp) * m.level(x, 4f), most) * open
                            line(colour, .28f, 1.1f * dp * thin); canvas.drawCircle(at, middle, minOf(late * 1.3f, middle * .9f), paint)
                            line(colour, strong, 1.6f * dp * thin); canvas.drawCircle(at, middle, wide, paint)
                            fill(colour, strong); canvas.drawCircle(at, middle, 1.3f * dp * thin, paint)
                        }
                        Radar -> {
                            line(colour, .3f, dp * thin); canvas.drawCircle(at, middle, wide, paint)
                            line(colour, strong, 1.8f * dp * thin)
                            canvas.drawArc(at - wide, middle - wide, at + wide, middle + wide, m.time * 200f + home * 330f, 80f, false, paint)
                        }
                        else -> {
                            fill(colour, .35f + .4f * a); canvas.drawCircle(at, middle, wide * .62f * (1 - gone), paint)
                            line(colour, strong, 1.6f * dp * thin)
                            canvas.drawArc(at - wide, middle - wide, at + wide, middle + wide, m.time * 90f + home * 220f, 250f, false, paint)
                        }
                    }
                }
                Shield -> {
                    // Each side slides in from its corner and out again.
                    val r = (minOf(pitch * .3f, middle * .5f) * (.55f + .75f * a)) * come * m.rim(home)
                    val drawn = come * (1 - gone)
                    if (drawn <= .02f) continue
                    line(colour, strong, 1.6f * dp)
                    for (side in 0 until 6) {
                        val from = (side * PI / 3 - PI / 2 + m.time * .25f).toFloat(); val to = from + (PI / 3).toFloat()
                        val sx = at + r * cos(from); val sy = middle + r * sin(from)
                        canvas.drawLine(sx, sy, sx + (at + r * cos(to) - sx) * drawn, sy + (middle + r * sin(to) - sy) * drawn, paint)
                    }
                }
                Sparks, Stars -> for (j in 0..3) {
                    // Thrown out of the line, and further out as they burn up.
                    val seed = sin(home * 91f + j * 37f)
                    val swing = sin(wave * (.4f + j * .23f) + j * 9f)
                    val throwOut = 1f + 1.1f * gone
                    val y = middle + swing * middle * (.08f + .72f * a) * throwOut * come
                    val sx = at + seed * pitch * (.35f + (if (m.cancelled) -.3f else .9f) * gone)
                    val twinkle = .6f + .4f * sin(m.time * (5f + j) + seed * 6f)
                    val r = dp * (.55f + .8f * a) * size * twinkle
                    if (r <= .05f || y < r || y > high - r) continue
                    fill(m.colour(between(.2f + a * twinkle), x), .45f + .55f * twinkle)
                    if (this@Scene == Sparks) canvas.drawCircle(sx, y, r, paint)
                    else {
                        val ray = r * 2.4f
                        path.rewind()
                        path.moveTo(sx, y - ray); path.lineTo(sx + r * .5f, y - r * .5f); path.lineTo(sx + ray, y); path.lineTo(sx + r * .5f, y + r * .5f)
                        path.lineTo(sx, y + ray); path.lineTo(sx - r * .5f, y + r * .5f); path.lineTo(sx - ray, y); path.lineTo(sx - r * .5f, y - r * .5f)
                        path.close(); canvas.drawPath(path, paint)
                    }
                }
                Beads -> { fill(colour, .6f + .4f * a); canvas.drawCircle(at, height(x, a), dp * (1.7f + 2.2f * a) * size, paint) }
                Loot -> {
                    // They turn as far as they roll.
                    val r = dp * (2.2f + 2.6f * a) * size
                    val y = height(x, a)
                    fill(colour, .6f + .4f * a)
                    val tile = canvas.save()
                    canvas.rotate((x - home) * wide / dp * 9f + m.time * 40f + home * 90f, at, y)
                    canvas.drawRoundRect(at - r, y - r, at + r, y + r, dp * .8f, dp * .8f, paint)
                    canvas.restoreToCount(tile)
                }
                Lanterns, Glow -> {
                    // Lanterns rise away, or sink when cancelled. A glow draws back into its core.
                    val lantern = this@Scene == Lanterns
                    val lift = if (!lantern) 0f else gone * middle * (if (m.cancelled) .7f else -.9f) + (1 - come) * middle * .7f
                    val r = minOf(pitch * .3f, middle * .34f) * (.35f + .65f * a) * size
                    if (r <= .1f) continue
                    val y = (if (lantern) height(x, a) else middle) + lift
                    val core = m.colour(accent, x)
                    for (j in 3 downTo 1) { fill(core, (.09f + .12f * a) / j * 1.4f); canvas.drawCircle(at, y, r * (1f + j * .55f * (1 - gone)), paint) }
                    fill(m.colour(between(.4f + a), x), .75f + .25f * a); canvas.drawCircle(at, y, r, paint)
                }
                else -> Unit
            }
        }
    }

    /** What beads and lanterns hang on, drawn and reeled in like any line. */
    private fun thread(canvas: Canvas, stage: Stage, height: (Float, Float) -> Float) = with(stage) {
        val m = motion
        val from = m.from; val to = m.to
        if (to - from < .01f) return@with
        val steps = (wide * (to - from) / (4f * dp)).toInt().coerceIn(2, 120)
        path.rewind()
        for (i in 0..steps) {
            val x = from + (to - from) * i / steps
            val y = middle + (height(x, m.level(x)) - middle) * RadianceScene.smooth(minOf(x - from, to - x) / .08f)
            if (i == 0) path.moveTo(4 * dp + x * (wide - 8 * dp), y) else path.lineTo(4 * dp + x * (wide - 8 * dp), y)
        }
        strand(ink, .28f, dp)
        canvas.drawPath(path, paint)
        paint.shader = null
    }
}
