package ly.anoma.hex.own

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.widget.ImageView
import androidx.core.graphics.withSave

/** Fit the ink, not the transparent margins in each icon family. Never resize the tap target. */
internal class ToolbarIcon(context: Context, private val sizeDp: Int = 17) : ImageView(context) {
    private var resource = 0

    override fun setImageResource(resId: Int) {
        resource = resId
        super.setImageResource(resId)
    }

    override fun onDraw(canvas: Canvas) {
        val image = drawable ?: return
        val w = width - paddingLeft - paddingRight
        val h = height - paddingTop - paddingBottom
        if (w <= 0 || h <= 0) return
        val ink = bounds.getOrPut(resource) {
            val probe = context.getDrawable(resource)?.mutate() ?: return super.onDraw(canvas)
            val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            probe.setBounds(0, 0, 64, 64)
            probe.draw(Canvas(bmp))
            var x0 = 64; var x1 = 0; var y0 = 64; var y1 = 0
            for (y in 0..63) for (x in 0..63) if ((bmp.getPixel(x, y) ushr 24) > 40) {
                x0 = minOf(x, x0); x1 = maxOf(x + 1, x1); y0 = minOf(y, y0); y1 = maxOf(y + 1, y1)
            }
            bmp.recycle()
            if (x1 > x0 && y1 > y0) RectF(x0 / 64f, y0 / 64f, x1 / 64f, y1 / 64f) else RectF(0f, 0f, 1f, 1f)
        }
        val box = image.bounds
        if (box.isEmpty) return super.onDraw(canvas)
        val side = minOf(w.toFloat(), h.toFloat(), sizeDp * resources.displayMetrics.density)
        val scale = side / maxOf(ink.width() * box.width(), ink.height() * box.height())
        canvas.withSave {
            translate(paddingLeft + w / 2f, paddingTop + h / 2f)
            scale(scale, scale)
            translate(-box.left - ink.centerX() * box.width(), -box.top - ink.centerY() * box.height())
            image.draw(this)
        }
    }

    private companion object { val bounds = mutableMapOf<Int, RectF>() }
}
