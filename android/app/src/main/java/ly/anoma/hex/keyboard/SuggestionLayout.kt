package ly.anoma.hex.keyboard

import android.content.Context
import android.text.TextPaint
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.ceil

internal class SuggestionLayout(
    private val slotRow: LinearLayout,
    private val slotViews: List<View>,
    private val minimumWidth: Float,
    private val equalSlots: Boolean = false,
) {
    val words: List<TextView> = List(slotViews.size) { Word(slotRow.context) }
    private val measurePaint = TextPaint()

    /** How many letters [word] has in common with what was typed, from the start: without regard for capitals and accents,
     * and past an apostrophe that was left out. */
    fun begunWith(word: String, typed: String): Int {
        fun plain(c: Char) = if (c == '’') '\'' else
            java.text.Normalizer.normalize(c.lowercaseChar().toString(), java.text.Normalizer.Form.NFD).first()
        var at = 0; var next = 0; var same = 0
        while (at < word.length && next < typed.length) {
            val letter = plain(word[at])
            if (letter == plain(typed[next])) { at++; next++; same = at } else if (letter == '\'') at++ else break
        }
        return same
    }
    /** Each slot's share of the row follows its word's width, so a short word leaves the room a long
     * one needs; a word still wider than its share shrinks ([Word]) before it is ellipsized. A slot
     * never falls below a tappable width. */
    fun weigh() {
        // Equal shares, as Gboard's, while every word fits its own.
        val filled = words.filter { it.text.isNotEmpty() }
        val share = if (filled.isEmpty()) 0f else slotRow.width.toFloat() / filled.size
        val equal = equalSlots || slotRow.width == 0 || filled.all { naturalWidth(it) + it.paddingLeft + it.paddingRight <= share }
        for (i in words.indices) {
            val word = words[i]
            val params = slotViews[i].layoutParams as LinearLayout.LayoutParams
            val weight = if (word.text.isEmpty()) 0f else if (equal) 1f else maxOf(
                naturalWidth(word) + word.paddingLeft + word.paddingRight, minimumWidth)
            if (params.weight == weight) continue
            params.weight = weight; slotViews[i].layoutParams = params
        }
    }
    /** [word]'s width at the strip's own size, whatever size it shrank to for its last slot. */
    private fun naturalWidth(word: TextView): Float {
        measurePaint.set(word.paint)
        measurePaint.textSize = dpToPx(StripText.SIZE, slotRow.resources.displayMetrics)
        return measurePaint.measureText(word.text, 0, word.text.length)
    }
    /** A slot's word: [StripText.SIZE] when it fits, smaller (down to [StripText.MIN]) before the
     * strip ellipsizes it. The slot's width arrives as the measure spec, so nothing waits for layout. */
    private class Word(context: Context) : TextView(context) {
        private val measure = TextPaint()

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                val available = MeasureSpec.getSize(widthMeasureSpec) - compoundPaddingLeft - compoundPaddingRight
                measure.set(paint)
                val fitted = fitTextSize(available.toFloat(), StripText.SIZE, StripText.MIN) { sp ->
                    measure.textSize = dpToPx(sp, resources.displayMetrics)
                    ceil(measure.measureText(text, 0, text.length))
                }
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, fitted)
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}

/** [size] in dp as pixels. The strip's words are in dp, not sp: as Gboard's suggestions (Gboard 15.1, emulator),
 * they keep their size whatever the system font size, so a larger font never crowds the strip. */
private fun dpToPx(size: Float, metrics: DisplayMetrics): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, size, metrics)
