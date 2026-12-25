package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.AudioManager
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.KeyClick
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.keyboard.Tap
import ly.anoma.hex.keyboard.tap
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** The Hex menu's Text editing page, laid out as on Google's keyboard: arrows around Select, start and end below, and
 * Select all (Cut once something is selected), Copy, Paste and Delete on the right. The keys fill the menu's height.
 * While Select is on, the arrows and start and end extend the selection. Copy and Cut stay off in password fields. */
internal class EditPage(private val context: Context, private val body: LinearLayout, private val ime: HexKeyboard) {
    private val density = context.resources.displayMetrics.density
    private val look = KeyLook(context)
    private var selecting = false
    private var selected = false
    private var select: View? = null
    private var all: TextView? = null
    private var copy: View? = null
    private var paste: View? = null
    private val input: InputConnection? get() = ime.currentInputConnection

    private fun dp(n: Float) = (density * n).roundToInt()

    fun open() {
        selecting = false
        input?.finishComposingText()
        selected = !input?.getSelectedText(0).isNullOrEmpty()
    }

    fun fill() {
        val up = icon(R.drawable.ic_own_up, R.string.own_edit_up) { arrow(KeyEvent.KEYCODE_DPAD_UP) }
        val down = icon(R.drawable.ic_own_down, R.string.own_edit_down) { arrow(KeyEvent.KEYCODE_DPAD_DOWN) }
        val left = icon(R.drawable.ic_own_left, R.string.own_edit_left) { arrow(KeyEvent.KEYCODE_DPAD_LEFT) }
        val right = icon(R.drawable.ic_own_right, R.string.own_edit_right) { arrow(KeyEvent.KEYCODE_DPAD_RIGHT) }
        val start = icon(R.drawable.ic_own_start, R.string.own_edit_start, repeats = false) { edge(KeyEvent.KEYCODE_MOVE_HOME) }
        val end = icon(R.drawable.ic_own_end, R.string.own_edit_end, repeats = false) { edge(KeyEvent.KEYCODE_MOVE_END) }
        val select = label(R.string.own_edit_select, R.color.key) { selecting = !selecting; show() }
        val all = label(R.string.own_edit_all, R.color.modifier) {
            menu(if (selected) android.R.id.cut else android.R.id.selectAll)
        }
        val copy = label(R.string.own_edit_copy, R.color.modifier) { menu(android.R.id.copy); selecting = false; show() }
        val paste = label(R.string.own_edit_paste, R.color.modifier) { ime.pasteClipboard() }
        val delete = icon(R.drawable.ic_delete, R.string.own_edit_delete, R.color.modifier) {
            send(KeyEvent.KEYCODE_DEL, 0); selecting = false; show()
        }
        this.select = select; this.all = all; this.copy = copy; this.paste = paste

        val middle = line(LinearLayout.VERTICAL, up to 1f, select to 1f, down to 1f)
        val arrows = line(LinearLayout.HORIZONTAL, left to 1f, middle to 1f, right to 1f)
        val moves = line(LinearLayout.VERTICAL, arrows to 3f, line(LinearLayout.HORIZONTAL, start to 1f, end to 1f) to 1f)
        val edits = line(LinearLayout.VERTICAL, all to 1f, copy to 1f, paste to 1f, delete to 1f)
        val page = line(LinearLayout.HORIZONTAL, moves to 3f, edits to 1f)
        page.setPadding(dp(KeyboardMetrics.SIDE), 0, dp(KeyboardMetrics.SIDE), dp(KeyboardMetrics.BOTTOM))
        body.addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        show()
    }

    /** The field's selection changed, from here or by touch. */
    fun moved(start: Int, end: Int) {
        val now = start != end
        if (selected && !now) selecting = false
        selected = now
        show()
    }

    private fun show() {
        val secure = ime.engine.secure
        select?.isActivated = selecting
        all?.setText(if (selected) R.string.own_edit_cut else R.string.own_edit_all)
        enable(all, !selected || !secure)
        enable(copy, selected && !secure)
        enable(paste, ime.hasClipboard())
    }

    private fun enable(key: View?, on: Boolean) {
        key?.isEnabled = on
        key?.alpha = if (on) 1f else 0.4f
    }

    /** An arrow at the text's end would move the focus out of the field, so it isn't sent there. */
    private fun arrow(code: Int) {
        val input = input ?: return
        if (!selecting && !selected) {
            val back = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_UP
            val rest = if (back) input.getTextBeforeCursor(1, 0) else input.getTextAfterCursor(1, 0)
            if (rest != null && rest.isEmpty()) return
        }
        send(code, if (selecting) SHIFT else 0)
    }

    /** To the start or the end of the text. Fields that don't tell their text get the keys for it. */
    private fun edge(code: Int) {
        val input = input ?: return
        val field = input.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        val words = field?.text ?: return send(code, EDGE or if (selecting) SHIFT else 0)
        val to = if (code == KeyEvent.KEYCODE_MOVE_HOME) 0 else field.startOffset + words.length
        input.setSelection(if (selecting) field.startOffset + field.selectionStart else to, to)
    }

    private fun menu(id: Int) { input?.performContextMenuAction(id) }

    private fun send(code: Int, meta: Int) {
        val input = input ?: return
        val time = android.os.SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
            input.sendKeyEvent(KeyEvent(time, time, action, code, 0, meta, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
    }

    private fun line(way: Int, vararg parts: Pair<View, Float>) = LinearLayout(context).apply {
        orientation = way
        isBaselineAligned = false
        for ((part, share) in parts) addView(part,
            if (way == LinearLayout.HORIZONTAL) LinearLayout.LayoutParams(0, -1, share) else LinearLayout.LayoutParams(-1, 0, share))
    }

    private fun label(words: Int, color: Int, act: () -> Unit) = TextView(context).apply {
        setText(words)
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
        useInter(500)
        setTextColor(context.getColor(R.color.ink))
        gravity = Gravity.CENTER
        maxLines = 1
        key(this, color, repeats = false, act)
    }

    private fun icon(picture: Int, words: Int, color: Int = R.color.key, repeats: Boolean = true, act: () -> Unit) =
        ImageView(context).apply {
            setImageResource(look.icon(picture))
            setColorFilter(context.getColor(R.color.ink))
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = context.getString(words)
            key(this, color, repeats, act)
        }

    /** Acts when touched, as the letter keys do, and again while held when it [repeats]. TalkBack uses the click. */
    @SuppressLint("ClickableViewAccessibility")
    private fun key(view: View, color: Int, repeats: Boolean, act: () -> Unit) {
        view.background = face(color)
        view.isFocusable = true
        view.setOnClickListener { act() }
        val again = object : Runnable {
            override fun run() { if (view.isPressed && view.isAttachedToWindow) { act(); view.postDelayed(this, AGAIN) } }
        }
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (view.isEnabled) {
                    view.isPressed = true
                    view.parent.requestDisallowInterceptTouchEvent(true)
                    tap(context, ime.feedback.haptics, Tap.Press, ime.feedback.vibrationPercent)
                    KeyClick.play(context, AudioManager.FX_KEYPRESS_STANDARD, ime.feedback.clickPercent)
                    act()
                    if (repeats) view.postDelayed(again, HELD)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { view.isPressed = false; view.removeCallbacks(again) }
            }
            true
        }
    }

    private fun face(color: Int): StateListDrawable {
        val gap = dp(KeyboardMetrics.GAP / 2)
        fun shape(id: Int) = android.graphics.drawable.InsetDrawable(GradientDrawable().apply {
            cornerRadius = look.corner * density
            setColor(context.getColor(id))
        }, gap)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(R.color.pressed))
            addState(intArrayOf(android.R.attr.state_activated), shape(R.color.modifier))
            addState(intArrayOf(), shape(color))
        }
    }

    private companion object {
        const val HELD = 400L
        const val AGAIN = 50L
        const val SHIFT = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        const val EDGE = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
    }
}
