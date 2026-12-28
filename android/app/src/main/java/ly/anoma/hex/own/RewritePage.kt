package ly.anoma.hex.own

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.useInter
import java.util.Locale
import kotlin.math.roundToInt

/** The Hex menu's Rewrite page: what to do with the text, then the new text as it is written, which goes into the field only
 * when Replace is tapped. [redraw] fills the page anew. */
internal class RewritePage(private val context: Context, private val body: LinearLayout, private val ime: HexKeyboard,
                           private val redraw: () -> Unit, private val close: () -> Unit) {
    private val density = context.resources.displayMetrics.density
    private val look = KeyLook(context)
    private val main = Handler(Looper.getMainLooper())
    private var written: Written? = null
    /** What was asked, null while choosing. */
    private var asks: String? = null
    private var turn = 0
    private var text = ""
    private var end: Rewriter.End? = null
    private var provider = ""
    private var shown: TextView? = null
    /** The main key while a finger is on it. */
    private val pressedAccent = ColorUtils.blendARGB(context.getColor(R.color.accent), context.getColor(R.color.accent_ink), 0.18f)

    private fun dp(n: Float) = (density * n).roundToInt()

    fun open() {
        leave()
        ime.engine.unmark()
        written = ime.currentInputConnection?.takeIf { !ime.engine.secure }?.let {
            Written.of(it, ime.engine.selectionStart, ime.engine.selectionEnd)
        }
    }

    /** The page closes or another one opens. */
    fun leave() {
        if (asks != null && end == null) Rewriter.stop()
        Language.leaveWriters()
        asks = null; end = null; text = ""; shown = null; written = null; turn = 0
    }

    /** Back to the choices, if it isn't there already. */
    fun back(): Boolean {
        if (asks == null) return false
        open(); redraw()
        return true
    }

    /** Somebody said what to change. */
    fun said(kept: Written?, what: String) {
        // The field is as it was: nothing was typed while somebody spoke.
        if (kept != null) written = kept
        if (PhoneWriter.available(context) && written?.let { it.text.isNotEmpty() && !it.long } == true) start(what) else redraw()
    }

    fun fill() {
        shown = null
        val now = written
        val page = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(KeyboardMetrics.SIDE), 0, dp(KeyboardMetrics.SIDE), dp(KeyboardMetrics.BOTTOM))
        }
        body.addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        when {
            !Language.able && !PhoneWriter.ready(context) -> tells(page, R.string.own_rewrite_unable)
            !PhoneWriter.available(context) -> tells(page,
                when {
                    PhoneWriter.choice(context, false)?.model?.broken(context) == true -> R.string.own_writing_broken
                    PhoneWriter.shortOfMemory(context, false) -> R.string.own_rewrite_memory
                    else -> R.string.own_rewrite_get
                }, R.string.own_rewrite_open) {
                close(); ime.openSettings(MainActivity.PAGE_WRITING)
            }
            now == null || now.text.isEmpty() -> tells(page, R.string.own_rewrite_empty)
            now.long -> tells(page, if (now.selected) R.string.own_rewrite_long_selected else R.string.own_rewrite_long)
            asks == null -> choices(page, now)
            else -> result(page)
        }
    }

    private fun tells(page: LinearLayout, words: Int, act: Int? = null, tap: () -> Unit = {}) {
        page.addView(label(context.getString(words), 14f, R.color.quiet).apply { gravity = Gravity.CENTER; setPadding(dp(24f), 0, dp(24f), 0) },
            LinearLayout.LayoutParams(-1, 0, 1f))
        if (act != null) page.addView(key(context.getString(act), true, tap), LinearLayout.LayoutParams(-1, dp(52f)))
    }

    private fun choices(page: LinearLayout, now: Written) {
        page.addView(label(context.getString(if (now.selected) R.string.own_rewrite_selected else R.string.own_rewrite_whole,
            now.text.replace(SPACE, " ")), 13f, R.color.quiet).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8f), 0, dp(8f), 0)
        }, LinearLayout.LayoutParams(-1, dp(28f)))
        val keys = Way.entries.map { way -> key(context.getString(way.title), false) { start(way.asks) } }.toMutableList()
        val here = Locale.getDefault()
        val language = other(ime.typingLanguage ?: ime.preferences.spoken.code)
        val name = Locale.forLanguageTag(language).getDisplayLanguage(here)
        keys += key(context.getString(R.string.own_rewrite_translate, name), false) { start(Rewriter.translate(language)) }
        keys += key(context.getString(R.string.own_rewrite_say), true) { val kept = written; close(); ime.listenForChange(kept) }
            .apply { setTag(R.id.own_felt, true) } // Dictation has cues of its own.
        keys.chunked(2).forEach { two -> page.addView(line(two), LinearLayout.LayoutParams(-1, 0, 1f)) }
    }

    /** The language to translate into: the second one that is typed, unless the text is in it. */
    private fun other(first: String): String {
        val second = TwoLanguages.second(context, first) ?: return if (first == "en") "es" else "en"
        val writing = ime.engine.writes
        return if (writing == second) first else second
    }

    private fun start(what: String) {
        val now = written ?: return
        asks = what; text = ""; end = null
        redraw()
        var mine = 0
        mine = Rewriter.start(ime, what, now.text, tell = { so ->
            main.post { if (turn == mine) { text = so; shown?.apply { setText(so); setTextColor(context.getColor(R.color.ink)) } } }
        }, done = { how ->
            val answered = PhoneWriter.rewrite.value
            main.post { if (turn == mine) { end = how; provider = answered; redraw() } }
        })
        turn = mine
    }

    private fun result(page: LinearLayout) {
        val how = end
        if (how != null && how != Rewriter.End.Stopped)
            page.addView(label(provider, 14f, R.color.quiet))
        val words = label(when {
            how == Rewriter.End.NoRoom -> context.getString(R.string.own_rewrite_memory)
            how == Rewriter.End.TooLong -> context.getString(if (written?.selected == true) R.string.own_rewrite_long_selected else R.string.own_rewrite_long)
            how == Rewriter.End.Failed || how == Rewriter.End.Done && text.isEmpty() -> context.getString(R.string.own_rewrite_failed)
            text.isEmpty() -> context.getString(R.string.own_rewrite_reading)
            else -> text
        }, 16f, if (text.isEmpty()) R.color.quiet else R.color.ink).apply {
            setPadding(dp(8f), dp(4f), dp(8f), dp(12f))
            // Not while it grows, or every word would be read out again.
            if (how != null) accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val roll = ScrollView(context).apply { addView(words); isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(dp(16f)) }
        // The page itself scrolls too: this one keeps the finger.
        roll.setOnTouchListener { view, _ -> view.parent.requestDisallowInterceptTouchEvent(true); false }
        shown = words
        // However long the text is, it scrolls between the title and the buttons.
        val between = object : FrameLayout(context) {
            override fun onMeasure(width: Int, height: Int) = super.onMeasure(width,
                if (MeasureSpec.getMode(height) == MeasureSpec.EXACTLY) height else MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY))
        }
        page.addView(between.apply { addView(roll, -1, -1) }, LinearLayout.LayoutParams(-1, 0, 1f))
        val again = key(context.getString(if (how == null) R.string.own_rewrite_stop else R.string.own_rewrite_other), false) { back() }
        val put = key(context.getString(R.string.own_rewrite_replace), true) { replace() }
        put.isEnabled = how == Rewriter.End.Done && text.isNotEmpty()
        put.alpha = if (put.isEnabled) 1f else 0.4f
        page.addView(line(listOf(again, put)), LinearLayout.LayoutParams(-1, dp(52f)))
    }

    private fun replace() {
        val undo = ime.currentInputConnection?.let { written?.replace(it, text, ime.engine.selectionStart, ime.engine.selectionEnd) }
        close()
        ime.rewritten(undo)
    }

    private fun line(keys: List<View>) = LinearLayout(context).apply {
        keys.forEach { addView(it, LinearLayout.LayoutParams(0, -1, 1f)) }
    }

    private fun label(words: String, size: Float, color: Int) = TextView(context).apply {
        text = words; setTextSize(TypedValue.COMPLEX_UNIT_DIP, size); useInter(400); setTextColor(context.getColor(color))
        setLineSpacing(0f, 1.15f)
    }

    private fun key(words: String, main: Boolean, act: () -> Unit) = TextView(context).apply {
        text = words
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f); useInter(500); gravity = Gravity.CENTER
        maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        setTextColor(context.getColor(if (main) R.color.accent_ink else R.color.ink))
        val gap = dp(3.5f)
        fun shape(color: Int) = InsetDrawable(GradientDrawable().apply { cornerRadius = look.corner * density; setColor(color) }, gap)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(if (main) pressedAccent else context.getColor(R.color.pressed)))
            addState(intArrayOf(), shape(context.getColor(if (main) R.color.accent else R.color.key)))
        }
        // After the background, which brings its own: the words keep off the key's edge.
        setPadding(gap + dp(12f), 0, gap + dp(12f), 0)
        isFocusable = true
        setOnClickListener { act() }
    }

    private companion object { val SPACE = Regex("\\s+") }
}
