package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexLightBars

import ly.anoma.hex.own.hexColor

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.diagnostics.Diagnostics
import ly.anoma.hex.own.use
import ly.anoma.hex.own.run
import ly.anoma.hex.own.AnywhereLink
import ly.anoma.hex.own.AnywhereService
import ly.anoma.hex.own.Backdrop
import ly.anoma.hex.own.Crashes
import ly.anoma.hex.own.DictationProcess
import ly.anoma.hex.own.DictationReview
import ly.anoma.hex.own.Habits
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.Nearby
import ly.anoma.hex.own.Pictures
import ly.anoma.hex.own.PrivateTyping
import ly.anoma.hex.own.SaidAddress
import ly.anoma.hex.own.SaidLately
import ly.anoma.hex.own.Themes
import ly.anoma.hex.speech.SpeechOutcomeMetrics
import ly.anoma.hex.speech.LOW_MEMORY_NOTE
import ly.anoma.hex.speech.MIC_MUTED_NOTE
import ly.anoma.hex.speech.Signature
import ly.anoma.hex.speech.SpeechModel
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.keepAwake
import ly.anoma.hex.speech.swipeUnreadableIn
import ly.anoma.hex.speech.typingLayout
import ly.anoma.hex.typing.AdaptiveTouchStore
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.updates.Updates

/** The input method: the editor's lifecycle, the views and dictation. Typing lives in [KeyboardEngine]. */
/** Dictation's notes arrive from MicCapture as English sentences: the ones a person sees, in the phone's
 * language (one not listed here shows as it is). */
internal fun Context.speechNote(note: String?) = when (note) {
    "Allow the microphone in " + ly.anoma.hex.BuildConfig.APP_TITLE -> getString(R.string.keyboard_hint_microphone)
    "Microphone unavailable. Try again." -> getString(R.string.keyboard_note_microphone)
    "Couldn’t transcribe. Try again." -> getString(R.string.keyboard_note_transcribe)
    "No speech heard" -> getString(R.string.keyboard_note_no_speech)
    MIC_MUTED_NOTE -> getString(R.string.keyboard_note_mic_muted)
    "Speech model unavailable" -> getString(R.string.keyboard_note_model)
    "Stopped at 10 minutes" -> getString(R.string.keyboard_note_minute)
    LOW_MEMORY_NOTE -> getString(R.string.keyboard_note_low_memory)
    else -> note
}

class HexKeyboard : InputMethodService() {
    private var view: KeyboardView? = null
    /** Labs › Keyboard › Voice-only mode's bar, in place of the keyboard while the voice subtype is current. */
    private var bar: VoiceBarView? = null
    /** The subtype the system last announced; a fresh bind may announce none, so [subtypeMode] asks the manager. */
    private var currentSubtype: InputMethodSubtype? = null
    /** The bar asked to go back for this dictation: its note won't ask again, and only ✕ forces a retry. */
    private var left = false
    /** Posted after a failed dictation's note, so the note is read before the keyboard comes back. */
    private val pendingLeave = Runnable { leaveVoiceOnly() }
    /** The current subtype's mode, "voice" for Labs › Keyboard › Voice-only mode's subtype. */
    private fun subtypeMode(): String? {
        val manager = getSystemService(InputMethodManager::class.java).currentInputMethodSubtype
        if (manager != null) currentSubtype = manager
        return (manager ?: currentSubtype)?.mode
    }
    /** The bar's mode, asked only while the lab is on: with it off the system query never runs. */
    private fun voiceOnly(subtype: InputMethodSubtype? = null) =
        feedback.voiceOnly && VoiceOnly.shows(true, subtype?.mode ?: subtypeMode())
    /** The keys are hidden: by the recording strip until Show keyboard, or by the Hex menu's Voice only for this showing. */
    private var collapsed = false
    /** What the input view should be: null for the keys, false for the voice subtype's bar, true for the collapsed bar.
     * The voice subtype's bar wins, and a password field always gets its keys. */
    private fun barKind(subtype: InputMethodSubtype? = null): Boolean? = when {
        voiceOnly(subtype) -> false
        VoiceOnly.collapses(feedback.voiceBarFromMenu || feedback.voiceBarStays || onSwitch(), collapsed, engine.secure) -> true
        else -> null
    }
    /** Whether a new showing starts as the collapsed bar: left that way, or Labs › Keyboard › Open as the voice bar, or Voice bar from
     * the keyboard switcher. */
    private fun opensCollapsed() = feedback.voiceBarStays || onSwitch() || VoiceOnly.opensCollapsed(feedback.voiceBarFromMenu, feedback.voiceBarFirst)
    /** Labs › Keyboard › Voice bar from the keyboard switcher: when the collapsed bar listens by itself and goes back. */
    private val switcher by lazy { SwitcherBar(feedback.staysOnHex) }
    private fun onSwitch() = SwitcherBar.applies(feedback.voiceOnly, feedback.voiceBarOnSwitch)
    /** That lab, or Voice-only mode under it, was switched with Hex already in use: nothing records by itself, and Hex stays. */
    private fun switcherChanged() {
        switcher.waitForTap()
        feedback.staysOnHex = onSwitch()
        collapsed = opensCollapsed()
    }
    /** The collapsed bar starts listening as it opens, with that lab on. */
    private fun listenOnOpen() {
        if (onSwitch() && bar?.collapsed == true && switcher.startsListening() && capture.canStart) beginVoice()
    }
    private lateinit var capture: KeyboardCapture
    /** The field dictations are spoken in, so a text only ever goes back into its own. */
    private val field = DictationField()
    internal val editorSession get() = field.current
    internal fun acceptsPaste(session: Int) = field.takes(session, currentInputConnection != null, engine.secure)
    internal fun acceptsSpeech(number:Int,input:InputConnection)=!engine.exerciseField&&
        field.takes(number,currentInputConnection!=null,engine.secure)&&currentInputConnection===input
    internal fun canMeasureSpeech()=engine.previewsAllowed
    internal fun canLogSpeech()=engine.measureField()
    internal fun speechStatus(phase:SpeechPhase,note:String?)=showStatus(phase,note)
    internal fun speechLevel(level:Float)=showLevel(level)
    internal fun speechWords(words:String,owner:Int){
        if(field.takes(owner,currentInputConnection!=null,engine.secure)&&Moves.of(this).liveWords){
            val shown=if(liveEdits)voiceEdit.live(words)else words
            bar?.heard(shown)?:view?.heard(shown)
        }
    }
    internal fun speechDelivered(text:String,raw:String,options:SpeechOptions,number:Int){
        if(viewing&&isInputViewShown)commitSpeech(text,raw,options,number)
        else deliverSpeech(text,raw,options,number,allowVoiceEdits=false)
    }
    internal fun anywhereOwnsCapture()=capture.ownsGlobal(this)
    internal val preferences by lazy { SpeechPreferences(this) }
    internal val earlierSpeechPending get() = capture.awaitingEarlier
    internal val recordingLanguage get() = capture.spokenLanguage ?: preferences.spoken
    internal var nextEnglish: Boolean? = null
    /** The options the dictation in flight started with: its language decides mid-sentence case. */
    internal val feedback by lazy { TypingPreferences(this) }
    /** The layout the keys draw: the pinned one, unless it is a Labs layout (العربية, 한국어) whose switch is off
     * (it stays pinned, so turning the lab back on restores it), else the dictation language's own, else English's. */
    internal val layoutLanguage get() = feedback.pinnedLayout ?: preferences.spoken.layout ?: Spoken.English
    /** The keys' typing model, or none when the layout is only English's stand-in for a dictation language
     * without one: English keys and accents, but no English next words or autocorrections for its text. A pinned
     * العربية or 한국어 reads like Русский: no model of its own, and nothing English in its place. */
    internal val typingLanguage get() = typingLayout(feedback.pinnedLayout, preferences.spoken)?.layoutCode
    // Android's personal dictionary is read off the main thread, and again whenever it changes.
    private val words = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue(),
        { Thread(it, "Hex personal words") }, ThreadPoolExecutor.DiscardPolicy())
    private val main = Handler(Looper.getMainLooper())
    private val dictionary = KeyboardDictionary(this, words, main, { viewing }, { view })
    private val hints = KeyboardHints(this, words, main)
    private val chips = if (Build.VERSION.SDK_INT >= 30) AutofillChips(this, { feedback.passwordManagerSuggestions && barKind() == null }, { view }) else null
    private val hardwareKeys = HardwareKeyHandler(this, { view }, { bar != null }, { capture.phase })
    internal val grammarWorker: java.util.concurrent.Executor get() = words
    internal val editorPreview = EditorPreview(this)
    internal val engine by lazy { createTypingEngine(words, dictionary::learnWord, ::swipeUnavailable) }
    /** Labs › Keyboard › Emoji search's index, read the first time a search opens. */
    internal val emojiSearchIndex by lazy { EmojiSearchIndex(assets, words) }
    private val touchChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "revision" || key == "private" || key == "reset") {
            if (key == "revision" && isInputViewShown) engine.profileChanged()
            else engine.adaptiveTouchChanged()
        }
    }
    private val typingChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == TypingPreferences.SUGGEST_SWEAR_WORDS) engine.swearWordsChanged()
        if (key == TypingPreferences.KEY_COLORS || key == TypingPreferences.KEY_COLOR) recolor()
        if (key == TypingPreferences.NUMBER_ROW) { engine.numberRowChanged(); rebuildView() }
        if (key == TypingPreferences.SWIFTKEY_LAYOUT) engine.swiftKeyLayoutChanged()
        if (key == TypingPreferences.COMPACT_GERMAN) engine.compactGermanChanged()
        if (key == TypingPreferences.HUNGARIAN_QWERTY) engine.hungarianQwertyChanged()
        if (key == TypingPreferences.SPLIT_UNFOLDED) engine.splitChanged()
        // Labs › Keyboard › Arabic layout: turning it on or off draws العربية's keys, or the layout it falls back to.
        if (key == TypingPreferences.ARABIC_LAYOUT || key == TypingPreferences.KOREAN_LAYOUT) engine.configureTyping()
        if (key == TypingPreferences.LOCAL_CURRENCY) engine.localCurrencyChanged()
        if (key == TypingPreferences.EMOJI_SUGGESTIONS) engine.emojiSuggestionsChanged()
        if (key == TypingPreferences.EXPANDED_SUGGESTIONS) engine.expandedSuggestionsChanged()
        if (key == TypingPreferences.KEYBOARD_TOOLS) { engine.keyboardToolsChanged(); watchClipboard() }
        if (key == TypingPreferences.TOOLS_BETWEEN_WORDS) engine.keyboardToolsChanged()
        if (key == TypingPreferences.VOICE_ONLY) { if (feedback.voiceBarOnSwitch) switcherChanged(); modeChanged() }
        if (key == TypingPreferences.VOICE_BAR_ON_SWITCH) { switcherChanged(); modeChanged(keepDictation = true) }
        if (key == TypingPreferences.VOICE_BAR_FROM_MENU || key == TypingPreferences.VOICE_BAR_FIRST) {
            collapsed = opensCollapsed(); modeChanged(keepDictation = true)
        }
        if (key == TypingPreferences.PASSWORD_MANAGER_SUGGESTIONS) chips?.clear()
        if (key == TypingPreferences.HEIGHT || key == TypingPreferences.CUSTOM_HEIGHT ||
            key == TypingPreferences.CUSTOM_HEIGHT_PERCENT) resize()
        if (key == TypingPreferences.ADAPTIVE_TOUCH || key == TypingPreferences.IMPROVE_FIT ||
            key == "autocorrect" || key == "spatial") engine.adaptiveTouchChanged()
        if ((key == "spatial" || key == "layout") && isInputViewShown) engine.configureTyping(keepWord = true)
        if (key == TypingPreferences.FAST_TAPS) engine.fastTapsChanged()
        if (key == TypingPreferences.FAST_TAPS_GAIN) engine.fastTapsGainChanged(feedback.fastTapsGain)
        if (key == TypingPreferences.LETTER_SPACES) engine.letterSpacesChanged()
        if (key == TypingPreferences.SHIFTED_WORDS) engine.shiftedWordsChanged()
        if (key == TypingPreferences.HEX_KEY_LEFT) view?.hexKeySideChanged()
        if (key == TypingPreferences.CURSOR_NUB) view?.cursorNubChanged()
        if (key == TypingPreferences.USE_IMPORTED_WORDS || key == TypingPreferences.IMPORTED_WORDS) engine.personalWordsChanged()
        if (key == TypingPreferences.CLIPBOARD_HISTORY) clips.sync()
        if (key == TypingPreferences.OFFER_COPIED || key == TypingPreferences.CLIPBOARD_HISTORY ||
            key == TypingPreferences.CLIPBOARD_KEYS) view?.toolsChanged()
    }
    private var viewing = false
    /** A field is open: copies made in a password field, or one that asks not to be learned from, are not kept. */
    private var inField = false
    private val clips = KeyboardClipboard(this, { inField }) { view?.toolsChanged() }
    /** Labs › Keyboard › Hardware keyboard: the view built is the strip without keys (or would be if it were built). */
    private var compactShown = false
    /** A new screenshot or copied picture, which the strip offers to paste. */
    internal val pictures: Pictures by lazy { Pictures(this) { view?.toolsChanged() } }
    private fun watchClipboard() {
        val visible = viewing && bar == null
        pictures.watch(visible)
        clips.watch(visible && feedback.keyboardTools)
    }
    internal fun hasClipboard() = clips.hasClipboard()
    internal fun pasteCopied(text: String) = clips.pasteCopied(text)
    internal fun pasteClipboard() = clips.pasteClipboard()
    internal fun copyField() = clips.copyField()
    internal val previewAllowed get() = !engine.secure

    /** Another of [Themes] was chosen while this keyboard lives: what is shown is made again in its colours. */
    private val themeChanged: () -> Unit = {
        // A held microphone would lose its finger, so a dictation keeps its view until it is over.
        redress = capture.phase != SpeechPhase.Idle
        if (!redress) { matchNavigationBar(); refreshSurface() }
    }
    private var redress = false

    override fun onCreate() {
        Themes.wear(this)
        setTheme(R.style.HexIme)
        super.onCreate()
        // Always see-through. Left alone, Android takes a solid surface for a solid background and changes it when the
        // small bar clears the window: until the new one is drawn, what should be clear around the bar is black.
        window?.window?.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        Themes.watch(themeChanged)
        getSharedPreferences("typing", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(typingChanged)
        for (file in listOf("thumb.profiles", "own.typing", AdaptiveTouchStore.FILE))
            getSharedPreferences(file, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(touchChanged)
        dictionary.start()
        capture = KeyboardCapture(this)
        // The lab off is the keyboard it always was: never touch the system's subtype list for it.
        if (feedback.voiceOnly) VoiceOnly.setEnabled(this, true)
        collapsed = opensCollapsed()
        clips.start()
        ly.anoma.hex.own.Crashes.recover = ::recover
        annotated = ly.anoma.hex.own.AnnotateKeyboard(this) { engine.secure }
    }

    /** Its part in an annotation of the screen. */
    private var annotated: ly.anoma.hex.own.AnnotateKeyboard? = null

    /** Something failed and was got over: whatever it left half done goes, and the keys are made afresh. After a thread of
     * its own ended, a dictation has nobody left to finish it. */
    private fun recover(ownThread: Boolean) {
        if (ownThread && capture.phase != SpeechPhase.Idle) capture.cancel()
        refreshSurface()
    }
    override fun onEvaluateFullscreenMode() = false
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        matchNavigationBar()
        // A keyboard attached or folded away, or Android's "Show on-screen keyboard" changed: the strip or the keys.
        if (view != null && compactShown != hardwareStrip()) rebuildView()
    }

    /** The strip and the keys swapped while the same field stays open ([KeyboardView] built again at once). */
    private fun refreshSurface() {
        if (bar == null) return rebuildView()
        setInputView(inputView())
        if (engine.surface != null && isInputViewShown) engine.configureTyping(keepWord = true)
        bar?.status(capture.phase, barText(capture.phase))
    }

    private fun rebuildView() {
        val old = view ?: return
        ly.anoma.hex.own.Crashes.guard("old keys", Unit) { old.cancelGestures(); old.reset() }
        setInputView(inputView())
        if (!isInputViewShown) return
        engine.configureTyping(keepWord = true); view?.status(capture.phase, idleHint())
        viewing = true; watchClipboard()
    }

    /** HexIme's navigation bar colour and icon tint reach the window once, in the light or dark mode it was made in;
     * the keys follow a later switch, so the bar under them (Android's back and switcher) is set again to match. */
    private fun matchNavigationBar() {
        val w = window?.window ?: return
        @Suppress("DEPRECATION") // Still the colour Android draws under the IME's back and switcher buttons.
        w.navigationBarColor = if (barKind() == true) android.graphics.Color.TRANSPARENT else Backdrop.bar(this,mechanical=barKind()==null)
        w.isNavigationBarContrastEnforced = false
        clearWindow(barKind() == true)
        // Android draws its own hide and switch buttons under a keyboard. The small bar has no room for them: Back hides
        // it and holding Show keyboard switches, which Android asks of a keyboard that hides them (API 36).
        if (Build.VERSION.SDK_INT >= 36) w.insetsController?.run {
            if (barKind() == true) hide(android.view.WindowInsets.Type.captionBar()) else show(android.view.WindowInsets.Type.captionBar())
        }
        androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightNavigationBars = hexLightBars() && !(barKind()==null&&ly.anoma.hex.own.KeyLook(this).knobPalette.colors!=null&&w.navigationBarColor!=android.graphics.Color.TRANSPARENT)
    }
    /** The small bar floats: around it the app shows, not the keyboard's colour, which the window has in every other mode. */
    private fun clearWindow(clear: Boolean) {
        val rounded = barKind() == null && ly.anoma.hex.own.KeyLook(this).phoneRoundedTop
        val ground = android.graphics.drawable.ColorDrawable(if (clear || rounded) android.graphics.Color.TRANSPARENT else if(barKind()==null)ly.anoma.hex.own.PhoneLook.keyboardColor(this,R.color.keyboard)else ly.anoma.hex.own.PhoneLook.color(this,R.color.keyboard))
        // Behind the round corners the app shows too. The voice subtype's bar has none.
        val rise = if (barKind() == null) ly.anoma.hex.own.Shoulders.rise(this) else 0
        window?.window?.setBackgroundDrawable(if (rise == 0) ground else ly.anoma.hex.own.Shoulders(ground, rise))
    }
    /** The app ends under the round corners, not above them: it is laid out as far as the first row, draws in the band and
     * gets its touches there. */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        annotated?.covers(outInsets.visibleTopInsets)
        if (bar?.undocked == true) {
            // The popup is the only touchable surface. The empty former dock must neither lift the editor
            // nor eat app taps below the floating bar.
            val bottom = window?.window?.decorView?.height ?: return
            outInsets.contentTopInsets = bottom; outInsets.visibleTopInsets = bottom
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION; outInsets.touchableRegion.setEmpty()
            return
        }
        val rise = view?.takeIf { bar == null && it.isShown }?.rise ?: return
        val whole = window?.window?.decorView?.height ?: return
        if (rise == 0 || outInsets.contentTopInsets + rise > whole) return
        outInsets.contentTopInsets += rise
        outInsets.visibleTopInsets += rise
    }
    override fun onCreateInputView(): View = inputView()

    /** Labs › Keyboard › Hardware keyboard: Android hides the whole input view (mic and strip included) while a
     * physical keyboard is attached, so Hex answers with its strip instead. Any other case is Android's to decide. */
    override fun onEvaluateInputViewShown(): Boolean = hardwareInput() || super.onEvaluateInputViewShown()

    /** The same for Android's own second check: without it the keys stay hidden even when the input view says it
     * wants to show (the "Show on-screen keyboard" setting is off while a keyboard is attached). */
    override fun onShowInputRequested(flags: Int, configChange: Boolean): Boolean =
        hardwareInput() || super.onShowInputRequested(flags, configChange)

    /** Whether the showing is Labs › Keyboard › Hardware keyboard's strip: the lab is on, a Bluetooth or USB keyboard
     * is attached, and the person has not asked Android to keep the on-screen keyboard up with it. The voice bar,
     * whose showing is explicit, is never replaced. */
    internal fun hardwareStrip(): Boolean = hardwareInput() && !Moves.of(this).fullKeys
    private fun hardwareInput(): Boolean = barKind() == null && HardwareKeyboard.strip(feedback.hardwareKeyboard,
        resources.configuration.keyboard, resources.configuration.hardKeyboardHidden, showImeWithHardKeyboard())

    /** Android's "Show on-screen keyboard" while a physical keyboard is attached: on, the keys are the person's own
     * choice and Hex only reads what is typed. Some makers keep this in their own settings; a read that fails is the
     * off Hex needs. */
    private fun showImeWithHardKeyboard(): Boolean = try {
        // Settings.Secure.SHOW_IME_WITH_HARD_KEYBOARD, which the public SDK doesn't expose.
        Settings.Secure.getInt(contentResolver, "show_ime_with_hard_keyboard", 0) == 1
    } catch (_: RuntimeException) {
        false
    }

    /** The bar for the voice subtype with the lab on, or the collapsed bar, else the full keyboard. */
    private fun inputView(): View {
        bar?.removeCallbacks(pendingLeave)
        val kind = barKind()
        if (kind != null) {
            view = null
            val parts = if (kind) barParts() else null
            shownParts = parts
            val middle = if (parts != null && (parts.second || parts.third))
                ly.anoma.hex.own.PillMiddle(this, parts.second, parts.third, ::useFromBar) else null
            // Without words nothing is looked up for a bar that would not show it.
            engine.surface = middle?.takeIf { parts?.third == true }
            engine.undoOffered = { bar?.undo(it || voiceEdit.canUndo) }
            return VoiceBarView(this, ::tapVoice, ::cancelVoiceOnly, ::expandKeys, ::undoInBar, ::pickKeyboard, ::finishAsChange, collapsed = kind,
                middle = middle, tools = if (parts?.first == true) ly.anoma.hex.own.EditingRow(this, this, floating = true) else null)
                .also { bar = it; left = false; it.undo(engine.canUndoDictation || voiceEdit.canUndo); it.tools?.reset() }
        }
        bar = null
        val compact = hardwareStrip()
        compactShown = compact
        return KeyboardView(this, this, compact).also {
            it.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) { viewing = false; watchClipboard() }
            })
            view = it; engine.surface = it
        }
    }

    /** What the small bar is made of: the editing toolbar, the tools and the words. */
    private fun barParts() = Triple(feedback.voiceBarEditing, feedback.voiceBarTools, feedback.voiceBarWords)
    /** False where there is no place for it: the small voice bar. */
    internal fun showMeeting() = view?.takeIf { bar == null }?.showMeeting() == true
    private var shownParts: Triple<Boolean, Boolean, Boolean>? = null
    /** A tool that needs the keys brings them back for it. The small bar stays the choice for the next field. */
    private fun useFromBar(tool: ly.anoma.hex.own.BarTool) {
        if (tool.needsKeys) showKeys { view?.use(tool, this) } else { tool.run(this); bar?.middle?.arrange() }
    }

    /** The voice subtype, or its lab, changed under a shown or remembered view: swap it and start dictation.
     * [keepDictation]: collapsing or expanding the keys in the same field, so a dictation going on carries over. */
    private fun modeChanged(subtype: InputMethodSubtype? = null, keepDictation: Boolean = false) {
        // The voice subtype's bar takes over: coming back to Hex's keyboard subtype shows the keys, not the collapsed bar
        // (unless Labs › Keyboard › Voice bar from the keyboard switcher opens that one as the bar too).
        if (voiceOnly(subtype)) collapsed = onSwitch()
        if (barKind(subtype) == bar?.collapsed) return
        if (view == null && bar == null) return // Nothing shown yet: onCreateInputView picks the mode.
        // A different presentation still owns the same active recording; release only its touch gesture.
        view?.cancelGestures(); view?.reset()
        matchNavigationBar() // First, so that the new view is laid out without buttons that are about to go.
        setInputView(inputView())
        if (!isInputViewShown) return
        val voice = bar
        if (voice != null) {
            if (voice.collapsed) {
                if (engine.surface != null) engine.configureTyping(keepWord = keepDictation)
                voice.status(capture.phase, barText(capture.phase)); viewing = true; watchClipboard()
                listenOnOpen()
            }
            else beginVoice()
        } else {
            // The swapped-in keyboard is shown for the first time: give it what onStartInputView would. Back from the
            // collapsed bar in the same field, a word half-typed before Voice only keeps its suggestions.
            engine.configureTyping(keepWord = keepDictation)
            view?.status(capture.phase, idleHint())
            Updates.keyboardShown(this, engine.secure) { view?.updateOffer(it) }
            viewing = true
            watchClipboard()
            // Only Show keyboard (or the lab going off) offers a dictation waiting from the collapsed bar; the voice
            // subtype coming back to the keys stays as it was.
            if (keepDictation) offerKept()
        }
        capture.replayVisible()
    }
    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        currentSubtype = newSubtype
        modeChanged(newSubtype)
    }
    /** Labs › Keyboard › Key colors changed (tried in Hex's own settings, the keyboard may be showing): the keys are
     * built again in the new colours, at once unless a dictation is running; then the next showing has them. */
    private fun recolor() {
        val old = view ?: return
        if (old.colored(feedback.drawnKeyColor) || capture.phase != SpeechPhase.Idle) return
        old.cancelGestures(); old.reset()
        setInputView(inputView())
        if (!isInputViewShown) return
        engine.configureTyping(keepWord = true); view?.status(capture.phase, idleHint())
        viewing = true; watchClipboard()
    }

    /** The field's type as Hex last started in it: an app can change it in place (restarting the same box). */
    private var fieldType = 0 to 0
    private var typeChanged = false
    // Some compositors restart the same visible input connection without
    // delivering another onStartInputView. Rebuild only if that callback did
    // not already configure this field.
    private val resumeTyping = Runnable {
        if (inField && viewing && isInputViewShown && bar == null && view != null &&
            capture.phase == SpeechPhase.Idle && currentInputConnection != null) engine.configureTyping(keepWord = true)
    }
    private var hadComposition = false
    internal val editorComposing get() = hadComposition
    private val delivery = SpeechDelivery()

    private var offlineDataEpoch=0L
    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        abandonPostReview(offerNow=false)
        view?.retireReader()
        view?.clearPreviews()
        editorPreview.newField()
        view?.newGrammarField()
        typeChanged = restarting && fieldType != attribute.inputType to attribute.imeOptions
        fieldType = attribute.inputType to attribute.imeOptions
        // A web view can restart input with the very same id and cursor for a different field.
        // Retire that destination and offer a pending transcript for explicit recovery instead.
        Nearby.forget()
        view?.clearTranscript()
        nextEnglish = null
        delivery.reset()
        field.started(attribute.packageName)
        main.removeCallbacks(resumeTyping)
        hadComposition = false
        engine.exerciseField = attribute.packageName == packageName &&
            attribute.privateImeOptions == ly.anoma.hex.own.FitCheck.OPTION
        engine.startInput(attribute)
        val offlineEpoch=ly.anoma.hex.own.LeanData.typingEpoch()
        if(offlineDataEpoch!=offlineEpoch){engine.offlineDataChanged();offlineDataEpoch=offlineEpoch}
        capture.fieldChanged()
        // Only now is the field it was said in gone for sure, so that what was said is kept and not typed into this one.
        voiceEdit.stop()
        if (restarting && viewing) main.post(resumeTyping)
        editorPreview.sampleInk()
        inField = true
    }
    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        capture.show()
        ly.anoma.hex.own.AnywhereLink.editor(this)
        view?.stand()
        annotated?.look()
        main.removeCallbacks(resumeTyping)
        if (ly.anoma.hex.own.PhoneWriter.preferred(this) || ly.anoma.hex.own.Moves.of(this).phraseModel == 2)
            ly.anoma.hex.own.PhoneWriter.run { front = info.packageName.orEmpty(); if (front == packageName) inside(); foreground() }
        if (!restarting && !engine.exerciseField) main.post { if (isInputViewShown && !engine.exerciseField) hints.lookAround() }
        matchNavigationBar()
        clips.expireClips()
        // A subtype or lab change may have arrived while no view existed: it shows the right one.
        if (voiceOnly()) collapsed = onSwitch()
        val kind = barKind()
        val small = bar?.takeIf { it.collapsed }
        if (kind != bar?.collapsed || (kind == null && view == null) || small != null && shownParts != barParts()) setInputView(inputView())
        bar?.tools?.reset()
        bar?.takeIf { it.collapsed }?.let {
            // The collapsed bar stays idle in a new field until its microphone is tapped, except as it opens with Labs ›
            // Keyboard › Voice bar from the keyboard switcher on.
            if (engine.surface != null) { engine.resumeCaps(); engine.configureTyping(); dictionary.refresh() }
            it.middle?.arrange()
            it.status(capture.phase, barText(capture.phase))
            viewing = true; watchClipboard()
            listenOnOpen()
            capture.replayVisible()
            return
        }
        if (bar != null) {
            // A restart after the bar asked to leave (text inserted, or Android's picker standing in for a
            // switch) keeps it idle instead of recording the same field again.
            if (capture.phase != SpeechPhase.Idle) capture.replayVisible()
            else if (VoiceOnly.startsOnShow(restarting, left) && capture.canStart) beginVoice()
            else bar?.status(SpeechPhase.Idle, getString(R.string.voice_only_hint))
            viewing = true
            return
        }
        // Settings › Keyboard › Height or Labs › Keyboard › Key colors changed while a dictation ran: the new keys
        // now, before they show. Labs › Keyboard › Hardware keyboard's lab may have changed too: the strip or the keys.
        if (view?.sized(feedback.heightShare) == false || view?.colored(feedback.drawnKeyColor) == false ||
            (view != null && view?.compact != hardwareStrip())) setInputView(inputView())
        view?.cancelGestures()
        // Another type in the same box: back to its keys, as a new field opens (configureTyping draws them).
        if (typeChanged) view?.closeMenu(configure = false)
        ly.anoma.hex.own.Crashes.guard("key sounds", Unit) { ly.anoma.hex.own.KeySounds.prepare(this, KeyClick.heard(this, feedback.clickPercent)) }
        engine.resumeCaps()
        engine.configureTyping()
        if (engine.exerciseField) {
            viewing = true
            view?.clearPreviews()
            return
        }
        // Settings or a backup changed the words that are never suggested.
        dictionary.refresh()
        view?.status(capture.phase, idleHint())
        view?.predictAtRest()
        // Hex Preview's update line (Play builds have none); never in a password field.
        Updates.keyboardShown(this, engine.secure) { view?.updateOffer(it) }
        if (BuildConfig.DIAGNOSTICS) Diagnostics.keyboardShown(this, info.packageName, engine.secure) { view?.notice(it) }
        viewing = true
        watchClipboard()
        offerKept()
        capture.replayVisible()
    }
    override fun onUpdateCursorAnchorInfo(info: android.view.inputmethod.CursorAnchorInfo?) {
        super.onUpdateCursorAnchorInfo(info)
        editorPreview.anchor(info)
        view?.anchor(info)
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
                                   candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (editorPreview.moved(newSelStart, newSelEnd)) return
        val wasComposing = hadComposition
        hadComposition = candidatesStart >= 0 && candidatesEnd > candidatesStart
        engine.hostComposition(candidatesStart,candidatesEnd)
        engine.updateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd)
        if (wasComposing && !hadComposition && oldSelStart == newSelStart && oldSelEnd == newSelEnd &&
            capture.phase == SpeechPhase.Idle && !editorPreview.active) engine.compositionEnded()
        bar?.tools?.moved(newSelStart, newSelEnd)
        bar?.middle?.arrange()
        view?.selectionMoved(newSelStart, newSelEnd, oldSelStart != newSelStart || oldSelEnd != newSelEnd)
    }

    @androidx.annotation.RequiresApi(30)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle) = chips?.request()
    @androidx.annotation.RequiresApi(30)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse) = chips?.show(response) ?: false

    /** Hex opens on [page], or on Home. */
    internal fun openSettings(page: String?) = startActivity(Intent(this, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_PAGE, page)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))

    /** Settings › Keyboard › Height or Labs › Keyboard › Custom height changed: the keys are built again at the new size, at once unless a
     * dictation is running (its bar stays until it ends; the next time the keyboard opens has them). */
    private fun resize() {
        val old = view ?: return
        if (old.sized(feedback.heightShare) || capture.phase != SpeechPhase.Idle) return
        old.cancelGestures(); old.reset()
        setInputView(inputView())
        if (isInputViewShown) { engine.configureTyping(keepWord = true); view?.status(capture.phase, idleHint()) }
    }

    internal fun nextIme() {
        if (!switchToNextInputMethod(false)) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }
    internal fun idleHint(): String = when {
        engine.secure -> getString(R.string.keyboard_hint_password)
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
            getString(R.string.keyboard_hint_microphone)
        // Labs › Keyboard › Hardware keyboard: the hint names the chord picked, or only the Hex key with none.
        compactShown -> feedback.hardwareShortcut.hint(this)
        else -> getString(R.string.keyboard_hint_hold)
    }
    internal fun leaveOut(word: String) = dictionary.leaveOut(word)
    internal fun suggestLessOften(word:String)=dictionary.suggestLessOften(word)
    internal fun addSpelling(word: String, language: String) = dictionary.addWord(word, language)
    internal fun offerSpelling(word: String, language: String) = dictionary.offerWord(word, language)
    internal fun askAlways(typed: String, meant: String) = dictionary.askAlways(typed, meant)

    /** A swipe in a dictation language without a typing model types nothing: the strip names the language until typing
     * starts, a tap or its ✕ (in place of Hex Preview's update line, which comes back in the next field). */
    private fun swipeUnavailable() {
        val language = swipeUnreadableIn(feedback.pinnedLayout, preferences.spoken) ?: return
        view?.notice(StripNotice(getString(R.string.keyboard_note_swipe, language), getString(R.string.keyboard_note_dismiss),
            tap = {}, dismiss = {}))
    }
    /** A spoken Rewrite instruction never enters the draft or recent dictations. */
    internal fun listenForChange(text: ly.anoma.hex.own.Written?, versions: List<String>) {
        if (text == null || capture.phase != SpeechPhase.Idle) return
        beginSpeech { instruction, _ -> view?.rewriteAsked(text, versions, instruction) }
    }
    internal fun askForChange(text: ly.anoma.hex.own.Written?, versions: List<String>) { if (text != null) view?.askForChange(text, versions) }
    /** The recording is an instruction, for the text there is. The keys stay for the page that shows its result. */
    internal var instructing = false
        private set
    /** ✓ held: what was said is what to do with the text, not more of it. Its result is shown first, as Rewrite's always is. */
    internal fun finishAsChange() {
        if (instructing) return finishSpeech()
        if (capture.phase != SpeechPhase.Listening && capture.phase != SpeechPhase.Opening) return
        view?.clearPreviews()
        instructing = true
        liveEdits = false
        capture.finishAs(bar ?: view, ::change)
    }
    private fun change(said: String, owner: Int) {
        if (!field.takes(owner, currentInputConnection != null, engine.secure)) return
        fun now() = currentInputConnection?.let { ly.anoma.hex.own.Written.of(it, engine.selectionStart, engine.selectionEnd) }
        val (words, what) = ly.anoma.hex.own.SpokenEdit.split(said)
        val options = hints.dictationOptions(false)
        // With nothing to change, what was said is not lost: it goes in as any dictation.
        if (words.isEmpty() && now()?.text.isNullOrEmpty()) { insertSpoken(said, said, options); return }
        if (words.isNotEmpty() && !insertSpoken(words, words, options)) return
        showChange(what, 0, ::now)
    }
    /** The app may take a moment to tell where the cursor is after the words went in. */
    private fun showChange(what: String, tries: Int, now: () -> ly.anoma.hex.own.Written?) {
        val text = now()
        when {
            text != null && text.text.isNotEmpty() -> {
                if (view != null) view?.rewriteAsked(text, emptyList(), what)
                else { borrowed = true; showKeys { view?.rewriteAsked(text, emptyList(), what) } }
            }
            tries < 8 -> main.postDelayed({ showChange(what, tries + 1, now) }, 60L)
        }
    }
    /** The small voice bar lent its place to the Rewrite page and gets it back afterwards. */
    private var borrowed = false
    /** A page over the keys closed. */
    internal fun pageClosed() {
        if (borrowed) main.post { if (view?.choosing == false && view?.searchingEmoji == false && view?.shownNotice == null && capture.phase == SpeechPhase.Idle) giveBack() }
    }
    private fun giveBack() { if (borrowed) { borrowed = false; collapseKeys(stays = true) } }
    /** The new text is in the field, and [undo] brings the old one back; null when the field changed meanwhile. */
    internal fun rewritten(undo: (() -> Boolean)?) {
        if (undo != null) engine.pasted()
        val note = StripNotice(getString(if (undo != null) R.string.own_rewrite_done else R.string.own_rewrite_changed),
            getString(R.string.keyboard_note_dismiss), tap = { if (undo?.invoke() == true) engine.pasted() }, dismiss = {})
        view?.notice(note)
        // Typing or another notice since then means the keys are wanted.
        main.postDelayed({ if (view?.shownNotice === note) { view?.notice(null); giveBack() } else borrowed = false }, REWRITTEN_NOTICE_MS)
    }
    internal fun anywhereReady()=isInputViewShown&&currentInputConnection!=null&&engine.mayReadAloud&&!engine.exerciseField&&capture.phase==SpeechPhase.Idle&&capture.canStart&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
    internal fun anywhereHasField()=isInputViewShown&&currentInputConnection!=null
    internal fun anywhereProtected()=anywhereHasField()&&(!engine.mayReadAloud||engine.exerciseField)
    internal fun anywhereRecording()=capture.actualPhase!=SpeechPhase.Idle
    internal fun anywhereRefresh(){view?.refreshFloating();bar?.externalControlsChanged()}
    internal fun beginSpeech(fromAnywhere:Boolean=false,command: ((String, Int) -> Unit)? = null): Boolean {
        if(postReview.current!=null){android.widget.Toast.makeText(this,R.string.post_waiting_review,android.widget.Toast.LENGTH_SHORT).show();return false}
        if (ly.anoma.hex.own.AudioAttachmentLink.busy||ly.anoma.hex.own.AnywhereLink.detachedRecording||ly.anoma.hex.own.AnnotateLink.live?.writing==false) {
            view?.status(capture.phase, getString(R.string.audio_busy), true); return false
        }
        if (engine.exerciseField || engine.emojiQuery != null || engine.secure || currentInputConnection == null || !capture.canStart ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            view?.status(capture.phase, idleHint())
            return false
        }
        // The microphone would hear it.
        view?.freeStrip()
        // Hardware shortcuts can arrive while the picker hides the microphone strip.
        view?.closeEmoji()
        view?.clearPreviews()
        engine.clearForDictation()
        voiceEdit.stop()
        emojiSearchIndex.load {}
        instructing = command != null
        val base = hints.dictationOptions(command != null).copy(anywhereOrigin=fromAnywhere&&command==null,
            outcomeRoute=if(fromAnywhere)SpeechOutcomeMetrics.Route.Anywhere else view?.dictationOutcomeRoute?:SpeechOutcomeMetrics.Route.VoiceBar)
        val options=if(command==null&&base.mayLearn&&engine.companionField()&&currentInputEditorInfo?.packageName!=packageName&&base.style!=ly.anoma.hex.speech.Style.Verbatim)
            base.copy(postPlan=DictationProcess(this).plan(currentInputEditorInfo?.packageName))else base
        liveEdits = command == null && options.postPlan==null && editsByVoice(options)
        capture.start(options, field.current, command = command, live = view != null && Moves.of(this).run { liveWords && (view?.compact == false || slimVoice) })
        nextEnglish = null
        return capture.phase == SpeechPhase.Opening || capture.phase == SpeechPhase.Listening
    }
    internal fun toggleSpeech() = when (capture.phase) {
        SpeechPhase.Idle -> { beginSpeech(); Unit }
        // A second tap during finalization must never reopen the microphone.
        SpeechPhase.Transcribing -> Unit
        SpeechPhase.Opening, SpeechPhase.Listening -> finishSpeech()
    }
    internal fun finishSpeech() {
        if (capture.phase == SpeechPhase.Listening || capture.phase == SpeechPhase.Opening) capture.finishFrom(bar ?: view)
    }
    internal fun cancelSpeech() {
        // Stop the audio path before an editor can block us on a composing-text read.
        capture.cancelLatest()
        view?.clearTranscript()
        view?.clearPreviews()
    }

    /** The bar records as it appears, with [beginSpeech]'s guards: a field or microphone that can't dictate
     * says why in the bar, which keeps its ✕ to go back. */
    private fun beginVoice() {
        val voice = bar ?: return
        voice.removeCallbacks(pendingLeave)
        left = false
        if(capture.phase!=SpeechPhase.Idle){capture.replayVisible();return}
        val blocked = when {
            ly.anoma.hex.own.AudioAttachmentLink.busy||ly.anoma.hex.own.AnywhereLink.detachedRecording||ly.anoma.hex.own.AnnotateLink.live?.writing==false -> getString(R.string.audio_busy)
            engine.secure -> getString(R.string.keyboard_hint_password)
            currentInputConnection == null -> getString(R.string.voice_only_unavailable)
            !capture.canStart -> getString(R.string.keyboard_note_microphone)
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                getString(R.string.keyboard_hint_microphone)
            else -> null
        }
        if (blocked != null) { voice.status(SpeechPhase.Idle, blocked); return }
        view?.clearPreviews()
        engine.clearForDictation()
        voiceEdit.stop()
        emojiSearchIndex.load {}
        val options = hints.dictationOptions(false).copy(outcomeRoute=SpeechOutcomeMetrics.Route.VoiceBar)
        liveEdits = editsByVoice(options)
        capture.start(options, field.current, live = Moves.of(this).liveWords)
        nextEnglish = null
    }
    /** A voice bar's button is at work: its press was felt already, so the dictation it starts or ends adds no second tap.
     * What starts or ends by itself still does. */
    private var answering = false
    private inline fun answer(work: () -> Unit) {
        answering = true
        try { work() } finally { answering = false }
    }
    /** The bar's ✓: finish the dictation, or start one again after a blocked or failed start. */
    private fun tapVoice() = answer {
        if (bar != null) when (capture.phase) {
            SpeechPhase.Idle -> beginVoice()
            SpeechPhase.Opening, SpeechPhase.Listening -> finishSpeech()
            SpeechPhase.Transcribing -> Unit
        }
    }
    /** The keys collapse into the small voice bar. The text, the cursor and the field stay, as does a dictation going on.
     * From the recording strip it [stays] that way in every field until Show keyboard; from the Hex menu's Voice only
     * (Labs › Keyboard › Voice bar from the Hex menu) it lasts this showing. */
    internal fun collapseKeys(stays: Boolean = false) {
        if (!stays && !feedback.voiceBarFromMenu || engine.secure) return
        if (stays) feedback.voiceBarStays = true
        collapsed = true
        // A field that opens meanwhile settles which of the two shows; then there is nothing left to do here.
        val swap = { if (bar == null) { modeChanged(keepDictation = true); bar?.enter() } }
        // The app shows behind the keys as they go, and as they come again.
        clearWindow(true)
        view?.slideAway(swap) ?: swap()
    }
    /** The collapsed bar's Show keyboard: the keys again in the same field. Only the view changes, so a dictation goes on. */
    private fun expandKeys() { feedback.voiceBarStays = false; showKeys() }
    private fun showKeys(then: () -> Unit = {}) {
        collapsed = false
        switcher.stay()
        val swap = { if (bar != null) { modeChanged(keepDictation = true)
            view?.let { keys -> clearWindow(true); keys.slideIn { if (view === keys) clearWindow(false) } }
            then()
        } }
        bar?.leave(swap) ?: swap()
    }
    private fun pickKeyboard() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    /** The bar's ✕: always leaves, even when an automatic leave only opened Android's picker. The collapsed bar has
     * Show keyboard instead. */
    private fun cancelVoiceOnly() {
        answer { cancelSpeech() }
        left = false
        leaveVoiceOnly()
    }
    /** The bar is done: back to the keyboard that opened it, or Android's picker when there is none. A picker
     * is not a leave (Hex is still up), so only ✕ asks again; its note never does. */
    private fun leaveVoiceOnly() {
        val voice = bar ?: return
        // The collapsed bar is the full keyboard's own: it stays, idle, for the next dictation, unless Hex was switched to
        // just for this one.
        if (left || (voice.collapsed && !collapsedLeaves()) || !isInputViewShown) return
        left = true
        voice.removeCallbacks(pendingLeave)
        if (voice.collapsed) {
            // With no keyboard to go back to, the bar stays instead of opening Android's picker.
            if (!switchToPreviousInputMethod()) switcher.stay()
            return
        }
        // Voice only may go back to Hex's own keyboard, whose bar must not record the same field again.
        switcher.waitForTap()
        if (!switchToPreviousInputMethod()) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }
    /** Whether the collapsed bar goes back after a dictation. A text still waiting for its field keeps it: leaving would
     * drop the text. */
    private fun collapsedLeaves() = onSwitch() && switcher.returns && recovery.current == null
    /** iPhone Hex's light tap as dictation starts; as the microphone closes (done, cancelled or failed), a
     * lighter tick that iPhone Hex doesn't have, so someone using TalkBack, which is quiet while Hex records,
     * feels both ends: a click and a tick, as Android's own pair for a gesture's start and end. */
    private fun cue(from: SpeechPhase, to: SpeechPhase) {
        if (answering) return
        fun recording(p: SpeechPhase) = p == SpeechPhase.Opening || p == SpeechPhase.Listening
        val cue = when {
            !recording(from) && recording(to) -> Tap.Start
            recording(from) && !recording(to) -> Tap.End
            else -> return
        }
        tap(this, feedback.haptics, cue, feedback.vibrationPercent)
    }
    private var feedbackPhase = SpeechPhase.Idle
    private fun showStatus(phase: SpeechPhase, note: String?) {
        main.post{if(capture.phase==phase)ly.anoma.hex.own.AnywhereLink.phase(this,phase)}
        cue(feedbackPhase, phase)
        feedbackPhase = phase
        if (phase == SpeechPhase.Idle) instructing = false
        // Once the dictation has left the strip, so that its exit is seen.
        if (phase == SpeechPhase.Idle && redress) main.postDelayed({ if (redress) themeChanged() }, 700)
        // Keep the display awake while the visible keyboard is actively recording.
        window?.window.keepAwake(phase)
        val spoken = speechNote(note)
        // A preflight error can arrive while a different accepted take is
        // finishing. Keep its progress visible and surface the new error.
        if (spoken != null && phase != SpeechPhase.Idle)
            android.widget.Toast.makeText(this,spoken,android.widget.Toast.LENGTH_LONG).show()
        val voice = bar
        if (voice != null) {
            voice.status(phase, spoken ?: barText(phase))
            if (voice.collapsed && !collapsedLeaves()) return
            // A failed dictation says so for a moment before the keyboard comes back, unless its text
            // already went back: the 1-minute stop inserts and then adds that note.
            if (spoken != null && phase == SpeechPhase.Idle && !left) {
                voice.removeCallbacks(pendingLeave)
                voice.postDelayed(pendingLeave, VOICE_NOTE_MS)
            }
            return
        }
        val hint = spoken ?: if (phase == SpeechPhase.Transcribing) getString(R.string.h4x_finishing) else idleHint()
        view?.status(phase, hint, note != null)
    }
    /** The bar's line for [phase] when there is no note. */
    private fun barText(phase: SpeechPhase): String {
        val waiting = recovery.current?.let(::offerable) == true
        // The small bar's microphone needs no hint.
        if (phase == SpeechPhase.Idle && bar?.collapsed == true && !waiting) return ""
        return getString(when (phase) {
            SpeechPhase.Opening, SpeechPhase.Listening -> R.string.voice_only_listening
            SpeechPhase.Transcribing -> R.string.h4x_finishing
            SpeechPhase.Idle -> if (bar?.collapsed == true) R.string.voice_bar_kept else R.string.voice_only_hint
        })
    }
    private fun showLevel(level: Float) {
        bar?.setLevel(level); view?.setLevel(level)
    }
    private val postReview by lazy { DictationReview(this,main){view?.postUpdated()} }
    internal val postTake get()=postReview.current
    internal fun stopPostReview(){postReview.stop()}
    private fun postAccepts(take:DictationReview.Take)=viewing&&isInputViewShown&&take.connection!=null&&currentInputConnection===take.connection&&
        field.takes(take.owner,true,engine.secure)&&engine.companionField()&&take.revision==engine.editRevision
    private fun offerPostReview(text:String,heard:String,options:SpeechOptions,spokenIn:Int):Boolean {
        val plan=options.postPlan?:return false
        val input=currentInputConnection?:return false
        // The ASR queue can still have a newer recording. Do not interleave a delayed, review-only insert with its ordered delivery.
        if(capture.hasNewerRecording||!viewing||!isInputViewShown||!engine.companionField()||!field.takes(spokenIn,true,engine.secure)||
            !plan.accepts(text)||editorPreview.uncertainSpeech||editorPreview.active&&!editorPreview.clear())return false
        val take=DictationReview.Take(text,heard,options.copy(postPlan=null),field.appOf(spokenIn),spokenIn,input,plan,options.anywhereOrigin)
        take.revision=engine.editRevision
        if(!postReview.offer(take))return false
        capture.postReview(true)
        ly.anoma.hex.own.AnywhereLink.panel(postReview,true)
        main.post{
            if(postReview.current!==take)return@post
            if(!postAccepts(take)||capture.phase!=SpeechPhase.Idle){abandonPostReview();return@post}
            fun display(){
                if(postReview.current!==take)return
                if(!postAccepts(take)||view?.postReview()!=true){abandonPostReview();return}
                take.start=engine.selectionStart;take.end=engine.selectionEnd
                postReview.begin(take)
            }
            bar?.removeCallbacks(pendingLeave)
            if(view!=null)display()else{borrowed=true;showKeys(::display)}
        }
        return true
    }
    internal fun abandonPostReview(offerNow:Boolean=true){
        val take=postReview.retire()?:return
        ly.anoma.hex.own.AnywhereLink.panel(postReview,false)
        val retained=capture.keepReview(take.original,take.raw,take.options)||take.anywhere&&AnywhereService.recover(take.original,take.raw)
        if(!retained)recovery.keep(take.original,take.raw,take.options,take.app,offerNow)
        take.options.measurement?.outcome?.finish(if(retained)SpeechOutcomeMetrics.End.RecoveryRetained else SpeechOutcomeMetrics.End.RecoveryRequested)
        capture.postReview(false)
    }
    internal fun finishPostReview(processed:Boolean?,text:String?){
        val take=postReview.current?:return
        if(processed==true&&(take.state!=DictationReview.State.Ready||take.result==null||text!=take.result))return
        val valid=postAccepts(take)&&take.start==engine.selectionStart&&take.end==engine.selectionEnd
        val selected=if(processed==true)take.result else take.original
        postReview.retire();ly.anoma.hex.own.AnywhereLink.panel(postReview,false)
        view?.closeMenu()
        if(processed==null){take.options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.ReviewCanceled);take.options.measurement?.event("post-processing review canceled");capture.postReview(false);giveBack();return}
        if(!valid||selected==null){
            val retained=capture.keepReview(take.original,take.raw,take.options)||take.anywhere&&AnywhereService.recover(take.original,take.raw)
            if(!retained)recovery.keep(take.original,take.raw,take.options,take.app)
            take.options.measurement?.outcome?.finish(if(retained)SpeechOutcomeMetrics.End.RecoveryRetained else SpeechOutcomeMetrics.End.RecoveryRequested)
            capture.postReview(false);return
        }
        if(processed&&engine.measureField())take.options.measurement?.outcome?.stage(SpeechOutcomeMetrics.Stage.Review,
            mapOf("reviewAccepted" to 1L,"reviewWords" to ly.anoma.hex.speech.OutcomeWords.count(selected))+
                ly.anoma.hex.speech.OutcomeWords.compare(take.original,selected)?.fields("review").orEmpty())
        val options=if(processed)take.options.copy(mayLearn=false,learnFixes=false)else take.options
        deliverSpeech(selected,take.raw,options,take.owner,allowVoiceEdits=false,recoveryText=take.original,recordHistory=!processed,fromAnywhere=take.anywhere)
        capture.postReview(false)
    }
    private fun commitSpeech(text: String, heard: String, options: SpeechOptions, spokenIn: Int) {
        if(offerPostReview(text,heard,options,spokenIn)){options.measurement?.event("awaiting explicit post-processing review");options.measurement?.outcome?.stage(SpeechOutcomeMetrics.Stage.Review);return}
        deliverSpeech(text,heard,options,spokenIn,allowVoiceEdits=options.postPlan==null)
    }
    private fun deliverSpeech(text: String,heard:String,options:SpeechOptions,spokenIn:Int,allowVoiceEdits:Boolean=true,recoveryText:String=text,recordHistory:Boolean=true,fromAnywhere:Boolean=options.anywhereOrigin) {
        fun keep(what:String,raw:String){
            val safeOptions=options.copy(measurement=null)
            if(capture.keepReview(what,raw,safeOptions)||fromAnywhere&&AnywhereService.recover(what,raw)){options.measurement?.event("retained for explicit recovery");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.RecoveryRetained)}
            else {recovery.keep(what,raw,safeOptions,field.appOf(spokenIn));options.measurement?.event("local recovery requested");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.RecoveryRequested)}
        }
        val voice=allowVoiceEdits&&editsByVoice(options)
        val outcome = delivery.finish(spokenIn,
            accepts = { !engine.exerciseField && field.takes(spokenIn, currentInputConnection != null, engine.secure) },
            retirePreview = { !editorPreview.uncertainSpeech && (!editorPreview.active || editorPreview.clear()) },
            recover = { keep(recoveryText,heard) },
            insert = {
                val command=voice&&voiceEdit.take(text, lost = { keep(it,it) }) { insertSpoken(it,it,options,fromAnywhere=fromAnywhere) }
                if(command){options.measurement?.event("voice edit dispatched");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.VoiceEditDispatched);true}else insertSpoken(text, heard, options,recoveryText,recordHistory,fromAnywhere)
            })
        if (outcome == SpeechDelivery.Result.Deferred) {options.measurement?.event("delivery deferred");return}
        if (outcome == SpeechDelivery.Result.Inserted && !capture.hasNewerRecording) {
            view?.settle(if (voice) voiceEdit.live(text) else text)
            bar?.completed() ?: view?.completed()
        }
        // Its change still needs this keyboard: [showEdit] leaves then.
        if (!capture.hasNewerRecording && !voiceEdit.pending) leaveVoiceOnly()
    }

    /** Read once as a dictation starts: its live words come many times a second. */
    private var liveEdits = false
    private fun editsByVoice(options: SpeechOptions) = preferences.voiceEdits && !options.translate &&
        FieldKind.of(currentInputEditorInfo?.inputType ?: 0) != FieldKind.Email
    /** What was said changes the text itself. Its progress and its Undo are where any dictation's are. */
    internal val voiceEdit by lazy { ly.anoma.hex.own.VoiceEdit(this, main, ::showEdit) }
    private fun showEdit(now: ly.anoma.hex.own.VoiceEdit.Now, note: String?) {
        val said = when (now) {
            ly.anoma.hex.own.VoiceEdit.Now.Working -> R.string.voice_edit_working
            ly.anoma.hex.own.VoiceEdit.Now.Done -> R.string.voice_edit_done
            ly.anoma.hex.own.VoiceEdit.Now.Changed -> R.string.own_rewrite_changed
            ly.anoma.hex.own.VoiceEdit.Now.NoModel -> R.string.voice_edit_model
            ly.anoma.hex.own.VoiceEdit.Now.Over -> null
        }
        val done = now == ly.anoma.hex.own.VoiceEdit.Now.Done
        if (now == ly.anoma.hex.own.VoiceEdit.Now.Working) view?.stopGrammar()
        bar?.let {
            // The small bar's line can't be tapped, so it doesn't ask for it.
            val line = if (said == null || done) "" else getString(if (now == ly.anoma.hex.own.VoiceEdit.Now.NoModel) R.string.voice_edit_model_bar else said)
            if (capture.phase == SpeechPhase.Idle) it.status(SpeechPhase.Idle, line.ifEmpty { barText(SpeechPhase.Idle) })
            it.undo(done || engine.canUndoDictation)
            if (line.isNotEmpty() && now != ly.anoma.hex.own.VoiceEdit.Now.Working) main.postDelayed({
                if (bar === it && capture.phase == SpeechPhase.Idle && !voiceEdit.working) it.status(SpeechPhase.Idle, barText(SpeechPhase.Idle))
            }, REWRITTEN_NOTICE_MS)
        }
        // The words, if they are typed after all, take a moment longer.
        val session = editorSession
        if (now != ly.anoma.hex.own.VoiceEdit.Now.Working) main.postDelayed({
            if (session == editorSession && capture.phase == SpeechPhase.Idle && !voiceEdit.pending) leaveVoiceOnly()
        }, if (done) 600L else 250L)
        val shown = said?.let {
            StripNotice(getString(it), getString(R.string.keyboard_note_dismiss), tap = {
                if (done) voiceEdit.undo()
                else if (now == ly.anoma.hex.own.VoiceEdit.Now.NoModel) openSettings(ly.anoma.hex.MainActivity.PAGE_WRITING)
            }, dismiss = { if (now == ly.anoma.hex.own.VoiceEdit.Now.Working) voiceEdit.stop() })
        }
        view?.notice(shown)
        if (shown != null && now != ly.anoma.hex.own.VoiceEdit.Now.Working)
            main.postDelayed({ if (view?.shownNotice === shown) view?.notice(null) }, REWRITTEN_NOTICE_MS)
    }
    /** The small bar's Undo: of the change by voice while there is one, else of the dictation. */
    private fun undoInBar() { if (voiceEdit.canUndo) voiceEdit.undo() else engine.undoDictation() }

    private fun insertSpoken(text: String, heard: String, options: SpeechOptions,recoveryText:String=text,recordHistory:Boolean=true,fromAnywhere:Boolean=false): Boolean {
        if (editorPreview.active && !editorPreview.clear()) {
            val safeOptions=options.copy(measurement=null)
            options.measurement?.event("preview retirement refused")
            if(capture.keepReview(recoveryText,heard,safeOptions)||fromAnywhere&&AnywhereService.recover(recoveryText,heard)){options.measurement?.event("retained for explicit recovery");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.RecoveryRetained)}
            else {recovery.keep(recoveryText,heard,safeOptions,currentInputEditorInfo?.packageName);options.measurement?.event("local recovery requested");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.RecoveryRequested)}
            return false
        }
        // Read now, so a toggle or text changed while it transcribed applies to this dictation. Hex's own
        // fields, such as Settings' practice box, never get the signature.
        val own = currentInputEditorInfo?.packageName == packageName
        val signed = if (own) null else Signature.append(text, preferences.signatureText, preferences.signature,
            preferences.signatureSameLine)
        val kind = currentInputEditorInfo?.inputType ?: 0
        val address = if (FieldKind.of(kind) == FieldKind.Email) SaidAddress.of(text) else null
        if (!options.mayLearn) {
            // An accepted post-process choice can be measured while the original editor is still eligible,
            // but its intentionally private replacement is never followed or inspected by these analytics.
            options.measurement?.outcome?.finish(if(engine.measureField())SpeechOutcomeMetrics.End.Unknown else SpeechOutcomeMetrics.End.Protected,
                mapOf("privateDeliveryUnobserved" to 1L))
            engine.protectDraft()
        }
        if (recordHistory&&feedback.clipboardHistory && engine.learnsTyping && !engine.secure && !PrivateTyping.on(this)) SaidLately.said(address ?: text)
        val inserted = if (address != null) engine.typeAddress(address)
        else engine.insertDictation(signed ?: text, if (options.translate) "en" else options.spoken.code, signed != null,
            heard, options.learnFixes && preferences.learnFixes && !options.translate, options.measurement)
        if (!inserted) {
            options.measurement?.event("editor refused")
            android.widget.Toast.makeText(this, R.string.speech_edit_refused, android.widget.Toast.LENGTH_SHORT).show()
            val safeOptions=options.copy(measurement=null)
            if(capture.keepReview(recoveryText,heard,safeOptions)||fromAnywhere&&AnywhereService.recover(recoveryText,heard)){options.measurement?.event("retained for explicit recovery");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.RecoveryRetained)}
            else {recovery.keep(recoveryText,heard,safeOptions,currentInputEditorInfo?.packageName);options.measurement?.event("local recovery requested");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.RecoveryRequested)}
        }
        return inserted
    }

    private val recovery = SpeechRecovery(main, ::offerKept, ::dropKept)

    private fun offerable(waiting: SpeechRecovery.Kept) = !waiting.offered && viewing && isInputViewShown && currentInputConnection != null &&
        DictationField.offersKept(waiting.app, currentInputEditorInfo?.packageName, engine.secure)
    private fun offerKept() {
        val waiting = recovery.current ?: return
        if (!offerable(waiting)) return
        // The collapsed bar has no strip: its line says a dictation waits, and Show keyboard offers it there.
        val voice = bar
        if (voice?.collapsed == true) { if (capture.phase == SpeechPhase.Idle) voice.status(SpeechPhase.Idle, barText(SpeechPhase.Idle)); return }
        val strip = view ?: return
        waiting.offered = true
        strip.notice(StripNotice(getString(R.string.keyboard_kept), getString(R.string.keyboard_kept_discard),
            tap = { insertKept(waiting) }, dismiss = { dropKept() }))
    }
    private fun insertKept(waiting: SpeechRecovery.Kept) {
        if (recovery.current !== waiting) return
        dropKept()
        if (currentInputConnection != null && DictationField.offersKept(waiting.app, currentInputEditorInfo?.packageName, engine.secure))
            insertSpoken(waiting.text, waiting.heard, waiting.options)
    }
    private fun dropKept() {
        delivery.reset()
        val had = recovery.clear()
        // The collapsed bar's "dictation waiting" line goes with it.
        val voice = bar
        if (had && voice?.collapsed == true && capture.phase == SpeechPhase.Idle) voice.status(SpeechPhase.Idle, barText(SpeechPhase.Idle))
    }
    /** The keyboard goes away (including a normal Back): field ownership is independent of the microphone lifetime. The accepted take remains active and moves to
     * the compact control surface; an unavailable destination is retained for explicit recovery. */
    private fun leaveEditor(fieldGone: Boolean) {
        ly.anoma.hex.own.AnywhereLink.leave(this)
        Updates.leftKeyboard()
        view?.updateOffer(null)
        view?.clearPreviews()
        bar?.removeCallbacks(pendingLeave)
        viewing = false; watchClipboard()
        abandonPostReview()
        hardwareKeys.reset()
        chips?.clear(); view?.reset(); view?.cancelGestures(); engine.leave(); nextEnglish = null
        if(fieldGone)capture.fieldChanged()
        capture.hide()
        if (recovery.current?.offered == true) { dropKept(); view?.notice(null) }
    }

    internal fun emojiSearchOpen(open: Boolean) = hardwareKeys.emojiSearchOpen(open)
    override fun onKeyDown(keyCode: Int, event: KeyEvent) =
        hardwareKeys.down(keyCode, event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent) =
        hardwareKeys.up(keyCode, event) || super.onKeyUp(keyCode, event)

    override fun onFinishInputView(finishingInput: Boolean) { main.removeCallbacks(resumeTyping); leaveEditor(finishingInput); super.onFinishInputView(finishingInput) }
    override fun onFinishInput() {
        main.removeCallbacks(resumeTyping)
        field.finished(); Nearby.forget(); Habits.saveAll()
        leaveEditor(fieldGone = true); inField = false; super.onFinishInput()
    }
    // The keyboard dismissed: the next showing has its keys again (Labs › Keyboard › Voice bar from the Hex menu), or
    // the bar with Labs › Keyboard › Open as the voice bar on.
    override fun onWindowHidden() { leaveEditor(fieldGone = false); borrowed = false; collapsed = opensCollapsed(); if (onSwitch()) { switcher.closed(); feedback.staysOnHex = true }; ly.anoma.hex.own.Language.leaveAll(); ly.anoma.hex.own.KeySounds.leave(); annotated?.leave(); super.onWindowHidden() }
    // Hidden alone is no reason to evict a ready model. Actual pressure/background trims
    // ask the model's worker, which protects any ongoing or queued recording.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND || level in TRIM_MEMORY_RUNNING_LOW until TRIM_MEMORY_UI_HIDDEN) {
            SpeechModel.releaseSoon()
            ly.anoma.hex.own.Language.freeAll()
        }
    }
    override fun onDestroy() {
        abandonPostReview(false)
        ly.anoma.hex.own.AnywhereLink.leave(this)
        view?.retireReader()
        ly.anoma.hex.own.Crashes.recover = null
        annotated?.close()
        ly.anoma.hex.own.Language.freeAll(); ly.anoma.hex.own.KeySounds.leave()
        Themes.unwatch(themeChanged)
        dropKept()
        // Another keyboard was picked: the next switch to Hex goes back to it (Voice bar from the keyboard switcher).
        if (feedback.staysOnHex && !VoiceOnly.isPicked(this)) feedback.staysOnHex = false
        getSharedPreferences("typing", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(typingChanged)
        for (file in listOf("thumb.profiles", "own.typing", AdaptiveTouchStore.FILE))
            getSharedPreferences(file, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(touchChanged)
        dictionary.close(); words.shutdownNow()
        viewing = false; watchClipboard()
        clips.close(); pictures.close()
        bar?.removeCallbacks(pendingLeave)
        view?.cancelGestures(); view = null; bar = null; engine.surface = null; capture.detach(); super.onDestroy()
    }

    private companion object {
        /** A failed voice-only dictation's note stays this long before the keyboard comes back. */
        const val VOICE_NOTE_MS = 1_200L
        const val REWRITTEN_NOTICE_MS = 8_000L
    }
}
