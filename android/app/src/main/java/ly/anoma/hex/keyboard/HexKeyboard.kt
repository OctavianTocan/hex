package ly.anoma.hex.keyboard

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.provider.UserDictionary
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import android.inputmethodservice.InputMethodService
import android.util.Size
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import kotlin.math.roundToInt
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.own.Backdrop
import ly.anoma.hex.own.Pictures
import ly.anoma.hex.own.Themes
import ly.anoma.hex.diagnostics.Diagnostics
import ly.anoma.hex.speech.LOW_MEMORY_NOTE
import ly.anoma.hex.speech.MIC_MUTED_NOTE
import ly.anoma.hex.speech.LocalSpeech
import ly.anoma.hex.speech.DictationFixStore
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.DictationPlace
import ly.anoma.hex.speech.FieldWords
import ly.anoma.hex.speech.MicCapture
import ly.anoma.hex.speech.Signature
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.SpeechModel
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.keepAwake
import ly.anoma.hex.speech.swipeUnreadableIn
import ly.anoma.hex.own.Habits
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.Names
import ly.anoma.hex.own.Nearby
import ly.anoma.hex.own.Crashes
import ly.anoma.hex.own.PrivateTyping
import ly.anoma.hex.own.SaidAddress
import ly.anoma.hex.own.SaidLately
import ly.anoma.hex.own.Sentence
import ly.anoma.hex.own.SentenceCheck
import ly.anoma.hex.own.Unwanted
import ly.anoma.hex.own.TwoLanguages
import ly.anoma.hex.speech.typingLayout
import ly.anoma.hex.typing.AdaptiveTouchStore
import ly.anoma.hex.typing.FastTaps
import ly.anoma.hex.typing.ImportedWords
import ly.anoma.hex.typing.PersonalDictionary
import ly.anoma.hex.typing.PersonalWords
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.TypingModel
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
    /** Labs › Keyboard › Voice bar from the Hex menu: the menu's Voice only collapsed the keys for this showing. */
    private var collapsed = false
    /** What the input view should be: null for the keys, false for the voice subtype's bar, true for the collapsed bar.
     * The voice subtype's bar wins, and a password field always gets its keys. */
    private fun barKind(subtype: InputMethodSubtype? = null): Boolean? = when {
        voiceOnly(subtype) -> false
        VoiceOnly.collapses(feedback.voiceBarFromMenu, collapsed, engine.secure) -> true
        else -> null
    }
    /** Whether a new showing starts as the collapsed bar (Labs › Keyboard › Open as the voice bar). */
    private fun opensCollapsed() = VoiceOnly.opensCollapsed(feedback.voiceBarFromMenu, feedback.voiceBarFirst)
    private lateinit var capture: MicCapture
    /** The field dictations are spoken in, so a text only ever goes back into its own. */
    private val field = DictationField()
    internal val editorSession get() = field.current
    internal fun acceptsPaste(session: Int) = field.takes(session, currentInputConnection != null, engine.secure)
    internal val preferences by lazy { SpeechPreferences(this) }
    internal val earlierSpeechPending get() = capture.awaitingEarlier
    internal val recordingLanguage get() = capture.spokenLanguage ?: preferences.spoken
    /** Labs › Learn from my fixes: the word pairs, their counts and when each was last made, and the
     * tracker's reports. */
    private val fixes by lazy { DictationFixStore(this) }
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
    private val dictionaryChanged = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            engine.personalWordsChanged()
            // Labs › Keyboard › Learn new words: once the dictionary is read back (the reloads above run first on the
            // same thread), what it holds decides; a word removed in Android's settings can be learned again.
            words.execute { added.clear() }
        }
    }
    internal val grammarWorker: java.util.concurrent.Executor get() = words
    internal val editorPreview = EditorPreview(this)
    internal val engine by lazy {
        KeyboardEngine(InputConnectionTarget(this), feedback, { layoutLanguage }, { typingLanguage },
            { SpatialDecoder(Sentence.join(this, Habits.join(this, TypingModel.sharedAsset(assets, it))).also { model -> model.leaveOut(Unwanted.all(this)) })
                .also { Sentence.loadSwipeNet(this) } },
            readPersonal = { PersonalWords.read(contentResolver, it, (if (feedback.importedWords) ImportedWords.read(this) else emptyList()) + Names.missing(this, it)) },
            background = words,
            emoji = EmojiWords(assets, words),
            learned = { if (preferences.learnFixes && !PrivateTyping.on(this)) fixes.record(it) },
            adaptiveTouch = {
                when {
                    feedback.adaptiveTouch -> AdaptiveTouchStore.get(this)
                    feedback.improveFit && thumbProfiles.hasPractice -> fitLabels
                    else -> null
                }
            },
            fastTaps = { if (feedback.fastTaps) FastTaps(feedback.fastTapsGain) { feedback.fastTapsGain = it } else null },
            swipeUnavailable = ::swipeUnavailable,
            learnWord = ::learnWord,
            secondLanguage = { TwoLanguages.second(this, typingLanguage) },
            privately = { PrivateTyping.on(this) },
            wholeSentence = { SentenceCheck.on(this) },
            predictionSettings = {
                ly.anoma.hex.own.PredictionSettings.capture(this, feedback, thumbProfiles.active.isNotEmpty(),
                    typingLanguage, TwoLanguages.second(this, typingLanguage))
            },
            underlineCorrections = { ly.anoma.hex.own.GrammarSettings.underlineFixes(this) },
            emojiNamed = { name -> emojiSearchIndex.load {}; emojiSearchIndex.index?.search(name, 3).orEmpty() })
    }
    /** Labs › Keyboard › Emoji search's index, read the first time a search opens. */
    internal val emojiSearchIndex by lazy { EmojiSearchIndex(assets, words) }
    private val thumbProfiles by lazy { ly.anoma.hex.own.ThumbProfiles(this) }
    private val fitLabels by lazy { ly.anoma.hex.typing.AdaptiveTouch().also { it.centresEnabled = false } }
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
        if (key == TypingPreferences.KEYBOARD_TOOLS) { engine.keyboardToolsChanged(); watchClipboard() }
        if (key == TypingPreferences.TOOLS_BETWEEN_WORDS) engine.keyboardToolsChanged()
        if (key == TypingPreferences.VOICE_ONLY) modeChanged()
        if (key == TypingPreferences.VOICE_BAR_FROM_MENU || key == TypingPreferences.VOICE_BAR_FIRST) {
            collapsed = opensCollapsed(); modeChanged(keepDictation = true)
        }
        if (key == TypingPreferences.PASSWORD_MANAGER_SUGGESTIONS) clearInline()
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
        if (key == TypingPreferences.USE_IMPORTED_WORDS || key == TypingPreferences.IMPORTED_WORDS) engine.personalWordsChanged()
        if (key == TypingPreferences.CLIPBOARD_HISTORY) clipKeeper.sync()
        if (key == TypingPreferences.OFFER_COPIED || key == TypingPreferences.CLIPBOARD_HISTORY ||
            key == TypingPreferences.CLIPBOARD_KEYS) view?.toolsChanged()
    }
    // The strip's Paste tool comes and goes with the clipboard (Labs › Keyboard › Keyboard tools): the
    // listener exists only while the lab is on and the input view is shown.
    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    @Volatile private var hasClip = false
    private val clipboardChanged = ClipboardManager.OnPrimaryClipChangedListener {
        hasClip = clipboard?.hasPrimaryClip() == true
        engine.clipboardChanged()
    }
    private var viewing = false
    private var watchingClipboard = false
    /** Labs › Keyboard › Hardware keyboard: the view built is the strip without keys (or would be if it were built). */
    private var compactShown = false
    /** The keys Hex took in [onKeyDown], so their lift goes with them. */
    private val taken = HashSet<Int>()
    // Labs › Keyboard › Hardware keyboard: the dictation shortcut's Space is down, so its repeats are swallowed even
    // once the modifier is let go first, and whether this press started a dictation that its release finishes (Hold
    // the shortcut to talk).
    private var shortcutDown = false
    private var shortcutHolds = false
    /** A new screenshot or copied picture, which the strip offers to paste. */
    internal val pictures: Pictures by lazy { Pictures(this) { view?.toolsChanged() } }
    private fun watchClipboard() {
        pictures.watch(viewing && bar == null)
        val watch = viewing && feedback.keyboardTools && bar == null
        if (watch == watchingClipboard) return
        watchingClipboard = watch
        if (watch) {
            hasClip = clipboard?.hasPrimaryClip() == true
            clipboard?.addPrimaryClipChangedListener(clipboardChanged)
        } else clipboard?.removePrimaryClipChangedListener(clipboardChanged)
    }
    internal fun hasClipboard(): Boolean {
        if (!watchingClipboard) hasClip = clipboard?.hasPrimaryClip() == true
        return hasClip
    }
    internal val previewAllowed get() = !engine.secure

    // Labs › Keyboard › Clipboard history: while the lab is on, every copy is looked at as Android announces it,
    // with the keyboard shown or not (Android lets the default keyboard read the clipboard and shows it no notice).
    // Off, the listener is gone and nothing is read.
    private val clipCopied: ClipboardManager.OnPrimaryClipChangedListener =
        ClipboardManager.OnPrimaryClipChangedListener { clipKeeper.copied() }
    private val clipKeeper: ClipboardKeeper = ClipboardKeeper(enabled = { feedback.clipboardHistory },
        listen = { on -> if (on) clipboard.addPrimaryClipChangedListener(clipCopied) else clipboard.removePrimaryClipChangedListener(clipCopied) },
        read = ::keepClip, forget = { ClipboardHistory.deleteAll(this) })
    /** A field is open: copies made in a password field, or one that asks not to be learned from, are not kept. */
    private var inField = false
    private fun keepClip() = ly.anoma.hex.own.Crashes.guard("clipboard", Unit) {
        ClipboardHistory.copied(this, clipboard.primaryClipDescription, { clipboard.primaryClip },
            secureField = inField && engine.secure, noLearning = PrivateTyping.on(this) || inField && !engine.learnsTyping)
    }
    // Expired texts leave the file when they expire, not when someone next looks: a timer for the earliest expiry while
    // this process lives (none while nothing unpinned is kept), and a purge as the keyboard starts and each time it
    // shows. The timer counts only while the phone is awake and never sees a clock moved on, so the screen coming on and
    // a clock change purge too, listened for only while a text waits to expire. No alarm, no permission, nothing that
    // keeps Hex running; if Android has stopped Hex, the next start purges.
    private val expiry = Handler(Looper.getMainLooper())
    private val expire = Runnable { expireClips() }
    private val wakeOrClock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = expireClips()
    }
    private var awaitingExpiry = false
    private fun expireClips() {
        expiry.removeCallbacks(expire)
        val next = if (feedback.clipboardHistory) ClipboardHistory.purge(this) else null
        if (next != null) expiry.postDelayed(expire, (next - System.currentTimeMillis()).coerceAtLeast(0))
        awaitExpiry(next != null)
        // Labs › Keyboard › Offer what I just copied: a new copy, or one gone, shows in an open strip at once.
        if (feedback.offerCopied) view?.toolsChanged()
    }
    private fun awaitExpiry(await: Boolean) {
        if (await == awaitingExpiry) return
        awaitingExpiry = await
        if (!await) return unregisterReceiver(wakeOrClock)
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_TIME_CHANGED) }
        // Registered directly, not through ContextCompat: before Android 13 that needs the
        // DYNAMIC_RECEIVER_NOT_EXPORTED permission the manifest removes, and throws without it. Both actions are
        // protected system broadcasts, so no other app can send them on Android 12 either.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerReceiver(wakeOrClock, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(wakeOrClock, filter)
    }
    /** A text from the Hex menu's Clipboard page goes in as typed; never in a password field. */
    internal fun pasteCopied(text: String) {
        if (engine.secure) return
        engine.unmark()
        if (currentInputConnection?.commitText(text, 1) == true) engine.pasted()
    }

    /** Another of [Themes] was chosen while this keyboard lives: what is shown is made again in its colours. */
    private val themeChanged: () -> Unit = {
        matchNavigationBar()
        if (bar != null) { setInputView(inputView()); bar?.status(capture.phase, barText(capture.phase)) } else rebuildView()
    }

    override fun onCreate() {
        Themes.wear(this)
        setTheme(R.style.HexIme)
        super.onCreate()
        Themes.watch(themeChanged)
        getSharedPreferences("typing", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(typingChanged)
        for (file in listOf("thumb.profiles", "own.typing", AdaptiveTouchStore.FILE))
            getSharedPreferences(file, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(touchChanged)
        contentResolver.registerContentObserver(UserDictionary.Words.CONTENT_URI, true, dictionaryChanged)
        capture = MicCapture(applicationContext, LocalSpeech(applicationContext), DictationPlace.Keyboard, mayMeasure = { engine.previewsAllowed }, update = ::showStatus, meter = ::showLevel,
            insert = ::commitSpeech, partly = { words, owner ->
                if (field.takes(owner, currentInputConnection != null, engine.secure) && Moves.of(this).liveWords) {
                    bar?.heard(words) ?: view?.heard(words)
                }
            })
        // The lab off is the keyboard it always was: never touch the system's subtype list for it.
        if (feedback.voiceOnly) VoiceOnly.setEnabled(this, true)
        collapsed = opensCollapsed()
        clipKeeper.sync()
        ClipboardHistory.changed = { expiry.post(expire) }
        expireClips()
        ly.anoma.hex.own.Crashes.recover = ::recover
    }

    /** Something failed and was got over: whatever it left half done goes, and the keys are made afresh. After a thread of
     * its own ended, a dictation has nobody left to finish it. */
    private fun recover(ownThread: Boolean) {
        if (ownThread && capture.phase != SpeechPhase.Idle) capture.cancel()
        if (bar != null) { setInputView(inputView()); bar?.status(capture.phase, barText(capture.phase)) } else rebuildView()
    }
    override fun onEvaluateFullscreenMode() = false
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        matchNavigationBar()
        // A keyboard attached or folded away, or Android's "Show on-screen keyboard" changed: the strip or the keys.
        if (view != null && compactShown != hardwareStrip()) rebuildView()
    }

    /** The strip and the keys swapped while the same field stays open ([KeyboardView] built again at once). */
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
        w.navigationBarColor = Backdrop.bar(this)
        w.isNavigationBarContrastEnforced = false
        val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        w.insetsController?.setSystemBarsAppearance(if (resources.getBoolean(R.bool.light_bars)) light else 0, light)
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
            view = null; engine.surface = null
            return VoiceBarView(this, ::tapVoice, ::cancelVoiceOnly, ::expandKeys, collapsed = kind).also { bar = it; left = false }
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

    /** The voice subtype, or its lab, changed under a shown or remembered view: swap it and start dictation.
     * [keepDictation]: collapsing or expanding the keys in the same field, so a dictation going on carries over. */
    private fun modeChanged(subtype: InputMethodSubtype? = null, keepDictation: Boolean = false) {
        // The voice subtype's bar takes over: coming back to Hex's keyboard subtype shows the keys, not the collapsed bar.
        if (voiceOnly(subtype)) collapsed = false
        if (barKind(subtype) == bar?.collapsed) return
        if (view == null && bar == null) return // Nothing shown yet: onCreateInputView picks the mode.
        // Neither mode inherits a dictation started in the other, except the keys and their collapsed bar.
        if (!keepDictation) capture.cancel() else { view?.cancelGestures(); view?.reset() }
        setInputView(inputView())
        if (!isInputViewShown) return
        val voice = bar
        if (voice != null) {
            if (voice.collapsed) { voice.status(capture.phase, barText(capture.phase)); viewing = true; watchClipboard() }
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
    private var recoveryField: Int? = null

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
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
        recoveryField = null
        field.started(attribute.packageName)
        capture.leave()
        main.removeCallbacks(resumeTyping)
        hadComposition = false
        engine.exerciseField = attribute.packageName == packageName &&
            attribute.privateImeOptions == ly.anoma.hex.own.FitCheck.OPTION
        engine.startInput(attribute)
        if (restarting && viewing) main.post(resumeTyping)
        editorPreview.sampleInk()
        inField = true
    }
    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        main.removeCallbacks(resumeTyping)
        if (ly.anoma.hex.own.PhoneWriter.preferred(this) || ly.anoma.hex.own.Moves.of(this).phraseModel == 2)
            ly.anoma.hex.own.PhoneWriter.foreground()
        if (!restarting && !engine.exerciseField) main.post { if (isInputViewShown && !engine.exerciseField) lookAround() }
        matchNavigationBar()
        expireClips()
        // A subtype or lab change may have arrived while no view existed: it shows the right one.
        if (voiceOnly()) collapsed = false
        val kind = barKind()
        if (kind != bar?.collapsed || (kind == null && view == null)) setInputView(inputView())
        bar?.takeIf { it.collapsed }?.let {
            // The collapsed bar stays idle in a new field until its Hex key is tapped.
            it.status(capture.phase, barText(capture.phase))
            viewing = true; watchClipboard()
            return
        }
        if (bar != null) {
            // A restart after the bar asked to leave (text inserted, or Android's picker standing in for a
            // switch) keeps it idle instead of recording the same field again.
            if (VoiceOnly.startsOnShow(restarting, left)) beginVoice()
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
        Unwanted.all(this).let { if (it !== unwanted) { val first = unwanted == null; unwanted = it; if (!first) engine.unwanted(it) } }
        view?.status(capture.phase, idleHint())
        view?.predictAtRest()
        // Hex Preview's update line (Play builds have none); never in a password field.
        Updates.keyboardShown(this, engine.secure) { view?.updateOffer(it) }
        if (BuildConfig.DIAGNOSTICS) Diagnostics.keyboardShown(this, info.packageName, engine.secure) { view?.notice(it) }
        viewing = true
        watchClipboard()
        offerKept()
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
        view?.selectionMoved(newSelStart, newSelEnd, oldSelStart != newSelStart || oldSelEnd != newSelEnd)
    }

    // Android 11's inline autofill suggestions (Labs › Keyboard › Password manager suggestions): the
    // service builds the chips and fills the field when one is tapped; Hex asks for them and lays
    // them out, and never reads one. Off, no request is made, so the system's own autofill dropdown
    // is exactly as before.
    /** A response's inflation still running when the strip moves on is dropped, not shown late. */
    private var inlineGeneration = 0
    /** The strip's inline chips go: a new field, the keyboard hiding, or the lab turning off. */
    private fun clearInline() {
        inlineGeneration++
        view?.inlineSuggestions(emptyList(), emptyList())
    }
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        // The voice-only bar has no strip to show chips in: asking would put Android in inline mode
        // where nothing shows them, so the system's own autofill UI would never appear either.
        if (!feedback.passwordManagerSuggestions || barKind() != null) return null
        val density = resources.displayMetrics.density
        val strip = (if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            KeyboardMetrics.STRIP_LANDSCAPE else KeyboardMetrics.STRIP) * density
        val height = InlineAutofill.chipHeight(strip.roundToInt(), density)
        val widths = InlineAutofill.chipWidths(density)
        // Password managers draw their own chip only when the style bundle carries the androidx
        // UiVersions they know; its text follows the strip's. The chip's background is set too,
        // tinted with the key colour: left out, the service draws its own white pill, and the
        // strip's light dark-mode text on it was unreadable (#2888).
        val chip = ViewStyle.Builder().setBackground(
            Icon.createWithResource(this, R.drawable.autofill_chip).setTint(getColor(R.color.key)))
            .build()
        val style = InlineSuggestionUi.newStyleBuilder()
            .setChipStyle(chip)
            .setTitleStyle(TextViewStyle.Builder().setTextColor(getColor(R.color.ink))
                .setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f).build())
            .setSubtitleStyle(TextViewStyle.Builder().setTextColor(getColor(R.color.quiet))
                .setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f).build())
            .build()
        val spec = InlinePresentationSpec.Builder(Size(widths.first, height), Size(widths.last, height))
            .setStyle(UiVersions.newStylesBuilder().addStyle(style).build())
            .build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(InlineAutofill.MAX)
            .build()
    }
    /** The service's answer. A tap lets Android fill the field; Hex never reads a login, a code or
     * a card. The unpinned chips fill the scrolling row and the pinned ones sit at its edge. */
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        if (!feedback.passwordManagerSuggestions || barKind() != null) return false
        val strip = view ?: return false
        val suggestions = response.inlineSuggestions
        val split = InlineAutofill.split(suggestions.map { it.info.isPinned })
        // A new answer replaces the old row at once, then each chip appears as its inflation
        // lands: one that never does cannot keep stale chips up or hold back the rest.
        val generation = ++inlineGeneration
        strip.inlineSuggestions(emptyList(), emptyList())
        if (suggestions.isEmpty()) return true
        val views = arrayOfNulls<View>(suggestions.size)
        for (index in suggestions.indices) {
            val suggestion = suggestions[index]
            suggestion.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), mainExecutor) { content ->
                if (generation != inlineGeneration || view !== strip) return@inflate
                views[index] = content
                strip.inlineSuggestions(
                    split.unpinned.mapNotNull { views[it] }, split.pinned.mapNotNull { views[it] })
            }
        }
        return true
    }

    /** The strip's Paste tool: the editor's own paste, so Hex never reads the clipboard itself. */
    internal fun pasteClipboard() {
        engine.unmark()
        if (!engine.secure && currentInputConnection?.performContextMenuAction(android.R.id.paste) == true) engine.pasted()
    }
    /** Labs › Keyboard › Clipboard keys' Copy: the selection, or the whole field when nothing is selected, as an ordinary
     * copy (Android 13 and later show their own copied preview), so Clipboard history keeps it by its usual rules.
     * Never in a password field; a field whose text Hex can't read (a terminal's `TYPE_NULL` editor) copies nothing. */
    internal fun copyField() {
        if (engine.secure) return
        val ic = currentInputConnection ?: return
        val text = ClipboardKeys.copied(ic.getSelectedText(0)) {
            ic.getExtractedText(ExtractedTextRequest(), 0)?.text
                ?: "${ic.getTextBeforeCursor(COPY_FALLBACK_CHARS, 0) ?: ""}${ic.getTextAfterCursor(COPY_FALLBACK_CHARS, 0) ?: ""}"
        } ?: return
        clipboard?.setPrimaryClip(ClipData.newPlainText(null, text))
    }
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
        capture.cancel()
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
    // Labs › Keyboard › Learn new words: what this process added, touched only on the words thread.
    private val added = HashSet<String>()
    /** Labs › Keyboard › Learn new words: [word] joins Android's personal dictionary off the main thread (the content
     * observer then reads it back), and the strip says so until typing starts; a tap on the line takes it out again. */
    private fun learnWord(word: String, language: String) {
        val owner = field.current
        words.execute {
            if (!feedback.learnWords || PrivateTyping.on(this)) return@execute
            // The same word kept twice before the dictionary is read back (its chip tapped again) is added once.
            val key = "$language:${word.lowercase()}"
            if (!added.add(key)) return@execute
            if (!PersonalDictionary.add(this, word, language)) { added.remove(key); return@execute }
            main.post {
                // Another notice (Hex Preview's update line) keeps the line, and this one gives the strip back to its
                // suggestions after a few seconds if no key took it away first.
                if (!field.takes(owner, currentInputConnection != null, engine.secure) || !viewing ||
                    !engine.learnsTyping || PrivateTyping.on(this)) return@post
                val strip = view ?: return@post
                if (strip.shownNotice != null) return@post
                val note = StripNotice(getString(R.string.keyboard_note_learned, word), getString(R.string.keyboard_note_dismiss),
                    tap = { words.execute { PersonalDictionary.remove(contentResolver, word, language); added.remove(key) } },
                    dismiss = {})
                strip.notice(note)
                main.postDelayed({ if (view?.shownNotice === note) view?.notice(null) }, LEARNED_NOTICE_MS)
            }
        }
    }
    /** The ones the loaded models know of. */
    private var unwanted: Set<String>? = null
    /** A word held in the strip is never suggested again, unless the line that says so is tapped. */
    internal fun leaveOut(word: String) {
        Unwanted.change(this, word, true); engine.unwanted(Unwanted.all(this))
        val note = StripNotice(getString(R.string.own_unwanted_note, word), getString(R.string.keyboard_note_dismiss),
            tap = { Unwanted.change(this, word, false); engine.unwanted(Unwanted.all(this)) }, dismiss = {})
        view?.notice(note)
        main.postDelayed({ if (view?.shownNotice === note) view?.notice(null) }, LEARNED_NOTICE_MS)
    }
    /** A swipe in a dictation language without a typing model types nothing: the strip names the language until typing
     * starts, a tap or its ✕ (in place of Hex Preview's update line, which comes back in the next field). */
    private fun swipeUnavailable() {
        val language = swipeUnreadableIn(feedback.pinnedLayout, preferences.spoken) ?: return
        view?.notice(StripNotice(getString(R.string.keyboard_note_swipe, language), getString(R.string.keyboard_note_dismiss),
            tap = {}, dismiss = {}))
    }
    /** A spoken Rewrite instruction never enters the draft or recent dictations. */
    internal fun listenForChange(text: ly.anoma.hex.own.Written?) {
        if (text == null || capture.phase != SpeechPhase.Idle) return
        beginSpeech { instruction, owner ->
            main.post {
                if (capture.phase == SpeechPhase.Idle && field.takes(owner, currentInputConnection != null, engine.secure))
                    view?.rewriteSaid(text, instruction)
            }
        }
    }
    /** The new text is in the field, and [undo] brings the old one back; null when the field changed meanwhile. */
    internal fun rewritten(undo: (() -> Boolean)?) {
        if (undo != null) engine.pasted()
        val note = StripNotice(getString(if (undo != null) R.string.own_rewrite_done else R.string.own_rewrite_changed),
            getString(R.string.keyboard_note_dismiss), tap = { if (undo?.invoke() == true) engine.pasted() }, dismiss = {})
        view?.notice(note)
        main.postDelayed({ if (view?.shownNotice === note) view?.notice(null) }, REWRITTEN_NOTICE_MS)
    }
    /** Typing only. Dictation never consumes this cache. */
    private fun lookAround() {
        if (engine.secure || !engine.learnsTyping || PrivateTyping.on(this)) { Nearby.forget(); return }
        val models = engine.lists
        val input = currentInputConnection ?: return
        val at = Nearby.session
        // Away from the main thread, as the app may still be opening.
        words.execute { Crashes.guard("nearby", Unit) {
            val text = input.getTextBeforeCursor(1_000, 0)?.toString().orEmpty() + input.getTextAfterCursor(300, 0)?.toString().orEmpty()
            Nearby.read(at, listOf(text), models, fromScreen = false)
        } }
    }
    /** Take-local hints. A late or unavailable editor never delays opening the microphone. */
    private fun dictationOptions(command: Boolean): SpeechOptions {
        val options = preferences.options(nextEnglish).copy(mayLearn = engine.learnsTyping && !PrivateTyping.on(this))
        if (command || options.translate || !options.mayLearn || engine.exerciseField || engine.secure) return options
        val editor = currentInputEditorInfo ?: return options
        val kind = FieldTyping.of(editor.inputType, editor.imeOptions)
        if (!kind.corrects || !FieldWords.allowed(kind.secure, kind.words, kind.keyEvents, kind.learns)) return options
        val input = currentInputConnection ?: return options
        val session = Nearby.session
        val screen = Nearby.screenHintsForSession()
        val terms = java.util.concurrent.atomic.AtomicReference(emptyList<String>())
        val grant = preferences.fieldGrant
        fun granted() = preferences.fieldWords && preferences.fieldGrant == grant
        val revision = engine.editRevision
        val start = engine.selectionStart
        val end = engine.selectionEnd
        val began = android.os.SystemClock.elapsedRealtime()
        if (granted() && start >= 0 && end >= 0 && kotlin.math.abs(end - start) <= FieldWords.BEFORE) {
            words.execute { Crashes.guard("field hints", Unit) {
                if (session !== Nearby.session || !granted() || PrivateTyping.on(this)) return@guard
                val around = input.getSurroundingText(FieldWords.BEFORE, FieldWords.AFTER, 0) ?: return@guard
                if (around.offset < 0 || around.offset + around.selectionStart != start ||
                    around.offset + around.selectionEnd != end) return@guard
                val l = minOf(around.selectionStart, around.selectionEnd)
                val r = maxOf(around.selectionStart, around.selectionEnd)
                val text = around.text.toString()
                val found = FieldWords.extract(FieldWords.around(text.take(l), text.substring(l, r), text.drop(r)),
                    options.recognitionHints, DictationLanguage.German !in options.languages)
                main.post {
                    if (session === Nearby.session && input === currentInputConnection && revision == engine.editRevision &&
                        start == engine.selectionStart && end == engine.selectionEnd && granted() &&
                        android.os.SystemClock.elapsedRealtime() - began <= 350) terms.set(found)
                }
            } }
        }
        return options.copy(nearby = {
            if (session !== Nearby.session || PrivateTyping.on(this)) emptyList()
            else (if (granted()) terms.get() else emptyList()) +
                (if (ly.anoma.hex.own.PictureNames.allowed(this)) screen() else emptyList())
        })
    }

    internal fun beginSpeech(command: ((String, Int) -> Unit)? = null): Boolean {
        if (engine.exerciseField || engine.emojiQuery != null || engine.secure || currentInputConnection == null || !capture.canStart ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            view?.status(capture.phase, idleHint())
            return false
        }
        // Hardware shortcuts can arrive while the picker hides the microphone strip.
        view?.closeEmoji()
        view?.clearPreviews()
        engine.clearForDictation()
        capture.start(dictationOptions(command != null), field.current, command = command, live = view != null && Moves.of(this).run { liveWords && (view?.compact == false || slimVoice) })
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
        val blocked = when {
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
        capture.start(dictationOptions(false), field.current, live = Moves.of(this).liveWords)
        nextEnglish = null
    }
    /** The bar's ✓: finish the dictation, or start one again after a blocked or failed start. */
    private fun tapVoice() {
        if (bar == null) return
        when (capture.phase) {
            SpeechPhase.Idle -> beginVoice()
            SpeechPhase.Opening, SpeechPhase.Listening -> finishSpeech()
            SpeechPhase.Transcribing -> Unit
        }
    }
    /** Labs › Keyboard › Voice bar from the Hex menu: the menu's Voice only collapses the keys into the bar in this
     * field; the text, the cursor and the field stay, as does a dictation still transcribing. */
    internal fun collapseKeys() {
        if (!feedback.voiceBarFromMenu || engine.secure) return
        collapsed = true
        modeChanged(keepDictation = true)
    }
    /** The collapsed bar's Show keyboard: the keys again in the same field. A recording finishes as with ✓, so what
     * was said still goes in. */
    private fun expandKeys() {
        finishSpeech()
        collapsed = false
        modeChanged(keepDictation = true)
    }
    /** The bar's ✕: always leaves, even when an automatic leave only opened Android's picker. The collapsed bar's
     * first key is Show keyboard instead. */
    private fun cancelVoiceOnly() {
        if (bar?.collapsed == true) {
            if (capture.phase == SpeechPhase.Idle) expandKeys() else cancelSpeech()
            return
        }
        cancelSpeech()
        left = false
        leaveVoiceOnly()
    }
    /** The bar is done: back to the keyboard that opened it, or Android's picker when there is none. A picker
     * is not a leave (Hex is still up), so only ✕ asks again; its note never does. */
    private fun leaveVoiceOnly() {
        // The collapsed bar is the full keyboard's own: it stays, idle, for the next dictation.
        if (left || bar == null || bar?.collapsed == true || !isInputViewShown) return
        left = true
        bar?.removeCallbacks(pendingLeave)
        if (!switchToPreviousInputMethod()) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }
    /** iPhone Hex's light tap as dictation starts; as the microphone closes (done, cancelled or failed), a
     * lighter tick that iPhone Hex doesn't have, so someone using TalkBack, which is quiet while Hex records,
     * feels both ends: a click and a tick, as Android's own pair for a gesture's start and end. */
    private fun cue(from: SpeechPhase, to: SpeechPhase) {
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
        cue(feedbackPhase, phase)
        feedbackPhase = phase
        // Hands-free dictation can outlast the display timeout; a hidden IME would cancel it.
        window?.window.keepAwake(phase)
        val spoken = speechNote(note)
        // A preflight error can arrive while a different accepted take is
        // finishing. Keep its progress visible and surface the new error.
        if (spoken != null && phase != SpeechPhase.Idle)
            android.widget.Toast.makeText(this,spoken,android.widget.Toast.LENGTH_LONG).show()
        val voice = bar
        if (voice != null) {
            voice.status(phase, spoken ?: barText(phase))
            if (voice.collapsed) return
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
    private fun barText(phase: SpeechPhase) = getString(when (phase) {
        SpeechPhase.Opening, SpeechPhase.Listening -> R.string.voice_only_listening
        SpeechPhase.Transcribing -> R.string.h4x_finishing
        SpeechPhase.Idle -> when {
            bar?.collapsed != true -> R.string.voice_only_hint
            recovery.current?.let(::offerable) == true -> R.string.voice_bar_kept
            else -> R.string.voice_bar_hint
        }
    })
    private fun showLevel(level: Float) {
        bar?.setLevel(level); view?.setLevel(level)
    }
    /** A dictation's text, for the field it was spoken in ([spokenIn]): typed there even with the keyboard hidden, or
     * dropped when that field is gone. */
    private fun commitSpeech(text: String, heard: String, options: SpeechOptions, spokenIn: Int) {
        if (recoveryField == spokenIn || engine.exerciseField ||
            !field.takes(spokenIn, currentInputConnection != null, engine.secure)) {
            recovery.keep(text, heard, options, field.appOf(spokenIn))
            return
        }
        // The editor sees one transition from provisional words to the final draft.
        if (editorPreview.uncertainSpeech || editorPreview.active && !editorPreview.clear()) {
            recoveryField = spokenIn
            recovery.keep(text,heard,options,field.appOf(spokenIn))
            return
        }
        if (!insertSpoken(text,heard,options)) {
            recoveryField = spokenIn
        } else if (!capture.hasNewerRecording) {
            view?.settle(text)
            bar?.completed() ?: view?.completed()
        }
        if (!capture.hasNewerRecording) leaveVoiceOnly()
    }
    private fun insertSpoken(text: String, heard: String, options: SpeechOptions): Boolean {
        if (editorPreview.active && !editorPreview.clear()) return false
        // Read now, so a toggle or text changed while it transcribed applies to this dictation. Hex's own
        // fields, such as Settings' practice box, never get the signature.
        val own = currentInputEditorInfo?.packageName == packageName
        val signed = if (own) null else Signature.append(text, preferences.signatureText, preferences.signature,
            preferences.signatureSameLine)
        val kind = currentInputEditorInfo?.inputType ?: 0
        val address = if (FieldKind.of(kind) == FieldKind.Email) SaidAddress.of(text) else null
        if (!options.mayLearn) engine.protectDraft()
        if (feedback.clipboardHistory && engine.learnsTyping && !engine.secure && !PrivateTyping.on(this)) SaidLately.said(address ?: text)
        val inserted = if (address != null) engine.typeAddress(address)
        else engine.insertDictation(signed ?: text, if (options.translate) "en" else options.spoken.code, signed != null,
            heard, options.learnFixes && preferences.learnFixes && !options.translate)
        if (!inserted) {
            android.widget.Toast.makeText(this, R.string.speech_edit_refused, android.widget.Toast.LENGTH_SHORT).show()
            recovery.keep(text, heard, options, currentInputEditorInfo?.packageName)
        }
        return inserted
    }

    private val main = Handler(Looper.getMainLooper())
    private val recovery = SpeechRecovery(main, ::offerKept, ::dropKept)

    private fun offerable(waiting: SpeechRecovery.Kept) = !waiting.offered && isInputViewShown && currentInputConnection != null &&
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
        recoveryField = null
        val had = recovery.clear()
        // The collapsed bar's "dictation waiting" line goes with it.
        val voice = bar
        if (had && voice?.collapsed == true && capture.phase == SpeechPhase.Idle) voice.status(SpeechPhase.Idle, barText(SpeechPhase.Idle))
    }
    /** The keyboard goes away. Hidden with its field still there (an app hiding it, Back), a recording stops as with ✓
     * and its text still goes into that field; with the field gone ([fieldGone]), it stops the same way and its text is
     * kept to offer, never typed into another field. Either way the microphone closes now. A kept dictation the strip
     * already offered goes with this showing. */
    private fun leaveEditor(fieldGone: Boolean) {
        Updates.leftKeyboard()
        view?.updateOffer(null)
        view?.clearPreviews()
        bar?.removeCallbacks(pendingLeave)
        viewing = false; watchClipboard()
        taken.clear()
        // The chord's Space may lift elsewhere: a later plain Space must neither be swallowed nor finish a dictation.
        shortcutDown = false; shortcutHolds = false
        clearInline(); view?.reset(); view?.cancelGestures(); engine.leave(); nextEnglish = null
        if (fieldGone) capture.leave() else finishSpeech()
        if (recovery.current?.offered == true) { dropKept(); view?.notice(null) }
    }
    // Labs › Keyboard › Emoji search: Back while it is open leaves the search and the panel for the letters, typing into
    // the field again, instead of hiding the keyboard. Android 13 and later deliver Back to the keyboard's window as a
    // back callback, held only while the search is open; Android 12 sends the key.
    private fun leaveEmojiSearch() { view?.closeEmoji(); engine.letters() }
    private val searchBack: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        android.window.OnBackInvokedCallback { leaveEmojiSearch() } else null
    internal fun emojiSearchOpen(open: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val callback = searchBack as android.window.OnBackInvokedCallback
        val dispatcher = window?.onBackInvokedDispatcher ?: return
        if (open) dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        else dispatcher.unregisterOnBackInvokedCallback(callback)
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (editorPreview.active && (keyCode != KeyEvent.KEYCODE_SPACE || !event.hasNoModifiers() ||
                !keysOfHardwareKeyboard() || !typesHardwareKeys())) view?.clearPreviews()
        if (keyCode == KeyEvent.KEYCODE_BACK && view?.searchingEmoji == true) { event.startTracking(); return true }
        // Labs › Keyboard › Hardware keyboard: Ctrl+Space (or the shortcut picked) dictates and, in a field Hex can
        // correct, letters, spaces and marks are typed through its own model; every other key stays the app's. The
        // lab off, no key is looked at.
        if (keysOfHardwareKeyboard()) {
            // Search owns text input until it closes. Never send a query or a held
            // Return through to the underlying app, including in an exact field.
            if (keyCode in taken && event.repeatCount > 0 &&
                (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) return true
            engine.emojiQuery?.let { query ->
                when {
                    keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> query.enter()
                    keyCode == KeyEvent.KEYCODE_DEL -> query.delete()
                    keyCode == KeyEvent.KEYCODE_ESCAPE -> leaveEmojiSearch()
                    HardwareKeyboard.dictates(keyCode, event.metaState, feedback.hardwareShortcut) -> return@let
                    event.unicodeChar >= 32 && event.unicodeChar != 127 && Character.isValidCodePoint(event.unicodeChar) ->
                        query.type(String(Character.toChars(event.unicodeChar)))
                    else -> return@let
                }
                taken.add(keyCode)
                return true
            }
            if (shortcutDown && keyCode == KeyEvent.KEYCODE_SPACE && event.repeatCount > 0) return true
            when (HardwareKeyboard.action(keyCode, event.metaState, event.unicodeChar, feedback.hardwareShortcut)) {
                HardwareKeyboard.Action.Dictate -> {
                    if (event.repeatCount == 0) {
                        shortcutDown = true
                        shortcutHolds = when (capture.phase) {
                            SpeechPhase.Idle, SpeechPhase.Transcribing -> beginSpeech() && feedback.hardwareShortcutHold
                            SpeechPhase.Opening, SpeechPhase.Listening -> { finishSpeech(); false }
                        }
                    }
                    taken.add(keyCode); return true
                }
                HardwareKeyboard.Action.Delete -> if (typesHardwareKeys()) {
                    engine.hardwareBackspace()
                    taken.add(keyCode); return true
                }
                HardwareKeyboard.Action.Finish -> engine.hardwareFinish()
                HardwareKeyboard.Action.Type -> if (typesHardwareKeys()) {
                    val char = event.unicodeChar.toChar()
                    val typed = when {
                        char.isLetter() -> engine.hardwareLetter(char.toString())
                        // A quote inside a word joins it, as the keys' own quote does.
                        char == '\'' || char == '"' -> { engine.quote(char); true }
                        else -> { engine.type(char.toString(), physical = true); true }
                    }
                    if (typed) { taken.add(keyCode); return true }
                }
                HardwareKeyboard.Action.Pass -> Unit
            }
        }
        return super.onKeyDown(keyCode, event)
    }
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && view?.searchingEmoji == true) {
            if (event.isTracking && !event.isCanceled) leaveEmojiSearch()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SPACE && shortcutDown) {
            shortcutDown = false
            // Hold the shortcut to talk: held past the hold delay, letting go finishes; a tap stays hands-free.
            if (shortcutHolds && HardwareShortcut.held(event.eventTime - event.downTime,
                    feedback.holdSpaceMillis(ViewConfiguration.getLongPressTimeout().toLong()))) finishSpeech()
            shortcutHolds = false
        }
        if (taken.remove(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }
    /** A physical keyboard is attached and Labs › Keyboard › Hardware keyboard is on: its keys are Hex's to read. */
    private fun keysOfHardwareKeyboard(): Boolean = feedback.hardwareKeyboard &&
        HardwareKeyboard.attached(resources.configuration.keyboard)
    /** Whether Hex types a physical key into the editor itself: a field the model reads words and corrections for, and
     * never under the voice bar, which has no text to type into. */
    private fun typesHardwareKeys() = bar == null && engine.hardwareTyping
    override fun onFinishInputView(finishingInput: Boolean) { main.removeCallbacks(resumeTyping); leaveEditor(finishingInput); super.onFinishInputView(finishingInput) }
    override fun onFinishInput() {
        main.removeCallbacks(resumeTyping)
        field.finished(); Nearby.forget(); Habits.saveAll()
        leaveEditor(fieldGone = true); inField = false; super.onFinishInput()
    }
    // The keyboard dismissed: the next showing has its keys again (Labs › Keyboard › Voice bar from the Hex menu), or
    // the bar with Labs › Keyboard › Open as the voice bar on.
    override fun onWindowHidden() { leaveEditor(fieldGone = false); collapsed = opensCollapsed(); ly.anoma.hex.own.Language.leaveAll(); ly.anoma.hex.own.KeySounds.leave(); super.onWindowHidden() }
    // The speech model is a few hundred MB while loaded; give it back on memory pressure or background/hidden trim
    // (Android 14+ delivers TRIM_MEMORY_UI_HIDDEN and TRIM_MEMORY_BACKGROUND rather than RUNNING_*).
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) SpeechModel.releaseSoon()
        // Hidden alone is no reason: the keyboard comes back in a moment.
        if (level >= TRIM_MEMORY_BACKGROUND || level in TRIM_MEMORY_RUNNING_LOW until TRIM_MEMORY_UI_HIDDEN) ly.anoma.hex.own.Language.freeAll()
    }
    override fun onDestroy() {
        ly.anoma.hex.own.Crashes.recover = null
        ly.anoma.hex.own.Language.freeAll(); ly.anoma.hex.own.KeySounds.leave()
        Themes.unwatch(themeChanged)
        dropKept()
        getSharedPreferences("typing", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(typingChanged)
        for (file in listOf("thumb.profiles", "own.typing", AdaptiveTouchStore.FILE))
            getSharedPreferences(file, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(touchChanged)
        contentResolver.unregisterContentObserver(dictionaryChanged); words.shutdownNow()
        viewing = false; watchClipboard()
        clipKeeper.stop(); pictures.close()
        ClipboardHistory.changed = null; expiry.removeCallbacks(expire); awaitExpiry(false)
        bar?.removeCallbacks(pendingLeave)
        view?.cancelGestures(); view = null; bar = null; engine.surface = null; capture.close(); super.onDestroy()
    }

    private companion object {
        /** A failed voice-only dictation's note stays this long before the keyboard comes back. */
        const val VOICE_NOTE_MS = 1_200L
        /** Labs › Keyboard › Learn new words' line gives the strip back after this long. */
        const val LEARNED_NOTICE_MS = 4_000L
        const val REWRITTEN_NOTICE_MS = 8_000L
        /** Clipboard keys' Copy reads this much either side of the cursor from an editor with no extracted text. */
        const val COPY_FALLBACK_CHARS = 10_000
    }
}
