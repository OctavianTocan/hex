package ly.anoma.hex.keyboard

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.MetricAffectingSpan
import android.text.style.RelativeSizeSpan
import android.view.View.GONE
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import kotlin.math.roundToInt
import ly.anoma.hex.R

internal fun KeyPlaneView.honeyPage(page: KeyboardPage, keys: List<KeyCap>, n: Int) {
    val extra = keys.size % n
    val order = (1 until n step 2).toList() + (0 until n step 2).toList()
    val counts = List(n) { keys.size/n + if (order.indexOf(it) < extra) 1 else 0 }
    val grid = HoneyGrid(context,metrics.reach,counts)
    grid.setPadding(0,0,0,metrics.bottomExtra)
    keys.forEach { it.shape = KeyShape.Honey; grid.addView(it) }
    rows.removeAllViews()
    bottomRow.visibility = GONE
    rows.addView(grid, LayoutParams(LayoutParams.MATCH_PARENT,metrics.upperHeight(page)+metrics.reach+metrics.rowHeight+metrics.bottomExtra))
    honey = grid
}

/** A pad in place of the letter rows and the bottom row (Gboard's for number, phone and date fields,
 * and the number pad of its symbol page): its keys 53.3 dp tall on the letters' rows. */
internal fun KeyPlaneView.showPad(page: KeyboardPage, pad: Pad) {
    if (look.honeycomb) {
        val keys = KeyPads.rows(pad).flatten().toMutableList()
        if (pad == Pad.Symbols) keys.addAll(0,KeyPads.operators.map { PadKey.text(it,0f) })
        honeyPage(page, keys.map { padKeyView(it,page) }, if (pad == Pad.Symbols) 5 else 4)
        return
    }
    bottomRow.visibility = GONE
    val cells = KeyPads.cells(pad)
    // With the number row on, the symbol pad's three rows take the number row's height too ([bands]).
    val steps = metrics.bands(page).map { it.pitch }
    val step = steps[0]
    val padKey = maxOf(metrics.plain.key, step - metrics.px(KeyboardMetrics.PAD_ROW_GAP))
    val top = (step - padKey) / 2; val under = step - padKey - top
    val lines = KeyPads.rows(pad)
    // The symbol pad's operators stand in one column beside its first three rows.
    val block = if (pad == Pad.Symbols) PadBlock(this, cells, metrics.reach + top, under).also {
        rows.addView(it, LayoutParams(LayoutParams.MATCH_PARENT, metrics.upperHeight(page) + metrics.reach))
    } else null
    for ((index, line) in lines.withIndex()) {
        val first = index == 0; val last = index == lines.lastIndex
        // The symbol pad ends on the letters' bottom row, as Gboard's does.
        val t = if (last && pad == Pad.Symbols) metrics.insetTop else top
        val b = if (last && pad == Pad.Symbols) metrics.insetBottom else under
        val row = KeyRowLayout(context, cells, metrics.side, metrics.gap, t + (if (first) metrics.reach else 0), b + (if (last) metrics.bottomExtra else 0))
        val height = (if (last) metrics.rowHeight else steps.getOrElse(index) { step }) + (if (first) metrics.reach else 0) + (if (last) metrics.bottomExtra else 0)
        (if (block != null && !last) block.lines else rows).addView(row, LayoutParams(LayoutParams.MATCH_PARENT, height))
        for (key in line) row.add(padKeyView(key, page), key.start, key.width)
    }
}

internal fun KeyPlaneView.padKeyView(key: PadKey, page: KeyboardPage): KeyCap {
    val fill = if (key.modifier) modifier else caps.key
    val label = if (key.word != 0) context.getString(key.word) else key.label
    val k = when (key.action) {
        PadAction.Delete -> return deletePress.newDeleteKey()
        PadAction.Space -> caps.icon(R.drawable.ic_space, context.getString(R.string.keyboard_space), fill, { ime.engine.space() })
            .also { it.sound = AudioManager.FX_KEYPRESS_SPACEBAR }
        PadAction.Enter -> (page.enter.label?.let { caps.cap(it, it, fill, 17f, ime.engine::enter) }
            ?: caps.icon(actionIcon(page.enter.action), actionLabel(page.enter.action) ?: context.getString(R.string.keyboard_return),
                fill, ime.engine::enter)).also { it.sound = AudioManager.FX_KEYPRESS_RETURN; actionColors(it, page, fill) }
        else -> caps.cap(label, padDescription(key, label), fill, when { key.word != 0 -> 17f; label.length > 1 -> 21f; else -> 26f }) { act(key.action) }
    }
    // A phone digit's letters beside it, small and quiet, as Gboard's.
    key.letters?.let { letters ->
        k.label?.text = SpannableString("$label  $letters").apply {
            setSpan(RelativeSizeSpan(0.46f), label.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(caps.paints.hintInk), label.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(Centred, label.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    k.textEntry = key.action is PadAction.Text || key.action == PadAction.Space
    key.hold?.let { held ->
        k.setOnLongClickListener { ime.engine.type(held); true }
        k.longClickLabel = context.getString(R.string.keyboard_type_held, held)
    }
    touches.typesOnLift(k, preview = { null }, holds = { key.hold?.let { listOf(listOf(it)) } ?: emptyList() },
        type = { option -> if (option != null) ime.engine.type(option) else k.performClick() })
    return k
}
// What TalkBack calls a pad's switches; other keys are their own label.
private fun KeyPlaneView.padDescription(key: PadKey, label: String) = when (val action = key.action) {
    is PadAction.Go -> context.getString(if (action.pad == Pad.PhoneSymbols) R.string.keyboard_phone_symbols else R.string.keyboard_phone_keypad)
    PadAction.Letters -> context.getString(R.string.keyboard_letters)
    PadAction.SymbolsPage -> context.getString(R.string.keyboard_symbols)
    else -> label
}
/** Small letters beside a big digit sit at its middle, not on its baseline. */
private object Centred : MetricAffectingSpan() {
    private fun raise(paint: TextPaint) { paint.baselineShift -= (paint.textSize * 0.62f).roundToInt() }
    override fun updateDrawState(paint: TextPaint) = raise(paint)
    override fun updateMeasureState(paint: TextPaint) = raise(paint)
}
private fun KeyPlaneView.act(action: PadAction) = when (action) {
    is PadAction.Text -> ime.engine.type(action.text)
    is PadAction.Go -> ime.engine.pad(action.pad)
    PadAction.Letters -> ime.engine.letters()
    PadAction.SymbolsPage -> ime.engine.symbolsPage()
    PadAction.Space -> ime.engine.space()
    PadAction.Enter -> ime.engine.enter()
    PadAction.Delete -> ime.engine.delete()
}

/** The symbol pad's first three rows with its operator column laid over their first cells: one
 * pill of the modifier colour that scrolls, four operators showing, as Gboard's. */
private class PadBlock(private val plane: KeyPlaneView, private val cells: Float, private val top: Int, private val under: Int) : FrameLayout(plane.context) {
    val lines = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val column = ScrollView(context).apply {
        background = GradientDrawable().apply { cornerRadius = plane.caps.paints.corner * plane.metrics.density; setColor(plane.modifier) }
        clipToOutline = true; isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER
    }
    private val items = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    init {
        addView(lines, LayoutParams(-1, -1)); addView(column); column.addView(items)
        for (op in KeyPads.operators) {
            val k = plane.caps.cap(op, op, Color.TRANSPARENT, 21f) { plane.ime.engine.type(op) }
            plane.touches.typesOnLift(k, preview = { null }, holds = { emptyList() }, type = { k.performClick() })
            items.addView(k)
        }
    }
    private fun cell() = (measuredWidth - 2 * plane.metrics.side) / cells
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val w = ((plane.metrics.side + 1.5f * cell() - plane.metrics.gap / 2) - (plane.metrics.side + plane.metrics.gap / 2)).roundToInt()
        val h = measuredHeight - top - under
        for (i in 0 until items.childCount) items.getChildAt(i).layoutParams = LinearLayout.LayoutParams(w, h / 4)
        column.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        lines.layout(0, 0, r - l, b - t)
        val left = (plane.metrics.side + plane.metrics.gap / 2).roundToInt()
        column.layout(left, top, left + column.measuredWidth, top + column.measuredHeight)
    }
}
