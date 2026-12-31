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
import androidx.core.content.edit
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.keyboard.KeyboardView
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** What the top bar and the Hex menu offer besides typing, in the order they stand in. One that isn't [standing] is only in
 * the menu until it is put in the bar. */
internal enum class BarTool(val icon: Int, val title: Int, val standing: Boolean = true) {
    Emoji(R.drawable.ic_emoji, R.string.keyboard_emoji),
    Edit(R.drawable.ic_own_edit, R.string.own_edit),
    Clipboard(R.drawable.ic_clipboard, R.string.keyboard_menu_clipboard),
    Meeting(R.drawable.ic_own_meeting, R.string.meeting),
    Names(R.drawable.ic_own_names, R.string.own_screen, standing = false),
    Grammar(R.drawable.ic_own_grammar, R.string.grammar, standing = false),
    Rewrite(R.drawable.ic_own_rewrite, R.string.own_rewrite),
    Read(R.drawable.ic_own_read, R.string.read_aloud, standing = false),
    Theme(R.drawable.ic_own_theme, R.string.own_theme),
    Settings(R.drawable.ic_settings, R.string.own_tool_settings),
    OneHanded(R.drawable.ic_own_hand, R.string.own_one_handed, standing = false),
    Paste(R.drawable.ic_paste, R.string.keyboard_tool_paste),
    Private(R.drawable.ic_own_private, R.string.own_private, standing = false),
    Annotate(R.drawable.ic_own_annotate, R.string.annotate),
    Undo(R.drawable.ic_undo, R.string.own_tool_undo),
    AudioAttachment(R.drawable.ic_own_audio_attachment, R.string.audio_attachment, standing = false),
    Walkie(R.drawable.ic_own_walkie, R.string.walkie_mode, standing = false);

    /** It opens in the keys' place or changes them. */
    val needsKeys get() = this in setOf(Emoji, Edit, Clipboard, Grammar, Rewrite, Read, AudioAttachment, Walkie, OneHanded)

    companion object {
        /** The ones that would do something now, also those taken out of the bar if [all]. [compact]: the bar stands without
         * keys, so nothing can open in their place. */
        fun now(ime: HexKeyboard, compact: Boolean, all: Boolean = false) = arranged(ime).filter { (_, on) -> on || all }.map { it.first }.filter {
            when (it) {
                Emoji -> !compact && ime.engine.emojiAvailable
                Edit -> !compact && !ime.engine.secure
                Clipboard -> !compact && ime.feedback.clipboardHistory && !ime.engine.secure
                Names -> PictureNames.allowed(ime) && !ime.engine.secure && ime.engine.learnsTyping && !PrivateTyping.on(ime)
                Grammar -> !compact && ime.engine.grammarAllowed
                Rewrite -> !compact && !ime.engine.secure && (Language.able || PhoneWriter.ready(ime))
                Read -> !compact && ime.engine.mayReadAloud
                AudioAttachment -> !compact && ly.anoma.hex.keyboard.AudioAttachmentBar.allowed(ime)
                Walkie -> !compact && ly.anoma.hex.keyboard.WalkiePanel.allowed(ime)
                Theme, Settings, Private, Meeting, Annotate -> true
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
            KeyLook(context).tools = saved(tools)
        }
        /** Meetings start from the keyboard, so their key stands among the first, once also where the tools were arranged before. */
        fun bringMeeting(context: Context) {
            val prefs = context.getSharedPreferences(KeyLook.FILE, Context.MODE_PRIVATE)
            if (prefs.getBoolean(BROUGHT, false)) return
            prefs.edit { putBoolean(BROUGHT, true) }
            if (KeyLook(context).tools.isEmpty()) return
            val tools = arranged(context); val on = tools.filter { it.second }.map { it.first }
            if (on.indexOf(Meeting) in 0 until FIRST) return
            val rest = tools.filter { it.first != Meeting }
            val at = on.filter { it != Meeting }.getOrNull(FIRST - 1)?.let { next -> rest.indexOfFirst { it.first == next } } ?: rest.size
            arrange(context, rest.take(at) + (Meeting to true) + rest.drop(at))
        }
        private const val BROUGHT = "meetingBrought"
        private const val FIRST = 4
        fun saved(tools: List<Pair<BarTool, Boolean>>) = tools.joinToString(",") { (tool, on) -> if (on) tool.name else "-" + tool.name }
    }
}

/** Does what [tool] says. Pages opened from the Hex menu go back to it, the others to the keys. */
internal fun KeyboardView.use(tool: BarTool, ime: HexKeyboard) {
    val menu = choosing
    if (tool == BarTool.Meeting) closeMenu() // Its bar takes the strip's place.
    if (!tool.needsKeys) { tool.run(ime); return closeMenu() }
    when (tool) {
        BarTool.Emoji -> openEmoji()
        BarTool.Edit -> openEditing(direct = !menu)
        BarTool.Clipboard -> openClipboard(direct = !menu)
        BarTool.Grammar -> openGrammar(direct = !menu)
        BarTool.Rewrite -> openRewriting(direct = !menu)
        BarTool.Read -> { closeMenu(); readAloud() }
        BarTool.AudioAttachment -> { closeMenu(); recordAudioAttachment() }
        BarTool.Walkie -> { closeMenu(); openConversation() }
        BarTool.OneHanded -> {
            closeMenu()
            val look = KeyLook(ime)
            look.hand = if (look.hand == Hand.Both) Hand.Right else Hand.Both
        }
        else -> Unit
    }
}
/** The tools that do their work without the keys, so that they do it from the small voice bar too. */
internal fun BarTool.run(ime: HexKeyboard) {
    when (this) {
        BarTool.Names -> PictureNames.scan(ime)
        BarTool.Theme -> ime.openSettings(MainActivity.PAGE_THEME)
        BarTool.Settings -> ime.openSettings(null)
        BarTool.Meeting -> MeetingStart.tap(ime)
        BarTool.Annotate -> ime.startActivity(android.content.Intent(ime, AnnotateActivity::class.java).putExtra(AnnotateActivity.APP, ime.currentInputEditorInfo?.packageName)
            .setAction(AnnotateLink.next).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        BarTool.Private -> { PrivateTyping.turn(ime, !PrivateTyping.on(ime)); ime.engine.privacyChanged() }
        BarTool.Paste -> ime.pasteClipboard()
        BarTool.Undo -> ime.engine.undoAutocorrection()
        else -> Unit
    }
}

/** The tools in the top bar, as Gboard's with one distance between them all, the menu before them and the Hex key after them
 * included, so that fewer of them stand further apart. The ones that don't fit are in the Hex menu. */
/* [edge]: how far the middles of the menu and the Hex key are from the row, in dp, where both are the same. */
internal class BarRow(context: Context, private val buttons: Map<BarTool, View>,
                      edge: Float? = null) : ViewGroup(context) {
    private val density = resources.displayMetrics.density
    private var tools = emptyList<BarTool>()
    private var shown = emptyList<BarTool>()
    private var place = 0
    /** From the menu's middle, which is this far before the row, to the Hex key's, in steps from one tool to the next. */
    private val before = (edge ?: (MENU / 2)) * density
    private val after = (edge ?: (KeyboardMetrics.HEX_KEY / 2)) * density
    private var step = 0f
    init { buttons.values.forEach(::addView) }

    /** Red while a meeting or an annotation records, for as long as the row is there. */
    private val recording: () -> Unit = {
        val meeting = MeetingLink.live?.takeIf { !it.stopping }
        paint(BarTool.Meeting, meeting != null, if (meeting == null) R.string.meeting else if (meeting.held) R.string.meeting_paused else R.string.meeting_recording)
        val annotating = AnnotateLink.live?.writing == false
        paint(BarTool.Annotate, annotating, if (annotating) R.string.annotate_recording else R.string.annotate)
    }
    private fun paint(tool: BarTool, on: Boolean, name: Int) {
        val button = buttons.getValue(tool)
        fun tint(view: View) {
            if (view is ImageView) view.imageTintList = ColorStateList.valueOf(context.getColor(if (on) R.color.recording else R.color.ink))
            if (view is ViewGroup) for (i in 0 until view.childCount) tint(view.getChildAt(i))
        }
        tint(button)
        button.contentDescription = context.getString(name)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); MeetingLink.heard += recording; AnnotateLink.heard += recording; recording(); MeetingLink.look(context) }
    override fun onDetachedFromWindow() { MeetingLink.heard -= recording; AnnotateLink.heard -= recording; super.onDetachedFromWindow() }

    fun show(now: List<BarTool>) {
        if (now == tools) return
        tools = now
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec); val height = MeasureSpec.getSize(heightMeasureSpec)
        val whole = before + width + after
        val room = ((whole / (LEAST * density)).toInt() - 1).coerceAtLeast(1)
        // Undo is there only for a moment, so it comes last, and takes the last place when there is no other.
        val steady = tools - BarTool.Undo
        val shown = if (BarTool.Undo in tools) steady.take(room - 1) + BarTool.Undo else steady.take(room)
        this.shown = shown
        step = whole / (shown.size + 1)
        place = minOf(step, WIDEST * density).roundToInt()
        for (tool in shown) buttons.getValue(tool).measure(MeasureSpec.makeMeasureSpec(place, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = buttons.forEach { (tool, button) ->
        val at = shown.indexOf(tool)
        if (at < 0) button.layout(0, 0, 0, 0) else (step * (at + 1) - before - place / 2f).roundToInt().let { button.layout(it, 0, it + place, b - t) }
    }

    private companion object { const val LEAST = 44f; const val WIDEST = 64f; const val MENU = 44f }
}

/** The top bar's icons, in dp. */
internal const val BAR_ICON = 20
internal const val BAR_ICON_SOLID = 21

/** An icon on a key with its name under it, as the Hex menu shows a tool. [on] fills it with the accent. */
internal fun toolTile(context: Context, icon: Int, title: Int, on: Boolean = false): LinearLayout {
    val density = context.resources.displayMetrics.density
    fun dp(n: Int) = (n * density).roundToInt()
    fun face(color: Int) = GradientDrawable().apply { cornerRadius = 16 * density; setColor(context.getColor(color)) }
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        isFocusable = true; contentDescription = context.getString(title)
        addView(FrameLayout(context).apply {
            isDuplicateParentStateEnabled = true
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), face(R.color.pressed))
                addState(intArrayOf(), face(if (on) R.color.accent else R.color.key))
            }
            addView(ImageView(context).apply {
                setImageResource(KeyLook(context).icon(icon))
                imageTintList = ColorStateList.valueOf(context.getColor(if (on) R.color.accent_ink else R.color.ink))
            }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }, LinearLayout.LayoutParams(-1, dp(48)))
        addView(TextView(context).apply {
            setText(title); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f); useInter(500); includeFontPadding = false
            setTextColor(context.getColor(R.color.ink)); gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-1, dp(22)))
    }
}

/** Every tool with its name, four across, at the top of the Hex menu. */
internal fun toolGrid(context: Context, tools: List<BarTool>, use: (BarTool) -> Unit): View {
    fun dp(n: Int) = (n * context.resources.displayMetrics.density).roundToInt()
    fun tile(tool: BarTool) = toolTile(context, tool.icon, tool.title, tool == BarTool.Private && PrivateTyping.on(context))
        .apply { setOnClickListener { use(tool) } }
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
