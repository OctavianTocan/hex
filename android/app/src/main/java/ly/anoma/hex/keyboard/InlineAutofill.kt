package ly.anoma.hex.keyboard

import kotlin.math.roundToInt

/** Android 11's inline autofill suggestions (Labs › Keyboard › Password manager suggestions): how
 * the strip shows what Android's autofill service sends back. The service builds the chips and fills
 * the field when one is tapped; Hex only lays them out, so it never reads a login, a code or a card.
 * Kept pure so the decisions can be tested without a view or the framework. */
internal object InlineAutofill {
    /** The most suggestions asked for: one scrolling line of small chips. */
    const val MAX = 6
    /** A chip's height and width range in dp: the strip's words are 30 dp tall and at least 56 dp
     * wide to tap, and a login's title and subtitle need no more than 240. */
    const val CHIP = 30f
    const val MIN_WIDTH = 56f
    const val MAX_WIDTH = 240f
    /** Between two chips, and at both ends of their row, in dp. */
    const val GAP = 6f

    /** Android's suggestions split by its pinned flag: [unpinned] fill the scrolling row in
     * Android's order and [pinned] the fixed row at its edge, since pinned UI may not scroll. Each
     * list keeps Android's order. */
    data class Split(val unpinned: List<Int>, val pinned: List<Int>)

    fun split(pinned: List<Boolean>): Split = Split(
        unpinned = pinned.indices.filter { !pinned[it] },
        pinned = pinned.indices.filter { pinned[it] })

    /** A chip's height in px: [CHIP] dp, never taller than the [strip] it sits in. */
    fun chipHeight(strip: Int, density: Float): Int = minOf((CHIP * density).roundToInt(), strip)

    /** A chip's minimum and maximum width in px. In a row of [room] px a login and a pinned icon show whole side by side,
     * so the service shortens a long name itself instead of the row cutting it off. An icon is no narrower than any chip. */
    fun chipWidths(density: Float, room: Int = Int.MAX_VALUE): IntRange {
        val least = (MIN_WIDTH * density).roundToInt()
        val beside = room - ((MIN_WIDTH + 3 * GAP) * density).roundToInt()
        return least..beside.coerceIn(least, (MAX_WIDTH * density).roundToInt())
    }

    /** How many of the pinned chips, [widths] wide in px, stay at the edge of [room]. With [logins] to scroll these keep
     * at least a chip's width, so a wide pinned chip never pushes them out. */
    fun fixed(widths: List<Int>, logins: Boolean, room: Int, density: Float): Int {
        val gap = (GAP * density).roundToInt()
        var left = room - if (logins) (MIN_WIDTH * density).roundToInt() else 0
        return widths.takeWhile { width -> left -= width + gap; left >= if (logins) 0 else -gap }.size
    }
}
