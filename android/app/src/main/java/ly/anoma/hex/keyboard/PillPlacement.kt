package ly.anoma.hex.keyboard

import kotlin.math.roundToInt

/** Position is a fraction of *travel*, not of the entire screen. The same saved position stays inside a folded,
 * rotated or split display. Height belongs to the pill (and its optional editing row), never to this gesture. */
internal data class PillPlacement(val x: Float, val y: Float, val width: Float) {
    data class Box(val x: Int, val y: Int, val w: Int, val h: Int)
    data class Area(val x: Int, val y: Int, val w: Int, val h: Int)
    fun fit(a: Area, h: Int, min: Int): Box {
        val w = (a.w * width.coerceIn(0f, 1f)).roundToInt().coerceIn(min.coerceAtMost(a.w), a.w)
        return Box(a.x + ((a.w-w)*x.coerceIn(0f,1f)).roundToInt(), a.y + ((a.h-h)*y.coerceIn(0f,1f)).roundToInt(), w,h)
    }
    companion object {
        fun place(a: Area, h: Int, min: Int, left: Float, top: Float, width: Float): PillPlacement {
            val w = width.roundToInt().coerceIn(min.coerceAtMost(a.w), a.w)
            fun fraction(n: Float, travel: Int) = if (travel > 0) (n/travel).coerceIn(0f,1f) else .5f
            return PillPlacement(fraction(left-a.x,a.w-w),fraction(top-a.y,a.h-h),w/a.w.toFloat())
        }
    }
}
