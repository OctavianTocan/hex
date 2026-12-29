package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.animation.PathInterpolator
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The dictation controls' outlines in every layout and with every animation: a scalloped Cancel, Show keyboard or
 * microphone, a soft square Finish with drawn-in sides, and a round Hide keys. Each is a distance from the middle by
 * angle, so any one can turn into another. */
internal enum class VoiceShape(val reach: (Double) -> Double) {
    Scallop({ .945 + .055 * cos(12 * it) }),
    Square({ .892 - .1 * cos(4 * it) + .008 * cos(8 * it) }),
    Round({ 1.0 });

    /** The outline in a square of [size], for the settings previews. */
    fun path(size: Float) = Path().also { trace(it, size / 2, size / 2, size / 2, this, this, 1f) }

    companion object {
        private const val STEPS = 180
        /** [from] on its way to [to], turning a twelfth of a circle: the scallop looks the same at both ends of it. */
        fun trace(path: Path, x: Float, y: Float, size: Float, from: VoiceShape, to: VoiceShape, share: Float) {
            path.rewind()
            val turn = if (from == to) 0.0 else if (to == Square) (share - 1) * PI / 6 else share * PI / 6
            for (i in 0 until STEPS) {
                val angle = i * 2 * PI / STEPS
                val reach = size * (from.reach(angle) * (1 - share) + to.reach(angle) * share)
                val px = x + (reach * sin(angle + turn)).toFloat()
                val py = y - (reach * cos(angle + turn)).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
        }
    }
}

/** One dictation control's face. A press spreads from the finger to the outline and fades on release, and a control that
 * changes its job morphs. With animations off, both change at once. */
internal class VoiceFace(context: Context, private var shape: VoiceShape, private var fill: Int,
                         private var depth: Float = SOFT) : Drawable() {
    private val ink = context.getColor(R.color.ink)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Path()
    private val spot = Path()
    private var oldShape = shape
    private var oldFill = fill
    private var share = 1f
    private var spread = 0f
    private var shade = 0f
    private var x = Float.NaN
    private var y = Float.NaN
    private var pressed = false
    private var morph: ValueAnimator? = null
    private var press: ValueAnimator? = null

    fun become(next: VoiceShape, colour: Int, press: Float = SOFT) {
        depth = press
        if (next == shape && colour == fill) return
        morph?.cancel()
        oldShape = shape; oldFill = fill
        shape = next; fill = colour
        morph = run(MORPH_MS) { share = it }
    }

    /** The control pressed here became this one: its shade fades on in the new shape. */
    fun afterglow() {
        press?.cancel()
        spread = 1f
        press = run(FADE_MS) { shade = 1 - it }
    }

    override fun setHotspot(x: Float, y: Float) { this.x = x; this.y = y }
    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val now = android.R.attr.state_pressed in state || android.R.attr.state_focused in state
        if (now == pressed) return false
        pressed = now
        if (now) {
            press?.cancel()
            shade = 1f; spread = 0f
            press = run(SPREAD_MS) { spread = it }
        } else {
            // A quick tap still reaches the outline while it fades.
            press?.cancel()
            val from = spread
            press = run(FADE_MS) { spread = from + (1 - from) * it; shade = 1 - it }
        }
        return true
    }

    private fun run(time: Long, step: (Float) -> Unit) = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = time; interpolator = EASE
        addUpdateListener { step(it.animatedValue as Float); invalidateSelf() }
        start()
    }

    override fun draw(canvas: Canvas) {
        val size = minOf(bounds.width(), bounds.height()) / 2f
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        VoiceShape.trace(outline, cx, cy, size, oldShape, shape, share)
        paint.color = ColorUtils.blendARGB(oldFill, fill, share)
        canvas.drawPath(outline, paint)
        if (shade <= 0f || spread <= 0f) return
        paint.color = ColorUtils.setAlphaComponent(ink, (255 * depth * shade).toInt())
        if (spread < 1f) {
            val sx = if (x.isNaN()) cx else x.coerceIn(cx - size, cx + size)
            val sy = if (y.isNaN()) cy else y.coerceIn(cy - size, cy + size)
            spot.rewind()
            spot.addCircle(sx, sy, spread * (size + hypot(sx - cx, sy - cy)), Path.Direction.CW)
            spot.op(outline, Path.Op.INTERSECT)
            canvas.drawPath(spot, paint)
        } else canvas.drawPath(outline, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** Gboard's sizes in dp: the face of a control, of the round one, and how far a control's middle is from the edge. */
        const val FACE = 38f
        const val ROUND = 33f
        const val EDGE = 34.5f
        /** How dark a press gets: Finish answers more strongly than the rest. */
        const val SOFT = .2f
        const val STRONG = .5f
        private const val SPREAD_MS = 150L
        private const val FADE_MS = 170L
        private const val MORPH_MS = 200L
        private val EASE = PathInterpolator(.2f, 0f, 0f, 1f)
    }
}
