package ly.anoma.hex.own

import kotlin.math.sqrt

/**
 * Invert the user's local aiming bias only when choosing a down target. The
 * field spans physical positions, so a nearby space, digit or punctuation
 * key benefits even if that particular legend was never practiced.
 * The visible layout, swipe path and actual tap record stay in screen space.
 */
internal class ThumbReach(fit: ThumbFit, symbols: Boolean, numberRow: Boolean) {
    private val horizontal = FloatArray(50)
    private val vertical = FloatArray(50)
    val trained: Boolean

    init {
        val data = fit.data
        // Ten columns, with a possible digit row above the three text rows and Space below.
        val weight = FloatArray(50)
        for (c in thumbSamples) {
            val n = data.optInt("n$c")
            if (n <= 0) continue
            val topDigit = numberRow && c.isDigit()
            val row = when {
                topDigit -> -1
                c.isDigit() -> 0
                c in "@#&-()" -> 1
                c in "!?" -> 2
                else -> thumbRows.indexOfFirst { c in it }
            }
            val x = if (c in thumbExtras) data.optDouble("anchor$c",5.0).toFloat()
                else (10-thumbRows[row].length)/2f + thumbRows[row].indexOf(c)+.5f
            val dx = data.optDouble("x$c",0.0).toFloat()
            val dy = data.optDouble("y$c",0.0).toFloat()
            val spread = sqrt((data.optDouble("s$c",0.0) + data.optDouble("t$c",0.0) -
                dx*dx - dy*dy).coerceAtLeast(0.0)).toFloat()
            // A single stray tap should never move an entire boundary.
            val confidence = n/(n+1f)/(1f+spread*3f)
            // E and 3 share a column. A lone tap on 3 shouldn't cancel a
            // consistent offset on E, or vice versa on the symbols page.
            val relevance = if (topDigit || (c in thumbExtras) == symbols) 1f else .2f
            for (i in weight.indices) {
                val a = i%10+.5f-x
                val b = i/10-1-row
                val distance = a*a + b*b*.85f
                val w = relevance/((.45f+distance)*(.45f+distance))
                weight[i] += w
                horizontal[i] += w*confidence*dx
                vertical[i] += w*confidence*dy
            }
        }
        trained = weight.any { it > 0f }
        for (i in weight.indices) {
            horizontal[i] = (horizontal[i]/(.05f+weight[i])).coerceIn(-.29f,.29f)
            vertical[i] = (vertical[i]/(.05f+weight[i])).coerceIn(-.23f,.23f)
        }
    }

    private fun bias(values: FloatArray,x: Float,y: Float): Float {
        val u = (x-.5f).coerceIn(0f,9f)
        val v = (y+.5f).coerceIn(0f,4f)
        val col = u.toInt().coerceAtMost(8)
        val row = v.toInt().coerceAtMost(3)
        val i = row*10+col
        fun along(at: Int) = values[at]+(values[at+1]-values[at])*(u-col)
        val top = along(i)
        return top+(along(i+10)-top)*(v-row)
    }

    fun x(x: Float,y: Float) = x-bias(horizontal,x,y)
    fun y(x: Float,y: Float) = y-bias(vertical,x,y)
}
