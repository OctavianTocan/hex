package ly.anoma.hex.keyboard

import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan

/** Let the host typeset the entire string. Only the ink changes, so a fading
 * tail never changes word widths, line breaks, font fallback or cursor height. */
internal object PreviewInk {
    fun predictionColor(opacity: Int, ink: Int?): Int {
        // With no editor color, stay neutral on both light and dark surfaces.
        val weight = if (ink == null) 55 + opacity / 2 else opacity
        val alpha = (255 * weight.coerceIn(30, 100) + 50) / 100
        return (alpha shl 24) or ((ink ?: 0xff777777.toInt()) and 0xffffff)
    }

    /** All of it in the opacity that was set: a draft in several strengths never looks like the one chosen. */
    fun style(text: String, opacity: Int, ink: Int?) = SpannableString(text).apply {
        if (text.isNotEmpty()) setSpan(ForegroundColorSpan(predictionColor(opacity, ink)), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    fun usable(ink: Int) = ink.takeIf { Color.alpha(it) >= 128 }
}
