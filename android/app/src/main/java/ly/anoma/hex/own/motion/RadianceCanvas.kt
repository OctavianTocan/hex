package ly.anoma.hex.own

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.own.RadianceScene.Companion.smooth
import kotlin.math.abs
import kotlin.math.exp

/** Android 12 and software canvases. Filter the soft light at low resolution, keep dots sharp. */
internal class RadianceCanvas : RadiancePainter {
    private val image = Bitmap.createBitmap(96, 32, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(image.width * image.height)
    private val bounds = RectF()
    private val brush = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun paint(canvas: Canvas, width: Float, height: Float, dp: Float, tint: Int,
                       light: FloatArray, spread: Float, rainbow: Float, drift: Float, sweep: Float) {
        val radius = .06f + .63f * spread
        for (i in 0 until image.width) {
            val x = (i + .5f) / image.width
            val u = x * 5
            val k = u.toInt()
            val h = light[k] + (light[k + 1] - light[k]) * smooth(u - k)
            val edge = smooth((radius - abs(x - .5f)) / .18f) * smooth((x - sweep * 1.2f + .2f) / .2f)
            val s = (x - .5f - drift - sweep * .55f) / (radius * 1.5f) + .5f
            var rgb = ColorUtils.blendARGB(0xfffc4f4a.toInt(), 0xffffd914.toInt(), smooth((s - .25f) / .22f))
            rgb = ColorUtils.blendARGB(rgb, 0xff21c96e.toInt(), smooth((s - .49f) / .18f))
            rgb = ColorUtils.blendARGB(rgb, 0xff2985ff.toInt(), smooth((s - .65f) / .2f))
            val color = ColorUtils.blendARGB(tint, rgb, rainbow)
            for (j in 0 until image.height) {
                val z = (1f - (j + .5f) / image.height) / h
                val alpha = (240f * edge * exp(-4.4f * z * z)).toInt()
                pixels[j * image.width + i] = ColorUtils.setAlphaComponent(color, alpha)
            }
        }
        image.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        bounds.set(0f, 0f, width, height)
        brush.color = Color.WHITE
        canvas.drawBitmap(image, null, bounds, brush)
        var row = 0
        while ((row + .5f) * 2.1f * dp < height) {
            val y = height - (row + .5f) * 2.1f * dp
            val offset = (y / height * image.height).toInt().coerceAtMost(image.height - 1) * image.width
            var x = if (row % 2 == 0) 1.45f * dp else 0f
            while (x < width) {
                val col = (x / width * image.width).toInt().coerceAtMost(image.width - 1)
                val alpha = Color.alpha(pixels[offset + col])
                if (alpha > 8) {
                    brush.alpha = (alpha * .54f).toInt()
                    canvas.drawCircle(x, y, .34f * dp, brush)
                }
                x += 2.9f * dp
            }
            row++
        }
    }
}
