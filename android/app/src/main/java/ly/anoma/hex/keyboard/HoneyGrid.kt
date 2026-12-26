package ly.anoma.hex.keyboard

import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup
import kotlin.math.roundToInt

/** Point-up hexagons. Each touch belongs to the nearest centre, including the triangular row overlaps. */
internal class HoneyGrid(context: Context, private val reach: Int) : ViewGroup(context) {
    companion object {
        fun lines(letters: String) = listOf(letters.take(8), letters.substring(8, 15),
            letters.substring(15, 17) + " " + letters.substring(17, 19) + " " + letters.substring(19, 21),
            "^" + letters.substring(21) + "<")
    }
    private var pitch = 0f
    private val targets = mutableMapOf<Int, KeyCap>()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        pitch = minOf(w / 8f, (h - reach) / 3.753f).coerceAtLeast(1f)
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val pad = (pitch * .035f).roundToInt()
            v.setPadding(pad, pad, pad, pad)
            v.measure(MeasureSpec.makeMeasureSpec(pitch.roundToInt(), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec((pitch * 1.1547f).roundToInt(), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var index = 0
        for (row in 0..3) {
            val count = 8 - row % 2
            for (col in 0 until count) {
                val v = getChildAt(index++)
                val x = ((width - v.measuredWidth) / 2f + pitch * (col - (count - 1) / 2f)).roundToInt()
                val y = ((height + reach - v.measuredHeight) / 2f + pitch * .8660254f * (row - 1.5f)).roundToInt()
                v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            }
        }
    }

    fun nearest(x: Float, y: Float) = (0 until childCount).minByOrNull {
        val key = getChildAt(it)
        val dx = x - (key.left + key.right) / 2f
        val dy = y - (key.top + key.bottom) / 2f
        dx * dx + dy * dy
    }?.let { getChildAt(it) as KeyCap }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_DOWN) targets.clear()
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            val index = e.actionIndex
            val key = nearest(e.getX(index), e.getY(index)) ?: return false
            if (key !in targets.values) targets[e.getPointerId(index)] = key
        }
        // Split a two-thumb chord into independent streams, preserving raw positions for slides and holds.
        for (i in 0 until e.pointerCount) {
            val id = e.getPointerId(i)
            val key = targets[id] ?: continue
            val event = when {
                action == MotionEvent.ACTION_CANCEL -> MotionEvent.ACTION_CANCEL
                i != e.actionIndex -> MotionEvent.ACTION_MOVE
                action == MotionEvent.ACTION_POINTER_DOWN -> MotionEvent.ACTION_DOWN
                action == MotionEvent.ACTION_POINTER_UP -> MotionEvent.ACTION_UP
                else -> action
            }
            val single = MotionEvent.obtain(e.downTime, e.eventTime, event, e.getRawX(i), e.getRawY(i), e.metaState)
            single.setLocation(e.getX(i) - key.left, e.getY(i) - key.top)
            try { key.dispatchTouchEvent(single) } finally { single.recycle() }
            if (event == MotionEvent.ACTION_UP) targets.remove(id)
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) targets.clear()
        return true
    }
}
