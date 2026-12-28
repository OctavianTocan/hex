package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.ColorUtils

/** Draws the way a swiping finger came, in one of the styles of [Trail]. [ink] has the usual line's own transparency. */
internal class SwipeInk(private val ink: Int, private val accent: Int, private val wide: Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val hue = floatArrayOf(0f, .78f, .95f)

    /** The points from [first] on, whose last one is under the finger. [fade] goes to 0 once it has lifted. */
    fun draw(canvas: Canvas, style: Trail, xs: FloatArray, ys: FloatArray, first: Int, count: Int, fade: Float) {
        when (style) {
            Trail.Line -> whole(canvas, xs, ys, first, count, ink, Color.alpha(ink) * fade, wide)
            Trail.Comet -> pieces(xs, ys, first, count) { i, near -> stroke(canvas, xs, ys, i, ink, 255 * near * near * fade * .8f, wide * (.15f + 1.35f * near)) }
            Trail.Neon -> {
                whole(canvas, xs, ys, first, count, accent, 34 * fade, wide * 4f)
                whole(canvas, xs, ys, first, count, accent, 62 * fade, wide * 2.3f)
                whole(canvas, xs, ys, first, count, accent, 255 * fade, wide * .95f)
                whole(canvas, xs, ys, first, count, ColorUtils.blendARGB(accent, Color.WHITE, .75f), 235 * fade, wide * .32f)
            }
            Trail.Rainbow -> {
                pieces(xs, ys, first, count) { i, near ->
                    // Each place keeps its colour while the tail shortens.
                    hue[0] = ((xs[i] + ys[i] * .6f) / wide * 3.2f).mod(360f)
                    stroke(canvas, xs, ys, i, Color.HSVToColor(hue), 255 * minOf(1f, near * 1.6f) * fade, wide * (.4f + .8f * near))
                }
            }
        }
    }
    private inline fun pieces(xs: FloatArray, ys: FloatArray, first: Int, count: Int, each: (Int, Float) -> Unit) {
        for (i in first + 1 until count) each(i, (i - first).toFloat() / (count - 1 - first))
    }
    private fun stroke(canvas: Canvas, xs: FloatArray, ys: FloatArray, i: Int, colour: Int, alpha: Float, width: Float) {
        paint.color = colour; paint.alpha = alpha.toInt().coerceIn(0, 255); paint.strokeWidth = width
        canvas.drawLine(xs[i - 1], ys[i - 1], xs[i], ys[i], paint)
    }
    private fun whole(canvas: Canvas, xs: FloatArray, ys: FloatArray, first: Int, count: Int, colour: Int, alpha: Float, width: Float) {
        path.rewind(); path.moveTo(xs[first], ys[first])
        for (i in first + 1 until count) path.lineTo(xs[i], ys[i])
        paint.color = colour; paint.alpha = alpha.toInt().coerceIn(0, 255); paint.strokeWidth = width
        canvas.drawPath(path, paint)
    }
}
