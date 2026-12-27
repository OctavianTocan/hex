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

    fun style(text: String, speech: Boolean, opacity: Int, ink: Int?): SpannableString {
        val result = SpannableString(text)
        if (!speech) {
            if (text.isNotEmpty()) result.setSpan(ForegroundColorSpan(predictionColor(opacity, ink)),
                0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return result
        }
        val base = (ink ?: 0xff808080.toInt()) and 0xffffff
        fun tint(start: Int, end: Int, weight: Int) {
            if (start >= end) return
            val alpha = (255 * weight.coerceIn(30, 94) + 50) / 100
            result.setSpan(ForegroundColorSpan((alpha shl 24) or base), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        // Three bounded runs, even for long drafts. Keep the newly changing
        // spoken words lighter than the part the speaker has already read.
        val last = text.lastIndexOf(' ').coerceAtLeast(0)
        val previous = if (last > 0) text.lastIndexOf(' ', last - 1).coerceAtLeast(0) else 0
        tint(0, previous, opacity + 18)
        tint(previous, last, opacity + 7)
        tint(last, text.length, opacity)
        return result
    }

    fun usable(ink: Int) = ink.takeIf { Color.alpha(it) >= 128 }
}
