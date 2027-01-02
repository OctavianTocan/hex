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
    Delete(R.drawable.ic_delete, R.string.own_edit_delete),
    Lookup(R.drawable.ic_action_search, R.string.own_edit_lookup);

    /** In the row until the person says otherwise. */
    val standing get() = ordinal <= End.ordinal

    companion object {
        fun order(look: KeyLook): List<Pair<EditTool, Boolean>> {
            val saved = look.editOrder.split(',').mapNotNull { item ->
                entries.find { it.name == item.removePrefix("-") }?.let { it to !item.startsWith("-") }
            }.distinctBy { it.first }
            return saved + entries.filter { tool -> saved.none { it.first == tool } }.map { it to it.standing }
        }

        /** [tools] as they are saved. The standard order is saved as nothing, so that it follows later versions. */
        fun saved(tools: List<Pair<EditTool, Boolean>>) =
            if (tools == entries.map { it to it.standing }) ""
                else tools.joinToString(",") { (tool, on) -> if (on) tool.name else "-" + tool.name }
    }
}

/** How the top bar meets the strip: one surface with a line between them as on a Pixel, or without it, or the bar gives way
 * to a dictation, or it keeps its own shade. The order is what is saved. */
internal enum class TopJoin(val title: Int, val detail: Int) {
    Line(R.string.top_join_line, R.string.top_join_line_detail), Blend(R.string.top_join_blend, R.string.top_join_blend_detail),
    Fade(R.string.top_join_fade, R.string.top_join_fade_detail), Hide(R.string.top_join_hide, R.string.top_join_hide_detail),
    Tinted(R.string.top_join_tinted, R.string.top_join_tinted_detail);

    fun fill(keyboard: Int, ink: Int) = if (this == Tinted) ColorUtils.blendARGB(keyboard, ink, .11f) else android.graphics.Color.TRANSPARENT
    companion object { fun line(ink: Int) = ColorUtils.setAlphaComponent(ink, 72) }
}

/** A separate row so that the ordinary tools, autofill and suggestions are still available. */
internal class EditingRow(context: Context, private val ime: HexKeyboard,
                          /** Over the small voice bar: a pill of its own that no dictation and no top bar style touches. */
                          private val floating: Boolean = false) : LinearLayout(context) {
    private val look = KeyLook(context)
    private val actions = object : EditActions(ime) {
        fun run(tool: EditTool) {
            if (ime.engine.secure) return
            if (tool == EditTool.Lookup) {
                SelectedWordLookup.open(ime)
                return // Do not change the editor, composing text or explicit Select mode.
            }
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
        val ink = PhoneLook.color(context,R.color.ink)
        val side = dp(if (floating) 10f else 2f)
        setPadding(side, dp(3f), side, dp(3f))
        val enabled = EditTool.order(look).filter { it.second }.map { it.first }
        val iconInset = if (enabled.size > 10) dp(2f) else dp(5f)
        for (tool in enabled) {
            val button = ToolbarIcon(context).apply {
                contentDescription = context.getString(tool.title)
                setImageResource(look.icon(tool.icon))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(PhoneLook.color(context,R.color.ink))
                isFocusable = true
                setPadding(iconInset, dp(6f), iconInset, dp(6f))
                tooltipText = contentDescription
                val fill = GradientDrawable().apply {
                    cornerRadius = dp(10f).toFloat()
                    setColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
                        intArrayOf(PhoneLook.color(context,R.color.accent), android.graphics.Color.TRANSPARENT)))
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
                            update()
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
        join(false)
    }
    fun moved(start: Int, end: Int) {
        actions.selected = start >= 0 && end >= 0 && start != end
        update()
    }
    fun reset() {
        actions.selecting = false
        sync()
    }
    /** Status refreshes should update Copy without cancelling the person's explicit Select mode. */
    fun sync() = moved(ime.engine.selectionStart, ime.engine.selectionEnd)
    private var dictating = false
    /** Its own colour, for the corners above it; null while it shows the keyboard's ground. */
    val shade get() = Moves.of(context).topJoin.fill(PhoneLook.color(context,R.color.keyboard), PhoneLook.color(context,R.color.ink))
        .takeIf { it != android.graphics.Color.TRANSPARENT }
    private val line = android.graphics.Paint().apply { color = TopJoin.line(PhoneLook.color(context,R.color.ink)) }
    /** How the row meets the strip under it, and what it does during a dictation ([TopJoin]). */
    fun join(dictating: Boolean, emoji: Boolean = false) {
        if (floating) {
            background = GradientDrawable().apply { setColor(PhoneLook.color(context,R.color.sheet)); cornerRadius = rowHeight / 2f }
            clipToOutline = true; elevation = 3f * resources.displayMetrics.density
            return update()
        }
        val how = Moves.of(context).topJoin
        setBackgroundColor(how.fill(PhoneLook.color(context,R.color.keyboard), PhoneLook.color(context,R.color.ink)))
        this.dictating = dictating
        if (!emoji) update()
        val shown = if (dictating && how == TopJoin.Fade) 0f else 1f
        if (alpha != shown) animate().alpha(shown).setDuration(140).start()
        invalidate()
    }
    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        super.dispatchDraw(canvas)
        if (!floating && Moves.of(context).topJoin == TopJoin.Line)
            canvas.drawRect(0f, height - maxOf(1f, resources.displayMetrics.density), width.toFloat(), height.toFloat(), line)
    }
    // A faded row can't be pressed by accident.
    override fun onInterceptTouchEvent(event: android.view.MotionEvent) = dictating && Moves.of(context).topJoin == TopJoin.Fade
    fun update() {
        val away = dictating && Moves.of(context).topJoin == TopJoin.Hide
        visibility = if (!ime.engine.secure && buttons.isNotEmpty() && !away) VISIBLE else GONE
        buttons[EditTool.Select]?.apply {
            isSelected = actions.selecting
            setColorFilter(PhoneLook.color(context,if (isSelected) R.color.accent_ink else R.color.ink))
        }
        buttons[EditTool.Copy]?.apply { isEnabled = actions.selected; alpha = if (isEnabled) 1f else .38f }
        buttons[EditTool.Lookup]?.apply { isEnabled = SelectedWordLookup.available(ime); alpha = if (isEnabled) 1f else .38f }
    }
}
