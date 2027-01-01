package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.content.Context
import android.media.AudioManager
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.label
import ly.anoma.hex.own.BarTool
import ly.anoma.hex.own.fadeIn
import ly.anoma.hex.own.fill
import ly.anoma.hex.own.toolGrid
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SpokenCleanup
import ly.anoma.hex.speech.Style
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Stays inside the IME window; opening a choice never changes the active editor. */
internal class SpeechMenu(context: Context, private val ime: HexKeyboard,
                          private val grammar: ly.anoma.hex.own.GrammarReview,
                          private val title: (String) -> Unit, private val close: () -> Unit,
                          private val use: (BarTool) -> Unit) : ScrollView(context) {
    private enum class Page(val title: Int) {
        Home(R.string.keyboard_menu), Style(R.string.keyboard_menu_style), Language(R.string.keyboard_menu_language),
        NextDictation(R.string.keyboard_menu_next_dictation), Feedback(R.string.keyboard_menu_feedback),
        Accents(R.string.keyboard_menu_accents), Clipboard(R.string.keyboard_menu_clipboard),
        Grammar(R.string.grammar), Edit(R.string.own_edit), Rewrite(R.string.own_rewrite),
        Arrange(R.string.arrange), PostReview(R.string.post_review),
    }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var page = Page.Home
    /** Labs › Keyboard › Clipboard history's page; [direct]: opened from the strip's tool, so going back leaves the menu. */
    private val clipboard = ClipboardPage(context, body, paste = { close(); ime.pasteCopied(it) }, redraw = { show(Page.Clipboard) },
        pictures = { ime.pictures.recent() }, pastePicture = { close(); ime.pictures.paste(it) }, secureField = { ime.engine.secure })
    private val edit = ly.anoma.hex.own.EditPage(context, body, ime)
    private val rewrite = ly.anoma.hex.own.RewritePage(context, body, ime, redraw = { show(Page.Rewrite) }, close)
    private val post=ly.anoma.hex.own.DictationReviewPage(context,body,ime::finishPostReview,ime::stopPostReview)
    private val arrange = ly.anoma.hex.own.ArrangePage(context, body, ime)
    private var direct = false
    private val prefs get() = ime.preferences
    init { addView(body); isFillViewport = true }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun more(value: String) = context.getString(R.string.keyboard_menu_more_value, value)
    private fun onOff(on: Boolean) = s(if (on) R.string.keyboard_on else R.string.keyboard_off)
    private val chosen get() = s(R.string.keyboard_menu_chosen)
    fun home() = show(Page.Home)
    fun language() = show(Page.Language)
    fun accents(values: List<String>, pick: (String) -> Unit) {
        page = Page.Accents; title(s(page.title)); body.removeAllViews(); scrollTo(0, 0)
        values.forEach { v -> row(v, "") { pick(v) } }
    }
    /** Automatic with the language it dictates in now, in that language's own name ("Automatic · English"): it
     * follows the keyboard layout or the phone, never the speech, so the menu says which one it is. With Labs › Automatic
     * listens for the language choosing among several, it names none ("Automatic"), and its entry in the list names
     * them all ([choices]: "Automatic · English, Español"). */
    private fun automatic(choices: Boolean = false): String {
        val among = prefs.automaticCandidates
        if (among.size <= 1) return s(R.string.keyboard_menu_automatic) + " · " + among.first().label
        return s(R.string.keyboard_menu_automatic) + if (choices) " · " + among.joinToString(s(R.string.language_list_separator)) { it.label } else ""
    }
    /** More characters came from a key, so going back leaves the menu. */
    fun back() {
        if(page==Page.PostReview){close();return}
        if (page == Page.Rewrite && rewrite.back()) return
        if (page == Page.Home || page == Page.Accents || (page == Page.Clipboard || page == Page.Edit || page == Page.Rewrite || reviewing) && direct) close() else home()
    }
    fun clipboardPage(direct: Boolean) {
        this.direct = direct; clipboard.holding = null; show(Page.Clipboard)
    }

    fun editPage(direct: Boolean) { this.direct = direct; edit.open(); show(Page.Edit) }
    val reviewing get() = page == Page.Grammar
    val usesDraft get() = reviewing || page == Page.PostReview || page == Page.Rewrite || page == Page.Edit || page == Page.Clipboard
    fun grammarPage(direct: Boolean) { this.direct = direct; grammar.open(); show(Page.Grammar) }
    fun rewritePage(direct: Boolean) { this.direct = direct; rewrite.open(); show(Page.Rewrite) }
    fun rewriteAsked(kept: ly.anoma.hex.own.Written?, versions: List<String>, what: String?) = rewrite.asked(kept, versions, what)
    fun postReview(){direct=true;show(Page.PostReview)}
    fun postUpdated(){if(page==Page.PostReview)post.draw(ime.postTake)}
    /** The menu is gone: nothing goes on behind it. */
    fun closed() {
        rewrite.leave(); grammar.leave(); arrange.leave()
        if(page==Page.PostReview){ime.abandonPostReview();post.clear();body.removeAllViews();page=Page.Home}
        if (reviewing) body.removeAllViews()
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); closed() }
    fun selectionMoved(start: Int, end: Int) { if (page == Page.Edit) edit.moved(start, end) }

    private fun show(next: Page) {
        // The Clipboard page redraws in place after a hold, Pin or Clear: it keeps its scroll.
        val again = (next == Page.Clipboard || next == Page.Arrange) && page == next
        if (next != page && alpha == 1f) body.fadeIn()
        if (reviewing && next != page) grammar.leave()
        if (page == Page.Rewrite && next != page) rewrite.leave()
        if (page == Page.Arrange && next != page) arrange.leave()
        if(page==Page.PostReview&&next!=page){ime.abandonPostReview();post.clear()}
        page = next; title(s(next.title)); body.removeAllViews(); if (!again) scrollTo(0, 0)
        when (next) {
            Page.Home -> {
                body.addView(toolGrid(context, BarTool.now(ime, compact = false, all = true), use))
                row(s(R.string.arrange), s(R.string.keyboard_menu_arrow)) { show(Page.Arrange) }
                row(s(R.string.keyboard_menu_style), more(s(prefs.style.label))) { show(Page.Style) }
                row(s(R.string.keyboard_menu_language), more(prefs.language?.label ?: automatic())) { show(Page.Language) }
                if (prefs.translation && prefs.translatable)
                    row(s(R.string.keyboard_menu_next_dictation),
                        more(s(if (ime.nextEnglish != false) R.string.keyboard_paste_english else R.string.keyboard_paste_spoken))) {
                        show(Page.NextDictation)
                    }
                row(s(R.string.keyboard_menu_feedback), s(R.string.keyboard_menu_arrow)) { show(Page.Feedback) }
                // Cleanup repairs English, Spanish, German, Norwegian and Indonesian: another language says so rather
                // than an On that would never run (SpokenCleanup.supports).
                if ((prefs.language?.let { listOf(it) } ?: prefs.automaticCandidates).any { SpokenCleanup.supports(it.code) })
                    row(s(R.string.keyboard_menu_clean), onOff(prefs.clean)) { prefs.clean = !prefs.clean; home() }
                else row(s(R.string.keyboard_menu_clean), s(R.string.keyboard_menu_clean_unavailable)) {}
                row(s(R.string.keyboard_menu_translate), onOff(prefs.translation)) {
                    prefs.translation = !prefs.translation; ime.nextEnglish = null; home()
                }
                // Labs › Keyboard › Volume in the Hex menu: Android's own volume panel, as a volume key shows it. The
                // volume stays as it is until the person moves a slider; the keyboard and its field stay open.
                if (ime.feedback.volumeInMenu) row(s(R.string.keyboard_menu_volume), "") { close(); showVolumePanel() }
                // Labs › Keyboard › Voice bar from the Hex menu: the keys collapse into a dictation bar in this field.
                if (ime.feedback.voiceBarFromMenu && !ime.engine.secure)
                    row(s(R.string.voice_only), "") { close(); ime.collapseKeys() }
                // The system's own switcher sits in the navigation bar; this reaches the next keyboard without it.
                row(s(R.string.keyboard_next), "") { close(); ime.nextIme() }
            }
            Page.Feedback -> {
                val f = ime.feedback
                row(s(R.string.keyboard_menu_popups), onOff(f.popups)) { f.popups = !f.popups; show(next) }
                row(s(R.string.keyboard_menu_haptics), onOff(f.haptics)) { f.haptics = !f.haptics; show(next) }
            }
            Page.Style -> Style.entries.forEach { value -> row(s(value.label), if (prefs.style == value) chosen else "") {
                prefs.style = value; home()
            } }
            // Labs › Keyboard › Recent languages first: the last languages picked here lead, after Automatic. Off, the
            // order is fixed and nothing is recorded.
            Page.Language -> {
                val recent = ime.feedback.recentLanguagesFirst
                val languages = if (recent) DictationLanguage.recentFirst(prefs.recentLanguages) else DictationLanguage.entries
                (listOf(null) + languages).forEach { value ->
                    row(value?.label ?: automatic(choices = true), if (prefs.language == value) chosen else "") {
                        prefs.language = value; ime.nextEnglish = null
                        if (recent && value != null) prefs.recentLanguages = DictationLanguage.recorded(prefs.recentLanguages, value)
                        close()
                    }
                }
            }
            Page.NextDictation -> listOf(true, false).forEach { english ->
                row(s(if (english) R.string.keyboard_paste_english else R.string.keyboard_paste_spoken),
                    if ((ime.nextEnglish ?: true) == english) chosen else "") {
                    ime.nextEnglish = english; close()
                }
            }
            Page.Accents -> Unit
            Page.Clipboard -> clipboard.fill()
            Page.Edit -> edit.fill()
            Page.Grammar -> grammar.fill(body, { show(Page.Grammar) }, close)
            Page.Rewrite -> rewrite.fill()
            Page.PostReview -> post.draw(ime.postTake)
            Page.Arrange -> arrange.fill(::row) { show(Page.Arrange) }
        }
    }

    /** Android chooses the stream (media while something plays, else its default), as a volume key would; ADJUST_SAME
     * changes nothing, so it needs no permission or Do Not Disturb access. */
    private fun showVolumePanel() {
        context.getSystemService(AudioManager::class.java)?.adjustSuggestedStreamVolume(
            AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
    }

    private fun row(label: String, value: String, click: () -> Unit) {
        val line = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(4))
            minimumHeight = dp(44); isFocusable = true
            contentDescription = if (value.isEmpty()) label else label + ", " + value.trimEnd(' ', '›')
            setOnClickListener { click() }
        }
        fun text(s: String, weight: Int, color: Int) = TextView(context).apply {
            text = s; setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f); useInter(weight); includeFontPadding = false
            setTextColor(context.hexColor(color)); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        line.addView(text(label, 500, R.color.ink), LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(text(value, 450, R.color.quiet))
        body.addView(line)
    }
}
