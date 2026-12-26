package ly.anoma.hex.keyboard

import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** The Hex menu's Clipboard page (Labs › Keyboard › Clipboard history): a line saying what a tap and a hold do, with
 * Clear set apart at its end, then the kept texts on key-coloured tiles in two columns, the pinned ones first. A tap types the text and
 * closes the menu; a hold keeps the text in view and adds Pin, Delete and Cancel under it. Clear asks first and says
 * that pinned texts stay. The tiles take the system's key colour, as the emoji panel does, whatever the key colours. */
internal class ClipboardPage(private val context: Context, private val body: LinearLayout,
                             private val paste: (String) -> Unit, private val redraw: () -> Unit,
                             private val pictures: () -> List<ly.anoma.hex.own.Picture> = { emptyList() },
                             private val pastePicture: (ly.anoma.hex.own.Picture) -> Unit = {},
                             private val secureField: () -> Boolean = { false }) {
    /** The text held for Pin and Delete, and whether Clear is asking. Both reset when the page opens. */
    var holding: String? = null
    var clearing = false
    private companion object { const val LINES = 4 }
    private val density = context.resources.displayMetrics.density
    private fun dp(n: Float) = (density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun color(id: Int) = context.getColor(id)

    fun fill() {
        val items = ClipboardHistory.items(context)
        val said = if (secureField()) emptyList() else ly.anoma.hex.own.SaidLately.recent()
        val images = if (secureField()) 0 else ly.anoma.hex.own.Pictures.historyCount()
        if (items.isEmpty() && said.isEmpty() && images == 0) {
            body.addView(text(s(R.string.keyboard_clipboard_empty), 14f, 450, R.color.quiet).apply {
                gravity = Gravity.CENTER; setPadding(dp(16f), dp(28f), dp(16f), dp(28f))
            }, LinearLayout.LayoutParams(-1, -2))
            return
        }
        header(items.count { !it.pinned } + said.size + images)
        val (pinned, recent) = items.partition { it.pinned }
        section(R.string.keyboard_clipboard_pinned, pinned)
        section(R.string.own_clipboard_recent, recent)
        pictureRow()
        spoken(said)
        body.addView(View(context), LinearLayout.LayoutParams(-1, dp(KeyboardMetrics.GAP)))
    }

    /** A heading and its texts in two columns, each text under the shorter column's last one as far as its length tells. */
    private fun section(title: Int, items: List<CopiedText>) {
        if (items.isEmpty()) return
        body.addView(text(s(title), 13f, 500, R.color.quiet).apply {
            setPadding(dp(16f), dp(10f), dp(16f), dp(2f)); ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(-1, -2))
        val columns = List(2) { LinearLayout(context).apply { orientation = LinearLayout.VERTICAL } }
        val lines = IntArray(2)
        items.forEach { item ->
            val at = if (lines[1] < lines[0]) 1 else 0
            lines[at] += 2 + ClipboardRules.preview(item.text).let { maxOf(it.length / 22 + 1, it.lines().size) }.coerceAtMost(LINES)
            tile(columns[at], item)
        }
        body.addView(LinearLayout(context).apply {
            val side = dp(KeyboardMetrics.SIDE)
            setPadding(side, 0, side, 0)
            columns.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
        }, LinearLayout.LayoutParams(-1, -2))
    }

    /** The pictures copied in the last hour, where the field takes them. */
    private fun pictureRow() {
        val all = pictures()
        if (all.isEmpty()) return
        body.addView(text(s(R.string.own_clipboard_pictures), 13f, 500, R.color.quiet).apply {
            setPadding(dp(16f), dp(10f), dp(16f), dp(6f)); ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(-1, -2))
        val row = LinearLayout(context).apply { setPadding(dp(8f), 0, dp(8f), 0) }
        all.forEach { picture ->
            row.addView(android.widget.ImageView(context).apply {
                setImageBitmap(picture.small); scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                contentDescription = s(R.string.own_picture); isFocusable = true
                clipToOutline = true; background = keyShape(false)
                setOnClickListener { pastePicture(picture) }
            }, LinearLayout.LayoutParams(dp(84f), dp(84f)).apply { marginEnd = dp(6f) })
        }
        body.addView(android.widget.HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(row) }, LinearLayout.LayoutParams(-1, -2))
    }

    /** What was dictated in the last hour, to put in again. */
    private fun spoken(said: List<String>) {
        if (said.isEmpty()) return
        body.addView(text(s(R.string.own_clipboard_said), 13f, 500, R.color.quiet).apply {
            setPadding(dp(16f), dp(10f), dp(16f), dp(2f)); ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(-1, -2))
        said.forEach { words ->
            body.addView(text(ClipboardRules.preview(words), 15f, 450, R.color.ink).apply {
                maxLines = 3; ellipsize = TextUtils.TruncateAt.END; background = keyShape(false); isFocusable = true
                setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
                setOnClickListener { paste(words) }
            }, LinearLayout.LayoutParams(-1, -2).apply {
                val side = dp(KeyboardMetrics.SIDE + KeyboardMetrics.GAP / 2)
                marginStart = side; marginEnd = side; topMargin = dp(KeyboardMetrics.GAP)
            })
        }
    }

    /** The line above the tiles: how to use them, and Clear at its end; while Clear asks, its question instead. */
    private fun header(unpinned: Int) {
        val line = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(40f); setPadding(dp(16f), 0, dp(4f), 0)
        }
        if (clearing && unpinned > 0) {
            body.addView(text(s(R.string.clear_history_scope), 14f, 500, R.color.ink).apply {
                setPadding(dp(16f), dp(10f), dp(16f), 0)
            }, LinearLayout.LayoutParams(-1, -2))
            line.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            line.addView(action(R.string.keyboard_clipboard_cancel) { clearing = false; redraw() })
            line.addView(action(R.string.keyboard_clipboard_clear) {
                ClipboardHistory.clearUnpinned(context)
                ly.anoma.hex.own.SaidLately.forget()
                ly.anoma.hex.own.Pictures.clearHistory(context)
                clearing = false
                redraw()
            })
        } else {
            line.addView(text(s(R.string.keyboard_clipboard_hint), 13f, 450, R.color.quiet).apply { maxLines = 2 },
                LinearLayout.LayoutParams(0, -2, 1f))
            if (unpinned > 0) line.addView(action(R.string.keyboard_clipboard_clear) { clearing = true; holding = null; redraw() })
        }
        body.addView(line, LinearLayout.LayoutParams(-1, -2))
    }

    private fun tile(column: LinearLayout, item: CopiedText) {
        val held = item.text == holding
        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = keyShape(held)
        }
        val face = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12f), dp(10f), dp(12f), dp(10f)); minimumHeight = dp(44f)
            isFocusable = true; contentDescription = item.text +
                if (item.pinned) ", " + s(R.string.keyboard_clipboard_pinned) else ""
            setOnClickListener { holding = null; clearing = false; paste(item.text) }
            setOnLongClickListener { holding = if (held) null else item.text; clearing = false; redraw(); true }
            // TalkBack's actions in place of the hold.
            ViewCompat.addAccessibilityAction(this, s(if (item.pinned) R.string.keyboard_clipboard_unpin else R.string.keyboard_clipboard_pin)) { _, _ ->
                ClipboardHistory.pin(context, item.text, !item.pinned); redraw(); true
            }
            ViewCompat.addAccessibilityAction(this, s(R.string.keyboard_clipboard_delete)) { _, _ ->
                holding = item.text; clearing = false; redraw(); true
            }
        }
        face.addView(text(ClipboardRules.preview(item.text), 15f, 450, R.color.ink).apply {
            maxLines = if (held) 2 else LINES; ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(0, -2, 1f))
        tile.addView(face, LinearLayout.LayoutParams(-1, -2))
        if (held) {
            // The text stays in view above what is done to it.
            val actions = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            fun add(label: Int, act: () -> Unit) = actions.addView(action(label) { act(); holding = null; redraw() }.apply {
                setPadding(dp(4f), 0, dp(4f), 0); maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, TypedValue.COMPLEX_UNIT_DIP)
            },
                LinearLayout.LayoutParams(0, dp(44f), 1f))
            add(if (item.pinned) R.string.keyboard_clipboard_unpin else R.string.keyboard_clipboard_pin) {
                ClipboardHistory.pin(context, item.text, !item.pinned)
            }
            add(R.string.keyboard_clipboard_delete) { ClipboardHistory.delete(context, item.text) }
            add(R.string.keyboard_clipboard_cancel) { }
            tile.addView(View(context).apply { setBackgroundColor(color(R.color.rule)) },
                LinearLayout.LayoutParams(-1, maxOf(1, dp(0.5f))).apply { marginStart = dp(12f); marginEnd = dp(12f) })
            tile.addView(actions, LinearLayout.LayoutParams(-1, -2))
            // A tile held near the bottom scrolls up so Pin, Delete and Cancel are in view.
            tile.post { tile.requestRectangleOnScreen(Rect(0, 0, tile.width, tile.height)) }
        }
        column.addView(tile, LinearLayout.LayoutParams(-1, -2).apply {
            val side = dp(KeyboardMetrics.GAP / 2)
            marginStart = side; marginEnd = side; topMargin = dp(KeyboardMetrics.GAP)
        })
    }

    /** A key's own look: its colour and corner, darker while pressed; a held tile keeps the pressed colour. */
    private fun keyShape(held: Boolean): StateListDrawable {
        fun shape(c: Int) = GradientDrawable().apply { cornerRadius = KeyboardMetrics.CORNER * density; setColor(color(c)) }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(R.color.pressed))
            addState(intArrayOf(), shape(if (held) R.color.modifier else R.color.key))
        }
    }

    private fun action(label: Int, act: () -> Unit) = text(s(label), 15f, 500, R.color.ink).apply {
        gravity = Gravity.CENTER; minWidth = dp(48f); minHeight = dp(44f); setPadding(dp(12f), 0, dp(12f), 0)
        isFocusable = true
        val destructive = label == R.string.keyboard_clipboard_delete || label == R.string.keyboard_clipboard_clear && clearing
        if (!destructive) setOnClickListener { act() }
        else {
            var armed = false
            val original = text
            setOnClickListener {
                if (armed) act() else {
                    armed = true; text = s(R.string.clip_confirm)
                    postDelayed({ text = original; armed = false }, 3000)
                }
            }
        }
    }

    private fun text(value: String, size: Float, weight: Int, color: Int) = TextView(context).apply {
        text = value; setTextSize(TypedValue.COMPLEX_UNIT_DIP, size); useInter(weight); includeFontPadding = false
        setTextColor(color(color))
    }
}
