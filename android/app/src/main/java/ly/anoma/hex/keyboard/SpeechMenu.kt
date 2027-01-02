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
        Home(R.string.keyboard_menu), Tools(R.string.keyboard_menu_all_tools),
        Style(R.string.keyboard_menu_style), Language(R.string.settings_dictation_language),
        NextDictation(R.string.keyboard_menu_next_dictation), Feedback(R.string.keyboard_menu_feedback),
        Accents(R.string.keyboard_menu_accents), Clipboard(R.string.keyboard_menu_clipboard),
        Grammar(R.string.grammar), Edit(R.string.own_edit), Rewrite(R.string.own_rewrite),
        Arrange(R.string.arrange), PostReview(R.string.post_review),
        Expanded(R.string.expanded_suggestions),
    }
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val surface = MenuSettingsSurface(context,body)
    private var toolParent = Page.Home
    private var toolParentScroll = 0
    private var homeScroll = 0
    private var page = Page.Home
    /** Labs › Keyboard › Clipboard history's page; [direct]: opened from the strip's tool, so going back leaves the menu. */
    private val clipboard = ClipboardPage(context, body, paste = { close(); ime.pasteCopied(it) }, redraw = { show(Page.Clipboard) },
        pictures = { ime.pictures.recent() }, pastePicture = { close(); ime.pictures.paste(it) }, secureField = { ime.engine.secure })
    private val edit = ly.anoma.hex.own.EditPage(context, body, ime)
    private val rewrite = ly.anoma.hex.own.RewritePage(context, body, ime, redraw = { show(Page.Rewrite) }, close)
    private val post=ly.anoma.hex.own.DictationReviewPage(context,body,ime::finishPostReview,ime::stopPostReview)
    private val arrange = ly.anoma.hex.own.ArrangePage(context,ime)
    private var direct = false
    private val prefs get() = ime.preferences
    init { addView(body); isFillViewport = true }
    private fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun onOff(on: Boolean) = s(if (on) R.string.keyboard_on else R.string.keyboard_off)
    fun home() = show(Page.Home)
    /** A bounded scrollable grid in the existing IME menu, with adaptive
     * columns and wrapping words. No floating window or new editor. */
    fun expandedPage(choices:List<KeyboardEngine.ExpandedChoice>,pick:(KeyboardEngine.ExpandedChoice)->Unit){
        show(Page.Expanded)
        val width=resources.configuration.screenWidthDp
        val columns=if(width>=540&&resources.configuration.fontScale<=1.2f)3 else if(width>=280&&resources.configuration.fontScale<=1.5f)2 else 1
        body.setPadding(dp(6),dp(4),dp(6),dp(6))
        if(choices.isEmpty()){
            row(s(R.string.expanded_suggestions_empty),""){close()}
            return
        }
        for(entries in choices.chunked(columns)){
            val line=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL}
            for(choice in entries){
                val slot=choice.slot
                val label=TextView(context).apply{
                    text=slot.text
                    contentDescription=when(slot.kind){
                        ly.anoma.hex.typing.Suggestion.Kind.Fix->context.getString(R.string.keyboard_correction,slot.text)
                        ly.anoma.hex.typing.Suggestion.Kind.Typed->context.getString(R.string.keyboard_keep,slot.text)
                        else->context.getString(R.string.keyboard_suggest,slot.text)
                    }
                    setTextSize(TypedValue.COMPLEX_UNIT_SP,16f);useInter(500)
                    setTextColor(context.hexColor(R.color.ink));gravity=Gravity.CENTER
                    minimumHeight=dp(48);setPadding(dp(8),dp(8),dp(8),dp(8));isFocusable=true
                    background=android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(context.hexColor(R.color.pressed)),
                        android.graphics.drawable.GradientDrawable().apply{setColor(context.hexColor(R.color.key));cornerRadius=dp(14).toFloat()},null)
                    setOnClickListener{pick(choice)}
                }
                line.addView(label,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
            }
            repeat(columns-entries.size){line.addView(android.view.View(context).apply{importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO},LinearLayout.LayoutParams(0,-2,1f))}
            body.addView(line,LinearLayout.LayoutParams(-1,-2))
        }
    }

    private fun dispatch(tool: BarTool) {
        toolParent = if (page == Page.Tools) Page.Tools else Page.Home
        toolParentScroll = scrollY
        use(tool)
    }
    fun language() = show(Page.Language)
    fun accents(values: List<String>, pick: (String) -> Unit) {
        page = Page.Accents; title(s(page.title)); body.removeAllViews(); body.setPadding(0,0,0,0); scrollTo(0, 0)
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
        when {
            page == Page.Home || page == Page.Accents || page == Page.Expanded -> close()
            page == Page.Clipboard || page == Page.Edit || page == Page.Rewrite || reviewing ->
                if (direct) close() else showAt(toolParent,toolParentScroll)
            else -> showAt(Page.Home,homeScroll)
        }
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
        rewrite.leave(); grammar.leave(); arrange.leave(); toolParent = Page.Home; toolParentScroll = 0; homeScroll = 0
        if(page==Page.PostReview){ime.abandonPostReview();post.clear();body.removeAllViews();page=Page.Home}
        if(page==Page.Expanded){body.removeAllViews();page=Page.Home}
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
        val settings = next in setOf(Page.Home,Page.Tools,Page.Style,Page.Language,Page.NextDictation,Page.Feedback,Page.Arrange)
        body.setPadding(0,if (settings) dp(4) else 0,0,if (settings) dp(8) else 0)
        when (next) {
            Page.Home -> {
                // User-defined order remains the source of truth. The first
                // row is reachable immediately; a labelled complete list is
                // one tap away instead of pushing every setting below four grids.
                val tools = BarTool.now(ime, compact = false, all = true)
                surface.section(R.string.keyboard_menu_shortcuts) {
                    if (tools.isNotEmpty())
                        custom(toolGrid(context,tools.take(4),::dispatch,multiline = true))
                    entry(s(R.string.keyboard_menu_all_tools),resources.getQuantityString(R.plurals.keyboard_menu_tools_count,tools.size,tools.size)) { navigate(Page.Tools) }
                }
                surface.section(R.string.settings_dictation) {
                    entry(s(R.string.settings_dictation_language),prefs.language?.label ?: automatic()) { navigate(Page.Language) }
                    entry(s(R.string.keyboard_menu_style),s(prefs.style.label)) { navigate(Page.Style) }
                    if (prefs.translation && prefs.translatable)
                        entry(s(R.string.keyboard_menu_next_dictation),
                            s(if (ime.nextEnglish != false) R.string.keyboard_paste_english else R.string.keyboard_paste_spoken)) {
                            navigate(Page.NextDictation)
                        }
                    val cleanSupported = (prefs.language?.let { listOf(it) } ?: prefs.automaticCandidates)
                        .any { SpokenCleanup.supports(it.code) }
                    toggle(s(R.string.keyboard_menu_clean),prefs.clean,default = true,enabled = cleanSupported,
                        note = if (cleanSupported) null else s(R.string.keyboard_menu_clean_unavailable)) {
                        prefs.clean = !prefs.clean; refreshHome()
                    }
                    // Match the full Output and formatting page's availability:
                    // a saved translation preference is not active outside Spanish.
                    toggle(s(R.string.keyboard_menu_translate),prefs.translation,default = false,enabled = prefs.translatable,
                        note = s(when {
                            !prefs.translatable -> R.string.settings_translate_needs_spanish
                            prefs.candidates.isNotEmpty() -> R.string.settings_translate_heard
                            else -> R.string.settings_translate_detail
                        })) {
                        prefs.translation = !prefs.translation; ime.nextEnglish = null; refreshHome()
                    }
                }
                surface.section(R.string.keyboard_menu_keyboard_controls) {
                    entry(s(R.string.settings_bar_tools),note = s(R.string.settings_bar_tools_note)) { navigate(Page.Arrange) }
                    entry(s(R.string.keyboard_menu_feedback),note = s(R.string.keyboard_menu_feedback_summary)) { navigate(Page.Feedback) }
                    entry(s(R.string.keyboard_menu_full_settings),icon = R.drawable.ic_settings) { dispatch(BarTool.Settings) }
                }
                surface.section(R.string.keyboard_menu_system_actions) {
                    // Android's own volume panel; no change before the person moves its slider.
                    if (ime.feedback.volumeInMenu) entry(s(R.string.keyboard_menu_volume),navigate = false) { close(); showVolumePanel() }
                    if (ime.feedback.voiceBarFromMenu && !ime.engine.secure)
                        entry(s(R.string.voice_only),navigate = false) { close(); ime.collapseKeys() }
                    entry(s(R.string.keyboard_next),navigate = false) { close(); ime.nextIme() }
                }
            }
            Page.Tools -> {
                val tools = BarTool.now(ime, compact = false, all = true)
                surface.note(s(R.string.keyboard_menu_tools_note))
                surface.card {
                    tools.forEach { tool ->
                        entry(s(tool.title),
                            if (tool == BarTool.Private) onOff(ly.anoma.hex.own.PrivateTyping.on(ime)) else "",
                            icon = tool.icon, navigate = false) { dispatch(tool) }
                    }
                }
            }
            Page.Feedback -> {
                val f = ime.feedback
                surface.section(R.string.keyboard_menu_feedback) {
                    toggle(s(R.string.keyboard_menu_popups),f.popups,default = true) { f.popups = !f.popups; show(next) }
                    toggle(s(R.string.keyboard_menu_haptics),f.haptics,default = true) { f.haptics = !f.haptics; show(next) }
                }
            }
            Page.Style -> surface.card {
                Style.entries.forEach { value -> choice(s(value.label),prefs.style == value) {
                    prefs.style = value; showAt(Page.Home,homeScroll)
                } }
            }
            Page.Language -> {
                // Recent-first is the existing opt-in order; selecting a
                // language still applies to the actual preference and closes.
                val recent = ime.feedback.recentLanguagesFirst
                val languages = if (recent) DictationLanguage.recentFirst(prefs.recentLanguages) else DictationLanguage.entries
                surface.card { (listOf(null) + languages).forEach { value ->
                    choice(value?.label ?: automatic(choices = true),prefs.language == value) {
                        prefs.language = value; ime.nextEnglish = null
                        if (recent && value != null) prefs.recentLanguages = DictationLanguage.recorded(prefs.recentLanguages, value)
                        close()
                    }
                } }
            }
            Page.NextDictation -> surface.card {
                listOf(true,false).forEach { english ->
                    choice(s(if (english) R.string.keyboard_paste_english else R.string.keyboard_paste_spoken),
                        (ime.nextEnglish ?: true) == english) { ime.nextEnglish = english; close() }
                }
            }
            Page.Accents,Page.Expanded -> Unit
            Page.Clipboard -> clipboard.fill()
            Page.Edit -> edit.fill()
            Page.Grammar -> grammar.fill(body, { show(Page.Grammar) }, close)
            Page.Rewrite -> rewrite.fill()
            Page.PostReview -> post.draw(ime.postTake)
            Page.Arrange -> arrange.fill(surface) { show(Page.Arrange) }
        }
    }

    private fun navigate(next: Page) {
        homeScroll = scrollY
        show(next)
    }
    private fun showAt(next: Page, offset: Int) {
        show(next)
        post { if (page == next && isShown) scrollTo(0,offset) }
    }
    private fun refreshHome() = showAt(Page.Home,scrollY)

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
