package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.SpannableStringBuilder
import android.util.TypedValue
import android.widget.TextView
import ly.anoma.hex.R
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The same ink and geometry in Settings and in the editor popup.
 * Never add a placeholder to the text. A hint must not make a line wrap. */
internal class SpacePill(context: Context) {
    private val full = context.getString(R.string.hint_space)
    private val short = context.getString(R.string.hint_short)
    private val density = context.resources.displayMetrics.density
    private val type = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var caption = full
    var width = 0
        private set
    var height = 0
        private set
    var gap = 0
        private set

    fun fit(available: Float, lineHeight: Float, fontSize: Float, color: Int): Boolean {
        if (!available.isFinite() || !lineHeight.isFinite() || !fontSize.isFinite()) return false
        val em = minOf(fontSize, lineHeight / 1.10f)
        if (em < 11 * density) return false
        gap = (.45f * em).roundToInt()
        type.textSize = em * .79f
        type.color = color
        ring.color = color
        ring.alpha = (.40f * Color.alpha(color)).roundToInt()
        ring.strokeWidth = maxOf(1f, .055f * em)
        height = (1.10f * em).roundToInt()
        fun length(value: String) = ceil(type.measureText(value) + .89f * em).toInt()
        caption = full
        width = length(full)
        if (width + gap > available) {
            caption = short
            width = length(short)
        }
        return width + gap <= available
    }

    fun draw(canvas: Canvas, x: Float, y: Float) {
        val inset = ring.strokeWidth / 2f
        val radius = height / 2f - inset
        canvas.drawRoundRect(x + inset, y + inset, x + width - inset, y + height - inset, radius, radius, ring)
        canvas.drawText(caption, x + width / 2f, y + (height - type.ascent() - type.descent()) / 2f, type)
    }
}

/** Show the real example completion in the same paragraph as the typed prefix. */
internal class PhraseExample(context: Context) : TextView(context) {
    private val pill = SpacePill(context)
    private var hint = false
    private var tint = 0
    init {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(context.hexColor(R.color.ink))
        setLineSpacing(0f, 1.12f)
        includeFontPadding = false
        textDirection = TEXT_DIRECTION_LTR
    }

    fun update(prefix: String, suggestion: String, opacity: Int, showHint: Boolean) {
        hint = showHint && suggestion.isNotEmpty()
        tint = PreviewInk.predictionColor(opacity, currentTextColor)
        text = SpannableStringBuilder(prefix)
            .append(PreviewInk.style(suggestion, opacity, currentTextColor))
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!hint) return
        val lines = layout ?: return
        val last = lines.lineCount - 1
        val edge = lines.getLineRight(last) + compoundPaddingLeft
        val lineHeight = (lines.getLineBottom(last) - lines.getLineTop(last)).toFloat()
        if (!pill.fit(width - compoundPaddingRight - edge, lineHeight, textSize, tint)) return
        val y = totalPaddingTop + lines.getLineTop(last) + (lineHeight - pill.height) / 2f
        pill.draw(canvas, edge + pill.gap, y)
    }
}
