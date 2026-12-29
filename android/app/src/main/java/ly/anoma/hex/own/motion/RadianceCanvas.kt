package ly.anoma.hex.own

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.own.RadianceScene.Companion.smooth
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/** Android 12 and software canvases. Filter the soft light at low resolution, keep dots sharp. */
internal class RadianceCanvas : RadiancePainter {
    private val image = Bitmap.createBitmap(192, 32, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(image.width * image.height)
    private val focus = FloatArray(image.width)
    private val bounds = RectF()
    private val outline = Path()
    private val brush = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun paint(canvas: Canvas, width: Float, height: Float, dp: Float, tint: Int,
                       light: FloatArray, radius: Float, rainbow: Float, center: Float, spot: Float, corner: Float) {
        for (i in 0 until image.width) {
            val x = (i + .5f) / image.width
            val u = x * 5
            val k = u.toInt()
            val h = light[k] + (light[k + 1] - light[k]) * smooth(u - k)
            val edge = smooth((radius - abs(x - center)) / .18f)
            val offset = x - spot
            focus[i] = exp(-12f * offset * offset)
            val s = (x - center) / maxOf(.4f, radius * 1.65f) + .5f
            val blue = 0xff3382ff.toInt()
            var rgb = ColorUtils.blendARGB(blue, 0xffff4f4a.toInt(), smooth((s - .13f) / .25f))
            rgb = ColorUtils.blendARGB(rgb, 0xffffe014.toInt(), smooth((s - .38f) / .12f))
            rgb = ColorUtils.blendARGB(rgb, 0xff21c96e.toInt(), smooth((s - .5f) / .16f))
            rgb = ColorUtils.blendARGB(rgb, blue, smooth((s - .66f) / .18f))
            val color = ColorUtils.blendARGB(tint, rgb, rainbow * (.55f + .45f * focus[i]))
            for (j in 0 until image.height) {
                val y = 1f - (j + .5f) / image.height
                val z = y / h
                val qx = abs(x - .5f) * width - .5f * width + corner
                val qy = corner - y * height
                val inside = corner - hypot(maxOf(qx, 0f), maxOf(qy, 0f)) - minOf(maxOf(qx, qy), 0f)
                val n = inside.coerceAtLeast(0f) / (5f * dp)
                val rim = exp(-n * n) * (1f - smooth((y - .2f) / .8f))
                val body = exp(-3.1f * z * z)
                val alpha = (245f * edge * (1f - (1f - body) * (1f - .9f * rim))).toInt()
                pixels[j * image.width + i] = ColorUtils.setAlphaComponent(color, alpha)
            }
        }
        image.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        bounds.set(0f, 0f, width, height)
        brush.color = Color.WHITE
        // Extend the round rectangle above the canvas so only its lower corners clip the light.
        outline.rewind()
        outline.addRoundRect(0f, -2f * corner, width, height, corner, corner, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(outline)
        canvas.drawBitmap(image, null, bounds, brush)
        var row = 0
        while ((row + .5f) * 2.3f * dp < height) {
            val y = height - (row + .5f) * 2.3f * dp
            val offset = (y / height * image.height).toInt().coerceAtMost(image.height - 1) * image.width
            var x = if (row % 2 == 0) 2.3f * dp else 0f
            while (x < width) {
                val col = (x / width * image.width).toInt().coerceAtMost(image.width - 1)
                val alpha = Color.alpha(pixels[offset + col])
                if (alpha > 8) {
                    brush.alpha = (alpha * (.12f + .86f * focus[col])).toInt()
                    canvas.drawCircle(x, y, (.23f + .86f * focus[col]) * dp, brush)
                }
                x += 4.6f * dp
            }
            row++
        }
        canvas.restoreToCount(save)
    }
}
