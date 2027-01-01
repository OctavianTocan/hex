package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import ly.anoma.hex.R

/** One fixed-size glyph. Only the parent button owns clicks and accessibility. */
internal class FinishIcon(context: Context, semantic: Int = 0) : PhoneGlyphView(context, semantic) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PhoneLook.color(context,R.color.ink)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = resources.displayMetrics.density * 2f
    }
    private var since = 0L
    private var still = false

    fun processing(on: Boolean) {
        if (on == (since != 0L)) return
        since = if (on) SystemClock.uptimeMillis() else 0L
        still = on && Moves.of(context).liveStyle == 5
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (since == 0L) return super.onDraw(canvas)
        val animate = !still && ValueAnimator.areAnimatorsEnabled()
        val elapsed = SystemClock.uptimeMillis() - since
        val t = if (animate) (elapsed / 130f).coerceIn(0f, 1f) else 1f
        val x = width / 2f
        val y = height / 2f
        if (t < 1f) {
            val save = canvas.save()
            canvas.scale(1f - t, 1f - t, x, y)
            super.onDraw(canvas)
            canvas.restoreToCount(save)
        }
        val radius = minOf(x, y) * .78f
        val angle = if (animate) elapsed % 850L * 360f / 850f else 0f
        canvas.drawArc(x-radius, y-radius, x+radius, y+radius, angle-90f, 265f*t, false, stroke)
        if (animate && isShown) postInvalidateOnAnimation()
    }
}
