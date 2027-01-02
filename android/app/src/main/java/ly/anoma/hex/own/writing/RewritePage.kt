package ly.anoma.hex.own

import android.content.Context
import android.graphics.drawable.InsetDrawable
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
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.useInter
import java.util.Locale
import kotlin.math.roundToInt

/** The Hex menu's Rewrite page: what to do with the text, then the new text as it is written, which goes into the field only
 * when Replace is tapped. Change again works on that new text, and Back takes one step back. A tap, a typed change and a
 * spoken one all come through [start]. [redraw] fills the page anew. */
internal class RewritePage(private val context: Context, private val body: LinearLayout, private val ime: HexKeyboard,
                           private val redraw: () -> Unit, private val close: () -> Unit) {
    private val density = context.resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())
    private var written: Written? = null
    /** What was asked, null while choosing. */
    private var asks: String? = null
    private var turn = 0
    /** The versions that were changed again, the newest last. Empty: the field's own text. */
    private val steps = ArrayDeque<String>()
    private val base get() = steps.lastOrNull() ?: written?.text.orEmpty()
    private var noSamples = false
    private var translationPicking = false
    private var translationSourcePicking = false
    private var translationSource: String? = null
    private var text = ""
    private var end: Rewriter.End? = null
    private var provider = ""
    private var shown: TextView? = null
    /** The main key while a finger is on it. */

    private fun dp(n: Float) = (density * n).roundToInt()

    fun open() {
        leave()
        ime.engine.unmark()
        ime.emojiSearchIndex.load {}
        written = ime.currentInputConnection?.takeIf { !ime.engine.secure }?.let {
            Written.of(it, ime.engine.selectionStart, ime.engine.selectionEnd)
        }
    }

    /** The page closes or another one opens. */
    fun leave() {
        if (asks != null && end == null) Rewriter.stop()
        Language.leaveWriters()
        asks = null; end = null; text = ""; shown = null; written = null; turn = 0; steps.clear(); noSamples = false
        translationPicking=false;translationSourcePicking=false;translationSource=null
    }

    /** One step back: from a result or a missing model to the choices, then to the version before. False on the first page. */
    fun back(): Boolean {
        when {
            translationSourcePicking -> translationSourcePicking=false
            translationPicking -> translationPicking=false
            noSamples -> noSamples = false
            asks != null -> { if (end == null) Rewriter.stop(); turn = 0; asks = null; end = null; text = "" }
            // The version that was to be changed again, as it was shown.
            steps.isNotEmpty() -> { text = steps.removeLast(); asks = ""; end = Rewriter.End.Done; provider = "" }
            else -> return false
        }
        redraw()
        return true
    }

    /** What to change, typed or said about the last of [versions] of [kept]. Null [what]: nothing after all. */
    fun asked(kept: Written?, versions: List<String>, what: String?) {
        // The field is as it was: nothing was typed into it while somebody asked.
        if (kept != null) written = kept
        steps.clear(); steps.addAll(versions)
        if (what != null && base.isNotEmpty() && written?.long == false) start(what) else redraw()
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
            now == null || now.text.isEmpty() -> tells(page, R.string.own_rewrite_empty)
            now.long -> tells(page, if (now.selected) R.string.own_rewrite_long_selected else R.string.own_rewrite_long)
            noSamples -> tells(page, R.string.rewrite_mine_empty, R.string.rewrite_mine_add) { close(); ime.openSettings(MainActivity.PAGE_WRITING) }
            translationPicking && PhoneWriter.reachable(context) -> translationLanguages(page)
            // An exact change needs no model, so its result comes before asking for one.
            asks != null && (text.isNotEmpty() || end == null || PhoneWriter.reachable(context)) -> result(page)
            !PhoneWriter.reachable(context) -> { tells(page,
                when {
                    !Language.able -> R.string.own_rewrite_unable
                    PhoneWriter.choice(context, false)?.model?.broken(context) == true -> R.string.own_writing_broken
                    else -> R.string.own_rewrite_get
                }, R.string.own_rewrite_open.takeIf { Language.able }) {
                close(); ime.openSettings(MainActivity.PAGE_WRITING)
            }
                // A word or an emoji can still be changed.
                page.addView(line(asking()), LinearLayout.LayoutParams(-1, dp(52f)))
            }
            else -> choices(page, now)
        }
    }

    private fun tells(page: LinearLayout, words: Int, act: Int? = null, tap: () -> Unit = {}) {
        page.addView(label(context.getString(words), 14f, R.color.quiet).apply { gravity = Gravity.CENTER; setPadding(dp(24f), 0, dp(24f), 0) },
            LinearLayout.LayoutParams(-1, 0, 1f))
        if (act != null) page.addView(key(context.getString(act), true, tap), LinearLayout.LayoutParams(-1, dp(52f)))
    }

    private fun choices(page: LinearLayout, now: Written) {
        page.addView(label(context.getString(when {
            steps.isNotEmpty() -> R.string.rewrite_version
            now.selected -> R.string.own_rewrite_selected
            else -> R.string.own_rewrite_whole
        }, base.replace(SPACE, " ")), 13f, R.color.quiet).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8f), 0, dp(8f), 0)
        }, LinearLayout.LayoutParams(-1, dp(28f)))
        val keys = Way.entries.map { way -> key(context.getString(way.title), false) { choose(way) } }.toMutableList()
        val here = Locale.getDefault()
        val language = other(ime.typingLanguage ?: ime.preferences.spoken.code)
        val name = Locale.forLanguageTag(language).getDisplayLanguage(here)
        keys += key(context.getString(R.string.own_rewrite_translate, name), false) { start(Rewriter.translate(language)) }
        keys += key(context.getString(R.string.own_translate_choose), false) {
            translationPicking=true;translationSourcePicking=false;translationSource=null;redraw()
        }
        keys.addAll(asking())
        keys.chunked(3).forEach { three -> page.addView(line(three), LinearLayout.LayoutParams(-1, 0, 1f)) }
    }

    /** Local-model translation, using the existing rewrite/result/Replace route. The
     * ordinary inferred quick-translate tile above remains exactly one tap. */
    private fun translationLanguages(page:LinearLayout){
        val locale=context.resources.configuration.locales[0]
        fun name(code:String)=Locale.forLanguageTag(code).getDisplayLanguage(locale)
        val here=ime.typingLanguage?:ime.preferences.spoken.code
        val suggested=other(here)
        val source=translationSource
        page.addView(label(context.getString(R.string.own_translate_model_note),12f,R.color.quiet).apply{
            maxLines=3;setPadding(dp(8f),dp(4f),dp(8f),dp(4f))
        },LinearLayout.LayoutParams(-1,-2))
        val sourceLabel=context.getString(R.string.own_translate_from,source?.let(::name)?:context.getString(R.string.settings_automatic))
        if(!translationSourcePicking)page.addView(key(sourceLabel,false){translationSourcePicking=true;redraw()},LinearLayout.LayoutParams(-1,dp(44f)))
        val choices=TranslationChoices.languages(locale,source=if(translationSourcePicking)null else source,preferred=if(translationSourcePicking)here else suggested)
        val rows=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL}
        if(translationSourcePicking)rows.addView(key(context.getString(R.string.settings_automatic),source==null){translationSource=null;translationSourcePicking=false;redraw()},LinearLayout.LayoutParams(-1,dp(44f)))
        choices.map{code->key(name(code),if(translationSourcePicking)code==source else code==suggested){
            if(translationSourcePicking){translationSource=code;translationSourcePicking=false;redraw()}
            else {translationPicking=false;translationSourcePicking=false;start(Rewriter.translate(code,source))}
        }}.chunked(2).forEach{rows.addView(line(it),LinearLayout.LayoutParams(-1,dp(44f)))}
        page.addView(ScrollView(context).apply{addView(rows);isVerticalFadingEdgeEnabled=true;setFadingEdgeLength(dp(9f));setOnTouchListener{view,_->view.parent.requestDisallowInterceptTouchEvent(true);false}},LinearLayout.LayoutParams(-1,0,1f))
    }

    /** The two ways to ask in one's own words. Closing the page forgets it, so both take along what they are about. */
    private fun asking(): List<TextView> {
        fun ask(title: Int, how: (Written?, List<String>) -> Unit) = key(context.getString(title), true) {
            val kept = written; val versions = steps.toList()
            close(); how(kept, versions)
        }
        return listOf(ask(R.string.rewrite_type, ime::askForChange),
            ask(R.string.own_rewrite_say, ime::listenForChange).apply { setTag(R.id.own_felt, true) }) // Dictation has cues of its own.
    }

    /** The language to translate into: the second one that is typed, unless the text is in it. */
    private fun other(first: String): String {
        val second = TwoLanguages.second(context, first) ?: return if (first == "en") "es" else "en"
        val writing = ime.engine.writes
        return if (writing == second) first else second
    }

    private fun choose(way: Way) {
        if (way != Way.Mine) return start(way.asks, way.longer)
        val samples = MyVoice.samples(context)
        if (samples.isEmpty()) { noSamples = true; redraw() } else start(way.asks, way.longer, MyVoice.manner(samples))
    }

    private fun start(what: String, longer: Float = 1.6f, manner: String = "") {
        val now = base.ifEmpty { return }
        // "Add some emoji" is the button of that name.
        if (SpokenEdit.wantsEmoji(what)) return choose(Way.Emoji)
        asks = what; text = ""; end = null; provider = ""
        val exact = SpokenEdit.apply(now, what) { name -> ime.emojiSearchIndex.index?.search(name, 1)?.firstOrNull() }
        if (exact != null || !PhoneWriter.reachable(context)) {
            text = exact.orEmpty(); end = if (exact != null) Rewriter.End.Done else Rewriter.End.Failed
            return redraw()
        }
        redraw()
        var mine = 0
        mine = Rewriter.start(ime, what, now, longer = longer, manner = manner, tell = { so ->
            main.post { if (turn == mine) { text = so; shown?.apply { setText(so); setTextColor(context.hexColor(R.color.ink)) } } }
        }, done = { how ->
            val answered = PhoneWriter.rewrite.value
            main.post { if (turn == mine) { end = how; provider = answered; redraw() } }
        })
        turn = mine
    }

    private fun result(page: LinearLayout) {
        val how = end
        if (how != null && provider.isNotEmpty() && how != Rewriter.End.Stopped)
            page.addView(label(provider, 14f, R.color.quiet))
        val words = label(when {
            how == Rewriter.End.NoRoom -> PhoneWriter.shortage(context, false)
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
        val done = how == Rewriter.End.Done && text.isNotEmpty()
        val again = key(context.getString(if (how == null) R.string.own_rewrite_stop else if (done) R.string.rewrite_again else R.string.own_rewrite_other), false) {
            if (done) { steps.addLast(text); asks = null; end = null; text = ""; turn = 0; redraw() } else back()
        }
        val put = key(context.getString(R.string.own_rewrite_replace), true) { replace() }
        put.isEnabled = done
        put.alpha = if (put.isEnabled) 1f else 0.4f
        page.addView(line(listOf(again, put)), LinearLayout.LayoutParams(-1, dp(52f)))
    }

    private fun replace() {
        // What the person changed in a dictation is learned from until now. What a model changes never is.
        ime.engine.settleDictation()
        val undo = ime.currentInputConnection?.let { written?.replace(it, text, ime.engine.selectionStart, ime.engine.selectionEnd) }
        close()
        ime.rewritten(undo)
    }

    private fun line(keys: List<View>) = LinearLayout(context).apply {
        keys.forEach { addView(it, LinearLayout.LayoutParams(0, -1, 1f)) }
    }

    private fun label(words: String, size: Float, color: Int) = TextView(context).apply {
        text = words; setTextSize(TypedValue.COMPLEX_UNIT_DIP, size); useInter(400); setTextColor(context.hexColor(color))
        setLineSpacing(0f, 1.15f)
    }

    private fun key(words: String, main: Boolean, act: () -> Unit) = TextView(context).apply {
        text = words
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); useInter(500); gravity = Gravity.CENTER
        maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        setTextColor(context.hexColor(if (main) R.color.accent_ink else R.color.ink))
        val gap = dp(3.5f)
        background = InsetDrawable(ExpressiveShape(context.hexColor(if (main) R.color.accent else R.color.key),
            context.hexColor(if (main) R.color.accent_ink else R.color.ink), density, 12f), gap)
        // After the background, which brings its own: the words keep off the key's edge.
        setPadding(gap + dp(6f), 0, gap + dp(6f), 0)
        isFocusable = true
        setOnClickListener { act() }
    }

    private companion object { val SPACE = Regex("\\s+") }
}
