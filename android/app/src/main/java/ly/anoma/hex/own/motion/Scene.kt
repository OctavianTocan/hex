package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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
    val show by lazy { SceneStage() }
    /** The settings' many small tiles go without the echo. */
    var plain = false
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

    fun render(canvas: Canvas, stage: Stage, heard: Heard) {
        if (this == Radiance) return stage.radiance.render(canvas, stage, heard)
        val saved = canvas.save()
        canvas.clipRect(0f, 0f, stage.wide, stage.high)
        canvas.scale(1f, if (heard.mirror) -heard.scale else heard.scale, stage.wide / 2f, stage.middle)
        stage.show.render(canvas, stage, this, heard)
        canvas.restoreToCount(saved)
    }

    /** The last picture going away, [sweep] from 0 to 1. */
    fun leave(canvas: Canvas, stage: Stage, heard: Heard, sweep: Float, cancelled: Boolean) {
        if (this == Radiance) return stage.radiance.draw(canvas, stage, sweep, cancelled)
        val saved = canvas.save()
        canvas.clipRect(0f, 0f, stage.wide, stage.high)
        canvas.scale(1f, if (heard.mirror) -heard.scale else heard.scale, stage.wide / 2f, stage.middle)
        stage.show.leave(canvas, stage, this, heard, sweep, cancelled)
        canvas.restoreToCount(saved)
    }

    /** [back]: how many samples later than the microphone, for an echo. */
    fun draw(canvas: Canvas, stage: Stage, heard: Heard, back: Float = 0f) = with(stage) {
        if (wide <= 0f || high <= 0f) return@with
        val step = when (this@Scene) {
            Strings, Waves, Silk, Pulse, Tide, Ridge, Laser -> 2.5f
            Dots, Bars, Meter, Butterfly, Pixels -> 5f
            Ripples, Eclipse, Glow, Lanterns, Radar, Shield -> 14f
            else -> 8f
        } * dp
        val count = (wide / step).toInt().coerceIn(5, 176)
        val pitch = wide / count
        // Loudness still sets the height. The wandering crest leans on it, and keeps a little life in silence.
        val moves = android.animation.ValueAnimator.areAnimatorsEnabled()
        val crest = RadianceScene.crest(heard.time)
        val phase = heard.time / (32 * Heard.EVERY / 1000f)
        val passes = when (this@Scene) { Silk -> 4; Strings, Waves, Tide, Laser -> 3; Helix, Ridge -> 2; else -> 1 }
        // Every point has the same age as the microphone sample it depicts. Positive phase travels left.
        for (layer in passes - 1 downTo 0) {
            path.rewind()
            for (i in 0..count) {
                val x = i.toFloat() / count
                val at = x * wide
                val said = if (back == 0f) heard.at(x) else heard.ago(32f * (1f - x) + back)
                val near = x - crest
                val swell = 1f / (1f + 24f * near * near)
                val a = if (moves) (said * (.74f + .46f * swell) + .08f * swell).coerceIn(0f, 1f) else said
                val age = x + phase
                val wave = age * 22f
                val h = middle * (.05f + .77f * a)
                val tint = between(.12f + a)
                val alpha = (.4f + .6f * a) * minOf(1f, .18f + x * 12)
                val y = middle + sin(wave) * h * .69f
                fun mark(height: Float) {
                    if (i == 0) path.moveTo(at, height) else path.lineTo(at, height)
                }
                when (this@Scene) {
                    Dots -> for (j in -3..3) {
                        val edge = (1 - abs(j - sin(wave) * a * 2.65f)).coerceIn(0f, 1f)
                        fill(between(edge), .12f + .86f * edge)
                        canvas.drawCircle(at, middle + j * minOf(3.6f * dp, middle / 4f), dp, paint)
                    }
                    Bars, Butterfly -> {
                        val wing = if (this@Scene == Butterfly) (.25f + .75f * abs(sin(wave * .42f))) else 1f
                        line(tint, alpha, dp * if (this@Scene == Bars) 2.8f else 1.8f)
                        canvas.drawLine(at, middle - h * wing, at, middle + h * wing, paint)
                    }
                    Waves -> mark(middle + h * (.95f - layer * .22f) * sin(age * (12 + layer * 6) + layer))
                    Silk -> mark(middle + h * (.52f * sin(wave * .52f) + .36f * sin(wave * .8f + layer)))
                    Strings -> mark(middle + h * (.65f * sin(wave * 2.2f - layer * .38f) + .28f * sin(wave * 4.1f)))
                    Tide -> mark(middle + middle * .4f - h * (.45f + .45f * sin(wave * .56f + layer)))
                    Pulse -> mark(middle + h * sin(wave * 2.3f) * exp(-12f * abs(sin(wave * .42f))))
                    Ridge -> mark(middle + h * (if (layer == 0) 1 else -1) * (.21f + .74f * abs(sin(wave * 1.35f))))
                    Laser -> mark(middle + h * .64f * (sin(wave * .8f) + .2f * sin(wave * 5f + layer)))
                    Ripples, Radar -> {
                        val radius = dp * 1.5f + h * .54f
                        line(tint, alpha, dp * 1.3f)
                        if (this@Scene == Radar) canvas.drawArc(at-radius, middle-radius, at+radius, middle+radius,
                            wave*33, 225f, false, paint)
                        else canvas.drawCircle(at, middle, radius, paint)
                        fill(accent, alpha); canvas.drawCircle(at, middle, dp * 1.4f, paint)
                    }
                    Sparks, Stars -> {
                        fill(tint, alpha)
                        canvas.drawCircle(at, y, dp * (1 + a), paint)
                        for (j in 1..3) {
                            val shift = sin(wave * (j + .35f) + j * 9)
                            val up = middle + shift * h
                            val cx = at + j * dp
                            if (this@Scene == Sparks) canvas.drawCircle(cx, up, dp * .78f, paint)
                            else {
                                val ray = dp * (1 + a * 2)
                                canvas.drawRect(cx - ray, up - dp*.5f, cx + ray, up + dp*.5f, paint)
                                canvas.drawRect(cx - dp*.5f, up - ray, cx + dp*.5f, up + ray, paint)
                            }
                        }
                    }
                    Meter, Blocks, Pixels -> {
                        val block = minOf(dp * 4, high / 6)
                        val rows = (a * 4).toInt().coerceIn(0, 3)
                        for (j in 0..rows) {
                            val top = when (this@Scene) {
                                Meter -> middle + 2 * block - (j + 1) * block
                                Blocks -> middle - 2 * block + j * block + dp * sin(wave)
                                else -> middle - (rows + 1) * block / 2 + j * block
                            }
                            fill(between(j / 3f), alpha)
                            canvas.drawRect(at - pitch * .37f, top, at + pitch * .37f, top + block * .73f, paint)
                        }
                    }
                    Beads, Helix, Loom -> {
                        val dy = y - middle
                        if (this@Scene != Beads) {
                            val lean = if (this@Scene == Loom) sin(wave + 1) * dp * 3 else 0f
                            line(tint, alpha, dp * 1.5f)
                            canvas.drawLine(at - lean, middle - dy, at + lean, middle + dy, paint)
                        }
                        if (this@Scene != Loom) {
                            fill(tint, alpha); canvas.drawCircle(at, y, dp * (1.6f + a * 1.9f), paint)
                            if (this@Scene == Helix) { fill(ink, alpha); canvas.drawCircle(at, middle - dy, dp * 1.8f, paint) }
                        }
                    }
                    Glow, Lanterns, Eclipse -> {
                        val center = if (this@Scene == Lanterns) y else middle
                        val r = minOf(middle * .42f, pitch * .48f) * (.3f + .7f * a)
                        for (j in 4 downTo 1) {
                            fill(tint, alpha / (j * j))
                            canvas.drawCircle(at, center, r * (if (this@Scene == Glow) j * 1.36f else j * .75f), paint)
                        }
                        if (this@Scene == Eclipse) {
                            line(tint, alpha, dp * 1.5f)
                            canvas.drawArc(at-r, center-r, at+r, center+r, wave*17, 260f, false, paint)
                        }
                    }
                    Radiance -> return@with
                    Shield, Loot -> {
                        val sides = if (this@Scene == Shield) 6 else 4
                        val radius = pitch * (.22f + .24f * a)
                        val cy = if (sides == 6) middle else y
                        path.rewind()
                        for (j in 0 until sides) {
                            val t = (2 * PI * j / sides).toFloat() + if (sides == 4) wave * .42f else 0f
                            val dx = at + radius * cos(t); val dy = cy + radius * sin(t)
                            if (j == 0) path.moveTo(dx, dy) else path.lineTo(dx, dy)
                        }
                        path.close()
                        if (sides == 6) line(tint, alpha, dp * 1.5f) else fill(tint, alpha)
                        canvas.drawPath(path, paint)
                    }
                }
            }
            if (this@Scene == Tide) {
                path.lineTo(wide, high); path.lineTo(0f, high); path.close()
                fill(between(layer * .5f), .38f)
            } else line(if (layer == 0) accent else ink,
                if (layer == 0) .94f else .42f / layer, dp * when (this@Scene) {
                    Silk -> 4f
                    Laser -> 1.4f + layer * 2.6f
                    else -> 1.9f - layer * .3f
                })
            if (!path.isEmpty && this@Scene != Shield && this@Scene != Loot) canvas.drawPath(path, paint)
        }
    }
}
