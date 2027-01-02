package ly.anoma.hex.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.own.Silhouette
import kotlin.math.roundToInt

/** Colours are constrained against the actual key surface and label, because the cue is painted over both. */
internal data class HintPalette(val edge:Int,val tint:Int,val edgeAlpha:Int,val tintAlpha:Int,val minimumEdgeAlpha:Int) {
    // The animation must never make the only visible edge unreadable during
    // a short cue. The final selected strength is exactly the same as before.
    fun edgeDuring(frame:HintFrame)=maxOf(minimumEdgeAlpha,(edgeAlpha*frame.edge).roundToInt()).coerceIn(0,255)
    companion object {
        fun make(look: HintLook, accent: Int, keyFill: Int, label: Int, keyboard: Int): HintPalette {
            val background = ColorUtils.compositeColors(keyFill, ColorUtils.setAlphaComponent(keyboard, 255))
            val ink = ColorUtils.setAlphaComponent(label, 255)
            val color = when (look.color) {
                HintColor.Accent -> ColorUtils.setAlphaComponent(accent, 255)
                HintColor.Ink -> ink
                HintColor.Warm -> if (ColorUtils.calculateLuminance(background) > .5) 0xffa43d22.toInt() else 0xffffb49a.toInt()
                HintColor.Cool -> if (ColorUtils.calculateLuminance(background) > .5) 0xff335ca8.toInt() else 0xffacc7ff.toInt()
            }
            val edge = if (ColorUtils.calculateContrast(color, background) >= 3) color else
                listOf(ink, Color.BLACK, Color.WHITE).firstOrNull { ColorUtils.calculateContrast(it, background) >= 3 } ?: ink
            val amount = look.strength.coerceIn(HintLook.STRENGTH) / 75f
            var minimum=0;var high=255
            while(minimum<high){
                val mid=(minimum+high)/2
                if(ColorUtils.calculateContrast(ColorUtils.compositeColors(ColorUtils.setAlphaComponent(edge,mid),background),background)>=3)high=mid
                else minimum=mid+1
            }
            val edgeAlpha=maxOf(minimum,(195*amount).roundToInt().coerceIn(110,255))
            val target = when (look.shape) { HintShape.Outline -> 38; HintShape.Tint -> 84; HintShape.Underline, HintShape.Corners -> 0 }
            var tintAlpha = (target * amount).roundToInt().coerceIn(0, 100)
            // Preserve a legible label, or at least its prior contrast if a custom theme was already below 4.5.
            val required = minOf(4.5, ColorUtils.calculateContrast(ink, background)) - .02
            while (tintAlpha > 0) {
                val overlay = ColorUtils.setAlphaComponent(color, tintAlpha)
                val contrast = ColorUtils.calculateContrast(ColorUtils.compositeColors(overlay, ink), ColorUtils.compositeColors(overlay, background))
                if (contrast >= required) break
                tintAlpha = (tintAlpha - 2).coerceAtLeast(0)
            }
            return HintPalette(edge,color,edgeAlpha,tintAlpha,minimum)
        }
    }
}

/** The actual keyboard and the settings sample use this same, allocation-light drawing code. */
internal class NextKeyRenderer {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val contour = Path()
    private val segments = Path()
    private val measure = PathMeasure()
    private val edgeRect = RectF()
    private data class Colors(val look: HintLook, val accent: Int, val key: Int, val ink: Int, val keyboard: Int)
    private var colors: Colors? = null
    private var cached: HintPalette? = null

    fun draw(canvas: Canvas, bounds: RectF, density: Float, silhouette: Silhouette, detail: Int, corner: Float,
             look: HintLook, frame: HintFrame, accent: Int, keyFill: Int, ink: Int, keyboard: Int):Int {
        if (bounds.width() <= 0f || bounds.height() <= 0f) return 0
        val prior = colors
        val palette = if (prior != null && prior.look == look && prior.accent == accent && prior.key == keyFill && prior.ink == ink && prior.keyboard == keyboard) cached!! else
            HintPalette.make(look, accent, keyFill, ink, keyboard).also { cached = it; colors = Colors(look, accent, keyFill, ink, keyboard) }
        val out = minOf(frame.outsetDp * density, minOf(bounds.width(), bounds.height()) * .08f)
        edgeRect.set(bounds.left - out, bounds.top - out, bounds.right + out, bounds.bottom + out)
        silhouette.trace(contour, edgeRect.left, edgeRect.top, edgeRect.width(), edgeRect.height(), corner, detail)
        val edgeAlpha=palette.edgeDuring(frame)
        stroke.color=ColorUtils.setAlphaComponent(palette.edge,edgeAlpha)
        stroke.strokeWidth = 2f * density * frame.width
        fill.color = ColorUtils.setAlphaComponent(palette.tint, (palette.tintAlpha * frame.tint).roundToInt().coerceIn(0, 255))
        canvas.save()
        if (frame.reveal < 1f) canvas.clipRect(edgeRect.left - stroke.strokeWidth, edgeRect.top - stroke.strokeWidth,
            edgeRect.left + edgeRect.width() * frame.reveal, edgeRect.bottom + stroke.strokeWidth)
        when (look.shape) {
            HintShape.Outline -> { canvas.drawPath(contour, fill); canvas.drawPath(contour, stroke) }
            HintShape.Tint -> {
                canvas.drawPath(contour, fill)
                stroke.strokeWidth = 1.15f * density * frame.width
                canvas.drawPath(contour, stroke)
                underline(canvas, bounds, density, stroke.color)
            }
            HintShape.Underline -> underline(canvas, bounds, density, stroke.color)
            HintShape.Corners -> {
                measure.setPath(contour, true); segments.rewind(); val length = measure.length
                for (i in 0 until 4) {
                    val start = length * i / 4f
                    measure.getSegment(start, start + length * .13f, segments, true)
                }
                canvas.drawPath(segments, stroke)
            }
        }
        canvas.restore()
        return edgeAlpha
    }

    private fun underline(canvas: Canvas, bounds: RectF, density: Float, color: Int) {
        val half = minOf(10f * density, bounds.width() * .28f)
        stroke.color = color; stroke.strokeWidth = 3f * density
        val y = bounds.bottom - minOf(4f * density, bounds.height() * .12f)
        canvas.drawLine(bounds.centerX() - half, y, bounds.centerX() + half, y, stroke)
    }
}
