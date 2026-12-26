package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** What is heard, made smooth enough to be drawn: loudness comes in a dozen times a second, and pictures sixty times. */
internal class Heard {
    private val levels = FloatArray(MOST)
    private var newest = 0L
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
    var thinking = false

    fun clear() { levels.fill(0f); level = 0f; target = 0f; time = 0f; newest = 0L; last = 0L; thinking = false }
    fun push(loud: Float, now: Long) {
        levels.copyInto(levels, 1, 0, MOST - 1); levels[0] = loud.coerceIn(0f, 1f)
        target = levels[0]; newest = now
    }
    /** The picture for [now] comes next. */
    fun step(now: Long) {
        val passed = if (last == 0L) 0f else ((now - last) / 1000f).coerceIn(0f, .1f)
        last = now; time += passed * speed
        val to = if (thinking) .3f + .12f * sin(time * 4) else target
        level += (to - level) * (1 - exp(-passed * if (to > level) 24f else 7f / decay))
    }
    /** How loud it was [steps] ago, each [EVERY] milliseconds long. It moves on evenly between two sounds. */
    fun ago(steps: Float): Float {
        if (thinking) return .22f + .2f * sin(time * 5.5f - steps * .38f)
        val at = steps + 1 - ((last - newest).toFloat() / EVERY).coerceIn(0f, 1f)
        val whole = at.toInt()
        if (whole >= MOST - 1) return 0f
        return levels[whole] + (levels[whole + 1] - levels[whole]) * (at - whole)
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
    /** Hex's own: a field of dots with a wave through it. */
    Dots(R.string.own_scene_dots) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val step = stage.dp * 5; val columns = (stage.wide / step).toInt().coerceAtLeast(1)
            for (x in 0 until columns) {
                val wave = heard.ago((columns - 1 - x) * 66f / columns) * sin(x * .55f + heard.time * 7.3f) * 2.65f
                for (y in -3..3) {
                    val edge = (1 - abs(y - wave)).coerceIn(0f, 1f)
                    stage.fill(stage.between(edge), .1f + .86f * edge)
                    canvas.drawCircle((x + .5f) * stage.wide / columns, stage.middle + y * step * .72f, stage.dp * .95f, stage.paint)
                }
            }
        }
    },
    /** Dots that grow into bars and move away to the left. */
    Bars(R.string.own_scene_bars) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val step = stage.dp * 5.5f; val count = (stage.wide / step).toInt()
            for (i in 0..count) {
                val loud = heard.ago(i.toFloat()); val tall = maxOf(stage.dp * .1f, loud * stage.high * .4f)
                val x = stage.wide - (i + .5f) * step
                stage.line(stage.between(loud * 1.4f), (.35f + loud) * minOf(1f, (count - i) / 6f), stage.dp * 2.8f)
                canvas.drawLine(x, stage.middle - tall, x, stage.middle + tall, stage.paint)
            }
        }
    },
    /** From the middle to both sides, like wings. */
    Butterfly(R.string.own_scene_butterfly) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val step = stage.dp * 4.5f; val count = (stage.wide / 2 / step).toInt()
            for (i in 0..count) {
                val near = 1 - i.toFloat() / (count + 1)
                val loud = heard.ago(i * .6f); val tall = maxOf(stage.dp * .1f, loud * stage.high * .44f * (.35f + .65f * near) * (.8f + .2f * sin(i * 1.7f + heard.time * 9)))
                stage.line(stage.between(near), .2f + .8f * near, stage.dp * 2.2f)
                for (side in if (i == 0) ONE else BOTH) canvas.drawLine(stage.wide / 2 + side * i * step, stage.middle - tall, stage.wide / 2 + side * i * step, stage.middle + tall, stage.paint)
            }
        }
    },
    /** Three lines that swing through each other. */
    Waves(R.string.own_scene_waves) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            for (one in 2 downTo 0) {
                curve(stage) { x ->
                    val hold = sin(PI.toFloat() * x); stage.middle + hold * hold * stage.high * .42f * (.06f + heard.level) * (1 - one * .28f) * sin(x * (9f + one * 3) - heard.time * (6 + one * 2.2f) + one * 1.4f)
                }
                stage.line(if (one == 0) stage.accent else stage.ink, 1 - one * .35f, stage.dp * (2.2f - one * .5f)); canvas.drawPath(stage.path, stage.paint)
            }
        }
    },
    /** Folds of thin cloth. */
    Silk(R.string.own_scene_silk) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            for (one in 0..3) {
                val path = stage.path; path.rewind()
                fun edge(x: Float, side: Int): Float {
                    val hold = sin(PI.toFloat() * x); val drift = sin(x * 5 + heard.time * (1.6f + one * .5f) + one * 1.9f)
                    return stage.middle + hold * stage.high * (.16f * drift + side * (.05f + .34f * heard.level) * abs(sin(x * (3.5f + one) - heard.time * (2.4f + one * .7f) + one)))
                }
                path.moveTo(0f, stage.middle)
                for (i in 1..FINE) path.lineTo(stage.wide * i / FINE, edge(i.toFloat() / FINE, -1))
                for (i in FINE downTo 0) path.lineTo(stage.wide * i / FINE, edge(i.toFloat() / FINE, 1))
                path.close()
                stage.fill(stage.between(one / 3f), .28f); canvas.drawPath(path, stage.paint)
            }
        }
    },
    /** One string, plucked by the voice. */
    Strings(R.string.own_scene_string) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            for (echo in 4 downTo 0) {
                val then = heard.time - echo * .014f
                curve(stage) { x ->
                    val pi = PI.toFloat()
                    stage.middle + stage.high * .44f * heard.level * (.62f * sin(pi * x) * cos(then * 31) + .34f * sin(2 * pi * x) * cos(then * 47 + 1) + .22f * sin(3 * pi * x) * sin(then * 61))
                }
                stage.line(if (echo == 0) stage.accent else stage.ink, if (echo == 0) 1f else .3f / echo, stage.dp * (if (echo == 0) 2f else 1.2f)); canvas.drawPath(stage.path, stage.paint)
            }
        }
    },
    /** Rings that run outwards, as in water. */
    Ripples(R.string.own_scene_ripples) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val far = stage.wide * .54f
            for (i in 0 until 9) {
                val way = (heard.time * .55f + i / 9f) % 1f; val loud = heard.ago(way * 24)
                stage.line(stage.between(1 - way), (1 - way) * (.08f + loud * 1.3f), stage.dp * (1 + 2.4f * loud)); canvas.drawCircle(stage.wide / 2, stage.middle, stage.dp * 4 + way * far, stage.paint)
            }
            stage.fill(stage.accent, 1f); canvas.drawCircle(stage.wide / 2, stage.middle, stage.dp * 3.5f + heard.level * stage.high * .22f, stage.paint)
        }
    },
    /** Sparks fly up and down from a glowing thread. */
    Sparks(R.string.own_scene_sparks) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            stage.line(stage.ink, .18f + .3f * heard.level, stage.dp); canvas.drawLine(0f, stage.middle, stage.wide, stage.middle, stage.paint)
            for (i in 0 until 64) {
                val a = chance(i); val b = chance(i + 100); val c = chance(i + 200)
                val age = (heard.time * (.9f + b * .8f) + a) % 1f; val loud = heard.ago(age * 11)
                val x = stage.wide * ((c + a * .37f) % 1f) + stage.dp * 16 * age * (b - .5f); val side = if (i % 2 == 0) -1 else 1
                stage.fill(stage.between(1 - age), (1 - age) * loud * 1.8f)
                canvas.drawCircle(x, stage.middle + side * stage.high * .5f * loud * (1.2f * age - .35f * age * age) * (.6f + b), stage.dp * (.7f + 1.3f * c) * (1 - .5f * age), stage.paint)
            }
        }
    },
    /** The lights of an old tape deck. */
    Meter(R.string.own_scene_meter) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val step = stage.dp * 8; val count = (stage.wide / step).toInt().coerceAtLeast(1); val gap = stage.dp * 1.5f; val rows = 6
            val tall = stage.high * .84f / rows
            for (x in 0 until count) {
                val part = .55f + .45f * sin(x * 2.4f + heard.time * 3.1f) * cos(x * 1.1f - heard.time * 2.3f)
                val lit = heard.level * part * rows * 1.5f + .2f
                for (y in 0 until rows) {
                    val on = (lit - y).coerceIn(0f, 1f)
                    stage.fill(stage.between(y / (rows - 2f)), .09f + .91f * on)
                    val left = (stage.wide - count * step) / 2 + x * step + gap / 2; val bottom = stage.high * .92f - y * tall
                    canvas.drawRoundRect(left, bottom - tall + gap, left + step - gap, bottom, stage.dp, stage.dp, stage.paint)
                }
            }
        }
    },
    /** A heart's line on a screen. */
    Pulse(R.string.own_scene_pulse) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val head = stage.wide * .94f; val step = stage.dp * 5
            var x = head; var y = stage.middle; var i = 0
            while (x > -step) {
                // Every other one goes up, and none is quite like the one before.
                val turn = (i + (heard.time * 1000 / Heard.EVERY).toInt()) % 6
                val next = stage.middle - PEAKS[turn] * heard.ago(i + 1f) * stage.high * .46f
                stage.line(stage.between(1 - i / 12f), maxOf(.12f, 1 - i * step / head), stage.dp * 1.8f)
                canvas.drawLine(x, y, x - step, next, stage.paint); x -= step; y = next; i++
            }
            stage.fill(stage.accent, .25f); canvas.drawCircle(head, stage.middle, stage.dp * (4 + 7 * heard.level), stage.paint)
            stage.fill(stage.accent, 1f); canvas.drawCircle(head, stage.middle, stage.dp * 2.6f, stage.paint)
        }
    },
    /** Water that rises with the voice. */
    Tide(R.string.own_scene_tide) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            for (one in 0..2) {
                val path = stage.path; path.rewind(); path.moveTo(0f, stage.high)
                for (i in 0..FINE) {
                    val x = i.toFloat() / FINE
                    val up = .12f + .62f * heard.level + (.05f + .1f * heard.level) * sin(x * (7f + one * 2.5f) + heard.time * (2.6f + one) * (if (one == 1) -1 else 1) + one * 2)
                    path.lineTo(stage.wide * x, stage.high * (1 - up + (2 - one) * -.07f))
                }
                path.lineTo(stage.wide, stage.high); path.close()
                stage.fill(stage.between(one / 2f), .22f + .16f * one); canvas.drawPath(path, stage.paint)
            }
        }
    },
    /** Stars, joined where they come near each other. */
    Stars(R.string.own_scene_stars) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val count = (stage.wide / (stage.dp * 13)).toInt().coerceIn(6, 34); val near = stage.dp * 30
            for (i in 0 until count) {
                val sway = heard.time * (.7f + chance(i) * .9f) + i
                starX[i] = stage.wide * (i + .5f) / count + stage.dp * 7 * sin(sway * 1.3f)
                starY[i] = stage.middle + stage.high * (.14f + .3f * heard.ago(abs(i - count / 2f) * .8f)) * sin(sway * 2.1f + chance(i + 50) * 6)
            }
            for (i in 0 until count) for (j in i + 1..minOf(count - 1, i + 3)) {
                val far = hypot(starX[i] - starX[j], starY[i] - starY[j])
                if (far < near) { stage.line(stage.ink, (1 - far / near) * (.25f + heard.level), stage.dp * .9f); canvas.drawLine(starX[i], starY[i], starX[j], starY[j], stage.paint) }
            }
            for (i in 0 until count) { stage.fill(stage.between(chance(i + 9)), .6f + .4f * heard.level); canvas.drawCircle(starX[i], starY[i], stage.dp * (1.2f + 1.6f * heard.level * chance(i + 70)), stage.paint) }
        }
    },
    /** A row of balls that hop one after the other. */
    Beads(R.string.own_scene_beads) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val count = 11; val step = minOf(stage.wide / (count + 1), stage.dp * 22)
            for (i in 0 until count) {
                val from = abs(i - count / 2); val loud = heard.ago(from * 1.3f)
                val hop = abs(sin(heard.time * 6.5f - from * .55f)); val round = stage.dp * (3.4f + 2.2f * loud)
                // Flat where it touches the ground and long on its way.
                val flat = (1 - hop) * loud * .35f; val ground = stage.high * .8f
                val x = stage.wide / 2 + (i - count / 2) * step; val y = ground - round - hop * loud * stage.high * .55f - stage.high * .12f * (1 - loud)
                stage.fill(stage.between(1 - from / 5f), .4f + .6f * loud)
                canvas.drawOval(x - round * (1 + flat), y - round * (1 - flat), x + round * (1 + flat), y + round * (1 - flat), stage.paint)
            }
        }
    },
    /** Two strands that turn around each other. */
    Helix(R.string.own_scene_helix) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            val step = stage.dp * 7; val count = (stage.wide / step).toInt()
            for (i in 0..count) {
                val x = (i + .5f) * step; val turn = i * .42f + heard.time * 3.2f; val reach = stage.high * (.12f + .3f * heard.ago((count - i) * .5f)); val up = sin(turn) * reach; val front = cos(turn)
                stage.line(stage.ink, .16f, stage.dp); canvas.drawLine(x, stage.middle - up, x, stage.middle + up, stage.paint)
                for (side in BOTH) {
                    val close = .5f + .5f * front * side
                    stage.fill(if (side > 0) stage.accent else stage.ink, .3f + .7f * close); canvas.drawCircle(x, stage.middle + side * up, stage.dp * (1.2f + 1.7f * close), stage.paint)
                }
            }
        }
    },
    /** Soft lights that wander and brighten. */
    Glow(R.string.own_scene_glow) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) {
            for (i in 0 until 4) {
                val x = stage.wide * (.5f + .42f * sin(heard.time * (.5f + i * .17f) + i * 1.7f)); val y = stage.middle + stage.high * .22f * cos(heard.time * (.9f + i * .2f) + i)
                val reach = 1 + stage.high * (.75f + 1.5f * heard.level * (.7f + .3f * sin(heard.time * 5 + i * 2))); val colour = stage.between(i / 3f)
                stage.fill(colour, .25f + .65f * heard.level)
                stage.paint.shader = RadialGradient(x, y, reach, colour or (0xff shl 24), colour and 0xffffff, Shader.TileMode.CLAMP)
                canvas.drawCircle(x, y, reach, stage.paint); stage.paint.shader = null
            }
        }
    },
    Lanterns(R.string.own_scene_lanterns) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) = with(stage) {
            for (i in 0..29) {
                val phase = (heard.time * (.21f + .03f * (i % 5)) + i * .618f) % 1f
                val strength = heard.ago((phase * 24f + i % 4) / heard.decay)
                val x = wide * ((i * .382f + .024f * sin(phase * 6f + i) + .1f) % 1f)
                fill(between(strength), sin(phase * 3.14159f) * (.28f + strength))
                canvas.drawCircle(x, high * (1f - phase), dp * (.7f + strength * 2.8f), paint)
            }
        }
    },
    Eclipse(R.string.own_scene_eclipse) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) = with(stage) {
            for (i in 0..3) {
                val n = heard.ago(i * 3f)
                val radius = minOf(high, wide) * (.10f + .066f * i + .14f * n)
                line(between(i / 3f), .95f - i * .13f, dp * (1 + n))
                val angle = heard.time * (if (i % 2 == 0) 84f else -56f) + i * 95f
                canvas.drawArc(wide/2-radius, middle-radius, wide/2+radius, middle+radius, angle, 80 + 235 * n, false, paint)
            }
        }
    },
    Ridge(R.string.own_scene_ridge) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) = with(stage) {
            for (i in 3 downTo 0) {
                line(between(1f - i / 3f), .9f - .18f * i, dp * 1.25f)
                curve(stage) { x ->
                    val level = heard.ago(x * 43f + i * 3)
                    middle + high * (.28f - i * .11f - level * (.27f + .16f * cos(x * 25f + heard.time * 2f)))
                }
                canvas.drawPath(path, paint)
            }
        }
    },
    Loom(R.string.own_scene_loom) {
        override fun draw(canvas: Canvas, stage: Stage, heard: Heard) = with(stage) {
            val count = (wide / (dp * 8)).toInt().coerceIn(3, 42)
            for (i in 0 until count) {
                val x = (i + .5f) * wide / count
                val voice = heard.ago((count - i) * .85f)
                val angle = heard.time * 3f + i * .6f
                val y = middle * (.12f + .78f * voice) * cos(angle)
                val lean = dp * 3 * sin(angle)
                line(between(voice), .4f + .55f * voice, 1.7f * dp)
                canvas.drawLine(x - lean, middle - y, x + lean, middle + y, paint)
            }
        }
    };

    fun render(canvas: Canvas, stage: Stage, heard: Heard) {
        val saved = canvas.save()
        canvas.clipRect(0f, 0f, stage.wide, stage.high)
        canvas.scale(if (heard.mirror) -1f else 1f, heard.scale, stage.wide / 2f, stage.middle)
        draw(canvas, stage, heard)
        canvas.restoreToCount(saved)
    }

    abstract fun draw(canvas: Canvas, stage: Stage, heard: Heard)

    /** The line whose height at each place from 0 to 1 is [high]. */
    internal inline fun curve(stage: Stage, high: (Float) -> Float) {
        val path = stage.path; path.rewind()
        for (i in 0..FINE) { val x = i.toFloat() / FINE; if (i == 0) path.moveTo(0f, high(x)) else path.lineTo(stage.wide * x, high(x)) }
    }

    internal companion object {
        const val FINE = 56
        private val ONE = intArrayOf(1)
        private val BOTH = intArrayOf(-1, 1)
        private val PEAKS = floatArrayOf(1f, -.7f, .25f, .8f, -1f, .1f)
        private val starX = FloatArray(40)
        private val starY = FloatArray(40)
        /** Always the same one for the same [of], from 0 to 1. */
        private fun chance(of: Int): Float { val s = sin(of * 127.1f + 11.7f) * 43758.547f; return s - kotlin.math.floor(s) }
    }
}
