package ly.anoma.hex.keyboard

import kotlin.math.abs

/** The current direction follows the finger, not the first direction it chose. A small diagonal overlap keeps
 * either visible ruler steady; returning to the origin cancels the mark, but never turns a drag back into a tap. */
internal class DeleteDrag {
    enum class Axis { Neutral, Side, Up }
    var axis = Axis.Neutral
        private set
    var engaged = false
        private set

    fun move(dx: Float, rise: Float, way: Int, sideStart: Float, upStart: Float, side: Boolean, up: Boolean): Axis {
        val distance = dx * way
        axis = when {
            side && distance >= sideStart && distance > abs(rise) * 1.12f -> Axis.Side
            up && rise >= upStart && rise > abs(dx) * 1.12f -> Axis.Up
            axis == Axis.Side && side && distance >= sideStart * .65f && distance >= abs(rise) * .9f -> Axis.Side
            axis == Axis.Up && up && rise >= upStart * .65f && rise >= abs(dx) * .9f -> Axis.Up
            else -> Axis.Neutral
        }
        if (axis != Axis.Neutral) engaged = true
        return axis
    }
}

/** An ephemeral, once-only release from a known anchor. It never writes during a preview. */
internal class FieldWipe(val anchor: Int, private var commit: (() -> Boolean)?) {
    fun owns(start: Int, end: Int) = start == anchor && end == anchor
    operator fun invoke(): Boolean {
        val now = commit ?: return false
        commit = null
        return now()
    }
}

/** The visible top is also the arming target. Start at the actual contact point, not at an assumed key center;
 * on a short or folded keyboard the rail never asks the finger to go farther than its visible end. */
internal data class WipeTravel(val top: Float, val distance: Float) {
    companion object {
        fun at(keyTop: Float, keyHeight: Float, density: Float, contactY: Float): WipeTravel {
            val center = keyTop + keyHeight / 2f
            val top = maxOf(4f * density, center - maxOf(72f * density, keyHeight * 1.4f)).coerceAtMost(center)
            return WipeTravel(top, maxOf(1f, keyTop + contactY - top))
        }
    }
}
