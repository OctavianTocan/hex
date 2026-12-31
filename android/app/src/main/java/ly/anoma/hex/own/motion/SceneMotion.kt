package ly.anoma.hex.own

import android.animation.ValueAnimator
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.own.RadianceScene.Companion.smooth
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** Where a dictation is, asked point by point along the bar. The scenes draw their own shapes from it: a line grows at its
 * tips, a bar at its height, a bead by rolling. Nothing is ever laid over a finished picture. Places run from 0 to 1. */
internal class SceneMotion {
    private var heard = Heard()
    private var moves = true
    private var opened = 1f
    private var settled = 1f
    private var release = 0f
    private var pulse = 0f
    private var front = -1f
    private var fold = 0f
    /** Leaving to the right after a success, or into the middle when cancelled. */
    var leaving = false; private set
    var cancelled = false; private set
    /** 0 to 1 while it leaves. */
    var sweep = 0f; private set
    /** Seconds, for whatever turns or waves by itself. It only stands still where Android's animations are off. */
    var time = 0f; private set
    var crest = .5f; private set

    fun listen(heard: Heard) = set(heard, 0f, leaving = false, cancelled = false)
    fun leave(heard: Heard, sweep: Float, cancelled: Boolean) = set(heard, sweep, leaving = true, cancelled = cancelled)

    private fun set(heard: Heard, sweep: Float, leaving: Boolean, cancelled: Boolean) {
        this.heard = heard; this.sweep = sweep; this.leaving = leaving; this.cancelled = cancelled
        moves = ValueAnimator.areAnimatorsEnabled()
        val more = if (leaving) sweep * (if (cancelled) RadianceScene.CANCEL_MS else RadianceScene.SWEEP_MS) else 0f
        val ms = if (heard.thinking) heard.processingMs + more else 0f
        opened = if (moves) out(heard.time / .5f) else 1f
        settled = if (moves) smooth((heard.time - .18f) / .55f) else 1f
        release = if (!heard.thinking) 0f else if (moves) smooth(ms / 300f) else 1f
        time = if (moves) heard.time + (ms * heard.speed + (if (heard.thinking) 0f else more)) / 1000f else 1f
        // One bump of light runs along the bar again and again while words are written down. It starts and ends outside.
        pulse = if (moves) -.2f + 1.4f * ((ms * heard.speed / 1250f) % 1f) else .5f
        crest = RadianceScene.crest(if (moves) heard.time else 1f)
        front = if (leaving && !cancelled) front(sweep) else -1f
        fold = if (leaving && cancelled) smooth(sweep) else 0f
    }

    private fun out(t: Float): Float { val left = 1f - t.coerceIn(0f, 1f); return 1f - left * left * left }
    private fun bump(x: Float, at: Float, wide: Float): Float { val d = (x - at) / wide; return exp(-d * d) }
    private fun off(x: Float) = abs(x - .5f) * 2f

    /** How far the thing at [x] has come, from the middle outwards. */
    fun come(x: Float) = smooth((1.4f * opened - off(x)) / .4f)
    /** How far it has gone: one after the other as the sweep passes, or from both ends inwards. */
    fun gone(x: Float) = when {
        !leaving -> 0f
        cancelled -> smooth((off(x) - (1f - 1.35f * fold)) / .35f)
        else -> smooth((front - x) / .24f)
    }
    /** Between the two ends of a line, which draws itself outwards and is reeled in again. */
    val from get() = when { !leaving -> .5f - .5f * opened; cancelled -> .5f * fold; else -> (front - .06f).coerceIn(0f, 1f) }
    val to get() = when { !leaving -> .5f + .5f * opened; cancelled -> 1f - .5f * fold; else -> 1f }
    /** A size that comes with a little spring, goes without one and is nothing at the bar's very ends, so nothing is cut there. */
    fun size(x: Float): Float {
        val come = come(x)
        return come * (1f + .5f * sin(come * 3.14159f) * (1f - settled)) * (1f - gone(x)) * rim(x)
    }
    fun rim(x: Float) = smooth(minOf(x, 1f - x) / edge)
    private var edge = .055f
    /** Things shrink over the same length at the ends of a short bar as of a long one, or its few large ones would be cut. */
    fun fit(wide: Float, dp: Float) { edge = (21f * dp / wide).coerceIn(.055f, .35f) }

    /** Loudness at [x], older to the left, [back] samples later. Writing down, one calm bump takes its place. */
    fun level(x: Float, back: Float = 0f): Float {
        // Without animations one still picture listens and one writes down.
        if (!moves) return if (heard.thinking) .3f else .45f
        val said = heard.ago(32f * (1f - x) + back)
        val swell = 1f / (1f + 24f * (x - crest) * (x - crest))
        var now = said * (.76f + .42f * swell) + .07f * swell
        // It opens with a ripple that runs outwards ahead of the first word.
        if (settled < 1f) now += .5f * (1f - settled) * bump(off(x), opened * 1.15f - .1f, .3f)
        if (release > 0f) now += (.1f + .62f * bump(x, pulse, .13f) * (1f - smooth(sweep * 3.5f)) - now) * release
        if (front > -1f) now = now * (1f - .5f * sweep) + .55f * bump(x, front, .12f)
        return now.coerceIn(0f, 1f) * (1f - .75f * fold)
    }

    /** How much of its place in the spectrum the thing at [x] shows: all as it opens, then only where the bump or sweep is. */
    fun hue(x: Float): Float = if (!moves) 0f else maxOf(1f - settled, .95f * release * bump(x, pulse, .24f) * (if (cancelled) 1f else 1f - smooth(sweep * 3.5f)),
        if (front > -1f) bump(x, front, .34f) else 0f, .85f * smooth(sweep * 3f) * (if (cancelled) 1f else 0f)).coerceIn(0f, 1f)

    fun colour(plain: Int, x: Float): Int {
        val hue = hue(x)
        return if (hue < .02f) plain else ColorUtils.blendARGB(plain, spectrum(x), hue)
    }

    companion object {
        /** Where the sweep of a successful end is. It starts before the bar and ends behind it. */
        fun front(sweep: Float) = -.12f + 1.5f * (sweep * (.55f + .45f * sweep))
        private val SPECTRUM = intArrayOf(0xff3382ff.toInt(), 0xffff4f4a.toInt(), 0xffffc814.toInt(), 0xff21c96e.toInt(), 0xff3382ff.toInt())
        fun spectrum(x: Float): Int {
            val at = x.coerceIn(0f, 1f) * (SPECTRUM.size - 1)
            val i = at.toInt().coerceAtMost(SPECTRUM.size - 2)
            return ColorUtils.blendARGB(SPECTRUM[i], SPECTRUM[i + 1], at - i)
        }
    }
}
