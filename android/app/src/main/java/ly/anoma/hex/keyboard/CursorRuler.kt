package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock

/** Gestures › Cursor ruler: while a slide on the space bar moves the cursor, a ruler over its row shows how far. It runs under
 * a needle that stands still, as the text runs under the cursor, one line for a character. It deletes nothing and never wears
 * [DeleteTrack]'s red. */
internal class CursorRuler(private val plane: KeyPlaneView, private val key: KeyCap, private val step: Float) {
    private val density = plane.metrics.density
    private val began = SystemClock.uptimeMillis()
    private val moves = ValueAnimator.areAnimatorsEnabled()
    private val at = Rect().also { key.getDrawingRect(it); plane.offsetDescendantRectToMyCoords(key, it) }
    private val paints = plane.caps.paints
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var travel = 0f

    /** The finger is [distance] from where the slide began. */
    fun move(distance: Float) { travel = distance; plane.invalidate() }

    fun draw(canvas: Canvas) {
        val top = at.top + key.paddingTop + 0f
        val bottom = at.bottom - key.paddingBottom - 0f
        val left = plane.metrics.side + 4 * density
        val right = plane.width - left
        if (bottom <= top || right <= left || step <= 0) return
        val open = if (moves) ((SystemClock.uptimeMillis() - began) / OPEN_MS).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) } else 1f
        val middle = (left + right) / 2
        val half = maxOf((at.width() / 2f), (right - left) / 2 * open)
        box.set(maxOf(left, middle - half), top, minOf(right, middle + half), bottom)
        val round = (bottom - top) / 2
        paint.style = Paint.Style.FILL; paint.color = paints.popup
        canvas.save()
        canvas.drawRoundRect(box, round, round, paint)
        canvas.clipRect(box)
        val centre = (top + bottom) / 2
        paint.strokeWidth = 1.5f * density; paint.strokeCap = Paint.Cap.ROUND; paint.color = paints.quiet
        // The line of the place the slide began at is the longest: going back to it is going back to nothing moved.
        var mark = kotlin.math.floor((box.left - middle - travel) / step).toInt()
        while (middle + travel + mark * step <= box.right) {
            val x = middle + travel + mark * step
            val long = when { mark == 0 -> 13; mark % 5 == 0 -> 9; else -> 5 } * density
            // Fainter towards the ends, so that they don't seem to be the text's.
            paint.alpha = (255 * (1 - kotlin.math.abs(x - middle) / (right - middle)).coerceIn(0.15f, 1f)).toInt()
            canvas.drawLine(x, centre - long, x, centre + long, paint)
            mark++
        }
        canvas.restore()
        paint.color = paints.choice
        val thin = 1.5f * density
        canvas.drawRoundRect(middle - thin, top - thin, middle + thin, bottom + thin, thin, thin, paint)
        if (open < 1f) plane.postInvalidateOnAnimation()
    }

    companion object {
        private const val OPEN_MS = 160f
        const val MIN = 6
        const val MAX = 20
        const val DEFAULT = 10
        fun clamp(dp: Int) = dp.coerceIn(MIN, MAX)
    }
}
