package ly.anoma.hex.own

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

/** [ground] below a clear band [rise] high, and in that band only the two corners beside a curve: the app above seems to
 * end in round corners set into the keyboard, as over Gboard. Whatever stands first under the band, the editing toolbar or
 * the strip, gets them. [first] is that row's own colour, or null when it shows [ground]. */
internal class Shoulders(private val ground: Drawable, private val rise: Int, private val first: () -> Int? = { null }) : Drawable() {
    /** The band without its corners: what the app keeps. */
    private val app = Path()
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }

    override fun onBoundsChange(bounds: Rect) {
        // The whole height, so a gradient or a photo runs through the corners without a seam.
        ground.bounds = bounds
        val r = rise.toFloat()
        app.rewind()
        app.addRoundRect(bounds.left.toFloat(), bounds.top - 2 * r, bounds.right.toFloat(), bounds.top + r, r, r, Path.Direction.CW)
    }
    override fun draw(canvas: Canvas) {
        val area = bounds
        val edge = area.top + rise
        val band = canvas.saveLayer(area.left.toFloat(), area.top.toFloat(), area.right.toFloat(), edge.toFloat(), null)
        first()?.let(canvas::drawColor) ?: ground.draw(canvas)
        canvas.drawPath(app, clear)
        canvas.restoreToCount(band)
        val rest = canvas.save()
        canvas.clipRect(area.left, edge, area.right, area.bottom)
        ground.draw(canvas)
        canvas.restoreToCount(rest)
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** Gboard's curve, measured on a Pixel-style theme: a circle this large. */
        private const val RADIUS_DP = 32
        /** How far the corners rise over the keyboard's first row in pixels, 0 with them off. */
        fun rise(context: Context) = if (KeyLook(context).shoulders && !KeyLook(context).phoneRoundedTop) (RADIUS_DP * context.resources.displayMetrics.density).roundToInt() else 0
    }
}

/** A rounded keyboard surface rather than a curve cut into the application above it. */
internal class PhoneTop(private val ground: Drawable, private val radius: Float): Drawable() {
    private val shape = Path()
    override fun onBoundsChange(bounds: Rect) {
        ground.bounds = bounds
        shape.rewind()
        val r = radius.coerceAtMost(bounds.width()/2f).coerceAtMost(bounds.height()/2f)
        shape.addRoundRect(android.graphics.RectF(bounds),floatArrayOf(r,r,r,r,0f,0f,0f,0f),Path.Direction.CW)
    }
    override fun draw(canvas: Canvas) {
        val saved = canvas.save()
        try { canvas.clipPath(shape); ground.draw(canvas) } finally { canvas.restoreToCount(saved) }
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
