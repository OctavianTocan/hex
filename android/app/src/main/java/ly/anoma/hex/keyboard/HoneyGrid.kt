package ly.anoma.hex.keyboard

import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup
import kotlin.math.roundToInt

/** Point-up hexagons. Each touch belongs to the nearest centre, including the triangular row overlaps. */
internal class HoneyGrid(context: Context, private val reach: Int, private val counts: List<Int>? = null) : ViewGroup(context) {
    companion object {
        fun supports(letters: String) = letters.length == 26 && letters.all(Char::isLetter) && letters.toSet().size == 26
        private const val base = "qwertyuiopasdfghjklzxcvbnm"
        fun lines(letters: String) = listOf("wetyio","qargulp","^. fh ?<","zsdnmjk","xcvb#↵").map { line ->
            line.map { c -> base.indexOf(c).let { if (it < 0) c else letters[it] } }.joinToString("")
        }
        // Side actions occupy the two half columns beside the central six cells.
        fun center(row: Int, col: Int) = when {
            row == 2 && col == 0 -> .25f
            row == 2 && col == 7 -> 6.75f
            row == 2 -> col.toFloat()
            else -> col + if (row % 2 == 0) 1f else .5f
        }
        fun span(row: Int, col: Int) = if (row == 2 && (col == 0 || col == 7)) .5f else 1f
    }
    // Row parity owns the stagger. Centering equal-length rows independently
    // puts their tips on top of each other whenever a shorter row follows.
    private val even = counts?.filterIndexed { i,_ -> i % 2 == 0 }?.maxOrNull() ?: 0
    private val odd = counts?.filterIndexed { i,_ -> i % 2 != 0 }?.maxOrNull() ?: 0
    private val columns = if (counts == null) 7f else maxOf(even,odd) + if (even == odd) .5f else 0f
    private var pitch = 0f
    private var cellHeight = 0f
    private val targets = mutableMapOf<Int, KeyCap>()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        pitch = w / columns
        cellHeight = (h - reach - paddingBottom).coerceAtLeast(1) / (1 + .75f*((counts?.size ?: 5)-1))
        cells { key, row, col ->
            val pad = (minOf(pitch, cellHeight) * .026f).roundToInt().coerceAtLeast(1)
            val vertical = if (counts == null && span(row,col) < 1f) (cellHeight*.25f).roundToInt() else pad
            key.setPadding(pad, vertical, pad, vertical)
            key.measure(MeasureSpec.makeMeasureSpec((pitch * if (counts == null) span(row,col) else 1f).roundToInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellHeight.roundToInt(), MeasureSpec.EXACTLY))
        }
    }

    private inline fun cells(place: (android.view.View, Int, Int) -> Unit) {
        var index = 0
        for (row in 0 until (counts?.size ?: 5)) repeat(counts?.get(row) ?: if (row == 2) 8 else 6 + row % 2) { col ->
            place(getChildAt(index++), row, col)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        cells { key, row, col ->
            val cx = if (counts == null) center(row,col)*pitch else {
                val inset = if ((row % 2 == 0) == (even >= odd)) 0f else .5f
                pitch * (col + .5f + inset)
            }
            val x = (cx - key.measuredWidth/2f).roundToInt()
            val y = reach + (row*.75f*cellHeight).roundToInt()
            key.layout(x,y,x+key.measuredWidth,y+key.measuredHeight)
        }
    }

    fun nearest(x: Float, y: Float) = (0 until childCount).minByOrNull {
        val key = getChildAt(it)
        val dx = x - (key.left + key.right) / 2f
        val dy = y - (key.top + key.bottom) / 2f
        // Point-up hex norm follows the painted slopes even in landscape.
        val u = kotlin.math.abs(dx) / (key.width - 2*key.paddingLeft).coerceAtLeast(1)
        val v = kotlin.math.abs(dy) / (key.height - 2*key.paddingTop).coerceAtLeast(1)
        maxOf(u, v + u / 2)
    }?.let { getChildAt(it) as KeyCap }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_DOWN) targets.clear()
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            val index = e.actionIndex
            val key = nearest(e.getX(index), e.getY(index)) ?: return false
            targets[e.getPointerId(index)] = key
        }
        // Keep all fingers on a given cap together. The lift handler relies on pointer IDs for double letters.
        val changed = e.actionIndex
        val changedId = e.getPointerId(changed)
        for (key in targets.values.distinct()) {
            val indices = (0 until e.pointerCount).filter { targets[e.getPointerId(it)] === key }
            if (indices.isEmpty()) continue
            val index = indices.indexOf(changed)
            val event = when {
                action == MotionEvent.ACTION_CANCEL -> MotionEvent.ACTION_CANCEL
                index < 0 -> MotionEvent.ACTION_MOVE
                action == MotionEvent.ACTION_POINTER_DOWN && indices.size == 1 -> MotionEvent.ACTION_DOWN
                action == MotionEvent.ACTION_POINTER_UP && indices.size == 1 -> MotionEvent.ACTION_UP
                action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP ->
                    action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                else -> action
            }
            val first = indices.first()
            val local = if (indices.size == 1 && e.pointerCount == 1) MotionEvent.obtain(e) else {
                val props = Array(indices.size) { i -> MotionEvent.PointerProperties().also { e.getPointerProperties(indices[i], it) } }
                val coords = Array(indices.size) { i ->
                    MotionEvent.PointerCoords().also {
                        e.getPointerCoords(indices[i], it)
                        it.x = e.getRawX(indices[i]); it.y = e.getRawY(indices[i])
                    }
                }
                MotionEvent.obtain(e.downTime, e.eventTime, event, indices.size, props, coords, e.metaState, e.buttonState,
                    e.xPrecision, e.yPrecision, e.deviceId, e.edgeFlags, e.source, e.flags)
            }
            local.setLocation(e.getX(first) - key.left, e.getY(first) - key.top)
            try { key.dispatchTouchEvent(local) } finally { local.recycle() }
        }
        if (action == MotionEvent.ACTION_POINTER_UP) targets.remove(changedId)
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) targets.clear()
        return true
    }
}
