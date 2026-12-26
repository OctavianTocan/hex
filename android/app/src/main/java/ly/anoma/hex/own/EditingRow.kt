package ly.anoma.hex.own

import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import androidx.core.graphics.ColorUtils
import android.widget.ImageView
import android.widget.LinearLayout
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import kotlin.math.roundToInt

internal enum class EditTool(val icon: Int, val title: Int, val direction: Int? = null) {
    Start(R.drawable.ic_own_start, R.string.own_edit_start),
    All(R.drawable.ic_own_all, R.string.own_edit_all),
    Up(R.drawable.ic_own_up, R.string.own_edit_up, KeyEvent.KEYCODE_DPAD_UP),
    Left(R.drawable.ic_own_left, R.string.own_edit_left, KeyEvent.KEYCODE_DPAD_LEFT),
    Select(R.drawable.ic_own_select, R.string.own_edit_select),
    Right(R.drawable.ic_own_right, R.string.own_edit_right, KeyEvent.KEYCODE_DPAD_RIGHT),
    Down(R.drawable.ic_own_down, R.string.own_edit_down, KeyEvent.KEYCODE_DPAD_DOWN),
    Copy(R.drawable.ic_copy, R.string.own_edit_copy),
    Paste(R.drawable.ic_paste, R.string.own_edit_paste),
    End(R.drawable.ic_own_end, R.string.own_edit_end),
    Undo(R.drawable.ic_undo, R.string.own_tool_undo),
    Redo(R.drawable.ic_own_redo, R.string.own_redo),
    Delete(R.drawable.ic_delete, R.string.own_edit_delete);

    companion object {
        fun order(look: KeyLook): List<Pair<EditTool, Boolean>> {
            val saved = look.editOrder.split(',').mapNotNull { item ->
                entries.find { it.name == item.removePrefix("-") }?.let { it to !item.startsWith("-") }
            }.distinctBy { it.first }
            return saved + entries.filter { tool -> saved.none { it.first == tool } }.map { it to (it.ordinal <= End.ordinal) }
        }
    }
}

/** A separate row so that the ordinary tools, autofill and suggestions are still available. */
internal class EditingRow(context: Context, private val ime: HexKeyboard) : LinearLayout(context) {
    private val look = KeyLook(context)
    private val actions = object : EditActions(ime) {
        fun run(tool: EditTool) {
            if (ime.engine.secure) return
            if (tool == EditTool.Delete) {
                selecting = false
                ime.engine.delete()
                return
            }
            input?.finishComposingText()
            ime.engine.pasted()
            when (tool) {
                EditTool.Start -> edge(KeyEvent.KEYCODE_MOVE_HOME)
                EditTool.End -> edge(KeyEvent.KEYCODE_MOVE_END)
                EditTool.Select -> selecting = !selecting
                EditTool.All -> menu(android.R.id.selectAll)
                EditTool.Copy -> if (selected) menu(android.R.id.copy)
                EditTool.Paste -> ime.pasteClipboard()
                EditTool.Undo -> send(KeyEvent.KEYCODE_Z, EDGE)
                EditTool.Redo -> send(KeyEvent.KEYCODE_Z, EDGE or SHIFT)
                else -> tool.direction?.let { arrow(it) }
            }
            if (tool.direction == null && tool !in listOf(EditTool.Start, EditTool.End, EditTool.Select)) selecting = false
        }
    }
    private val buttons = linkedMapOf<EditTool, ImageView>()
    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()
    val rowHeight = dp(44f * look.editHeight / 100)
    init {
        orientation = HORIZONTAL
        val ink = context.getColor(R.color.ink)
        val base = context.getColor(R.color.keyboard)
        setBackgroundColor(ColorUtils.blendARGB(base, ink, .075f))
        setPadding(dp(2f), dp(3f), dp(2f), dp(3f))
        val enabled = EditTool.order(look).filter { it.second }.map { it.first }
        val iconInset = if (enabled.size > 10) dp(2f) else dp(5f)
        for (tool in enabled) {
            val button = ImageView(context).apply {
                contentDescription = context.getString(tool.title)
                setImageResource(look.icon(tool.icon))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(context.getColor(R.color.ink))
                isFocusable = true
                setPadding(iconInset, dp(6f), iconInset, dp(6f))
                tooltipText = contentDescription
                val fill = GradientDrawable().apply {
                    cornerRadius = dp(10f).toFloat()
                    setColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
                        intArrayOf(context.getColor(R.color.accent), if (tool.direction != null || tool == EditTool.Select)
                            ColorUtils.blendARGB(base, ink, .15f) else android.graphics.Color.TRANSPARENT)))
                }
                background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 52)), fill,
                    GradientDrawable().apply { setColor(ink); cornerRadius = dp(10f).toFloat() })
                setOnClickListener { actions.run(tool); update() }
                if (look.repeatArrows && tool.direction != null) setOnLongClickListener {
                    isHapticFeedbackEnabled = ime.feedback.haptics
                    val repeat = object : Runnable {
                        override fun run() {
                            if (!isPressed || !isShown || !isAttachedToWindow) return
                            actions.run(tool)
                            postDelayed(this, 75)
                        }
                    }
                    repeat.run()
                    true
                }
            }
            buttons[tool] = button
            addView(button, LinearLayout.LayoutParams(0, -1, 1f))
        }
        update()
    }
    fun moved(start: Int, end: Int) {
        if (actions.selected && start == end) actions.selecting = false
        actions.selected = start != end
        update()
    }
    fun reset() {
        actions.selecting = false
        moved(ime.engine.selectionStart, ime.engine.selectionEnd)
    }
    fun update() {
        visibility = if (!ime.engine.secure && buttons.isNotEmpty()) VISIBLE else GONE
        buttons[EditTool.Select]?.apply {
            isSelected = actions.selecting
            setColorFilter(context.getColor(if (isSelected) R.color.accent_ink else R.color.ink))
        }
        buttons[EditTool.Copy]?.apply { isEnabled = actions.selected; alpha = if (isEnabled) 1f else .38f }
    }
}
