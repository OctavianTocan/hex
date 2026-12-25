package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.KeyboardView
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** What the top bar and the Hex menu offer besides typing, in the order they stand in. One that isn't [standing] is only in
 * the menu until it is put in the bar. */
internal enum class BarTool(val icon: Int, val title: Int, private val standing: Boolean = true) {
    Emoji(R.drawable.ic_emoji, R.string.keyboard_emoji),
    Edit(R.drawable.ic_own_edit, R.string.own_edit),
    Clipboard(R.drawable.ic_clipboard, R.string.keyboard_menu_clipboard),
    Theme(R.drawable.ic_own_theme, R.string.own_theme),
    Settings(R.drawable.ic_settings, R.string.own_tool_settings),
    OneHanded(R.drawable.ic_own_hand, R.string.own_one_handed, standing = false),
    Paste(R.drawable.ic_paste, R.string.keyboard_tool_paste),
    Undo(R.drawable.ic_undo, R.string.own_tool_undo);

    companion object {
        /** The ones that would do something now, also those taken out of the bar if [all]. [compact]: the bar stands without
         * keys, so nothing can open in their place. */
        fun now(ime: HexKeyboard, compact: Boolean, all: Boolean = false) = arranged(ime).filter { (_, on) -> on || all }.map { it.first }.filter {
            when (it) {
                Emoji -> !compact && ime.engine.emojiAvailable
                Edit -> !compact
                Clipboard -> !compact && ime.feedback.clipboardHistory && !ime.engine.secure
                Theme, Settings -> true
                OneHanded -> !compact && HandColumn.reachable(ime)
                Paste -> ime.hasClipboard()
                Undo -> ime.engine.canUndoAutocorrection
            }
        }

        /** Every tool in the chosen order, with whether it is in the bar. One that is new since then comes last, as it comes. */
        fun arranged(context: Context): List<Pair<BarTool, Boolean>> {
            val saved = KeyLook(context).tools.split(',').mapNotNull { word ->
                entries.firstOrNull { it.name == word.removePrefix("-") }?.let { it to !word.startsWith("-") }
            }
            return saved + entries.filter { tool -> saved.none { it.first == tool } }.map { it to it.standing }
        }

        fun arrange(context: Context, tools: List<Pair<BarTool, Boolean>>) {
            KeyLook(context).tools = tools.joinToString(",") { (tool, on) -> if (on) tool.name else "-" + tool.name }
        }
    }
}

/** Does what [tool] says. Pages opened from the Hex menu go back to it, the others to the keys. */
internal fun KeyboardView.use(tool: BarTool, ime: HexKeyboard) {
    val menu = choosing
    when (tool) {
        BarTool.Emoji -> openEmoji()
        BarTool.Edit -> openEditing(direct = !menu)
        BarTool.Clipboard -> openClipboard(direct = !menu)
        BarTool.Theme -> { closeMenu(); ime.openSettings(MainActivity.PAGE_THEME) }
        BarTool.Settings -> { closeMenu(); ime.openSettings(null) }
        BarTool.OneHanded -> {
            closeMenu()
            val look = KeyLook(ime)
            look.hand = if (look.hand == Hand.Both) Hand.Right else Hand.Both
        }
        BarTool.Paste -> { ime.pasteClipboard(); closeMenu() }
        BarTool.Undo -> { ime.engine.undoAutocorrection(); closeMenu() }
    }
}

/** The tools in the top bar, spread evenly over it as Gboard's are. The ones that don't fit are in the Hex menu. */
internal class BarRow(context: Context, private val buttons: Map<BarTool, View>) : ViewGroup(context) {
    private val density = resources.displayMetrics.density
    private var tools = emptyList<BarTool>()
    private var shown = emptyList<BarTool>()
    private var place = 0
    init { buttons.values.forEach(::addView) }

    fun show(now: List<BarTool>) {
        if (now == tools) return
        tools = now
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec); val height = MeasureSpec.getSize(heightMeasureSpec)
        val room = (width / (LEAST * density)).toInt().coerceAtLeast(1)
        // Undo is there only for a moment: it takes a free place or else the last one, so that no other tool moves.
        val steady = (tools - BarTool.Undo).take(room)
        place = minOf(width / steady.size.coerceAtLeast(1), (MOST * density).roundToInt())
        val shown = when {
            BarTool.Undo !in tools -> steady
            (steady.size + 1) * place <= width -> steady + BarTool.Undo
            else -> steady.dropLast(1) + BarTool.Undo
        }
        this.shown = shown
        for (tool in shown) buttons.getValue(tool).measure(MeasureSpec.makeMeasureSpec(place, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = buttons.forEach { (tool, button) ->
        val at = shown.indexOf(tool)
        if (at < 0) button.layout(0, 0, 0, 0) else button.layout(at * place, 0, (at + 1) * place, b - t)
    }

    private companion object { const val LEAST = 44f; const val MOST = 96f }
}

/** The top bar's icons, in dp. */
internal const val BAR_ICON = 22
internal const val BAR_ICON_SOLID = 24

/** Every tool with its name, four across, at the top of the Hex menu. */
internal fun toolGrid(context: Context, tools: List<BarTool>, use: (BarTool) -> Unit): View {
    val density = context.resources.displayMetrics.density
    val look = KeyLook(context)
    fun dp(n: Int) = (n * density).roundToInt()
    fun face(color: Int) = GradientDrawable().apply { cornerRadius = 16 * density; setColor(context.getColor(color)) }
    fun tile(tool: BarTool) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        isFocusable = true; contentDescription = context.getString(tool.title)
        addView(FrameLayout(context).apply {
            isDuplicateParentStateEnabled = true
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), face(R.color.pressed))
                addState(intArrayOf(), face(R.color.key))
            }
            addView(ImageView(context).apply {
                setImageResource(look.icon(tool.icon)); imageTintList = ColorStateList.valueOf(context.getColor(R.color.ink))
            }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }, LinearLayout.LayoutParams(-1, dp(48)))
        addView(TextView(context).apply {
            setText(tool.title); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f); useInter(500); includeFontPadding = false
            setTextColor(context.getColor(R.color.ink)); gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-1, dp(22)))
        setOnClickListener { use(tool) }
    }
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(8), 0, dp(8), dp(4))
        tools.chunked(ACROSS).forEach { line ->
            addView(LinearLayout(context).apply {
                repeat(ACROSS) { addView(line.getOrNull(it)?.let(::tile) ?: View(context), LinearLayout.LayoutParams(0, -2, 1f)) }
            }, LinearLayout.LayoutParams(-1, -2))
        }
    }
}
private const val ACROSS = 4

/** How long one thing takes to fade into another in the keyboard. */
internal const val FADE = 120L

/** Shows or hides this view; it fades in when it was hidden. */
internal fun View.appear(shown: Boolean = true) {
    if (!shown) { animate().cancel(); visibility = View.GONE; alpha = 1f; return }
    if (visibility == View.VISIBLE) return
    visibility = View.VISIBLE
    fadeIn()
}
/** What this view shows changed in place. */
internal fun View.fadeIn() {
    if (!ValueAnimator.areAnimatorsEnabled()) { alpha = 1f; return }
    alpha = 0f
    animate().alpha(1f).setDuration(FADE).start()
}
/** Fades [this] icon into [other] and back, both in the same place. */
internal fun View.turnInto(other: View, turned: Boolean) {
    for ((icon, shown) in listOf(this to !turned, other to turned)) {
        val to = if (shown) 1f else 0f
        if (icon.tag == to) continue
        icon.tag = to
        if (isLaidOut && ValueAnimator.areAnimatorsEnabled()) icon.animate().alpha(to).setDuration(FADE).start()
        else { icon.animate().cancel(); icon.alpha = to }
    }
}
