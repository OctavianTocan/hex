package ly.anoma.hex.keyboard

import android.content.res.Configuration
import kotlin.math.roundToInt

/** Pixel measurements shared by drawing, hit testing and the emoji panel. */
internal class PlaneMetrics(resources: android.content.res.Resources, size: KeySize, numberRow: Boolean) {
    val density = resources.displayMetrics.density
    fun dp(value: Int) = (value * density).roundToInt()
    fun px(value: Float) = (value * density).roundToInt()
    val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Gboard's rows for this screen ([KeyRows]) at Settings › Keyboard › Height. Each key's touch target is its row's
    // full height (KeyRowLayout), so the targets, and the keycap centres the typing model and swipe read
    // (geometry()), follow the rows.
    val rowSize = size.rows
    // The bottom row's own, which the number row makes taller.
    private val bottomSize: RowSize = if (numberRow && !landscape) KeyRows.bottom(rowSize) else rowSize
    val rowHeight = px(bottomSize.pitch)
    private val keyHeight = px(bottomSize.key)
    val insetTop = (rowHeight - keyHeight) / 2
    val insetBottom = rowHeight - keyHeight - insetTop
    /** One row above the bottom row, in px: its step and its keycaps', and where the keycaps sit in it. */
    class Band(val pitch: Int, val key: Int) {
        val top = (pitch - key) / 2
        val under = pitch - key - top
    }
    val plain = Band(px(rowSize.pitch), px(rowSize.key))
    // Labs › Keyboard › Number row: Gboard's sizes for it and for the letter rows under it ([KeyRows.withNumberRow]).
    private val numberRows = KeyRows.withNumberRow(rowSize, landscape)
    val digitBand = Band(px(numberRows.digits.pitch), px(numberRows.digits.key))
    val letterBand = Band(px(numberRows.letters.pitch), px(numberRows.letters.key))
    /** Whether the number row's height is above this page's keys: on the letters, and on ?123, =< and the symbol
     * pad, which have no number row (their first row is the digits) and, as Gboard's, stretch their three rows over
     * the same height, so switching pages never resizes the keyboard. A number or phone field's pad has its own. */
    private fun numberBand(page: KeyboardPage?) = page != null && page.numberRow && (page.pad == null || page.pad == Pad.Symbols)
    /** The rows above the bottom row on [page], top first. */
    fun bands(page: KeyboardPage?): List<Band> = when {
        !numberBand(page) -> List(3) { plain }
        page!!.digits != null -> List(3) { letterBand }
        else -> {
            // ?123, =< and the symbol pad: the number row's and the three letter rows' height over three rows.
            val total = digitBand.pitch + 3 * letterBand.pitch
            List(3) { i -> val p = total / 3 + if (i < total % 3) 1 else 0; Band(p, p - (letterBand.pitch - letterBand.key)) }
        }
    }
    /** The keys above the bottom row on [page], the number row included. */
    fun upperHeight(page: KeyboardPage?) = bands(page).sumOf { it.pitch } + if (page?.digits != null) digitBand.pitch else 0
    val bottomExtra = px(if (landscape) KeyboardMetrics.BOTTOM_LANDSCAPE else KeyboardMetrics.BOTTOM)
    val reach = if (landscape) 0 else px(KeyboardMetrics.ROW1_REACH)
    val side = KeyboardMetrics.SIDE * density
    val gap = KeyboardMetrics.GAP * density
}
