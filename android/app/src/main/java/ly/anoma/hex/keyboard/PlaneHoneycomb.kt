package ly.anoma.hex.keyboard

import android.media.AudioManager
import android.view.Gravity
import android.view.View.GONE
import android.view.ViewGroup
import android.widget.LinearLayout.LayoutParams
import ly.anoma.hex.R

/** Reuse the normal key bindings and move the faces to their honeycomb positions. */
internal fun KeyPlaneView.arrangeHoneycomb(page: KeyboardPage, rowPixels: Int) {
    if (page.symbols) {
        // These are fresh controls. The normal bottom row stays mounted for slide switching.
        val keys = mutableListOf<KeyCap>()
        for (i in 0 until rows.childCount) {
            val row = rows.getChildAt(i) as KeyRowLayout
            while (row.childCount > 0) {
                keys += row.getChildAt(0) as KeyCap
                row.removeViewAt(0)
            }
        }
        fun button(text: String, description: String = text, click: () -> Unit) =
            caps.cap(text, description, modifier, 16f) { click() }
        keys += button(context.getString(R.string.keyboard_letters_label)) { ime.engine.mode() }
        keys += button("1234", context.getString(R.string.keyboard_pad)) { ime.engine.pad(Pad.Symbols) }
        val marks = page.bottomMarks.ifEmpty { page.commaText + page.periodText }
        for (mark in marks) keys += button(mark.toString()) { ime.engine.type(mark.toString()) }
        keys += padKeyView(PadKey("",PadAction.Space,0f,modifier = true),page)
        keys += padKeyView(PadKey("",PadAction.Enter,0f,modifier = true),page)
        honeyPage(page,keys,5)
    }
    val alphabet = page.lines.joinToString("")
    if (fit == null && !page.symbols && HoneyGrid.supports(alphabet) && letters.size == 26) {
        val shift = (rows.getChildAt(rows.childCount - 1) as android.view.ViewGroup).getChildAt(0) as KeyCap
        val start = if (page.digits == null) metrics.reach else 0
        val grid = HoneyGrid(context, start)
        val arranged = HoneyGrid.lines(alphabet)
        fun action(label: String, description: String, alternate: String? = null, glyph: Int? = null, click: () -> Unit): KeyCap {
            val key = if (glyph == null) caps.cap(label,description,modifier,16f) { click() }
                else caps.icon(glyph,description,modifier,click,size=24)
            if (alternate != null) {
                key.label?.apply { setSingleLine(false); maxLines = 2; gravity = Gravity.CENTER }
                key.longClickLabel = if (alternate == "☺") context.getString(R.string.keyboard_emoji) else alternate
            }
            if (alternate != null) key.setOnLongClickListener {
                if (alternate == "☺") host.openEmoji() else ime.engine.type(alternate)
                true
            }
            var upper = false
            touches.typesOnLift(key, preview = { null }, holds = { emptyList() },
                down = { event, _ -> upper = alternate != null && event.getY(event.actionIndex) < key.height*.46f },
                type = { if (upper) key.performLongClick() else key.performClick() },
                opens = { if (alternate == null) null else ({ key.performLongClick(); Unit }) })
            return key
        }
        for (line in arranged) for (ch in line) {
            val cap = when (ch) {
                '^' -> shift
                '<' -> requireNotNull(deleteKey)
                '.' -> action(",\n.", context.getString(R.string.keyboard_period), ",") { ime.engine.type(".") }
                '?' -> action("!\n?", "?", "!") { ime.engine.type("?") }
                '#' -> action("☺\n123", context.getString(R.string.keyboard_numbers), "☺") { ime.engine.mode() }
                '↵' -> action(page.enter.label ?: "↵", page.enter.label ?: actionLabel(page.enter.action)
                    ?: context.getString(R.string.keyboard_return), glyph=if(look.phoneIcons && page.enter.label==null) actionIcon(page.enter.action) else null) { ime.engine.enter() }.also {
                    it.sound = AudioManager.FX_KEYPRESS_RETURN
                    actionColors(it,page)
                }
                ' ' -> caps.cap("", context.getString(R.string.keyboard_space), modifier, 19f) {
                    ime.engine.space()
                    ime.engine.spaced()
                }.also { space ->
                    space.sound = AudioManager.FX_KEYPRESS_SPACEBAR
                    space.setOnLongClickListener { spaceKey.performLongClick() }
                    space.longClickLabel = spaceKey.longClickLabel
                    space.setOnTouchListener(primarySpace)
                }
                else -> letters.getValue(ch).also { it.hint(null) }
            }
            (cap.parent as? android.view.ViewGroup)?.removeView(cap)
            cap.shape = KeyShape.Honey
            grid.addView(cap)
        }
        rows.removeViews(rows.childCount - 3, 3)
        bottomRow.visibility = GONE
        grid.setPadding(0,0,0,metrics.bottomExtra)
        rows.addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, rowPixels + start + metrics.rowHeight + metrics.bottomExtra))
        honey = grid; honeyLines = arranged
    }
}
