package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** The recording level dot opens into one arc. No transition owns a capture callback. */
internal class PanelStatus(context: Context, private val glyphOnly: Boolean = false) : TextView(context) {
    private val dp = resources.displayMetrics.density
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.accent)
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private var since = 0L
    private var level = 0f
    private var still = false
    private var gain = 1f

    fun resetMotion() {
        level = 0f
        val moves = Moves.of(context)
        still = moves.liveStyle == 5
        if (glyphOnly) gain = moves.sceneGain / 100f
    }

    init {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        includeFontPadding = false
        if (!glyphOnly) setPaddingRelative((36 * dp).roundToInt(), 0, (6 * dp).roundToInt(), 0)
        setTextColor(context.getColor(R.color.ink))
        useInter(550)
        setSingleLine()
        setAutoSizeTextTypeUniformWithConfiguration(10,15,1,TypedValue.COMPLEX_UNIT_SP)
        resetMotion()
        if (!glyphOnly) setText(R.string.keyboard_recording)
    }

    fun processing(on: Boolean) {
        if (on == (since != 0L)) return
        since = if (on) SystemClock.uptimeMillis() else 0L
        if (!on || glyphOnly) level = 0f
        if (!glyphOnly) setText(if (on) R.string.keyboard_transcribing else R.string.keyboard_recording)
        invalidate()
    }

    fun level(rms: Float) = amplitude((Heard.loudness(rms) * gain).coerceIn(0f, 1f))

    fun amplitude(value: Float) {
        if (since != 0L || still || !isShown || !ValueAnimator.areAnimatorsEnabled()) return
        level = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val x = if (glyphOnly) width / 2f else if (layoutDirection == LAYOUT_DIRECTION_RTL) width - 18 * dp else 18 * dp
        val y = height / 2f
        val elapsed = SystemClock.uptimeMillis() - since
        val motion = !still && ValueAnimator.areAnimatorsEnabled()
        val t = when {
            since == 0L -> 0f
            !motion -> 1f
            else -> (elapsed / 150f).coerceIn(0f,1f)
        }
        val radius = (4 + 2 * level) * dp
        if (t == 0f) {
            mark.style = Paint.Style.FILL
            canvas.drawCircle(x,y,radius,mark)
        } else {
            mark.style = Paint.Style.STROKE
            mark.strokeWidth = radius * 2 * (1 - t) + 2 * dp * t
            val r = 7 * dp * t
            val angle = if (motion) (elapsed % 850L) * 360f / 850f else 0f
            canvas.drawArc(x-r,y-r,x+r,y+r,angle-90,360-100*t,false,mark)
        }
        if (since != 0L && motion && isShown) postInvalidateOnAnimation()
    }
}
