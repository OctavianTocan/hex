package ly.anoma.hex

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.diagnostics.DiagnosticsPage
import ly.anoma.hex.feedback.Feedback
import ly.anoma.hex.feedback.FeedbackForm
import ly.anoma.hex.keyboard.KeyColor
import ly.anoma.hex.keyboard.hexClip
import ly.anoma.hex.keyboard.VoiceOnly
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.HoldSpace
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.own.AppearancePage
import ly.anoma.hex.own.BarPage
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.Models
import ly.anoma.hex.own.ModelPage
import ly.anoma.hex.own.ThemePage
import ly.anoma.hex.own.Themes
import ly.anoma.hex.speech.*
import ly.anoma.hex.typing.AdaptiveTouchStore
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.updates.Updates
import ly.anoma.hex.words.ImportedWordsRows
import ly.anoma.hex.words.WordReplacementsPage
import ly.anoma.hex.words.WordsFilePage
import ly.anoma.hex.words.WordsRows
import ly.anoma.hex.words.WordsStore

private enum class Page(val title: Int) {
    Tonette(R.string.tonette), Templates(R.string.templates), Grammar(R.string.grammar), Suggestions(R.string.suggestions_home),
    Home(R.string.app_name), Appearance(R.string.own_appearance), Theme(R.string.own_theme), Paint(R.string.own_paint), Motion(R.string.own_motion), Scene(R.string.own_scene), Words(R.string.own_suggestions_title), Bar(R.string.own_bar), Dictionary(R.string.own_dictionary), Writing(R.string.own_writing), Crashes(R.string.own_crash), Backup(R.string.own_backup), Model(R.string.own_model), Dictation(R.string.settings_dictation), Keyboard(R.string.settings_keyboard), Privacy(R.string.settings_privacy),
    Labs(R.string.settings_labs), Animations(R.string.own_animations), Audio(R.string.own_audio), Haptics(R.string.own_vibration),
    Language(R.string.settings_dictation_language), Layout(R.string.settings_keyboard_layout), Height(R.string.settings_keyboard_height),
    Styles(R.string.settings_style),
    Policy(R.string.settings_privacy_policy), Licences(R.string.settings_licences), Licence(R.string.settings_licences),
    Feedback(R.string.feedback_send_feedback), Diagnostics(R.string.diagnostics),
    Replacements(R.string.words_replacements), WordsFile(R.string.words_file), KeyColors(R.string.key_color),
    HoldDelays(R.string.hold_delay), Holds(R.string.hold_space), Sounds(R.string.dictation_sound),
    Editing(R.string.own_editing_row), Live(R.string.own_live_style), Phrases(R.string.own_phrase_title),
    Clipboard(R.string.keyboard_menu_clipboard), Gestures(R.string.gestures_title), VoiceBehavior(R.string.voice_behavior),
    SoundPacks(R.string.sound_pack), PredictionModel(R.string.models_predict), GrammarModel(R.string.grammar_model_title),
    RewriteModel(R.string.rewrite_model_title), SoundMix(R.string.sound_mix_title),
    HardwareShortcuts(R.string.hardware_shortcut);
    val parent get() = when (this) {
        Diagnostics -> Labs
        KeyColors -> Appearance
        Holds, HardwareShortcuts -> Gestures
        Gestures -> Keyboard
        Phrases -> Suggestions
        Clipboard -> Privacy
        VoiceBehavior -> Dictation
        Tonette, Sounds, SoundMix, SoundPacks -> Audio
        PredictionModel, GrammarModel, RewriteModel -> Writing
        Words, Motion, Scene -> Animations
        Editing -> Bar
        Live -> Scene
        Language, Styles, Replacements, WordsFile, Model -> Dictation
        Layout, Height, HoldDelays -> Keyboard
        Dictionary -> Suggestions
        Theme -> Appearance
        Paint -> Theme
        Policy, Licences -> Privacy
        Licence -> Licences
        else -> Home
    }
}

/** A dictation style's name, in the app and the keyboard's menu. */
internal val Style.label get() = when (this) {
    Style.Polished -> R.string.style_polished
    Style.Casual -> R.string.style_casual
    Style.Notes -> R.string.style_notes
    Style.Verbatim -> R.string.style_verbatim
}

/** A Settings › Keyboard › Height step's name, as Gboard names its keyboard heights. */
internal val KeyboardHeight.label get() = when (this) {
    KeyboardHeight.ExtraShort -> R.string.keyboard_height_extra_short
    KeyboardHeight.Short -> R.string.keyboard_height_short
    KeyboardHeight.MidShort -> R.string.keyboard_height_mid_short
    KeyboardHeight.Normal -> R.string.keyboard_height_normal
    KeyboardHeight.MidTall -> R.string.keyboard_height_mid_tall
    KeyboardHeight.Tall -> R.string.keyboard_height_tall
    KeyboardHeight.ExtraTall -> R.string.keyboard_height_extra_tall
}

/** A Labs › Keyboard › Hold delay step's name. */
internal val HoldDelay.label get() = when (this) {
    HoldDelay.VeryShort -> R.string.hold_delay_very_short
    HoldDelay.Short -> R.string.hold_delay_short
    HoldDelay.Default -> R.string.hold_delay_default
    HoldDelay.Long -> R.string.hold_delay_long
    HoldDelay.Custom -> R.string.hold_delay_custom
}

/** A Labs › Keyboard › Hold space choice's name. */
internal val HoldSpace.label get() = when (this) {
    HoldSpace.Languages -> R.string.hold_space_languages
    HoldSpace.Cursor -> R.string.hold_space_cursor_choice
    HoldSpace.Dictation -> R.string.hold_space_dictation
}

/** A Labs › Keyboard › Hold space choice's line under its name. */
private val HoldSpace.detail get() = when (this) {
    HoldSpace.Languages -> R.string.hold_space_languages_detail
    HoldSpace.Cursor -> R.string.hold_space_cursor_detail_choice
    HoldSpace.Dictation -> R.string.hold_space_dictation_detail
}

/** Faster English dictation's download problem, on its Labs row and the Dictation page's line. */
private fun fastEnglishProblem(problem: ModelStore.Problem) = when (problem) {
    ModelStore.Problem.Connection -> R.string.fast_english_no_connection
    ModelStore.Problem.Space -> R.string.fast_english_no_space
    ModelStore.Problem.Server -> R.string.fast_english_stopped
}

/** Licence files the credits name, in the order they appear in assets/licenses. */
private fun licenceFiles(context: Context) =
    context.assets.list("licenses").orEmpty().filter { it != "credits.txt" }.sorted()

@Composable
internal fun HexSettings(setup: Setup, speech: SpeechPreferences, typing: TypingPreferences,
                         model: ModelStore.State, download: () -> Unit, phase: SpeechPhase, transcript: String,
                         notice: String?, dictate: () -> Unit, cancel: () -> Unit, clear: () -> Unit, setupPage: (Int) -> Unit,
                         systemSettings: () -> Unit, startPage: String? = null) {
    var page by rememberSaveable {
        mutableStateOf(when (startPage) {
            MainActivity.PAGE_KEYBOARD -> Page.Keyboard
            MainActivity.PAGE_THEME -> Page.Theme
            MainActivity.PAGE_WRITING -> Page.Writing
            MainActivity.PAGE_DIAGNOSTICS -> if (BuildConfig.DIAGNOSTICS) Page.Diagnostics else Page.Home
            else -> Page.Home
        })
    }
    var licence by rememberSaveable { mutableStateOf("") }
    var practice by remember { mutableStateOf("") }
    val context = LocalContext.current
    // The activity and the IME write the same preferences.
    // Observe them even while trying the keyboard inside this page.
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val stores = listOf("speech", "typing", AdaptiveTouchStore.FILE, ModelChoiceStore.FILE, KeyLook.FILE, "own", "own.typing", "own.tonette").map { context.getSharedPreferences(it, Context.MODE_PRIVATE) }
        val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> revision++ }
        stores.forEach { it.registerOnSharedPreferenceChangeListener(changed) }
        onDispose { stores.forEach { it.unregisterOnSharedPreferenceChangeListener(changed) } }
    }
    val automatic = remember(revision, LocalConfiguration.current) { speech.spoken }
    // What Automatic dictates in: one language, or with Labs › Automatic listens for the language those it chooses among.
    val automaticChoices = remember(revision, LocalConfiguration.current) { speech.automaticCandidates }
    val listenForLanguage = remember(revision) { speech.listenForLanguage }
    val selectedLanguage = remember(revision) { speech.language }
    val listening = selectedLanguage == null && automaticChoices.size > 1
    val languageList = automaticChoices.joinToString(stringResource(R.string.language_list_separator)) { it.label }
    val selectedLayout = remember(revision) { typing.pinnedLayout }
    val height = remember(revision) { typing.height }
    // Labs › Keyboard › Custom height: its percent stands in for Height's step while it is on.
    val customHeight = remember(revision) { if (typing.customHeight) typing.customHeightPercent else null }
    val style = remember(revision) { speech.style }
    val translate = remember(revision) { speech.translation }
    val translatable = remember(revision, LocalConfiguration.current) { speech.translatable }
    val clean = remember(revision) { speech.clean }
    // Cleanup repairs English, Spanish, German, Norwegian and Indonesian. Automatic can choose among several:
    // those with rules are cleaned, so one of them is enough for the switch.
    val cleanAvailable = remember(revision, LocalConfiguration.current) {
        (if (selectedLanguage != null) listOf(selectedLanguage) else automaticChoices).any { SpokenCleanup.supports(it.code) }
    }
    val lowercase = remember(revision) { speech.lowercase }
    val endWithPeriod = remember(revision) { speech.endWithPeriod }
    val formatLists = remember(revision) { speech.formatLists }
    val spokenPunctuation = remember(revision) { speech.spokenPunctuation }
    val customVocabulary = remember(revision) { speech.customVocabulary }
    // An import or its Undo changes the terms under the editor, so it reloads them.
    val words = remember(context) { WordsStore(context) }
    val imports = remember(revision) { words.imports }
    var vocabularyDraft by remember(imports) { mutableStateOf(speech.vocabularyTerms.joinToString("\n")) }
    val signature = remember(revision) { speech.signature }
    val signatureSameLine = remember(revision) { speech.signatureSameLine }
    val fastEnglish = remember(revision) { speech.fastEnglish }
    val pickModel = remember(revision) { speech.pickModel }
    // Labs › Pick the English model for this phone chose faster English dictation, and nobody turned it off since.
    val chosenForPhone = remember(revision) { pickModel && !speech.fastEnglishOffByHand && ModelChoiceStore(context).state.decided }
    val learnFixes = remember(revision) { speech.learnFixes }
    val fixStore = remember(context) { DictationFixStore(context) }
    val learnedFixes = remember(revision, learnFixes) { if (learnFixes) fixStore.learned() else emptyList() }
    val disabledFixes = remember(revision, learnFixes) { if (learnFixes) fixStore.disabled() else emptySet() }
    // The lab off stops learning and applying, not the records already on the phone: Delete stays reachable.
    val storedFixes = remember(revision) { fixStore.hasRecords() }
    var forgetting by remember { mutableStateOf(false) }
    val english = ModelStore.english.state.collectAsState().value
    var signatureDraft by remember { mutableStateOf(speech.signatureText) }
    val emojiFavourites = remember(revision) { typing.emojiFavourites }
    val toolsBetweenWords = remember(revision) { typing.toolsBetweenWords }
    val clipboardKeys = remember(revision) { typing.clipboardKeys }
    val smartQuotes = remember(revision) { typing.smartQuotes }
    val swipeDeleteLetters = remember(revision) { typing.swipeDeleteLetters }
    val holdSpace = remember(revision) { typing.holdSpace }
    val swiftKeyLayout = remember(revision) { typing.swiftKeyLayout }
    val compactGerman = remember(revision) { typing.compactGerman }
    val hungarianQwerty = remember(revision) { typing.hungarianQwerty }
    val arabicLayout = remember(revision) { typing.arabicLayout }
    val koreanLayout = remember(revision) { typing.koreanLayout }
    val fastTaps = remember(revision) { typing.fastTaps }
    val letterSpaces = remember(revision) { typing.letterSpaces }
    val shiftedWords = remember(revision) { typing.shiftedWords }
    val voiceOnly = remember(revision) { typing.voiceOnly }
    val voiceBarFromMenu = remember(revision) { typing.voiceBarFromMenu }
    val voiceBarFirst = remember(revision) { typing.voiceBarFirst }
    val hexKeyLeft = remember(revision) { typing.hexKeyLeft }
    val volumeInMenu = remember(revision) { typing.volumeInMenu }
    val recentLanguagesFirst = remember(revision) { typing.recentLanguagesFirst }
    // Labs › Dictate from Quick Settings is the tile service's enabled state, not a preference.
    var quickDictation by remember { mutableStateOf(QuickDictation.enabled(context)) }
    // Labs › Keyboard › Answer apps' speech requests is the speech activity's enabled state, not a preference.
    var speechRequests by remember { mutableStateOf(SpeechRequests.enabled(context)) }
    val dictationSounds = remember(revision) { speech.dictationSounds }
    val soundSet = remember(revision) { speech.soundSet }
    val keyColors = remember(revision) { typing.keyColors }
    val keyColor = remember(revision) { typing.keyColor }
    val holdDelay = remember(revision) { typing.holdDelay }
    val testOnHome = remember(revision) { typing.testKeyboardOnHome }
    // A hidden field or leaving Labs shows the saved line again, never an unsaved draft.
    LaunchedEffect(page, signature) { if (page != Page.Labs || !signature) signatureDraft = speech.signatureText }
    LaunchedEffect(page, learnFixes) { if (page != Page.Labs || !learnFixes) forgetting = false }
    var copied by remember(transcript) { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val positions = remember { mutableMapOf<Page, androidx.compose.foundation.ScrollState>() }
    var find by rememberSaveable { mutableStateOf("") }
    fun open(next: Page, returning: Boolean = false) {
        // A send in progress keeps the form; leaving it otherwise drops what was written.
        if (page == Page.Feedback && next != Page.Feedback) { if (Feedback.sending) return; Feedback.close() }
        if (phase != SpeechPhase.Idle) cancel()
        if (next == Page.Home) history = arrayListOf()
        else if (!returning && page != next) history = ArrayList(history + page.name)
        page = next
    }
    var part by rememberSaveable { mutableStateOf(ly.anoma.hex.own.LookPart.Start) }
    fun back() {
        if (page == Page.Appearance && part != ly.anoma.hex.own.LookPart.Start) part = ly.anoma.hex.own.LookPart.Start
        else {
            val parent = history.lastOrNull()?.let { Page.valueOf(it) } ?: page.parent
            history = ArrayList(history.dropLast(1))
            open(parent, returning = true)
        }
    }
    BackHandler(page != Page.Home) { back() }
    // Home's dictation result, painted over in the form's picture of Hex: a transcript never leaves the phone.
    var transcriptCard by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var transcriptCut by remember { mutableStateOf(false) }
    // With Labs › Keyboard › Test keyboard on Home, what was typed there is painted over too.
    var practiceCard by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var practiceCut by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    val cardRadius = with(LocalDensity.current) { 14.dp.toPx() }
    fun sendFeedback() {
        val activity = context as? Activity ?: return
        if (capturing) return
        capturing = true
        // Square when scrolled part out of view, so the cut edge's corners are covered too.
        val hide = listOfNotNull(
            transcriptCard?.takeIf { transcript.isNotEmpty() }?.let { it to transcriptCut },
            practiceCard?.takeIf { testOnHome && practice.isNotEmpty() }?.let { it to practiceCut },
        ).map { (r, cut) -> android.graphics.RectF(r.left, r.top, r.right, r.bottom) to if (cut) 0f else cardRadius }
        Feedback.captureWindow(activity, hide) { picture ->
            capturing = false
            Feedback.start("Home", picture)
            open(Page.Feedback)
        }
    }

    Box(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter) {
        key(page) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .padding(horizontal = 18.dp).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (page == Page.Home) Image(painterResource(R.drawable.hex_mark), null, Modifier.size(27.dp),
                            colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        else Box(Modifier.size(44.dp).clickable(role = Role.Button) { back() },
                            contentAlignment = Alignment.CenterStart) {
                            Image(painterResource(R.drawable.ic_back), stringResource(R.string.back), Modifier.size(24.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        }
                        if (page == Page.Home) Spacer(Modifier.width(10.dp))
                        Label(when {
                            page == Page.Appearance -> stringResource(part.title)
                            page == Page.Licence -> licence
                            page == Page.Feedback && Feedback.phase is Feedback.Phase.Sent -> stringResource(R.string.feedback_thanks_title)
                            else -> stringResource(page.title)
                        }, size = if (LocalDensity.current.fontScale > 1.25f) 21 else 25, weight = FontWeight.SemiBold,
                            lines = 3, mod = Modifier.semantics { heading() })
                    }
                    if (page == Page.Home) {
                        val steps = listOf(setup.mic, setup.chosen).count { !it }
                        val status = when {
                            steps > 0 -> pluralStringResource(R.plurals.home_finish_setup, steps, steps)
                            // Setup's download still running after it: the first dictations use the smaller built-in model.
                            model is ModelStore.State.Loading -> stringResource(R.string.home_ready_downloading, model.percent)
                            else -> stringResource(R.string.home_ready)
                        }
                        Row((if (steps > 0) Modifier.clickable(role = Role.Button) { setupPage(1) } else Modifier)
                            .heightIn(min = if (steps > 0) 44.dp else 26.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (steps == 0) Image(painterResource(R.drawable.ic_check), null, Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.quiet)))
                            Spacer(Modifier.width(4.dp)); Label(status, muted = true, size = 14)
                            if (steps > 0) Label("  ›", muted = true)
                        }
                    }
                }
                val selfScroll = page in setOf(Page.Words, Page.Live, Page.Appearance, Page.Tonette)
                Column(Modifier.fillMaxWidth().weight(1f)
                    .then(if (selfScroll) Modifier else Modifier.verticalScroll(positions.getOrPut(page) { androidx.compose.foundation.ScrollState(0) }))
                    .padding(bottom = if (selfScroll) 0.dp else 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (page) {
                    Page.Home -> {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.accent))
                            .height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).fillMaxHeight().clickable(phase != SpeechPhase.Transcribing, role = Role.Button) { dictate() },
                                contentAlignment = Alignment.Center) {
                                Label(stringResource(when (phase) {
                                    SpeechPhase.Idle -> R.string.home_dictate
                                    SpeechPhase.Transcribing -> R.string.home_transcribing
                                    else -> R.string.home_finish
                                }), inverted = true, weight = FontWeight.SemiBold)
                            }
                            if (phase != SpeechPhase.Idle) Box(Modifier.fillMaxHeight().width(68.dp).clickable(role = Role.Button) { cancel() },
                                contentAlignment = Alignment.Center) { Label(stringResource(R.string.home_cancel), inverted = true, size = 14) }
                        }
                        if (transcript.isNotEmpty()) Card(Modifier.onGloballyPositioned {
                            transcriptCard = it.boundsInWindow()
                            transcriptCut = transcriptCard!!.height < it.size.height - 1 || transcriptCard!!.width < it.size.width - 1
                        }) {
                            SelectionContainer { Label(transcript, mod = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), lines = Int.MAX_VALUE) }
                            // iPhone Hex's Copy and Clear. Android 13 and later show their own copied preview.
                            Row(Modifier.padding(horizontal = 4.dp)) {
                                Action(stringResource(if (copied) R.string.home_copied else R.string.home_copy)) {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(hexClip(context.getString(R.string.app_name), transcript))
                                    copied = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                                }
                                ly.anoma.hex.own.HoldAction(stringResource(R.string.home_clear), clear)
                            }
                        }
                        if (notice != null) Label(notice, muted = true, size = 14, lines = 3)
                        if (testOnHome) PracticeCard(practice, Modifier.onGloballyPositioned {
                            practiceCard = it.boundsInWindow()
                            practiceCut = practiceCard!!.height < it.size.height - 1 || practiceCard!!.width < it.size.width - 1
                        }) { practice = it }
                        Updates.HomeCard()
                        Card {
                            androidx.compose.foundation.text.BasicTextField(find, { find = it.take(70) },
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp), singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(color = colorResource(R.color.ink), fontSize = 16.sp),
                                decorationBox = { input -> Box {
                                    if (find.isEmpty()) Label(stringResource(R.string.find_options), muted = true)
                                    input()
                                } })
                        }
                        val groups = listOf(
                            R.string.group_keys to listOf(Page.Keyboard, Page.Bar, Page.Dictation),
                            R.string.group_write to listOf(Page.Grammar, Page.Suggestions, Page.Writing),
                            R.string.group_device to listOf(Page.Templates, Page.Appearance, Page.Animations, Page.Audio, Page.Haptics),
                            R.string.group_data to listOf(Page.Privacy, Page.Labs)
                        )
                        val notes = mapOf(Page.Bar to R.string.top_edit_note, Page.Privacy to R.string.privacy_note, Page.Grammar to R.string.shortcut_grammar, Page.Suggestions to R.string.suggestions_note,
                            Page.Writing to R.string.shortcut_model, Page.Templates to R.string.shortcut_templates,
                            Page.Appearance to R.string.shortcut_appearance, Page.Animations to R.string.shortcut_motion,
                            Page.Audio to R.string.shortcut_sounds, Page.Haptics to R.string.shortcut_haptics,
                            Page.Keyboard to R.string.shortcut_keyboard, Page.Editing to R.string.shortcut_edit, Page.Dictation to R.string.shortcut_voice)
                        val shown = if (find.isBlank()) groups else listOf(R.string.find_options to
                            (groups.flatMap { it.second } + listOf(Page.Theme, Page.Paint, Page.Model, Page.Motion, Page.Words, Page.Scene,
                                Page.Live, Page.Editing, Page.Clipboard, Page.Gestures, Page.VoiceBehavior, Page.Phrases, Page.Language, Page.Layout, Page.Dictionary, Page.HoldDelays, Page.Backup,
                                Page.Height, Page.Holds, Page.HardwareShortcuts, Page.Crashes, Page.Replacements, Page.WordsFile,
                                Page.Tonette, Page.Sounds, Page.SoundPacks, Page.SoundMix, Page.PredictionModel, Page.GrammarModel, Page.RewriteModel, Page.KeyColors, Page.Styles, Page.Policy, Page.Licences) + listOfNotNull(Page.Diagnostics.takeIf { BuildConfig.DIAGNOSTICS })).filter { dest ->
                                    val labels = when (dest) {
                                        Page.Appearance -> listOf(R.string.own_letter_size, R.string.own_lettering, R.string.own_icons,
                                            R.string.own_font, R.string.own_key_style, R.string.own_shape, R.string.own_borders)
                                        Page.Keyboard -> listOf(R.string.honey_grid, R.string.own_voice_key, R.string.number_row, R.string.letter_symbols,
                                            R.string.own_one_handed, R.string.fast_taps, R.string.custom_height, R.string.settings_swipe, R.string.own_second)
                                        Page.Bar -> listOf(R.string.clipboard_keys, R.string.tools_between_words, R.string.keyboard_tools, R.string.hex_key_left)
                                        Page.Clipboard -> listOf(R.string.clipboard_history, R.string.offer_copied, R.string.own_pictures, R.string.password_manager_suggestions)
                                        Page.Privacy -> listOf(R.string.own_private)
                                        Page.Live -> listOf(R.string.preview_expand, R.string.own_live_cursor, R.string.own_cursor_opacity,
                                            R.string.own_live_style, R.string.own_edit_position, R.string.own_live_size, R.string.own_motion_speed,
                                            R.string.own_live_fade, R.string.own_live_tint, R.string.own_live_step, R.string.own_live_glow, R.string.own_live_stay)
                                        Page.Phrases -> listOf(R.string.preview_expand, R.string.own_live_cursor, R.string.own_phrase_length,
                                            R.string.own_phrase_confidence, R.string.ghost_engine, R.string.accept_space, R.string.own_phrase_on, R.string.own_cursor_opacity, R.string.own_phrase_pause)
                                        Page.Layout -> listOf(R.string.swiftkey_layout, R.string.compact_german, R.string.hungarian_qwerty, R.string.arabic_layout, R.string.korean_layout)
                                        Page.Gestures -> listOf(R.string.delete_words, R.string.own_hardware_full, R.string.hardware_keyboard, R.string.hold_space, R.string.swipe_delete_letters)
                                        Page.VoiceBehavior -> listOf(R.string.voice_only_mode, R.string.voice_bar_first, R.string.voice_bar_from_menu, R.string.speech_requests)
                                        Page.Writing -> listOf(R.string.models_nano, R.string.own_nano)
                                        Page.PredictionModel -> listOf(R.string.models_words, R.string.use_prediction)
                                        Page.GrammarModel -> ly.anoma.hex.own.Writer.entries.map { it.title }
                                        Page.RewriteModel -> ly.anoma.hex.own.Writer.entries.filterNot { it.grammarOnly }.map { it.title }
                                        Page.Grammar -> listOf(R.string.grammar_mark, R.string.grammar_hints, R.string.grammar_auto, R.string.grammar_pace) +
                                            ly.anoma.hex.own.GrammarSettings.groups.values.flatten()
                                        Page.Suggestions -> listOf(R.string.smart_quotes, R.string.imported_words, R.string.own_habits, R.string.settings_autocorrect,
                                            R.string.settings_auto_capitalisation, R.string.own_sentence_check, R.string.notice_bar,
                                            R.string.emoji_search, R.string.emoji_suggestions, R.string.learn_words, R.string.settings_swear_words,
                                            R.string.marks_keep_space, R.string.closing_quote_takes_space, R.string.settings_spatial, R.string.marks_take_fix_space)
                                        Page.Scene -> listOf(R.string.own_live, R.string.own_voice_slim, R.string.voice_layout, R.string.voice_expanded)
                                        Page.Motion -> listOf(R.string.settings_popups)
                                        Page.Dictation -> listOf(R.string.listen_for_language, R.string.own_screen, R.string.dictation_vocabulary)
                                        Page.Haptics -> listOf(R.string.key_vibration, R.string.hold_click, R.string.slide_ticks)
                                        Page.Audio -> listOf(R.string.silent_keys, R.string.dictation_sounds, R.string.key_click_volume)
                                        Page.SoundMix -> listOf(R.string.own_pitch, R.string.own_variation, R.string.own_mix)
                                        Page.Labs -> listOf(R.string.signature, R.string.fast_english, R.string.test_keyboard_on_home)
                                        else -> emptyList()
                                    }
                                    (listOfNotNull(dest.title, notes[dest]) + labels).any { context.getString(it).contains(find.trim(), true) } ||
                                    dest == Page.Model && ly.anoma.hex.own.Models.all(context).any { it.name.contains(find.trim(), true) }
                                })
                        for ((title, destinations) in shown) {
                            if (destinations.isEmpty()) { Label(stringResource(R.string.find_none)); continue }
                            if (find.isBlank()) ly.anoma.hex.own.Heading(title)
                            Card {
                                destinations.forEachIndexed { i, dest ->
                                    if (i != 0) Rule()
                                    Entry(stringResource(dest.title), notes[dest]?.let { stringResource(it) }, action = { open(dest) })
                                }
                            }
                        }
                        if (find.isBlank()) {
                        Card {
                            Entry(stringResource(R.string.home_keyboard_settings), value = "↗", action = systemSettings)
                            Rule(); Entry(stringResource(R.string.home_run_setup), action = { setupPage(1) })
                            Rule(); Entry(stringResource(R.string.own_backup), action = { open(Page.Backup) })
                            Rule(); Entry(stringResource(R.string.own_crash), action = { open(Page.Crashes) })
                            if (Feedback.available) { Rule(); Entry(stringResource(R.string.feedback_send_feedback), action = ::sendFeedback) }
                        }
                        Updates.SettingsCard()
                        }
                    }
                    Page.Tonette -> ly.anoma.hex.own.TonettePage()
                    Page.SoundPacks -> ly.anoma.hex.own.SoundPacks(speech, revision)
                    Page.Audio -> {
                        val pack = remember(revision) { ly.anoma.hex.own.SoundPack.read(context, speech) }
                        Card {
                            Entry(stringResource(R.string.sound_pack), pack.title(context) + "\n" + stringResource(R.string.sound_pack_detail),
                                noteLines = Int.MAX_VALUE, action = { open(Page.SoundPacks) })
                        }
                        Card { KeyClickRows(typing, revision) }
                        Card {
                            Toggle(stringResource(R.string.dictation_sounds), stringResource(R.string.dictation_sounds_detail),
                                dictationSounds, noteLines = Int.MAX_VALUE) {
                                speech.dictationSounds = it
                                if (!it) ly.anoma.hex.speech.DictationSounds.release()
                            }
                        }
                        ly.anoma.hex.own.Heading(R.string.sound_fine)
                        Card {
                            Entry(stringResource(R.string.sound_mix_title), stringResource(R.string.mix_detail), action = { open(Page.SoundMix) })
                            Rule()
                            Entry(stringResource(R.string.tonette), stringResource(R.string.effect_detail), action = { open(Page.Tonette) })
                        }
                    }
                    Page.Haptics -> ly.anoma.hex.own.HapticsPage(typing, revision)
                    Page.Animations -> Card {
                        listOf(Page.Motion, Page.Words, Page.Scene, Page.Live).forEachIndexed { i, dest ->
                            if (i != 0) Rule()
                            Entry(stringResource(dest.title), value = own(dest), action = { open(dest) })
                        }
                    }
                    Page.Appearance -> AppearancePage(typing, revision, part, { part = it }, { open(Page.Theme) }, { open(Page.Paint) }) {
                        PracticeCard(practice) { practice = it }
                    }
                    Page.Theme -> {
                        Card {
                            Toggle(stringResource(R.string.key_colors), null, keyColors) { typing.keyColors = it }
                            if (keyColors) {
                                Rule()
                                ly.anoma.hex.own.ResetEntry(R.string.key_color, null, stringResource(keyColor.label),
                                    keyColor, KeyColor.Automatic, { open(Page.KeyColors) }) { typing.keyColor = it }
                            }
                        }
                        ThemePage { open(Page.Paint) }
                    }
                    Page.Paint -> ly.anoma.hex.own.PaintPage()
                    Page.Motion -> ly.anoma.hex.own.MotionPage(typing, revision) { PracticeCard(practice) { practice = it } }
                    Page.Scene -> ly.anoma.hex.own.ScenePage { open(Page.Live) }
                    Page.Live -> ly.anoma.hex.own.LivePage()
                    Page.Phrases -> ly.anoma.hex.own.PhrasePage { open(Page.PredictionModel) }
                    Page.Words -> ly.anoma.hex.own.WordsPage()
                    Page.Bar -> {
                        Card {
                            Toggle(stringResource(R.string.keyboard_tools), stringResource(R.string.keyboard_tools_detail),
                                typing.keyboardTools, default = true, noteLines = Int.MAX_VALUE) { typing.keyboardTools = it }
                            Rule()
                            Toggle(stringResource(R.string.tools_between_words), stringResource(R.string.tools_between_words_detail),
                                toolsBetweenWords, noteLines = Int.MAX_VALUE) { typing.toolsBetweenWords = it }
                            Rule()
                            Toggle(stringResource(R.string.clipboard_keys), stringResource(R.string.clipboard_keys_detail),
                                clipboardKeys, noteLines = Int.MAX_VALUE) { typing.clipboardKeys = it }
                            Rule()
                            Toggle(stringResource(R.string.hex_key_left), stringResource(R.string.hex_key_left_detail),
                                hexKeyLeft) { typing.hexKeyLeft = it }
                            Rule()
                            Toggle(stringResource(R.string.volume_in_menu), stringResource(R.string.volume_in_menu_detail),
                                volumeInMenu) { typing.volumeInMenu = it }
                        }
                        BarPage { open(Page.Editing) }
                    }
                    Page.Clipboard -> ly.anoma.hex.own.ClipboardOptions(typing, revision)
                    Page.Gestures -> {
                        Card {
                            Toggle(stringResource(R.string.swipe_delete_letters), stringResource(R.string.swipe_delete_letters_detail),
                                swipeDeleteLetters) { typing.swipeDeleteLetters = it }
                            Rule()
                            DeleteWordsRows(typing, revision)
                            Rule()
                            ly.anoma.hex.own.ResetEntry(R.string.hold_space, stringResource(R.string.hold_space_detail),
                                stringResource(holdSpace.label), holdSpace, HoldSpace.Languages, { open(Page.Holds) }) {
                                typing.holdSpace = it
                            }
                        }
                        Card {
                            HardwareKeyboardRows(typing, revision) { open(Page.HardwareShortcuts) }
                        }
                    }
                    Page.VoiceBehavior -> {
                        Card {
                            Toggle(stringResource(R.string.recent_languages_first),
                                stringResource(R.string.recent_languages_first_detail),
                                recentLanguagesFirst) { typing.recentLanguagesFirst = it }
                            Rule()
                            Toggle(stringResource(R.string.voice_only_mode), stringResource(R.string.voice_only_detail),
                                voiceOnly, noteLines = Int.MAX_VALUE) {
                                typing.voiceOnly = it; VoiceOnly.setEnabledFromSettings(context, it)
                            }
                            Rule()
                            Toggle(stringResource(R.string.speech_requests), stringResource(R.string.speech_requests_detail),
                                speechRequests, noteLines = Int.MAX_VALUE) {
                                SpeechRequests.setEnabled(context, it); speechRequests = it
                            }
                            Rule()
                            Toggle(stringResource(R.string.voice_bar_from_menu), stringResource(R.string.voice_bar_from_menu_detail),
                                voiceBarFromMenu) { typing.voiceBarFromMenu = it }
                            Rule()
                            Toggle(stringResource(R.string.voice_bar_first), stringResource(R.string.voice_bar_first_detail),
                                voiceBarFirst, noteLines = Int.MAX_VALUE) { typing.voiceBarFirst = it }
                        }
                    }
                    Page.Editing -> ly.anoma.hex.own.EditingPage()
                    Page.Dictionary -> ly.anoma.hex.own.DictionaryPage()
                    Page.Writing -> ly.anoma.hex.own.WritingPage({ open(Page.Model) }, { open(Page.PredictionModel) },
                        { open(Page.GrammarModel) }, { open(Page.RewriteModel) }, { open(Page.Phrases) })
                    Page.PredictionModel -> ly.anoma.hex.own.PredictionPage { open(Page.Phrases) }
                    Page.GrammarModel, Page.RewriteModel -> ly.anoma.hex.own.WriterPage(page == Page.GrammarModel)
                    Page.SoundMix -> {
                        val count = ly.anoma.hex.own.Tonette.prefs(context).all.size
                        val custom = remember { count > 0 }
                        if (count > 0 || custom) Card {
                            if (count > 0) Entry(stringResource(R.string.tonette_regular))
                            ly.anoma.hex.own.TonetteResets(revision)
                        }
                        ly.anoma.hex.own.AudioPage(typing, revision)
                        ly.anoma.hex.own.SoundMix(typing, ly.anoma.hex.own.KeyLook(context).sounds)
                        Card { Entry(stringResource(R.string.dictation_sound), value = stringResource(soundSet.label), action = { open(Page.Sounds) }) }
                        ly.anoma.hex.own.CueLevels(dictationSounds, soundSet)
                    }
                    Page.Grammar -> ly.anoma.hex.own.GrammarSettingsPage { open(Page.GrammarModel) }
                    Page.Suggestions -> {
                        ly.anoma.hex.own.SuggestionsPage(typing, revision, { open(Page.Dictionary) },
                            { open(Page.PredictionModel) }, { open(Page.Phrases) }, { open(Page.Words) })
                        Card {
                            Toggle(stringResource(R.string.smart_quotes), stringResource(R.string.smart_quotes_detail),
                                smartQuotes) { typing.smartQuotes = it }
                            Rule()
                            ImportedWordsRows(typing, revision)
                        }
                    }
                    Page.Templates -> ly.anoma.hex.own.TemplatePage()
                    Page.Crashes -> ly.anoma.hex.own.CrashPage()
                    Page.Backup -> ly.anoma.hex.own.BackupPage()
                    Page.Model -> ModelPage()
                    Page.Dictation -> {
                        Card {
                            Entry(stringResource(R.string.voice_layout), stringResource(R.string.voice_visuals), action = { open(Page.Scene) })
                            Rule(); Entry(stringResource(R.string.own_live_style), stringResource(R.string.voice_preview_note), action = { open(Page.Live) })
                            Rule(); Entry(stringResource(R.string.voice_behavior), action = { open(Page.VoiceBehavior) })
                        }
                        Card {
                            ly.anoma.hex.own.ScreenRows()
                            Rule(); ly.anoma.hex.own.ResetEntry(R.string.settings_style, null, stringResource(style.label),
                                style, Style.Polished, { open(Page.Styles) }) { speech.style = it }
                            Rule(); Toggle(stringResource(R.string.dictation_lowercase), stringResource(R.string.dictation_lowercase_detail),
                                lowercase) { speech.lowercase = it }
                            Rule(); Toggle(stringResource(R.string.dictation_format_lists), stringResource(R.string.dictation_format_lists_detail),
                                formatLists, default = true) { speech.formatLists = it }
                            Rule(); Toggle(stringResource(R.string.dictation_spoken_punctuation), stringResource(R.string.dictation_spoken_punctuation_detail),
                                spokenPunctuation, default = true) { speech.spokenPunctuation = it }
                            Rule(); Toggle(stringResource(R.string.dictation_end_with_period), stringResource(R.string.dictation_end_with_period_detail),
                                endWithPeriod, default = true) { speech.endWithPeriod = it }
                            Rule(); ly.anoma.hex.own.ResetEntry(R.string.settings_dictation_language,
                                if (selectedLanguage == null) languageList else null,
                                selectedLanguage?.label ?: stringResource(R.string.settings_automatic),
                                selectedLanguage?.code.orEmpty(), "", { open(Page.Language) }) {
                                speech.language = DictationLanguage.matching(it)
                            }
                            Rule()
                            Toggle(stringResource(R.string.listen_for_language), stringResource(R.string.listen_for_language_detail),
                                listenForLanguage, noteLines = Int.MAX_VALUE, default = !fastEnglish) { speech.listenForLanguage = it }
                        }
                        Card {
                            // Whisper translates only into English, and Hex offers it only for Spanish: say which pair, and when
                            // the Dictation language means the switch does nothing.
                            Toggle(stringResource(R.string.settings_translate), stringResource(when {
                                !translatable -> R.string.settings_translate_needs_spanish
                                listening -> R.string.settings_translate_heard
                                else -> R.string.settings_translate_detail
                            }), translate, noteLines = 3) { speech.translation = it }
                            Rule(); Toggle(stringResource(R.string.settings_clean),
                                stringResource(if (cleanAvailable) R.string.settings_clean_detail else R.string.settings_clean_unavailable),
                                clean && cleanAvailable, enabled = cleanAvailable, default = true) { speech.clean = it }
                            Rule(); Toggle(stringResource(R.string.dictation_vocabulary), stringResource(R.string.dictation_vocabulary_detail),
                                customVocabulary) { speech.customVocabulary = it }
                            if (customVocabulary) {
                                val ink = colorResource(R.color.ink)
                                BasicTextField(value = vocabularyDraft, onValueChange = {
                                    vocabularyDraft = it; speech.vocabularyTerms = it.split('\n'); words.edited()
                                }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp),
                                    textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp),
                                    cursorBrush = SolidColor(ink), decorationBox = { field ->
                                        Box { if (vocabularyDraft.isEmpty()) Label(stringResource(R.string.dictation_vocabulary_hint), muted = true); field() }
                                    })
                            }
                            WordsRows(speech, words, revision, customVocabulary, { open(Page.Replacements) }, { open(Page.WordsFile) })
                        }
                        Card {
                            Entry(stringResource(R.string.own_model), value = own(Page.Model), action = { open(Page.Model) })
                            // Hex's own model, only while there is something to say about its download.
                            if (model != ModelStore.State.Ready) {
                                val action = modelAction(model)
                                Rule(); Entry(stringResource(R.string.model_title), modelStatus(model), action?.let { stringResource(it) } ?: "",
                                    if (action != null) download else null)
                            }
                            // Not while Automatic chooses among several languages: those dictations all use today's model.
                            // Chosen for this phone (Labs › Pick the English model for this phone), the line says what is
                            // true now: waiting for Wi-Fi, downloading, stopped, or in use.
                            val size = ModelStore.english.megabytes
                            val fastInUse = ly.anoma.hex.own.speechRoute(speech).active == stringResource(R.string.model_fast)
                            val line = if (!fastEnglish || listening || english == ModelStore.State.Ready && !fastInUse) null else if (chosenForPhone) when (english) {
                                ModelStore.State.Ready -> stringResource(R.string.fast_english_chosen)
                                ModelStore.State.WaitingForWifi -> stringResource(R.string.fast_english_chosen_waiting, size)
                                is ModelStore.State.Loading -> stringResource(R.string.fast_english_chosen_loading, size, english.percent)
                                is ModelStore.State.Retry -> stringResource(R.string.fast_english_chosen_problem, stringResource(fastEnglishProblem(english.problem)))
                                ModelStore.State.Available -> null
                            } else if (english == ModelStore.State.Ready) stringResource(R.string.fast_english_in_use) else null
                            if (line != null) { Rule(); Entry(line, action = { open(Page.Labs) }, titleLines = 3) }
                        }
                    }
                    Page.Keyboard -> {
                        Card {
                            Entry(stringResource(R.string.gestures_title), stringResource(R.string.gestures_detail), action = { open(Page.Gestures) })
                        }
                        // With Labs › Keyboard › Test keyboard on Home, the field is on Home instead.
                        if (!testOnHome) PracticeCard(practice) { practice = it }
                        ly.anoma.hex.own.KeyboardPage(typing, revision, layout = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Entry(stringResource(R.string.settings_keyboard_layout),
                                if (selectedLayout == null) stringResource(R.string.settings_layout_follows, automatic.label) else null,
                                selectedLayout?.label ?: stringResource(R.string.settings_automatic), { open(Page.Layout) }) }
                            ly.anoma.hex.own.ResetValue(stringResource(R.string.settings_keyboard_layout),
                                selectedLayout?.layoutCode.orEmpty(), "") { typing.layout = Spoken.matching(it.ifEmpty { null }) }
                            }
                            Rule()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Entry(stringResource(R.string.settings_keyboard_height),
                                value = if (customHeight != null) stringResource(R.string.custom_height_percent, customHeight) else stringResource(height.label),
                                action = { open(Page.Height) }) }
                            ly.anoma.hex.own.ResetValue(stringResource(R.string.settings_keyboard_height), height to customHeight,
                                ly.anoma.hex.keyboard.KeyboardHeight.Normal to (null as Int?)) { (value, percent) ->
                                typing.height = value
                                typing.customHeight = percent != null
                                if (percent != null) typing.customHeightPercent = percent
                            }
                            }
                        }, holds = { open(Page.HoldDelays) })
                        Card {
                            Toggle(stringResource(R.string.emoji_favourites), stringResource(R.string.emoji_favourites_detail),
                                emojiFavourites, noteLines = Int.MAX_VALUE) { typing.emojiFavourites = it }
                            Rule()
                            Toggle(stringResource(R.string.fast_taps), stringResource(R.string.fast_taps_detail),
                                fastTaps, noteLines = Int.MAX_VALUE) { typing.fastTaps = it }
                            if (!fastTaps) ly.anoma.hex.own.HoldAction(stringResource(R.string.forget_gain)) {
                                typing.forgetFastTapsGain()
                            }
                            Rule()
                            Toggle(stringResource(R.string.letter_spaces), stringResource(R.string.letter_spaces_detail),
                                letterSpaces) { typing.letterSpaces = it }
                            Rule()
                            Toggle(stringResource(R.string.shifted_words), stringResource(R.string.shifted_words_detail),
                                shiftedWords) { typing.shiftedWords = it }
                        }
                    }
                    Page.Privacy -> {
                        Card {
                            Toggle(stringResource(R.string.own_private), stringResource(R.string.private_note),
                                ly.anoma.hex.own.PrivateTyping.on(context), noteLines = Int.MAX_VALUE, default = false) {
                                ly.anoma.hex.own.PrivateTyping.turn(context, it)
                            }
                            Rule()
                            Entry(stringResource(R.string.keyboard_menu_clipboard), stringResource(R.string.clipboard_note), action = { open(Page.Clipboard) })
                        }
                        // A statement, not rows that look tappable.
                        // The promise is never cut short: it wraps, with the lock beside its first line.
                        Row(verticalAlignment = Alignment.Top) {
                            Image(painterResource(R.drawable.ic_lock), null, Modifier.padding(top = 3.dp).size(15.dp), colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                            Spacer(Modifier.width(8.dp)); Label(stringResource(R.string.settings_privacy_line), weight = FontWeight.Medium, lines = Int.MAX_VALUE)
                        }
                        Label(stringResource(R.string.settings_privacy_detail), muted = true, size = 14, lines = Int.MAX_VALUE)
                        // What each lab keeps, one row per lab under its own name: rows with no arrow, so they read as a
                        // list, not as links. The policy, one tap below, keeps the long form.
                        Label(stringResource(R.string.own_privacy_keeps), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Card {
                            listOf(R.string.learn_fixes to R.string.settings_privacy_lab_fixes,
                                R.string.adaptive_touch to R.string.settings_privacy_lab_touch,
                                R.string.fast_taps to R.string.settings_privacy_lab_fast_taps,
                                R.string.pick_model to R.string.settings_privacy_lab_model,
                                R.string.clipboard_history to R.string.settings_privacy_lab_clipboard,
                                R.string.imported_words to R.string.settings_privacy_lab_words,
                                R.string.learn_words to R.string.settings_privacy_lab_learned,
                                R.string.own_habits to R.string.own_habits_privacy, R.string.own_screen to R.string.own_screen_privacy).forEachIndexed { i, (name, keeps) ->
                                if (i != 0) Rule()
                                Entry(stringResource(name), stringResource(keeps), titleLines = Int.MAX_VALUE, noteLines = Int.MAX_VALUE)
                            }
                        }
                        Label(stringResource(R.string.settings_privacy_speech_requests), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Label(stringResource(R.string.settings_privacy_speech_recognizer), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Label(stringResource(R.string.settings_privacy_feedback), muted = true, size = 14, lines = Int.MAX_VALUE)
                        // Hex Preview's update check; Play builds have none.
                        stringResource(R.string.settings_privacy_updates).takeIf { it.isNotEmpty() }?.let {
                            Label(it, muted = true, size = 14, lines = Int.MAX_VALUE)
                        }
                        Card {
                            Entry(stringResource(R.string.settings_privacy_policy), action = { open(Page.Policy) })
                            Rule(); Entry(stringResource(R.string.settings_licences), action = { open(Page.Licences) })
                        }
                    }
                    Page.Feedback -> FeedbackForm(done = { open(Page.Home) })
                    Page.Diagnostics -> if (BuildConfig.DIAGNOSTICS) DiagnosticsPage()
                    Page.Replacements -> WordReplacementsPage(speech, words, revision)
                    Page.WordsFile -> WordsFilePage(speech, words, revision)
                    Page.Labs -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Label(stringResource(R.string.labs_dictation), muted = true, size = 14,
                                mod = Modifier.padding(start = 16.dp))
                            Card {
                                val size = ModelStore.english.megabytes
                                                // Its line says what the download is and what stays as it was, and is never cut off, however
                                // large the font.
                                Toggle(stringResource(R.string.fast_english), stringResource(R.string.fast_english_detail, size),
                                    fastEnglish, noteLines = Int.MAX_VALUE) {
                                    speech.fastEnglish = it
                                    // Off is the person's choice: Labs › Pick the English model for this phone never turns it
                                    // on again.
                                    speech.fastEnglishOffByHand = ModelChoice.offByHandWhenFasterEnglishTurned(it, speech.fastEnglishOffByHand)
                                    // Off stops a download under way and drops its partial file; a finished one stays
                                    // until Delete download.
                                    if (!it && english != ModelStore.State.Ready) ModelStore.english.delete(context)
                                }
                                if (fastEnglish) {
                                    Rule()
                                    // The download starts on this tap, with its size on the row, or by itself when Labs › Pick the
                                    // English model for this phone chose it. Like the first model's, it waits for Wi-Fi on a
                                    // network that charges for data, unless the person taps Use mobile data.
                                    when (english) {
                                        ModelStore.State.Available -> Entry(stringResource(R.string.fast_english_download, size), value = "",
                                            action = { ModelStore.english.download(context) })
                                        ModelStore.State.WaitingForWifi -> Entry(stringResource(R.string.fast_english_waiting_wifi, size),
                                            value = stringResource(R.string.model_use_mobile_data), action = { ModelStore.english.useMobileData(context) }, titleLines = 2)
                                        is ModelStore.State.Loading -> Entry(stringResource(R.string.fast_english_loading, size, english.percent))
                                        is ModelStore.State.Retry -> Entry(stringResource(fastEnglishProblem(english.problem)),
                                            value = stringResource(R.string.model_try_again), action = { ModelStore.english.download(context) })
                                        ModelStore.State.Ready -> {
                                            Entry(stringResource(R.string.fast_english_ready, size))
                                            ly.anoma.hex.own.HoldAction(stringResource(R.string.fast_english_delete)) {
                                                ModelStore.english.delete(context); speech.fastEnglish = false
                                                speech.fastEnglishOffByHand = ModelChoice.offByHandWhenFasterEnglishTurned(false, speech.fastEnglishOffByHand)
                                            }
                                        }
                                    }
                                }
                                Rule()
                                // Off pauses sampling. Erasing existing samples requires a separate hold.
                                // On is a new request: an earlier by-hand off of faster English dictation no longer holds it.
                                Toggle(stringResource(R.string.pick_model), stringResource(R.string.pick_model_detail, size),
                                    pickModel, noteLines = Int.MAX_VALUE) {
                                    speech.fastEnglishOffByHand = ModelChoice.offByHandWhenLabTurned(it, speech.fastEnglishOffByHand)
                                    speech.pickModel = it
                                }
                                if (!pickModel) ly.anoma.hex.own.HoldAction(stringResource(R.string.forget_timings)) {
                                    ModelChoiceStore(context).clear()
                                }
                                Rule()
                                // Labs › Learn from my fixes: off, the keyboard tracks nothing, applies nothing and
                                // offers no hints; on, the learned word pairs are listed with a switch each.
                                Toggle(stringResource(R.string.learn_fixes), stringResource(R.string.learn_fixes_detail),
                                    learnFixes, noteLines = Int.MAX_VALUE) {
                                    speech.learnFixes = it
                                    if (!it) forgetting = false
                                }
                                if (learnFixes) {
                                    if (learnedFixes.isEmpty()) {
                                        Rule()
                                        Label(stringResource(R.string.learn_fixes_empty), muted = true, size = 13,
                                            lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                                    } else {
                                        learnedFixes.forEach { fix ->
                                            Rule()
                                            Toggle(fix.heard + " → " + fix.meant,
                                                stringResource(R.string.learn_fixes_count, fix.count),
                                                fix.id !in disabledFixes, default = true) { on -> fixStore.disable(fix.id, !on) }
                                        }
                                    }
                                }
                                if (learnFixes || storedFixes) {
                                    Rule()
                                    if (forgetting) {
                                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                            .padding(start = 16.dp, end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Label(stringResource(R.string.learn_fixes_delete_confirm), size = 14,
                                                lines = 2, mod = Modifier.weight(1f))
                                            Action(stringResource(R.string.learn_fixes_cancel)) { forgetting = false }
                                            ly.anoma.hex.own.HoldAction(stringResource(R.string.learn_fixes_delete_action)) {
                                                fixStore.clear(); AdaptiveTouchStore.clear(context); typing.forgetFastTapsGain()
                                                forgetting = false
                                            }
                                        }
                                    } else {
                                        Entry(stringResource(R.string.learn_fixes_delete), action = { forgetting = true })
                                    }
                                }
                                Rule()
                                Toggle(stringResource(R.string.quick_dictation), stringResource(R.string.quick_dictation_detail),
                                    quickDictation, noteLines = Int.MAX_VALUE) {
                                    QuickDictation.setEnabled(context, it); quickDictation = it
                                }
                                Rule()
                                var speechRecognizer by remember { mutableStateOf(SpeechRecognizerLab.enabled(context)) }
                                Toggle(stringResource(R.string.speech_recognizer),
                                    stringResource(R.string.speech_recognizer_detail),
                                    speechRecognizer, noteLines = Int.MAX_VALUE) {
                                    SpeechRecognizerLab.setEnabled(context, it); speechRecognizer = it
                                }
                            }
                            Label(stringResource(R.string.labs_output), muted = true, size = 14,
                                mod = Modifier.padding(start = 16.dp))
                            Card {
                                Toggle(stringResource(R.string.signature), stringResource(R.string.signature_detail),
                                    signature) { speech.signature = it }
                                if (signature) {
                                    Rule()
                                    val ink = colorResource(R.color.ink)
                                    val problem = Signature.textProblem(signatureDraft)
                                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        BasicTextField(value = signatureDraft, onValueChange = {
                                            signatureDraft = it
                                            // An invalid draft never replaces the saved line.
                                            if (Signature.textProblem(it) == null) speech.signatureText = it.trim()
                                        }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                            textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp),
                                            cursorBrush = SolidColor(ink), decorationBox = { field ->
                                                Box { if (signatureDraft.isEmpty()) Label(Signature.DEFAULT_TEXT, muted = true); field() }
                                            })
                                        if (problem != null) Label(stringResource(when (problem) {
                                            Signature.Problem.Line -> R.string.signature_one_line
                                            Signature.Problem.Length -> R.string.signature_too_long
                                        }), size = 13, muted = true)
                                    }
                                    Rule()
                                    Toggle(stringResource(R.string.signature_same_line), null,
                                        signatureSameLine) { speech.signatureSameLine = it }
                                }
                            }
                            Card {
                                Toggle(stringResource(R.string.test_keyboard_on_home), stringResource(R.string.test_keyboard_on_home_detail),
                                    testOnHome) { typing.testKeyboardOnHome = it }
                            }
                            // Hex Preview and debug builds only.
                            if (BuildConfig.DIAGNOSTICS) {
                                Label(stringResource(R.string.labs_troubleshooting), muted = true, size = 14,
                                    mod = Modifier.padding(start = 16.dp))
                                Card {
                                    Entry(stringResource(R.string.diagnostics), stringResource(R.string.diagnostics_detail),
                                        action = { open(Page.Diagnostics) })
                                }
                            }
                        }
                    }
                    // Gboard's list of heights, Normal in the middle; the keyboard changes the next time it opens. With Labs ›
                    // Keyboard › Custom height on, a step moves its slider there, and the step at its percent is ticked.
                    Page.Height -> Card {
                        KeyboardHeight.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            val ticked = if (customHeight != null) it.percent == customHeight else it == height
                            Entry(stringResource(it.label), value = if (ticked) "✓" else "", action = {
                                typing.height = it
                                if (customHeight != null) typing.customHeightPercent = it.percent
                                back()
                            })
                        }
                    }
                    Page.KeyColors -> Card {
                        KeyColor.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            Entry(stringResource(it.label), value = if (it == keyColor) "✓" else "", action = { typing.keyColor = it; back() })
                        }
                    }
                    Page.HoldDelays -> HoldDelayPage(typing, revision, holdDelay) { back() }
                    Page.Holds -> Card {
                        HoldSpace.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            Entry(stringResource(it.label), stringResource(it.detail),
                                value = if (it == holdSpace) "✓" else "", action = { typing.holdSpace = it; back() })
                        }
                    }
                    Page.Sounds -> SoundSetPage(soundSet, revision) {
                        ly.anoma.hex.own.Tonette.clearFamily(context, ly.anoma.hex.own.Tonette.cues.keys)
                        speech.soundSet = it
                    }
                    Page.HardwareShortcuts -> HardwareShortcutPage(typing, revision) { back() }
                    Page.Styles -> Card {
                        Style.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            Entry(stringResource(it.label), value = if (it == style) "✓" else "", action = { speech.style = it; back() })
                        }
                    }
                    Page.Language, Page.Layout -> {
                        if (page == Page.Layout) Card {
                            Toggle(stringResource(R.string.swiftkey_layout), stringResource(R.string.swiftkey_layout_detail),
                                swiftKeyLayout) { typing.swiftKeyLayout = it }
                            Rule()
                            Toggle(stringResource(R.string.compact_german), stringResource(R.string.compact_german_detail),
                                compactGerman) { typing.compactGerman = it }
                            Rule()
                            Toggle(stringResource(R.string.hungarian_qwerty), stringResource(R.string.hungarian_qwerty_detail),
                                hungarianQwerty) { typing.hungarianQwerty = it }
                            Rule()
                            Toggle(stringResource(R.string.arabic_layout), stringResource(R.string.arabic_layout_detail),
                                arabicLayout, noteLines = Int.MAX_VALUE) { typing.arabicLayout = it }
                            Rule()
                            Toggle(stringResource(R.string.korean_layout), stringResource(R.string.korean_layout_detail),
                                koreanLayout, noteLines = Int.MAX_VALUE) { typing.koreanLayout = it }
                        }
                        Card {
                        val layout = page == Page.Layout
                        // Layouts and dictation languages are separate lists that happen to match today.
                        val choices: List<Triple<String?, Boolean, () -> Unit>> =
                            if (layout) (listOf(null) + Spoken.available(arabicLayout, koreanLayout)).map { Triple(it?.label, it == selectedLayout, { typing.layout = it }) }
                            else (listOf(null) + DictationLanguage.entries).map { Triple(it?.label, it == selectedLanguage, { speech.language = it }) }
                        choices.forEachIndexed { i, (label, chosen, pick) ->
                            if (i != 0) Rule()
                            // Automatic dictates in one language it picks, never the one spoken: its entry says which, now.
                            // With Labs › Automatic listens for the language, it lists the ones it chooses among.
                            Entry(label ?: stringResource(R.string.settings_automatic),
                                if (label != null) null else if (layout) stringResource(R.string.settings_layout_automatic_detail)
                                else if (automaticChoices.size > 1) languageList
                                else languageList + " · " + stringResource(R.string.dictation_language_automatic_detail),
                                if (chosen) "✓" else "", { pick(); back() })
                        }
                    }
                    }
                    Page.Policy, Page.Licences, Page.Licence -> {
                        val asset = when (page) { Page.Policy -> "privacy-policy.txt"; Page.Licences -> "licenses/credits.txt"; else -> "licenses/$licence" }
                        val text = remember(asset) { context.assets.open(asset).bufferedReader().use { it.readText() } }
                        SelectionContainer { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { Document(text) } }
                        // The credits name these files; each opens here.
                        if (page == Page.Licences) Card {
                            licenceFiles(context).forEachIndexed { i, file ->
                                if (i != 0) Rule()
                                Entry(file, action = { licence = file; open(Page.Licence) })
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/** What is chosen on a page of ours, before the arrow. */
@Composable private fun own(page: Page): String {
    val context = LocalContext.current
    return when (page) {
        Page.Appearance -> Themes.name(context) + "  ›"
        Page.Model -> Models.name(context) + "  ›"
        Page.Scene -> stringResource(ly.anoma.hex.own.Moves.of(context).scene.title) + "  ›"
        Page.Words -> stringResource(ly.anoma.hex.own.Moves.of(context).words.title) + "  ›"
        else -> "›"
    }
}

@Composable internal fun Label(text: String, size: Int = 16, weight: FontWeight = FontWeight.Normal,
                              muted: Boolean = false, inverted: Boolean = false, lines: Int = Int.MAX_VALUE, mod: Modifier = Modifier) {
    BasicText(text, mod, style = TextStyle(fontFamily = inter, fontWeight = weight, fontSize = size.sp,
        lineHeight = (size + 5).sp, color = colorResource(if (inverted) R.color.accent_ink else if (muted) R.color.quiet else R.color.ink)),
        maxLines = lines, overflow = TextOverflow.Ellipsis)
}
/** Plain text as paragraphs: hard-wrapped lines joined so they wrap to the screen, and a short first line
 * with no closing punctuation (the policy's section names) set as a heading. */
@Composable private fun Document(text: String) {
    for (block in text.trim().split(Regex("\\n\\s*\\n"))) {
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) continue
        val titled = lines.size > 1 && lines[0].length <= 40 && lines[0].last() !in ".,:;!?)"
        if (titled) Column { Label(lines[0], size = 15, weight = FontWeight.SemiBold); Label(reflow(lines.drop(1)), size = 14, lines = Int.MAX_VALUE) }
        else Label(reflow(lines), size = 14, lines = Int.MAX_VALUE)
    }
}
/** Joins a line to the next unless it ends a sentence or a list entry, or ends with an address. */
private fun reflow(lines: List<String>) = buildString {
    for ((i, line) in lines.withIndex()) {
        append(line)
        if (i == lines.lastIndex) break
        val ends = line.last() in ".:;!?)" || line.substringAfterLast(' ').startsWith("http")
        append(if (ends) "\n" else " ")
    }
}
@Composable internal fun Action(text: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) { Label(text, weight = FontWeight.Medium, size = 15) }
}
@Composable internal fun Card(mod: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(mod.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.sheet)), content = content)
}
@Composable internal fun Rule() {
    Spacer(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(colorResource(R.color.rule)))
}
@Composable private fun RowScope.RowTitle(title: String, note: String?, noteLines: Int = Int.MAX_VALUE, titleLines: Int = Int.MAX_VALUE) {
    Column(Modifier.weight(1f)) {
        Label(title, weight = FontWeight.Medium, lines = titleLines)
        if (note != null) Label(note, size = 13, muted = true, lines = noteLines)
    }
}
@Composable internal fun Entry(title: String, note: String? = null, value: String = "›", action: (() -> Unit)? = null,
                               titleLines: Int = Int.MAX_VALUE, noteLines: Int = Int.MAX_VALUE) {
    val click = if (action != null) Modifier.clickable(role = Role.Button, onClick = action) else Modifier
    Row(Modifier.fillMaxWidth().then(click).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val stacked = action != null && value.length > 2 &&
            (value.length > 21 || (title.length + value.length) * LocalDensity.current.fontScale > 30)
        if (stacked) {
            Column(Modifier.weight(1f)) {
                Label(title, weight = FontWeight.Medium, lines = titleLines)
                if (note != null) Label(note, size = 13, muted = true, lines = noteLines)
                Label(value, muted = true, size = 15)
            }
        } else {
            RowTitle(title, note, noteLines, titleLines)
            if (action != null && value.isNotEmpty()) Label(value, muted = true, size = if (value == "›") 22 else 15)
        }
    }
}
@Composable internal fun Toggle(title: String, note: String?, on: Boolean, enabled: Boolean = true, noteLines: Int = Int.MAX_VALUE,
                                default: Boolean? = false, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = change)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RowTitle(title, note, noteLines)
        if (default != null && enabled) ly.anoma.hex.own.ResetValue(title, on, default, change)
        Box(Modifier.size(38.dp, 23.dp).background(colorResource(if (on) R.color.accent else R.color.modifier), RoundedCornerShape(50))
            .padding(3.dp), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Spacer(Modifier.size(17.dp).background(colorResource(if (on) R.color.accent_ink else R.color.key), RoundedCornerShape(50)))
        }
    }
}

/** The Test keyboard… field: Keyboard's practice field, or Home's with Labs › Keyboard › Test keyboard on Home. */
@Composable
private fun PracticeCard(practice: String, mod: Modifier = Modifier, change: (String) -> Unit) {
    val ink = colorResource(R.color.ink)
    Card(mod) {
        BasicTextField(value = practice, onValueChange = change, maxLines = 4,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            textStyle = TextStyle(color = ink, fontFamily = inter, fontSize = 16.sp),
            cursorBrush = SolidColor(ink), decorationBox = { field ->
                Box(propagateMinConstraints = true) { if (practice.isEmpty()) Label(stringResource(R.string.settings_test_keyboard), muted = true); field() }
            })
    }
}
