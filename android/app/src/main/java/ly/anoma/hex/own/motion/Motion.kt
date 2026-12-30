package ly.anoma.hex.own

import android.view.animation.PathInterpolator
import ly.anoma.hex.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** How something stands at one moment of its movement. Places are in shares of its height, angles in degrees and the blur in dp. */
internal class Pose {
    var wide = 1f
    var high = 1f
    var x = 0f
    var y = 0f
    var turn = 0f
    /** Leaning back around its lower edge, and around its middle line. */
    var lean = 0f
    var spin = 0f
    var alpha = 1f
    var blur = 0f
    /** The part of it, from below, that is still behind its key. */
    var cut = 0f

    fun rest(): Pose { wide = 1f; high = 1f; x = 0f; y = 0f; turn = 0f; lean = 0f; spin = 0f; alpha = 1f; blur = 0f; cut = 0f; return this }
    fun size(by: Float) { wide = by; high = by }
    /** Goes on from [other]: what leaves before it has fully come doesn't jump. */
    fun after(other: Pose) {
        wide *= other.wide; high *= other.high; x += other.x; y += other.y; turn += other.turn; lean += other.lean; spin += other.spin
        alpha *= other.alpha; blur += other.blur; cut = maxOf(cut, other.cut)
    }
}

/**
 * The ways a key's pop-up comes and goes. Each one is a small idea of its own, and all keep the same promises: the letter can be
 * read within a few hundredths of a second, coming takes longer than going, nothing stops dead or jumps, and what happens at
 * the key starts at the key. [come] and [go] are in milliseconds at full speed.
 */
internal enum class Motion(val title: Int, val come: Long, val go: Long) {
    /** Hex's own from the start: out of the key, a touch too large, and back into it. */
    Rise(R.string.own_motion_rise, 110, 90) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            val s = SWELL.getInterpolation(t)
            pose.size(mix(least(1 - .45f * k), 1f, s)); pose.y = .45f * k * (1 - s)
        }
        override fun going(t: Float, k: Float, pose: Pose) { val s = t * t; pose.size(1 - .25f * k * s); pose.y = .22f * k * s; pose.alpha = 1 - s }
    },
    /** On a coil: past its size and back, twice. */
    Spring(R.string.own_motion_spring, 420, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            val s = 1 - exp(-6f * t) * cos(17f * t) * (1 - t)
            pose.size(least(1 - .7f * k * (1 - s))); pose.y = .55f * k * (1 - s)
        }
        override fun going(t: Float, k: Float, pose: Pose) { val s = back(t); pose.size(least(1 - .6f * k * s)); pose.y = .5f * k * s; pose.alpha = 1 - t.pow(3) }
    },
    /** Falls from above, flattens as it lands, and hops away. */
    Drop(R.string.own_motion_drop, 340, 150) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.alpha = minOf(1f, t * 9)
            if (t < LAND) { val f = t / LAND; pose.y = -.8f * k * (1 - f * f); pose.high = 1 + .16f * k * f; pose.wide = 1 - .1f * k * f; return }
            val u = (t - LAND) / (1 - LAND)
            val squash = k * exp(-4.5f * u) * cos(11f * u) * (1 - u)
            pose.high = least(1 - .3f * squash); pose.wide = 1 + .22f * squash
        }
        override fun going(t: Float, k: Float, pose: Pose) {
            // It bends its knees first.
            val dip = sin(minOf(1f, t * 3) * PI.toFloat()) * k
            pose.high = 1 - .16f * dip; pose.wide = 1 + .1f * dip
            val s = maxOf(0f, (t - .25f) / .75f); pose.y = -.6f * k * out(s); pose.alpha = 1 - s * s
        }
    },
    /** Wobbles, wide while it is low and narrow while it is tall. */
    Jelly(R.string.own_motion_jelly, 520, 130) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            val s = mix(least(1 - .4f * k), 1f, out(minOf(1f, t * 5)))
            val wobble = .3f * k * exp(-4.2f * t) * sin(24f * t) * (1 - t)
            pose.wide = s * (1 - wobble); pose.high = s * (1 + wobble)
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.wide = 1 + .3f * k * t; pose.high = least(1 - .7f * k * t * t); pose.alpha = 1 - t.pow(3) }
    },
    /** A flap hinged on the key's upper edge. */
    Flip(R.string.own_motion_flip, 240, 130) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) { pose.lean = -88f * minOf(1f, k) * (1 - over(t, 1.6f * k)); pose.alpha = minOf(1f, t * 6) }
        override fun going(t: Float, k: Float, pose: Pose) { pose.lean = 88f * minOf(1f, k) * t * t; pose.alpha = 1 - t.pow(4) }
    },
    /** Swings from the key like a sign in the wind. */
    Swing(R.string.own_motion_swing, 620, 140) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.turn = -24f * k * exp(-3.6f * t) * cos(15f * t) * (1 - t)
            val s = out(minOf(1f, t * 5)); pose.size(mix(least(1 - .3f * k), 1f, s)); pose.alpha = minOf(1f, t * 10)
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.turn = 26f * k * t * t; pose.y = .25f * k * t * t; pose.alpha = 1 - t * t }
    },
    /** Fills with air, and once let go floats up and off. */
    Balloon(R.string.own_motion_balloon, 200, 520) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            val s = over(t, .9f * k); pose.wide = mix(least(1 - .75f * k), 1f, s); pose.high = mix(least(1 - .6f * k), 1f, s)
        }
        override fun going(t: Float, k: Float, pose: Pose) {
            pose.y = -1.35f * k * t * (.35f + .65f * t); pose.x = .13f * k * sin(t * 7f); pose.turn = 6f * k * sin(t * 7f)
            pose.size(1 - .12f * t); pose.alpha = 1 - t * t
        }
    },
    /** Pulled out of the key like taffy. */
    Stretch(R.string.own_motion_stretch, 280, 150) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.high = mix(least(1 - .85f * k), 1f, over(t, 2.6f * k)); pose.wide = mix(least(1 - .35f * k), 1f, out(t)) - .1f * k * sin(PI.toFloat() * t)
        }
        override fun going(t: Float, k: Float, pose: Pose) {
            pose.high = least(1 + .15f * k * sin(minOf(1f, t * 2.5f) * PI.toFloat()) - .9f * k * t.pow(3)); pose.wide = 1 - .4f * minOf(1f, k) * t * t; pose.alpha = 1 - t.pow(5)
        }
    },
    /** Nothing moves, it is there and then it is not. */
    Calm(R.string.own_motion_calm, 90, 170) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) { pose.alpha = out(t) }
        override fun going(t: Float, k: Float, pose: Pose) { pose.alpha = 1 - t * t * (3 - 2 * t) }
    },
    /** Comes into focus as through a lens. */
    Focus(R.string.own_motion_focus, 190, 190) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) { val s = out(t); pose.blur = 13f * k * (1 - s); pose.size(1 + .22f * k * (1 - s)); pose.alpha = minOf(1f, t * 3) }
        override fun going(t: Float, k: Float, pose: Pose) { val s = t * t; pose.blur = 13f * k * s; pose.size(1 + .1f * k * s); pose.alpha = 1 - s }
    },
    /** Slides up from behind the key and back down behind it. */
    Drawer(R.string.own_motion_drawer, 170, 130) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) { pose.y = 1 - over(t, .8f * k); pose.cut = maxOf(0f, pose.y) }
        override fun going(t: Float, k: Float, pose: Pose) { pose.y = back(t); pose.cut = maxOf(0f, pose.y) }
    },
    /** Winds itself up out of the key. */
    Twirl(R.string.own_motion_twirl, 300, 180) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) { val s = over(t, .9f * k); pose.turn = -170f * k * (1 - s); pose.size(mix(.25f, 1f, out(t))); pose.alpha = minOf(1f, t * 6) }
        override fun going(t: Float, k: Float, pose: Pose) { val s = t * t; pose.turn = 130f * k * s; pose.size(1 - .8f * s); pose.alpha = 1 - t.pow(3) }
    },
    /** Blown up, and it bursts. */
    Bubble(R.string.own_motion_bubble, 260, 130) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.size(mix(least(1 - .8f * k), 1f, over(t, 2.2f * k))); val shiver = .05f * k * sin(t * 26f) * (1 - t); pose.wide += shiver; pose.high -= shiver
        }
        override fun going(t: Float, k: Float, pose: Pose) { val s = out(t); pose.size(1 + .6f * k * s); pose.alpha = (1 - t).pow(1.7f); pose.blur = 3f * k * s }
    },
    /** Comes down hard from in front, and gives a little. */
    Stamp(R.string.own_motion_stamp, 200, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            if (t < HIT) { val f = t / HIT; pose.size(mix(1 + .8f * k, .93f, f * f)); pose.alpha = .25f + .75f * f; return }
            val u = (t - HIT) / (1 - HIT); pose.size(1 - .07f * k * (1 - out(u))); pose.turn = 2.5f * k * sin(u * 14f) * (1 - u)
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.size(1 + .18f * k * t * t); pose.alpha = 1 - t }
    },
    /** One and the same pop-up flies from letter to letter. */
    Glide(R.string.own_motion_glide, 190, 150) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            if (fromX == 0f && fromY == 0f) { val s = out(t); pose.size(mix(.8f, 1f, s)); pose.y = .3f * (1 - s); pose.alpha = minOf(1f, t * 4); return }
            val s = over(t, .7f * k); pose.x = fromX * (1 - s); pose.y = fromY * (1 - s)
            // Long while it is fast.
            val rush = k * sin(PI.toFloat() * minOf(1f, t * 1.3f)) * minOf(1f, abs(fromX) / 3); pose.wide = 1 + .28f * rush; pose.high = 1 - .14f * rush
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.size(1 - .2f * k * t * t); pose.alpha = 1 - t * t }
    },
    Pixel(R.string.pop_pixel, 220, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.alpha = minOf(1f, t * 5f)
            val snap = (t * 6).toInt() / 6f; pose.y = .48f * k * (1 - out(snap)); pose.size(.74f + .26f * out(snap))
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.alpha = 1 - t; pose.y = -.24f * t * k }
    },
    Warp(R.string.pop_warp, 220, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.alpha = minOf(1f, t * 5f)
            pose.wide = .18f + .82f * over(t, .7f * k); pose.high = 1 + .68f * k * (1 - out(t))
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.alpha = 1 - t; pose.wide = 1 - t * .88f }
    },
    Dodge(R.string.pop_dodge, 220, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.alpha = minOf(1f, t * 5f)
            pose.x = -.7f * k * (1 - out(t)); pose.turn = -18f * k * (1 - out(t))
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.alpha = 1 - t; pose.x = k * .5f * t * t }
    },
    Coin(R.string.pop_coin, 320, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.alpha = minOf(1f, t * 5f)
            pose.wide = .13f + .87f * abs(kotlin.math.cos((1 - t) * 5.2f)); pose.y = -.19f * sin(t * 3.14159f) * k
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.alpha = 1 - t; pose.turn = 25 * k * t }
    },
    Combo(R.string.pop_combo, 220, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.alpha = minOf(1f, t * 5f)
            pose.turn = 19f * k * sin(t * 13f) * (1 - t) * (1 - t); pose.size(.65f + .35f * over(t, 2f))
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.alpha = 1 - t; pose.size(1 - .5f * t * t) }
    },
    Spawn(R.string.pop_spawn, 220, 120) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) {
            pose.alpha = minOf(1f, t * 5f)
            pose.cut = 1 - out(t); pose.blur = (1 - out(t)) * 5; pose.y = .16f * k * (1 - t)
        }
        override fun going(t: Float, k: Float, pose: Pose) { pose.alpha = 1 - t; pose.cut = t * t }
    },
    /** As the keyboard in Android's source, from which Gboard comes, does it: there within a frame at 98 %, and gone in 53 ms
     * at 94 % (LatinIME, config_key_preview_*). */
    Snap(R.string.own_motion_snap, 17, 53) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) { pose.size(1 - .02f * k * (1 - out(t))) }
        override fun going(t: Float, k: Float, pose: Pose) { pose.size(1 - .06f * k * t * t) }
    },
    /** There at once and gone at once. */
    Instant(R.string.own_motion_instant, 1, 1) {
        override fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float) = Unit
        override fun going(t: Float, k: Float, pose: Pose) = Unit
    };

    /** At [t] of its coming, from 0 to 1, with strength [k], where 1 is the usual. [fromX] and [fromY] lead to the last pop-up. */
    abstract fun coming(t: Float, k: Float, pose: Pose, fromX: Float, fromY: Float)
    /** At [t] of its going. */
    abstract fun going(t: Float, k: Float, pose: Pose)

    companion object {
        private const val LAND = .34f
        private const val HIT = .5f
        private val SWELL by lazy { PathInterpolator(0.2f, 1.1f, 0.35f, 1.12f) }
        private fun mix(from: Float, to: Float, by: Float) = from + (to - from) * by
        /** Fast first, then ever slower. */
        internal fun out(t: Float) = 1 - (1 - t).pow(3)
        /** The same, but past the end and back, further with more [much]. */
        internal fun over(t: Float, much: Float) = 1 + (much + 1) * (t - 1).pow(3) + much * (t - 1).pow(2)
        /** A little the other way first. */
        private fun back(t: Float) = t * t * (2.3f * t - 1.3f)
        /** Nothing is ever turned inside out. */
        private fun least(size: Float) = maxOf(.06f, size)
    }
}
