package ly.anoma.hex.keyboard

import android.content.Context
import android.text.TextPaint
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

internal class SuggestionLayout(
    private val slotRow: LinearLayout,
    private val slotViews: List<View>,
    private val minimumWidth: Float,
    private val equalSlots: Boolean = false,
    private val typography: StripTypography = StripTypography()
) {
    val words: List<TextView> = List(slotViews.size) { Word(slotRow.context,typography) }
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
        val filled=words.map{it.text.isNotEmpty()}
        val natural=words.map{if(it.text.isEmpty()||equalSlots||slotRow.width==0)0f else naturalWidth(it)+it.paddingLeft+it.paddingRight}
        val weights=StripText.weights(slotRow.width.toFloat(),natural,filled,equalSlots,minimumWidth)
        for(i in words.indices){
            val params=slotViews[i].layoutParams as LinearLayout.LayoutParams
            val weight=weights[i]
            if (params.weight == weight) continue
            params.weight = weight; slotViews[i].layoutParams = params
        }
    }
    /** [word]'s width at the strip's own size, whatever size it shrank to for its last slot. */
    private fun naturalWidth(word: TextView): Float {
        measurePaint.set(word.paint)
        measurePaint.textSize = dpToPx(typography.nominal,slotRow.resources.displayMetrics)
        measurePaint.textScaleX=1f
        return measurePaint.measureText(word.text, 0, word.text.length)
    }
    /** The slot receives real Android measure specs. Use the same policy
     * as the settings preview, with the live selected typeface and metrics. */
    private class Word(context:Context,private val typography:StripTypography):TextView(context){
        private val measure=TextPaint()
        override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
            val available=if(MeasureSpec.getMode(widthMeasureSpec)==MeasureSpec.UNSPECIFIED)Float.MAX_VALUE else
                (MeasureSpec.getSize(widthMeasureSpec)-compoundPaddingLeft-compoundPaddingRight).toFloat()
            val high=if(MeasureSpec.getMode(heightMeasureSpec)==MeasureSpec.UNSPECIFIED)0f else
                (MeasureSpec.getSize(heightMeasureSpec)-compoundPaddingTop-compoundPaddingBottom).toFloat()
            measure.set(paint);measure.textScaleX=1f
            val fitted=typography.fit(available,high,{size->
                measure.textSize=dpToPx(size,resources.displayMetrics);measure.measureText(text,0,text.length)
            },{size->
                measure.textSize=dpToPx(size,resources.displayMetrics);val m=measure.fontMetrics;m.descent-m.ascent
            })
            if(kotlin.math.abs(textSize-dpToPx(fitted.size,resources.displayMetrics))>.01f)setTextSize(TypedValue.COMPLEX_UNIT_DIP,fitted.size)
            if(kotlin.math.abs(textScaleX-fitted.scaleX)>.0001f)textScaleX=fitted.scaleX
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        }
    }
}

/** [size] in dp as pixels. The strip's words are in dp, not sp: as Gboard's suggestions (Gboard 15.1, emulator),
 * they keep their size whatever the system font size, so a larger font never crowds the strip. */
private fun dpToPx(size: Float, metrics: DisplayMetrics): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, size, metrics)
