package ly.anoma.hex.own

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.widget.LinearLayout

/** What comes back when a dictation is over is uncovered where its light has just left, point by point, so that one goes over
 * into the other. Nothing waits for the light's last frame. */
internal class Unveil(private val redraw: () -> Unit) {
    private var scene: Scene? = null
    private var sweep = 0f
    private var cancelled = false
    private var from = 0f
    private var to = 0f
    /** Something is still covered. */
    val active get() = scene != null
    private val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val colors = IntArray(STOPS + 1)

    /** The light stands from [from] to [to], measured from where the row's own left is. Without them it is as wide as the row. */
    fun across(from: Float = 0f, to: Float = 0f) { this.from = from; this.to = to }
    fun follow(scene: Scene, sweep: Float, cancelled: Boolean) { this.scene = scene; this.sweep = sweep; this.cancelled = cancelled; redraw() }
    fun done() { if (scene != null) { scene = null; redraw() } }

    /** Draws [body] as far as it is uncovered. The first [keep] pixels are there at once. The row begins at [left]. */
    fun draw(canvas: Canvas, width: Float, height: Float, keep: Float = 0f, left: Float = 0f, body: () -> Unit) {
        val scene = scene ?: return body()
        if (width <= 0f) return
        if (keep > 0f) { val at = canvas.save(); canvas.clipRect(0f, 0f, keep, height); body(); canvas.restoreToCount(at) }
        val saved = canvas.saveLayer(keep, 0f, width, height, null)
        body()
        for (i in colors.indices) {
            val at = i / STOPS.toFloat()
            // What is beside the light comes with the end next to it.
            val x = if (to > from) ((left + at * width - from) / (to - from)).coerceIn(0f, 1f) else at
            colors[i] = (255 * scene.uncovered(x, sweep, cancelled)).toInt() shl 24
        }
        paint.shader = LinearGradient(0f, 0f, width, 0f, colors, null, Shader.TileMode.CLAMP)
        canvas.drawRect(keep, 0f, width, height, paint)
        canvas.restoreToCount(saved)
    }
    private companion object { const val STOPS = 24 }
}

/** A row that a dictation's light uncovers. */
internal class UnveilRow(context: Context) : LinearLayout(context) {
    val veil = Unveil(::invalidate)
    /** How much of its start is there at once. */
    var keep: () -> Int = { 0 }
    override fun dispatchDraw(canvas: Canvas) = veil.draw(canvas, width.toFloat(), height.toFloat(), keep().toFloat(), left.toFloat()) { super.dispatchDraw(canvas) }
}
