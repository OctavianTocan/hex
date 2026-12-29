package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Reserve the level dot’s space at stop. Finish owns the only progress glyph. */
internal class PanelStatus(context: Context) : TextView(context) {
    private val dp = resources.displayMetrics.density
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.accent)
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private var processing = false
    private var level = 0f
    private var still = false

    fun resetMotion() {
        level = 0f
        val moves = Moves.of(context)
        still = moves.liveStyle == 5
    }

    init {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        includeFontPadding = false
        setPaddingRelative((36 * dp).roundToInt(), 0, (6 * dp).roundToInt(), 0)
        setTextColor(context.getColor(R.color.ink))
        useInter(550)
        setSingleLine()
        setAutoSizeTextTypeUniformWithConfiguration(10,15,1,TypedValue.COMPLEX_UNIT_SP)
        resetMotion()
        setText(R.string.keyboard_recording)
    }

    fun processing(on: Boolean) {
        if (on == processing) return
        processing = on
        level = 0f
        setText(if (on) R.string.keyboard_transcribing else R.string.keyboard_recording)
        invalidate()
    }

    fun level(rms: Float) = amplitude(Heard.loudness(rms))

    fun amplitude(value: Float) {
        if (processing || still || !isShown || !ValueAnimator.areAnimatorsEnabled()) return
        level = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (processing) return
        val x = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - 18 * dp else 18 * dp
        val y = height / 2f
        mark.style = Paint.Style.FILL
        canvas.drawCircle(x, y, (4 + 2 * level) * dp, mark)
    }
}
