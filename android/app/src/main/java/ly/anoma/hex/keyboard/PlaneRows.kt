package ly.anoma.hex.keyboard

import android.content.res.ColorStateList
import android.view.MotionEvent
import android.view.View
import android.view.View.GONE
import android.view.View.VISIBLE
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import androidx.core.view.children
import kotlin.math.roundToInt
import ly.anoma.hex.R
import ly.anoma.hex.own.ThumbFit
import ly.anoma.hex.typing.KeyPoint

/** Construct letter/symbol rows only after the view has selected and frozen the page layout. */
internal fun KeyPlaneView.buildRows(page: KeyboardPage, personal: ThumbFit?, letterSymbols: Boolean, splitWidth: Int?) {
    bottomRow.visibility = VISIBLE
    val lines = page.lines
    val columns = KeyboardMetrics.columns(lines).toFloat()
    splitColumns = columns
    if (splitWidth != null) splitTotal = SplitKeys.total(splitWidth.toFloat(), columns)
    layBottom(page)
    val symbols = page.symbols
    val currency = page.currency
    val letterHolds = !symbols && letterSymbols
    // Labs › Keyboard › SwiftKey layout: SwiftKey's held symbols, whether or not Symbols on letter keys is on.
    val swift = !symbols && page.swiftKey
    val sideWidth = KeyboardMetrics.sideWidth(page, lines)
    // Labs › Keyboard › Number row: the digits above the letters, in a row of their own.
    page.digits?.let { addDigitRow(it, columns) }
    val standard = metrics.bands(page)
    val bands = if (personal == null) standard else {
        val heights = personal.heights()
        val total = standard.sumOf { it.pitch }
        var remaining = total
        standard.mapIndexed { i,b ->
            val h = if (i == 2) remaining else (total*heights[i]/3).roundToInt()
            remaining -= h
            PlaneMetrics.Band(h,h-(b.pitch-b.key))
        }
    }
    val swapped = personal?.data?.optBoolean("swap") == true
    val flick = personal?.mode == 1 || personal?.mode == 2
    for ((index, line) in lines.withIndex()) {
        val band = bands[index]
        val top = if (index == 0 && page.digits == null) metrics.reach else 0
        val row = KeyRowLayout(context, splitTotal ?: columns, metrics.side, metrics.gap*(personal?.gap ?: 100)/100, band.top + top, band.under)
        rows.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, band.pitch + top))
        if (flick) {
            flickRow(row,index,requireNotNull(personal),swapped)
            continue
        }
        val explicitKana = index==1&&!symbols&&page.letterLayout=="ja"&&ime.engine.explicitKanaAvailable
        val conversion = explicitKana || index == 1 && personal != null && (personal.mode == 3 || literalABC)
        val margin = when {
            index == 2 -> sideWidth
            conversion -> KeyboardMetrics.KANA_CONVERSION
            else -> personal?.margin(index) ?: 0f
        }
        val edges = personal?.edges(index,margin,if (conversion) columns else columns-margin)
        val spans = ArrayList<SplitKeys.Span>()
        // Rows 1 and 2 centre their letters; row 3's share what shift and delete leave.
        var at = if(explicitKana)margin else if (index < 2) (columns - line.length) / 2f else 0f
        val width = if(explicitKana)(columns-margin)/line.length else if (index < 2) 1f else (columns - 2 * sideWidth) / line.length
        if (index == 2) {
            // Gboard labels the page switch =< going out and ?123 coming back.
            // SwiftKey layout's are {&= and 123.
            val switch = if (symbols) caps.cap(if (page.more && ExpandedArabic.applies(page.letterLayout) && !page.swiftKey) page.digitSet.take(3) else context.getString(when {
                    page.swiftKey -> if (page.more) R.string.keyboard_page_numbers else R.string.keyboard_page_swiftkey_symbols
                    page.more && page.arabic -> R.string.keyboard_numbers_label_arabic
                    page.more -> R.string.keyboard_numbers_label
                    else -> R.string.keyboard_page_symbols
                }),
                context.getString(R.string.keyboard_more_symbols), modifier, 15f, ime.engine::moreSymbols).also { key ->
                key.textEntry = false
                touches.typesOnLift(key, preview = { null }, holds = { emptyList() }, type = { key.performClick() })
            }
            else caps.icon(shiftIconFor(page), shiftDescription(page), modifier, { ime.engine.shiftDown(); ime.engine.shiftUp() }).also { key ->
                key.textEntry = false
                shiftIcon = key.face.getChildAt(0) as ImageView
                // Shift acts as it goes down and again as it lifts: a chord types capitals, and a slide
                // onto a letter types its capital (Gboard), then shift goes off.
                key.setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { roll.down(v); v.isPressed = true; touches.endSlide(); ime.engine.shiftDown() }
                        MotionEvent.ACTION_MOVE -> if (v.isPressed) touches.slideOver(v, e)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            roll.up(v)
                            val onto = touches.slidOnto; touches.endSlide()
                            if (onto != null && e.actionMasked == MotionEvent.ACTION_UP) touches.typeSlid(onto, e)
                            if (v.isPressed) { v.isPressed = false; ime.engine.shiftUp() }
                        }
                    }
                    true
                }
            }
            place(row, columns, if (swapped) columns-sideWidth else 0f, sideWidth, spans, twin = false) { switch }; at = sideWidth
        }
        for ((position, c) in line.withIndex()) {
            val start = edges?.get(position) ?: at
            val span = if (edges == null) width else edges[position + 1] - start
            place(row, columns, start, span, spans) {
                var touch: KeyPoint? = null
                // The letter as it was when the finger went down, so shift lifting mid-press can't change it.
                var downText: String? = null
                var literal: String? = null
                var connection: Any? = null
                var caret = -1
                var inputSession = -1L
                fun sameField() = connection === ime.currentInputConnection && inputSession == ime.engine.honeySession
                val tab = c == KeyboardLetters.TAB
                val click = {
                    val g = if (symbols) null else geometry()
                    val p = touch ?: g?.centres?.get(c)
                    if (touch == null || sameField()) {
                        val hit = literal ?: cased(c)
                        val text = if (touches.slidTap || caret != ime.engine.selectionStart ||
                            downText != hit && !ime.engine.predictiveTapAllowed) hit else downText ?: hit
                        typeFromKey(text, g, p, aimed = touch != null && !touches.slidTap && text == hit)
                    }
                }
                // SwiftKey layout's {&= page has a Tab key, which types a tab.
                val k = if (tab) caps.cap(context.getString(R.string.keyboard_tab_label), context.getString(R.string.keyboard_tab), modifier, 15f, click)
                    else caps.cap(ExpandedIndic.display(cased(c)), ExpandedIndic.display(cased(c)), click = click)
                if (tab) k.textEntry = false
                if (edges != null) {
                    row.vertical[k] = personal.vertical(c)
                    if (personal.hidden) k.label?.alpha = 0f
                }
                // A key on both halves of a split row is one letter: the typing model reads the left one.
                if (!symbols) { letters.putIfAbsent(c, k); caseKeys.add(c to k) }
                val digit = if (symbols) null else page.hint(index, position)
                // Gboard's top-row set is only a fallback for a row-1 letter with no home- or bottom-row
                // symbol of its own (AZERTY a and z keep @ and *); rows 2 and 3 always keep Gboard's,
                // wherever a layout draws their letters. A local currency takes $'s place on d.
                val symbol = page.symbolHint(c, index, letterHolds)
                k.hint(if (personal?.hidden == true) null else digit?.toString() ?: symbol?.toString() ?: ExpandedArabic.halfSpaceHint(page.letterLayout,c)?.toString())
                fun holds() = if (symbols) LetterFeedback.symbolHolds(c, currency)
                    else LetterFeedback.holds(cased(c).single(), page.letterLayout, digit, letterHolds,
                        topRow = index == 0, currency = currency, swiftKey = swift)
                fun heldRows():List<List<String>> {
                    val flat=holds()
                    if(!symbols&&page.letterLayout=="vi"){
                        val variants=VietnameseTelex.holdRows(cased(c).single())
                        if(variants.isNotEmpty())return listOf(flat.take(flat.size-variants.sumOf{it.size})+variants.first())+variants.drop(1)
                    }
                    return listOf(flat)
                }
                if (holds().isNotEmpty()) {
                    k.setOnLongClickListener { host.openAccents(holds(), it); true }
                    k.longClickLabel = context.getString(if(ExpandedArabic.halfSpaceHint(page.letterLayout,c)!=null)R.string.keyboard_half_space_options else R.string.keyboard_more_characters)
                }
                slides[k] = { p ->
                    val g = if (symbols) null else geometry()
                    typeFromKey(cased(c), g, p, aimed = false)
                }
                touches.typesOnLift(k, preview = { if (tab) null else downText ?: cased(c) }, holds = ::heldRows, swipes = !symbols && c.isLetter(),
                    previewKey = {
                        // A prediction borrows the neighbor's popup anchor only.
                        // Holds and swipes still belong to the physical key.
                        val predicted = downText
                        if (predicted == literal) k else caseKeys.asSequence()
                            .filter { cased(it.first) == predicted }
                            .minByOrNull { kotlin.math.abs(it.second.left - k.left) }?.second ?: k
                    },
                    down = { e, calibrated ->
                        // Rollover has committed the previous finger. Resolve once for both
                        // popup and lift, keeping the raw point for whole-word alternatives.
                        val hit = cased(c)
                        literal = hit
                        connection = ime.currentInputConnection
                        inputSession = ime.engine.honeySession
                        caret = ime.engine.selectionStart
                        val point = KeyPoint((k.left + e.getX(e.actionIndex) - shiftPx(k)).toDouble(),
                            ((k.parent as View).top + k.top + e.getY(e.actionIndex)).toDouble())
                        touch = point
                        downText = if (!calibrated && (personal == null || personal.mode == 0) && !literalABC &&
                            honey == null && !symbols && !searching && !emojiOpen &&
                            c.isLetter() && ime.engine.predictiveTapAllowed) likelier(c,hit,point) else hit
                    },
                    type = { option ->
                        // A deliberate hold uses the physical key's alternate,
                        // even when a predicted tap would choose its neighbor.
                        if (sameField()) {
                            if (option == null) k.performClick() else {
                                val g = geometry()
                                val p = touch
                                if (g != null && p != null) ime.engine.letter(option,p.x,p.y,g,explicit = true)
                                else ime.engine.type(option)
                            }
                        }
                    },
                    done = { touch = null; downText = null; literal = null; connection = null })
                k
            }
            at += width
        }
        if (index == 2) deleteKey = deletePress.newDeleteKey().also { key ->
            place(row, columns, if (swapped) 0f else columns - sideWidth, sideWidth, spans, twin = false) { key }
        }
        if(explicitKana)place(row,columns,0f,margin,spans,twin=false){conversionKey()}
        SplitKeys.middle(spans)?.let { row.add(SplitKeys.middleView(context), it.start, it.width) }
        if (conversion&&!explicitKana) row.add(conversionKey(),0f,margin)
    }
    if (look.honeycomb) arrangeHoneycomb(page, bands.sumOf { it.pitch })
    (emojiKey.face.getChildAt(0)).visibility = if (symbols) GONE else VISIBLE
    (emojiKey.face.getChildAt(1)).visibility = if (symbols) VISIBLE else GONE
    emojiKey.contentDescription = context.getString(if (symbols) R.string.keyboard_pad else sideName)
    modeKey.label?.text = if (phoneRow(page)) "123" else context.getString(if (symbols) R.string.keyboard_letters_label else R.string.keyboard_numbers_label)
    // العربية (Labs › Keyboard › Arabic layout) labels the two pages as Apple's Arabic keyboard does.
    if (page.arabic) modeKey.label?.text = if(!symbols&&ExpandedArabic.applies(page.letterLayout))page.digitSet.take(3) else context.getString(
        if(symbols)R.string.keyboard_letters_label_arabic else R.string.keyboard_numbers_label_arabic)
    modeKey.contentDescription = context.getString(if (symbols) R.string.keyboard_letters else R.string.keyboard_numbers)
    updatePunctuation(page)
    // An app's own label, else Gboard's symbol for the editor's action.
    val label = page.enter.label
    enterKey.label?.text = label.orEmpty(); enterKey.requestLayout()
    enterIcon.setImageResource(actionIcon(page.enter.action))
    enterIcon.visibility = if (label == null) View.VISIBLE else View.GONE
    actionColors(enterKey, page)
    enterKey.contentDescription = label ?: actionLabel(page.enter.action) ?: context.getString(R.string.keyboard_return)
}

/** The number row: 1 to 0 across the letters' cells, with the ?123 page's digit keys' feedback,
 * pop-ups and held symbols. Shift neither changes them nor is changed by them. */
private fun KeyPlaneView.addDigitRow(digits: String, columns: Float) {
    val row = KeyRowLayout(context, splitTotal ?: columns, metrics.side, metrics.gap, metrics.digitBand.top + metrics.reach, metrics.digitBand.under)
    rows.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, metrics.digitBand.pitch + metrics.reach))
    val width = columns / digits.length
    val spans = ArrayList<SplitKeys.Span>()
    for ((position, c) in digits.withIndex()) place(row, columns, position * width, width, spans) {
        val text = c.toString()
        val k = caps.cap(text, text, size = KeyCaps.DIGIT) { ime.engine.type(text) }
        if (look.honeycomb && fit == null && current?.lines?.joinToString("")?.let(HoneyGrid::supports) == true) k.shape = KeyShape.Honey
        fun holds() = LetterFeedback.symbolHolds(c)
        if (holds().isNotEmpty()) {
            k.setOnLongClickListener { host.openAccents(holds(), it); true }
            k.longClickLabel = context.getString(R.string.keyboard_more_characters)
        }
        touches.typesOnLift(k, preview = { text }, holds = { listOf(holds()) },
            type = { option -> if (option != null && option != text) ime.engine.type(option) else k.performClick() })
        k
    }
    SplitKeys.middle(spans)?.let { row.add(SplitKeys.middleView(context), it.start, it.width) }
}

/** Adds the key [make] gives to [row] at [start] for [width] of the joined row's [columns] cells: once, or while
 * split ([SplitKeys]) on its half, and a key across the middle on both halves (with [twin] false, on one). */
private fun KeyPlaneView.place(row: KeyRowLayout, columns: Float, start: Float, width: Float, spans: MutableList<SplitKeys.Span>,
                  twin: Boolean = true, make: () -> View) {
    val total = splitTotal ?: run { row.add(make(), start, width); return }
    for (span in SplitKeys.spans(start, width, columns, total, twin)) {
        val key = make()
        row.add(key, span.start, span.width); spans += span
        if (span.shift != 0f) splitShifts[key] = span.shift
    }
}

internal fun KeyPlaneView.shiftIconFor(page: KeyboardPage) = caps.paints.icon(when { page.locked -> R.drawable.ic_caps_lock; page.shifted -> R.drawable.ic_shift_on; else -> R.drawable.ic_shift })
// As Gboard's: "Shift", "Shift enabled", "Caps lock enabled".
internal fun KeyPlaneView.shiftDescription(page: KeyboardPage) = context.getString(when {
    page.locked -> R.string.keyboard_caps_lock_on; page.shifted -> R.string.keyboard_shift_on; else -> R.string.keyboard_shift
})
/** Shift changed and nothing else: new labels on the same keys. */
internal fun KeyPlaneView.relabel(page: KeyboardPage) {
    for ((key, group) in groups) key.label?.text = if (page.shifted) group.uppercase() else group
    for ((c, key) in caseKeys) { val text = ExpandedIndic.display(cased(c)); key.label?.text = text; key.contentDescription = text }
    shiftIcon?.setImageResource(shiftIconFor(page))
    (shiftIcon?.parent?.parent as? View)?.contentDescription = shiftDescription(page)
}

/** Labs › Key colors: in a Send, Go, Search or Done field a theme's enter key takes its action colour under a
 * white symbol or label, as iPhone Hex's; elsewhere, and always with Automatic, it is a special key. */
internal fun KeyPlaneView.actionColors(enter: KeyCap, page: KeyboardPage, fill: Int = modifier) {
    if (!caps.paints.actions) return
    val action = caps.paints.action(page.enter.action)
    enter.fill(action ?: fill, if (action != null) caps.paints.actionPressed else caps.paints.pressed)
    val tint = if (action != null) caps.paints.actionInk else caps.paints.modifierInk
    for (v in enter.face.children) when (v) {
        is ImageView -> v.imageTintList = ColorStateList.valueOf(tint)
        is TextView -> v.setTextColor(tint)
    }
}

internal fun KeyPlaneView.actionLabel(action: Int) = when (action) {
    EditorInfo.IME_ACTION_DONE -> R.string.keyboard_action_done
    EditorInfo.IME_ACTION_GO -> R.string.keyboard_action_go
    EditorInfo.IME_ACTION_NEXT -> R.string.keyboard_action_next
    EditorInfo.IME_ACTION_PREVIOUS -> R.string.keyboard_action_previous
    EditorInfo.IME_ACTION_SEARCH -> R.string.keyboard_action_search
    EditorInfo.IME_ACTION_SEND -> R.string.keyboard_action_send
    else -> null
}?.let(context::getString)
// Gboard's symbols (Pixel 8 emulator): ✓ done, → go, →| next, |← previous, a magnifier, send, else return.
internal fun KeyPlaneView.actionIcon(action: Int) = caps.paints.icon(when (action) {
    EditorInfo.IME_ACTION_DONE -> R.drawable.ic_action_done
    EditorInfo.IME_ACTION_GO -> R.drawable.ic_action_go
    EditorInfo.IME_ACTION_NEXT -> R.drawable.ic_action_next
    EditorInfo.IME_ACTION_PREVIOUS -> R.drawable.ic_action_previous
    EditorInfo.IME_ACTION_SEARCH -> R.drawable.ic_action_search
    EditorInfo.IME_ACTION_SEND -> R.drawable.ic_action_send
    else -> R.drawable.ic_enter
})
