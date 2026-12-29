package ly.anoma.hex.keyboard

import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

/** One row of keys on a grid of cells. Each key's keycap spans its cells less half the gap on each
 * side; its touch target runs to the middle of the gaps around it, and the first and last keys'
 * reach the row's ends, so every point of the row types a key. A key's padding is its keycap's
 * place inside its target. Keys are read left to right by where they start, and a gone key takes no
 * room, so [place] can move a key in place without taking it out of the row (a finger already on
 * another key keeps its press). */
internal class KeyRowLayout(context: Context, cells: Float, private val side: Float,
                            private val gap: Float, private val insetTop: Int, private val insetBottom: Int) : ViewGroup(context) {
    /** The cells across the row: more than its keys' while Labs › Keyboard › Split keyboard when unfolded splits it. */
    var cells: Float = cells
        set(value) { if (field != value) { field = value; requestLayout() } }
    private class Span(val start: Float, val width: Float) : LayoutParams(MATCH_PARENT, MATCH_PARENT)

    fun add(view: View, start: Float, width: Float) = addView(view, Span(start, width))
    val vertical = mutableMapOf<View, Pair<Float,Float>>()

    /** Moves [view], already in the row, to [start] and [width] cells. */
    fun place(view: View, start: Float, width: Float) {
        val span = view.layoutParams as Span
        if (span.start != start || span.width != width) view.layoutParams = Span(start, width)
    }

    private fun span(v: View) = v.layoutParams as Span
    private fun shown(): List<View> {
        val out = ArrayList<View>(childCount)
        for (i in 0 until childCount) getChildAt(i).takeIf { it.visibility != GONE }?.let(out::add)
        out.sortBy { span(it).start }
        return out
    }
    private fun bounds(width: Int): List<KeyBounds> {
        val cell = (width - 2 * side) / cells
        val keys = shown()
        val caps = keys.map { key ->
            val span = span(key)
            val left = (side + span.start * cell + gap / 2).roundToInt()
            val right = (side + (span.start + span.width) * cell - gap / 2).roundToInt()
            KeyBounds(key, left, right)
        }
        var edge = 0
        for ((i, cap) in caps.withIndex()) {
            cap.left = edge
            edge = if (i == caps.lastIndex) width else (cap.capRight + caps[i + 1].capLeft) / 2
            cap.right = edge
        }
        return caps
    }

    private class KeyBounds(val key: View, val capLeft: Int, val capRight: Int) {
        var left = 0
        var right = 0
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        for (box in bounds(width)) {
            val child = box.key
            val left = box.left
            val right = box.right
            val fit = vertical[child]
            val top = fit?.let { (height*it.first).roundToInt() } ?: insetTop
            val bottom = fit?.let { (height*it.second).roundToInt() } ?: insetBottom
            child.setPadding(box.capLeft - left, top, right - box.capRight, bottom)
            child.measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (box in bounds(r - l)) box.key.layout(box.left, 0, box.right, b - t)
    }
}
