package ly.anoma.hex


import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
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
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.diagnostics.DiagnosticsPage
import ly.anoma.hex.feedback.Feedback
import ly.anoma.hex.feedback.FeedbackForm
import ly.anoma.hex.keyboard.KeyColor
import ly.anoma.hex.keyboard.hexClip
import ly.anoma.hex.keyboard.VoiceOnly
import ly.anoma.hex.keyboard.HoldSpace
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.own.AppearancePage
import ly.anoma.hex.own.BarPage
import ly.anoma.hex.own.Models
import ly.anoma.hex.own.ModelPage
import ly.anoma.hex.own.ThemePage
import ly.anoma.hex.own.Themes
import ly.anoma.hex.speech.*
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.updates.Updates
import ly.anoma.hex.words.WordReplacementsPage
import ly.anoma.hex.words.WordsFilePage
import ly.anoma.hex.words.WordsStore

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
    val revision = settingsRevision(context)
    val automatic = remember(revision, LocalConfiguration.current) { speech.spoken }
    // What Automatic dictates in: one language, or with Labs › Automatic listens for the language those it chooses among.
    val automaticChoices = remember(revision, LocalConfiguration.current) { speech.automaticCandidates }
    val listenForLanguage = remember(revision) { speech.listenForLanguage }
    val selectedLanguage = remember(revision) { speech.language }
    val listening = selectedLanguage == null && automaticChoices.size > 1
    val languageList = automaticChoices.joinToString(stringResource(R.string.language_list_separator)) { it.label }
    val selectedLayout = remember(revision) { typing.pinnedLayout }
    val savedLayout = remember(revision) { typing.layout }
    val layoutNote = when {
        savedLayout != null && selectedLayout == null ->
            "Saved · ${savedLayout.label}. Turn on " + stringResource(if (savedLayout == Spoken.Arabic) R.string.arabic_layout else R.string.korean_layout) +
                " to use it. Current keys · ${(automatic.layout ?: Spoken.English).label}."
        selectedLayout == null -> stringResource(R.string.settings_layout_follows, (automatic.layout ?: Spoken.English).label)
        else -> stringResource(R.string.layout_purpose)
    }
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
    val words = remember(context) { WordsStore(context) }
    val signature = remember(revision) { speech.signature }
    val signatureSameLine = remember(revision) { speech.signatureSameLine }
    val fastEnglish = remember(revision) { speech.fastEnglish }
    val pickModel = remember(revision) { speech.pickModel }
    // Dictation › Model › Advanced recognition chose faster English dictation, and nobody turned it off since.
    val chosenForPhone = remember(revision) { pickModel && !speech.fastEnglishOffByHand && ModelChoiceStore(context).state.decided }
    val fieldWords = remember(revision) { speech.fieldWords }
    val english = ModelStore.english.state.collectAsState().value
    var signatureDraft by remember { mutableStateOf(speech.signatureText) }
    val toolsBetweenWords = remember(revision) { typing.toolsBetweenWords }
    val clipboardKeys = remember(revision) { typing.clipboardKeys }
    val swipeDeleteLetters = remember(revision) { typing.swipeDeleteLetters }
    val holdSpace = remember(revision) { typing.holdSpace }
    val swiftKeyLayout = remember(revision) { typing.swiftKeyLayout }
    val compactGerman = remember(revision) { typing.compactGerman }
    val hungarianQwerty = remember(revision) { typing.hungarianQwerty }
    val arabicLayout = remember(revision) { typing.arabicLayout }
    val koreanLayout = remember(revision) { typing.koreanLayout }
    val voiceOnly = remember(revision) { typing.voiceOnly }
    val voiceBarOnSwitch = remember(revision) { typing.voiceBarOnSwitch }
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
    // A hidden field or leaving Output and formatting shows the saved line again, never an unsaved draft.
    LaunchedEffect(page, signature) { if (page != Page.DictationOutput || !signature) signatureDraft = speech.signatureText }
    var copied by remember(transcript) { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val positions = remember { mutableMapOf<Page, androidx.compose.foundation.ScrollState>() }
    var targetLabel by remember { mutableStateOf("") }
    var find by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(arrayListOf<Int>()) }
    fun open(next: Page, returning: Boolean = false) {
        // A send in progress keeps the form; leaving it otherwise drops what was written.
        if (page == Page.Feedback && next != Page.Feedback) { if (Feedback.sending) return; Feedback.close() }
        if (phase != SpeechPhase.Idle) cancel()
        if (next == Page.Home) history = arrayListOf()
        else if (!returning && page != next) history = ArrayList(history + page.name)
        targetLabel = ""
        page = next
    }
    var part by rememberSaveable { mutableStateOf(ly.anoma.hex.own.LookPart.Start) }
    fun back() {
        if (page == Page.Appearance && part != ly.anoma.hex.own.LookPart.Start) part =
            if (part == ly.anoma.hex.own.LookPart.Fonts) ly.anoma.hex.own.LookPart.Letters else ly.anoma.hex.own.LookPart.Start
        else {
            val parent = history.lastOrNull()?.let { Page.valueOf(it) } ?: page.parent
            history = ArrayList(history.dropLast(1))
            open(parent, returning = true)
        }
    }
    BackHandler(page == Page.Home && find.isNotEmpty()) { find = "" }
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
        val folds = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
        key(page) {
            CompositionLocalProvider(LocalSearchTarget provides targetLabel, LocalFolds provides folds, LocalPageKey provides page.name,
                LocalSettingsSurface provides (page != Page.Home)) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .padding(horizontal = if (page == Page.Home) 18.dp else 12.dp).padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(if (page == Page.Home) 16.dp else 14.dp)) {
                Column {
                    Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (page == Page.Home) Image(painterResource(R.drawable.h4x_brand_mark), null, Modifier.size(27.dp),
                            colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        else Box(Modifier.size(48.dp).clip(CircleShape).background(colorResource(R.color.sheet))
                            .clickable(role = Role.Button) { back() }, contentAlignment = Alignment.Center) {
                            Image(painterResource(ly.anoma.hex.own.KeyLook(androidx.compose.ui.platform.LocalContext.current).phoneIcon(R.drawable.ic_back)), stringResource(R.string.back), Modifier.size(22.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                        }
                        Spacer(Modifier.width(if (page == Page.Home) 10.dp else 12.dp))
                        Label(when {
                            page == Page.Appearance -> stringResource(part.title)
                            page == Page.Licence -> licence
                            page == Page.Feedback && Feedback.phase is Feedback.Phase.Sent -> stringResource(R.string.feedback_thanks_title)
                            else -> stringResource(page.title)
                        }, size = if (page == Page.Home && LocalDensity.current.fontScale <= 1.25f) 25 else 21, weight = FontWeight.SemiBold,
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
                            .heightIn(min = if (steps > 0) 48.dp else 26.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (steps == 0) Image(painterResource(ly.anoma.hex.own.KeyLook(androidx.compose.ui.platform.LocalContext.current).phoneIcon(R.drawable.ic_check)), null, Modifier.size(16.dp),
                                colorFilter = ColorFilter.tint(colorResource(R.color.quiet)))
                            Spacer(Modifier.width(4.dp)); Label(status, muted = true, size = 14)
                            if (steps > 0) Label("  ›", muted = true)
                        }
                    }
                }
                if (page == Page.Home) {
                    SearchSettings(find) { find = it }
                    LaunchedEffect(find) { if (find.isNotBlank()) positions[Page.Home]?.scrollTo(0) }
                }
                val selfScroll = page in setOf(Page.Words, Page.Live, Page.Appearance, Page.Tonette, Page.Theme)
                Column(Modifier.fillMaxWidth().weight(1f)
                    .then(if (selfScroll) Modifier else Modifier.verticalScroll(positions.getOrPut(page) { androidx.compose.foundation.ScrollState(0) }))
                    .padding(bottom = if (selfScroll) 0.dp else 24.dp),
                    verticalArrangement = Arrangement.spacedBy(if (page == Page.Home) 14.dp else 12.dp)) {
                when (page) {
                    Page.Home -> {
                        if (find.isBlank()) {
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
                            val smart = remember(revision) { ly.anoma.hex.own.SmartFont.chosen(context) }
                            if (smart != null) ly.anoma.hex.own.SmartText(transcript, smart, Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp))
                            else SelectionContainer { Label(transcript, mod = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), lines = Int.MAX_VALUE) }
                            // iPhone Hex's Copy and Clear. Android 13 and later show their own copied preview.
                            Row(Modifier.padding(horizontal = 4.dp)) {
                                Action(stringResource(if (copied) R.string.home_copied else R.string.home_copy)) {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(hexClip(context.getString(R.string.app_name), transcript))
                                    copied = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                                }
                                ly.anoma.hex.own.ConfirmAction(stringResource(R.string.home_clear), stringResource(R.string.current_transcript), clear)
                            }
                        }
                        if (notice != null) Label(notice, muted = true, size = 14, lines = 3)
                        if(phase==SpeechPhase.Idle)ly.anoma.hex.own.LeanRecoveryCard(speech,revision,{open(it)}){part=ly.anoma.hex.own.LookPart.Fonts;open(Page.Appearance)}
                        if (testOnHome) PracticeCard(practice, Modifier.onGloballyPositioned {
                            practiceCard = it.boundsInWindow()
                            practiceCut = practiceCard!!.height < it.size.height - 1 || practiceCard!!.width < it.size.width - 1
                        }) { practice = it }
                        Updates.HomeCard()
                        if (BuildConfig.BUILD_TYPE == "preview") Updates.SettingsCard()
                        }
                        SettingsIndex(find, expanded.toSet(), { group ->
                            expanded = ArrayList(if (group in expanded) expanded - group else expanded + group)
                        }, { dest, section, label ->
                            when (dest) {
                                Page.Setup -> setupPage(1)
                                Page.SystemSettings -> systemSettings()
                                Page.Feedback -> sendFeedback()
                                else -> {
                                    if (dest == Page.Appearance) part = section
                                    if (find.isNotBlank()) positions.remove(dest)
                                    open(dest)
                                    targetLabel = label
                                }
                            }
                        }, Feedback.available)
                    }
                    Page.SystemSettings, Page.Setup -> Unit
                    Page.Analytics -> ly.anoma.hex.own.AnalyticsPage()
                    Page.Stats -> ly.anoma.hex.own.TypingStatsPage()
                    Page.Updates -> { Updates.SettingsCard(); Updates.ComponentsCard() }
                    Page.Changelog -> ly.anoma.hex.own.ChangelogPage()
                    Page.Tonette -> ly.anoma.hex.own.TonettePage()
                    Page.SoundPacks -> ly.anoma.hex.own.SoundPacks(speech, revision)
                    Page.Audio -> {
                        val pack = remember(revision) { ly.anoma.hex.own.SoundPack.read(context, speech) }
                        Card {
                            Entry(stringResource(R.string.sound_pack), stringResource(R.string.sound_pack_detail), value = pack.title(context),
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
                        Fold(R.string.sound_fine, stringResource(R.string.mix_detail)) {
                        Card {
                            Entry(stringResource(R.string.sound_mix_title), stringResource(R.string.mix_detail), action = { open(Page.SoundMix) })
                            Rule()
                            Entry(stringResource(R.string.tonette), stringResource(R.string.effect_detail), action = { open(Page.Tonette) })
                        }
                    }
                    }
                    Page.Haptics -> ly.anoma.hex.own.HapticsPage(typing, revision)
                    Page.Animations -> {
                        listOf(Page.Motion, Page.Words, Page.Scene, Page.NextKey).forEach { dest ->
                            Card {
                                Entry(stringResource(dest.title), value = own(dest), action = { open(dest) },
                                    defaultLabel = when (dest) {
                                        Page.Scene -> stringResource(ly.anoma.hex.own.Scene.Dots.title)
                                        Page.Words -> stringResource(ly.anoma.hex.own.WordMove.Letters.title)
                                        else -> null
                                    })
                            }
                        }
                    }
                    Page.Appearance -> AppearancePage(typing, revision, part, { part = it }, { open(Page.Theme) }, { open(Page.Paint) }) {
                        PracticeCard(practice) { practice = it }
                    }
                    Page.Theme -> ThemePage(typing,revision,{open(Page.Paint)},{next -> part=next;open(Page.Appearance)}) {
                        Card {
                            Toggle(stringResource(R.string.key_colors), stringResource(R.string.settings_key_color_note), keyColors) { typing.keyColors = it }
                            Needs(keyColors,R.string.key_colors) {
                                Rule()
                                ly.anoma.hex.own.ResetEntry(R.string.key_color, null, stringResource(keyColor.label),
                                    keyColor, KeyColor.Automatic, { open(Page.KeyColors) }, stringResource(KeyColor.Automatic.label)) { typing.keyColor = it }
                            }
                        }
                    }
                    Page.Paint -> ly.anoma.hex.own.PaintPage()
                    Page.Motion -> ly.anoma.hex.own.MotionPage(typing, revision) { PracticeCard(practice) { practice = it } }
                    Page.Scene -> ly.anoma.hex.own.ScenePage({ open(Page.Live) }, { open(Page.FloatingAppearance) })
                    Page.FloatingAppearance -> ly.anoma.hex.own.FloatingAppearancePage()
                    Page.Recorders -> ly.anoma.hex.own.RecorderLookRows(revision)
                    Page.Live -> Available(setup.mic,stringResource(R.string.need_microphone)) { ly.anoma.hex.own.LivePage() }
                    Page.Phrases -> ly.anoma.hex.own.PhrasePage({ open(Page.PredictionModel) }, { open(Page.Writing) })
                    Page.Words -> ly.anoma.hex.own.WordsPage()
                    Page.Bar -> {
                        Card {
                            Toggle(stringResource(R.string.keyboard_tools), stringResource(R.string.keyboard_tools_detail),
                                typing.keyboardTools, default = true, noteLines = Int.MAX_VALUE) { typing.keyboardTools = it }
                            Rule()
                            Needs(typing.keyboardTools,R.string.keyboard_tools) {
                            Toggle(stringResource(R.string.tools_between_words), stringResource(R.string.tools_between_words_detail),
                                toolsBetweenWords, noteLines = Int.MAX_VALUE) { typing.toolsBetweenWords = it }
                            }
                        }
                        Card {
                            Toggle(stringResource(R.string.clipboard_keys), stringResource(R.string.clipboard_keys_detail),
                                clipboardKeys, noteLines = Int.MAX_VALUE) { typing.clipboardKeys = it }
                            Rule()
                            Toggle(stringResource(R.string.hex_key_left), stringResource(R.string.hex_key_left_detail),
                                hexKeyLeft) { typing.hexKeyLeft = it }
                            Rule()
                            Toggle(stringResource(R.string.volume_in_menu), stringResource(R.string.volume_in_menu_detail),
                                volumeInMenu) { typing.volumeInMenu = it }
                        }
                        BarPage(typing.keyboardTools, revision, { open(Page.Editing) }, { open(Page.BarTools) })
                        Card { Entry(stringResource(Page.Clipboard.title), stringResource(R.string.clipboard_note), action = { open(Page.Clipboard) }) }
                    }
                    Page.BarTools -> ly.anoma.hex.own.BarToolsPage(typing.keyboardTools,revision)
                    Page.Clipboard -> ly.anoma.hex.own.ClipboardOptions(typing, revision)
                    Page.Gestures -> {
                        SettingsSection(stringResource(R.string.settings_group_gestures))
                        ly.anoma.hex.own.SwipeRows(typing, revision) { open(Page.HoldDelays) }
                        SettingsSection(stringResource(R.string.settings_group_delete_cursor))
                        Card {
                            Needs(typing.swipe, R.string.settings_swipe) {
                                Toggle(stringResource(R.string.swipe_delete_letters), stringResource(R.string.swipe_delete_letters_detail),
                                    swipeDeleteLetters) { typing.swipeDeleteLetters = it }
                            }
                            Rule(); DeleteWordsRows(typing, revision)
                        }
                        Card { CursorRulerRows(typing, revision) }
                        Card {
                            ly.anoma.hex.own.ResetEntry(R.string.hold_space, stringResource(R.string.hold_space_detail),
                                stringResource(holdSpace.label), holdSpace, HoldSpace.Languages, { open(Page.Holds) }, stringResource(HoldSpace.Languages.label)) {
                                typing.holdSpace = it
                            }
                        }
                        Card { HardwareKeyboardRows(typing, revision) { open(Page.HardwareShortcuts) } }
                    }
                    Page.VoiceBehavior -> {
                        Card {
                            Toggle(stringResource(R.string.recent_languages_first),
                                stringResource(R.string.recent_languages_first_detail),
                                recentLanguagesFirst) { typing.recentLanguagesFirst = it }
                        }
                        SettingsSection(stringResource(R.string.settings_group_voice_open))
                        Card {
                            Available(setup.mic || voiceOnly, stringResource(R.string.need_microphone)) {
                                Toggle(stringResource(R.string.voice_only_mode), stringResource(R.string.voice_only_detail),
                                    voiceOnly, noteLines = Int.MAX_VALUE) {
                                    typing.voiceOnly = it; VoiceOnly.setEnabledFromSettings(context, it)
                                }
                            }
                            Rule()
                            Needs(voiceOnly, R.string.voice_only_mode) {
                                Toggle(stringResource(R.string.voice_bar_on_switch), stringResource(R.string.voice_bar_on_switch_detail),
                                    voiceBarOnSwitch, noteLines = Int.MAX_VALUE) { typing.voiceBarOnSwitch = it }
                            }
                        }
                        Card {
                            Available(setup.mic || voiceBarFromMenu, stringResource(R.string.need_microphone)) {
                                Toggle(stringResource(R.string.voice_bar_from_menu), stringResource(R.string.voice_bar_from_menu_detail),
                                    voiceBarFromMenu) { typing.voiceBarFromMenu = it }
                            }
                            Rule()
                            Available(setup.mic, stringResource(R.string.need_microphone)) {
                                Needs(voiceBarFromMenu, R.string.voice_bar_from_menu) {
                                    Toggle(stringResource(R.string.voice_bar_first), stringResource(R.string.voice_bar_first_detail),
                                        voiceBarFirst, noteLines = Int.MAX_VALUE) { typing.voiceBarFirst = it }
                                }
                            }
                        }
                        Card {
                            Toggle(stringResource(R.string.speech_requests), stringResource(R.string.speech_requests_detail),
                                speechRequests, noteLines = Int.MAX_VALUE) {
                                SpeechRequests.setEnabled(context, it); speechRequests = it
                            }
                        }
                        SettingsSection(stringResource(R.string.settings_integrations))
                            Card {
                                Toggle(stringResource(R.string.quick_dictation), stringResource(R.string.quick_dictation_detail),
                                    quickDictation, noteLines = Int.MAX_VALUE) {
                                    QuickDictation.setEnabled(context, it); quickDictation = it
                                }
                                Rule()
                                var speechRecognizer by remember { mutableStateOf(SpeechRecognizerLab.enabled(context)) }
                                Toggle(stringResource(R.string.speech_recognizer),
                                    stringResource(R.string.speech_recognizer_detail),
                                    speechRecognizer, noteLines = Int.MAX_VALUE, default = SpeechRecognizerLab.enabledByDefault(context)) {
                                    SpeechRecognizerLab.setEnabled(context, it); speechRecognizer = it
                                }
                            }
                        SettingsSection(stringResource(R.string.settings_group_voice_bar))
                        Card {
                            Toggle(stringResource(R.string.voice_bar_editing), stringResource(R.string.voice_bar_editing_detail),
                                remember(revision) { typing.voiceBarEditing }, noteLines = Int.MAX_VALUE) { typing.voiceBarEditing = it }
                            Rule()
                            Toggle(stringResource(R.string.voice_bar_tools), stringResource(R.string.voice_bar_tools_detail),
                                remember(revision) { typing.voiceBarTools }, default = true, noteLines = Int.MAX_VALUE) { typing.voiceBarTools = it }
                            Rule()
                            Toggle(stringResource(R.string.voice_bar_words), stringResource(R.string.voice_bar_words_detail),
                                remember(revision) { typing.voiceBarWords }, noteLines = Int.MAX_VALUE) { typing.voiceBarWords = it }
                        }
                    }
                    Page.Editing -> ly.anoma.hex.own.EditingPage(revision)
                    Page.Dictionary -> ly.anoma.hex.own.DictionaryPage()
                    Page.Writing -> ly.anoma.hex.own.WritingPage({ open(Page.Model) }, { open(Page.PredictionModel) },
                        { open(Page.GrammarModel) }, { open(Page.RewriteModel) }, { open(Page.Phrases) }, { open(Page.VoiceModels) })
                    Page.PredictionModel -> ly.anoma.hex.own.PredictionPage { open(Page.Phrases) }
                    Page.GrammarModel, Page.RewriteModel -> ly.anoma.hex.own.WriterPage(page == Page.GrammarModel)
                    Page.SoundMix -> {
                        val count = ly.anoma.hex.own.Tonette.prefs(context).all.size
                        val custom = remember { count > 0 }
                        if (count > 0 || custom) Card {
                            if (count > 0) Entry(stringResource(R.string.tonette_regular))
                            ly.anoma.hex.own.TonetteResets(revision)
                        }
                        Available(!typing.silentKeys, stringResource(R.string.need_audio)) {
                        ly.anoma.hex.own.AudioPage(typing, revision)
                        ly.anoma.hex.own.SoundMix(typing, ly.anoma.hex.own.KeyLook(context).sounds)
                        }
                        Needs(dictationSounds, R.string.dictation_sounds) {
                        Card { Entry(stringResource(R.string.dictation_sound), value = stringResource(soundSet.label), action = { open(Page.Sounds) }) }
                        ly.anoma.hex.own.CueLevels(dictationSounds, soundSet)
                        }
                    }
                    Page.Grammar -> ly.anoma.hex.own.GrammarSettingsPage { open(Page.GrammarModel) }
                    Page.Suggestions -> {
                        ly.anoma.hex.own.SuggestionsPage(typing, revision, { open(Page.Phrases) }, { open(Page.NextKey) })
                        SettingsSection(stringResource(R.string.settings_group_related))
                        Card {
                            Entry(stringResource(R.string.models_predict), action = { open(Page.PredictionModel) })
                            Rule(); Entry(stringResource(Page.Words.title), stringResource(R.string.settings_suggestion_motion_note), action = { open(Page.Words) })
                            Rule(); Entry(stringResource(Page.Clipboard.title), stringResource(R.string.clipboard_note), action = { open(Page.Clipboard) })
                        }
                    }
                    Page.NextKey -> ly.anoma.hex.own.NextKeyPage(typing, revision)
                    Page.Typing -> ly.anoma.hex.own.CorrectionsPage(typing, revision)
                    Page.Accuracy -> {
                        ly.anoma.hex.own.AccuracyPage(typing, revision)
                        SettingsSection(stringResource(R.string.settings_group_related))
                        Card { Entry(stringResource(Page.Fit.title), stringResource(R.string.fit_page_note), action = { open(Page.Fit) })
                            Rule(); Entry(stringResource(Page.Learning.title), stringResource(R.string.settings_learning_manage_note), action = { open(Page.Learning) }) }
                    }
                    Page.Fit -> {
                        ly.anoma.hex.own.ThumbPage(typing, revision)
                        Card { Entry(stringResource(Page.Learning.title), stringResource(R.string.settings_learning_manage_note), action = { open(Page.Learning) }) }
                        if (!testOnHome) PracticeCard(practice) { practice = it }
                    }
                    Page.Learning -> ly.anoma.hex.own.LearningPage(typing, revision)
                    Page.Vocabulary -> {
                        ly.anoma.hex.own.VocabularyPage(speech, typing, words, revision) { open(it) }
                        Card { Entry(stringResource(Page.Learning.title), stringResource(R.string.settings_learning_manage_note), action = { open(Page.Learning) }) }
                    }
                    Page.Templates -> ly.anoma.hex.own.TemplatePage()
                    Page.Crashes -> ly.anoma.hex.own.CrashPage()
                    Page.Backup -> ly.anoma.hex.own.BackupPage()
                    Page.SettingsFile -> ly.anoma.hex.own.SettingsFilePage()
                    Page.Model -> {
                        Card { Entry(stringResource(R.string.settings_recognition_advanced), stringResource(R.string.settings_recognition_advanced_note),
                            value = stringResource(if(Models.chosen(context).isNotEmpty())R.string.recognition_automatic_only else if(fastEnglish||pickModel)R.string.choice_on else R.string.choice_off), action = { open(Page.RecognitionAdvanced) }) }
                        ModelPage { open(Page.Language) }
                    }
                    Page.Voices -> ly.anoma.hex.own.ReadAppearancePage { open(Page.VoiceModels) }
                    Page.VoiceModels -> ly.anoma.hex.own.VoicesPage { open(Page.Voices) }
                    Page.Anywhere -> {
                        ly.anoma.hex.own.AnywhereSettings()
                        Card { Entry(stringResource(R.string.settings_recorders), stringResource(R.string.settings_recorders_note), action = { open(Page.Recorders) }) }
                    }
                    Page.DictationProcess -> ly.anoma.hex.own.DictationProcessPage()
                    Page.Dictation -> {
                        SettingsSection(stringResource(R.string.settings_group_language))
                        Card {
                            ly.anoma.hex.own.ResetEntry(R.string.settings_dictation_language,
                                if (selectedLanguage == null) languageList else null,
                                selectedLanguage?.label ?: stringResource(R.string.settings_automatic),
                                selectedLanguage?.code.orEmpty(), "", { open(Page.Language) }, stringResource(R.string.settings_automatic)) {
                                speech.language = DictationLanguage.matching(it)
                            }
                        }
                        Card {
                            Toggle(stringResource(R.string.listen_for_language), stringResource(R.string.listen_for_language_detail),
                                listenForLanguage, noteLines = Int.MAX_VALUE, default = !fastEnglish) { speech.listenForLanguage = it }
                            Rule()
                            // Whisper translates only into English, and Hex offers it only for Spanish.
                            Toggle(stringResource(R.string.settings_translate), stringResource(when {
                                !translatable -> R.string.settings_translate_needs_spanish
                                listening -> R.string.settings_translate_heard
                                else -> R.string.settings_translate_detail
                            }), translate, enabled = translatable) { speech.translation = it }
                        }
                        SettingsSection(stringResource(R.string.settings_writing_processing))
                        Card {
                            Entry(stringResource(R.string.own_model), value = own(Page.Model), action = { open(Page.Model) },
                                defaultLabel = stringResource(R.string.models_auto))
                            // Hex's own model, only while there is something to say about its download.
                            if (model != ModelStore.State.Ready && Models.chosen(context).isEmpty()) {
                                val action = modelAction(model)
                                Rule(); Entry(stringResource(R.string.model_title), modelStatus(model), action?.let { stringResource(it) } ?: "",
                                    if (action != null) download else null)
                            }
                            // Not while Automatic chooses among several languages: those dictations all use today's model.
                            // Chosen for this phone (Dictation › Model › Advanced recognition), the line says what is
                            // true now: waiting for Wi-Fi, downloading, stopped, or in use.
                            val size = ModelStore.english.megabytes
                            val fastInUse = ly.anoma.hex.own.speechRoute(speech).active == stringResource(R.string.model_fast)
                            val line = if (Models.chosen(context).isNotEmpty() || !fastEnglish || listening || english == ModelStore.State.Ready && !fastInUse) null else if (chosenForPhone) when (english) {
                                ModelStore.State.Ready -> stringResource(R.string.fast_english_chosen)
                                ModelStore.State.WaitingForWifi -> stringResource(R.string.fast_english_chosen_waiting, size)
                                is ModelStore.State.Loading -> stringResource(R.string.fast_english_chosen_loading, size, english.percent)
                                is ModelStore.State.Retry -> stringResource(R.string.fast_english_chosen_problem, stringResource(fastEnglishProblem(english.problem)))
                                ModelStore.State.Available -> null
                            } else if (english == ModelStore.State.Ready) stringResource(R.string.fast_english_in_use) else null
                            if (line != null) { Rule(); Entry(line, action = { open(Page.RecognitionAdvanced) }, titleLines = 3) }
                        }
                        Card {
                            Entry(stringResource(R.string.settings_output), stringResource(R.string.settings_output_note),
                                value = stringResource(style.label), action = { open(Page.DictationOutput) })
                            Rule()
                            val enabled = remember(context,revision) { ly.anoma.hex.own.DictationProcess(context).enabled }
                            Entry(stringResource(R.string.post_title), stringResource(R.string.settings_post_summary),
                                value = stringResource(if(enabled) R.string.choice_on else R.string.choice_off), action = { open(Page.DictationProcess) })
                        }
                        SettingsSection(stringResource(R.string.settings_recording_presence))
                        Card {
                            val moves = ly.anoma.hex.own.Moves.of(context)
                            val layout = if(moves.slimVoice) R.string.voice_compact else if(moves.expandedVoice) R.string.voice_expanded else R.string.voice_standard
                            Entry(stringResource(R.string.settings_voice_appearance), stringResource(R.string.settings_voice_appearance_note), value = stringResource(layout), action = { open(Page.Scene) })
                            Rule(); Entry(stringResource(R.string.settings_floating_appearance), stringResource(R.string.settings_floating_appearance_note),
                                value = stringResource(if(moves.floatingVoice) R.string.choice_on else R.string.choice_off), action = { open(Page.FloatingAppearance) })
                            Rule(); Entry(stringResource(R.string.voice_behavior), action = { open(Page.VoiceBehavior) })
                        }
                        SettingsSection(stringResource(R.string.settings_group_related))
                        Card {
                            Entry(stringResource(R.string.settings_context), stringResource(R.string.settings_context_note), action = { open(Page.DictationContext) })
                            Rule(); Entry(stringResource(R.string.read_aloud), stringResource(R.string.voices_note), action = { open(Page.Voices) })
                            Rule(); Entry(stringResource(R.string.settings_recorders), stringResource(R.string.settings_recorders_note), action = { open(Page.Recorders) })
                        }
                    }
                    Page.DictationOutput -> {
                        SettingsSection(stringResource(R.string.settings_group_output_text))
                        Card {
                            ly.anoma.hex.own.ResetEntry(R.string.settings_style, null, stringResource(style.label),
                                style, Style.Polished, { open(Page.Styles) }, stringResource(Style.Polished.label)) { speech.style = it }
                        }
                        Card {
                            var voiceEdits by remember(revision) { mutableStateOf(speech.voiceEdits) }
                            Toggle(stringResource(R.string.voice_edit), stringResource(R.string.voice_edit_detail), voiceEdits,
                                default = true, noteLines = Int.MAX_VALUE) { voiceEdits = it; speech.voiceEdits = it }
                            Rule(); Toggle(stringResource(R.string.settings_clean),
                                stringResource(if (cleanAvailable) R.string.settings_clean_detail else R.string.settings_clean_unavailable),
                                clean, enabled = cleanAvailable, default = true) { speech.clean = it }
                        }
                        Card {
                            Toggle(stringResource(R.string.dictation_lowercase), stringResource(R.string.dictation_lowercase_detail),
                                lowercase) { speech.lowercase = it }
                            Rule(); Toggle(stringResource(R.string.dictation_format_lists), stringResource(R.string.dictation_format_lists_detail),
                                formatLists, default = true) { speech.formatLists = it }
                            Rule(); Toggle(stringResource(R.string.dictation_spoken_punctuation), stringResource(R.string.dictation_spoken_punctuation_detail),
                                spokenPunctuation, default = true) { speech.spokenPunctuation = it }
                            Rule(); Toggle(stringResource(R.string.dictation_end_with_period), stringResource(R.string.dictation_end_with_period_detail),
                                endWithPeriod, default = true) { speech.endWithPeriod = it }
                        }
                        SettingsSection(stringResource(R.string.settings_group_output_signature))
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
                                    Toggle(stringResource(R.string.signature_same_line), stringResource(R.string.settings_signature_same_line_note),
                                        signatureSameLine) { speech.signatureSameLine = it }
                                }
                            }
                    }
                    Page.DictationContext -> {
                        Card {
                            ly.anoma.hex.own.ScreenRows()
                            Rule(); Toggle(stringResource(R.string.field_words), stringResource(R.string.field_words_detail),
                                fieldWords, noteLines = Int.MAX_VALUE, default = false) { speech.fieldWords = it }
                        }
                    }
                    Page.Keyboard -> {
                        ly.anoma.hex.own.KeyboardPage(typing, revision, layout = {
                            Card {
                                Entry(stringResource(R.string.settings_keyboard_layout),
                                    layoutNote, savedLayout?.label ?: stringResource(R.string.settings_automatic), { open(Page.Layout) },
                                    defaultLabel = stringResource(R.string.settings_automatic),
                                    trailing = { ly.anoma.hex.own.ResetValue(stringResource(R.string.settings_keyboard_layout),
                                        savedLayout?.layoutCode.orEmpty(), "") { typing.layout = Spoken.matching(it.ifEmpty { null }) } })
                            }
                        }, height = {
                            Card {
                                Entry(stringResource(R.string.settings_keyboard_height),
                                    note = stringResource(R.string.height_purpose),
                                    value = if (customHeight != null) stringResource(R.string.custom_height_percent, customHeight) else stringResource(height.label),
                                    action = { open(Page.Height) }, defaultLabel = stringResource(KeyboardHeight.Normal.label),
                                    trailing = { ly.anoma.hex.own.ResetValue(stringResource(R.string.settings_keyboard_height), height to customHeight,
                                        ly.anoma.hex.keyboard.KeyboardHeight.Normal to (null as Int?)) { (value, percent) ->
                                        typing.height = value
                                        typing.customHeight = percent != null
                                        if (percent != null) typing.customHeightPercent = percent
                                    } })
                            }
                        }, arrangement = { open(Page.KeyArrangement) })
                        if (!testOnHome) PracticeCard(practice) { practice = it }
                    }
                    Page.KeyArrangement -> ly.anoma.hex.own.KeyArrangementPage(typing, revision)
                    Page.Privacy -> {
                        Card {
                            Toggle(stringResource(R.string.own_private), stringResource(R.string.private_note),
                                ly.anoma.hex.own.PrivateTyping.on(context), noteLines = Int.MAX_VALUE, default = false) {
                                ly.anoma.hex.own.PrivateTyping.turn(context, it)
                            }
                            Rule()
                            Entry(stringResource(R.string.keyboard_menu_clipboard), stringResource(R.string.clipboard_note), action = { open(Page.Clipboard) })
                            Rule(); Entry(stringResource(R.string.settings_context), stringResource(R.string.settings_context_note), action = { open(Page.DictationContext) })
                        }
                        // A statement, not rows that look tappable.
                        // The promise is never cut short: it wraps, with the lock beside its first line.
                        Row(verticalAlignment = Alignment.Top) {
                            Image(painterResource(ly.anoma.hex.own.KeyLook(androidx.compose.ui.platform.LocalContext.current).phoneIcon(R.drawable.ic_lock)), null, Modifier.padding(top = 3.dp).size(15.dp), colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                            Spacer(Modifier.width(8.dp)); Label(stringResource(R.string.settings_privacy_line), weight = FontWeight.Medium, lines = Int.MAX_VALUE)
                        }
                        Label(stringResource(R.string.settings_privacy_detail), muted = true, size = 14, lines = Int.MAX_VALUE)
                        // What each setting keeps, one row per setting under its own name: rows with no arrow, so they read as a
                        // list, not as links. The policy, one tap below, keeps the long form.
                        Fold(R.string.settings_local_data, stringResource(R.string.own_privacy_keeps)) {
                        Card {
                            listOf(R.string.learn_fixes to R.string.settings_privacy_lab_fixes,
                                R.string.adaptive_touch to R.string.settings_privacy_lab_touch,
                                R.string.thumb_title to R.string.fit_privacy,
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
                        }
                        Label(stringResource(R.string.settings_privacy_speech_requests), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Label(stringResource(R.string.settings_privacy_speech_recognizer), muted = true, size = 14, lines = Int.MAX_VALUE)
                        Label(stringResource(R.string.settings_privacy_feedback), muted = true, size = 14, lines = Int.MAX_VALUE)
                        // Hex Preview's update check; Play builds have none.
                        stringResource(R.string.settings_privacy_updates).takeIf { it.isNotEmpty() }?.let {
                            Label(it, muted = true, size = 14, lines = Int.MAX_VALUE)
                        }
                        Card {
                            Entry(stringResource(Page.Learning.title), stringResource(R.string.settings_learning_manage_note), action = { open(Page.Learning) })
                            Rule(); Entry(stringResource(R.string.settings_privacy_policy), action = { open(Page.Policy) })
                            Rule(); Entry(stringResource(R.string.settings_licences), action = { open(Page.Licences) })
                        }
                    }
                    Page.Feedback -> FeedbackForm(done = { open(Page.Home) })
                    Page.Diagnostics -> if (BuildConfig.DIAGNOSTICS) DiagnosticsPage()
                    Page.Packs -> ly.anoma.hex.own.PacksPage()
                    Page.Replacements -> {
                        if (!customVocabulary) Card {
                            Entry(stringResource(R.string.dictation_vocabulary),
                                stringResource(R.string.need_option,stringResource(R.string.dictation_vocabulary)),
                                action = { open(Page.Vocabulary); targetLabel = context.getString(R.string.dictation_vocabulary) })
                        } else WordReplacementsPage(speech, words, revision)
                    }
                    Page.WordsFile -> WordsFilePage(speech, words, revision)
                    Page.RecognitionAdvanced -> {
                        val automatic=Models.chosen(context).isEmpty()
                        val size=ModelStore.english.megabytes
                        val canDownload=automatic&&fastEnglish
                        val choiceStore=remember(context){ModelChoiceStore(context)}
                        var timings by remember(revision,automatic){mutableStateOf(choiceStore.state)}
                        Card {
                            fun toggleEnglish(on:Boolean){
                                speech.fastEnglish=on
                                speech.fastEnglishOffByHand=ModelChoice.offByHandWhenFasterEnglishTurned(on,speech.fastEnglishOffByHand)
                                if(!on&&english!=ModelStore.State.Ready)ModelStore.english.delete(context)
                            }
                            var discard by remember(automatic){mutableStateOf(false)}
                            Available(automatic,stringResource(R.string.recognition_pinned_note)) {
                                Toggle(stringResource(R.string.fast_english),stringResource(R.string.fast_english_detail,size),fastEnglish,noteLines=Int.MAX_VALUE){
                                    if(!it&&english !in listOf(ModelStore.State.Ready,ModelStore.State.Available))discard=true
                                    else toggleEnglish(it)
                                }
                                Rule()
                                Toggle(stringResource(R.string.pick_model),stringResource(R.string.pick_model_detail,size),pickModel,noteLines=Int.MAX_VALUE){
                                    speech.fastEnglishOffByHand=ModelChoice.offByHandWhenLabTurned(it,speech.fastEnglishOffByHand);speech.pickModel=it
                                }
                            }
                            if(discard&&automatic)ly.anoma.hex.own.ConfirmDialog(stringResource(R.string.discard_model_download),{discard=false}){discard=false;toggleEnglish(false)}
                            // A finished spare still belongs to the user. It may be removed explicitly, not used as a fallback.
                            if(english==ModelStore.State.Ready||fastEnglish&&automatic||english!=ModelStore.State.Available){
                                Rule()
                                when(english){
                                    ModelStore.State.Available -> if(canDownload)Entry(stringResource(R.string.fast_english_download,size),value="",action={ModelStore.english.download(context)})
                                    ModelStore.State.WaitingForWifi -> Entry(stringResource(R.string.fast_english_waiting_wifi,size),
                                        note=if(automatic)null else stringResource(R.string.recognition_spare_note),
                                        value=if(canDownload)stringResource(R.string.model_use_mobile_data)else "",action=if(canDownload)({ModelStore.english.useMobileData(context)})else null,titleLines=2)
                                    is ModelStore.State.Loading -> Entry(stringResource(R.string.fast_english_loading,size,english.percent),note=if(automatic)null else stringResource(R.string.recognition_spare_note))
                                    is ModelStore.State.Retry -> Entry(stringResource(fastEnglishProblem(english.problem)),note=if(automatic)null else stringResource(R.string.recognition_spare_note),
                                        value=if(canDownload)stringResource(R.string.model_try_again)else "",action=if(canDownload)({ModelStore.english.download(context)})else null)
                                    ModelStore.State.Ready -> {
                                        ly.anoma.hex.own.InstalledModel(stringResource(R.string.fast_english),R.string.guide_remove_fast,{
                                            ModelStore.english.delete(context);speech.fastEnglish=false
                                            speech.fastEnglishOffByHand=ModelChoice.offByHandWhenFasterEnglishTurned(false,speech.fastEnglishOffByHand)
                                        }){Entry(stringResource(R.string.fast_english_ready,size),note=if(automatic)null else stringResource(R.string.recognition_spare_note))}
                                    }
                                }
                            }
                            if(!automatic){
                                Rule();Entry(stringResource(R.string.settings_dictation_language),stringResource(R.string.recognition_language_note),action={open(Page.Language)})
                            }
                            if(!pickModel||!automatic){
                                Rule();Label(stringResource(R.string.recognition_timings_note),size=13,muted=true,mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
                                Available(timings.hasHistory,stringResource(R.string.recognition_no_timings)){
                                    ly.anoma.hex.own.ConfirmAction(stringResource(R.string.forget_timings)){choiceStore.clear();timings=choiceStore.state}
                                }
                            }
                        }
                    }
                    Page.Labs -> {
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
                    // Gboard's list of heights, Normal in the middle; the keyboard changes the next time it opens. With
                    // Keyboard › Height › Custom height on, a step moves its slider there, and the step at its percent is ticked.
                    Page.Height -> {
                      Card {
                        if (customHeight != null) {
                            Entry(stringResource(R.string.custom_height),stringResource(R.string.custom_height_percent,customHeight))
                            Rule()
                        }
                        KeyboardHeight.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            val ticked = if (customHeight != null) it.percent == customHeight else it == height
                            ChoiceRow(stringResource(it.label), selected = ticked, factory = it == KeyboardHeight.Normal, action = {
                                typing.height = it
                                if (customHeight != null) typing.customHeightPercent = it.percent
                                back()
                            })
                        }
                    }
                      Card { CustomHeightRows(typing, revision) }
                    }
                    Page.KeyColors -> Needs(keyColors,R.string.key_colors) { Card {
                        KeyColor.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            ChoiceRow(stringResource(it.label), selected = it == keyColor, factory = it == KeyColor.Automatic) { typing.keyColor = it; back() }
                        }
                    } }
                    Page.HoldDelays -> HoldDelayPage(typing, revision, holdDelay) { back() }
                    Page.Holds -> Card {
                        HoldSpace.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            ChoiceRow(stringResource(it.label), stringResource(it.detail),
                                it == holdSpace, it == HoldSpace.Languages) { typing.holdSpace = it; back() }
                        }
                    }
                    Page.Sounds -> Needs(dictationSounds, R.string.dictation_sounds) { SoundSetPage(soundSet, revision) {
                        ly.anoma.hex.own.Tonette.clearFamily(context, ly.anoma.hex.own.Tonette.cues.keys)
                        speech.soundSet = it
                    } }
                    Page.HardwareShortcuts -> Needs(typing.hardwareKeyboard,R.string.hardware_keyboard) {
                        HardwareShortcutPage(typing, revision) { back() }
                    }
                    Page.Styles -> Card {
                        Style.entries.forEachIndexed { i, it ->
                            if (i != 0) Rule()
                            ChoiceRow(stringResource(it.label), selected = it == style, factory = it == Style.Polished) { speech.style = it; back() }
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
                        if (layout && savedLayout != null && selectedLayout == null) {
                            Available(false,layoutNote) { ChoiceRow(savedLayout.label,selected = true) {} }
                            Rule()
                        }
                        // Layouts and dictation languages are separate lists that happen to match today.
                        val choices: List<Triple<String?, Boolean, () -> Unit>> =
                            if (layout) (listOf(null) + Spoken.available(arabicLayout, koreanLayout)).map { Triple(it?.label, it == savedLayout, { typing.layout = it }) }
                            else (listOf(null) + DictationLanguage.entries).map { Triple(it?.label, it == selectedLanguage, { speech.language = it }) }
                        choices.forEachIndexed { i, (label, chosen, pick) ->
                            if (i != 0) Rule()
                            // Automatic dictates in one language it picks, never the one spoken: its entry says which, now.
                            // With Labs › Automatic listens for the language, it lists the ones it chooses among.
                            ChoiceRow(label ?: stringResource(R.string.settings_automatic),
                                if (label != null) {
                                    when {
                                        layout&&label==Spoken.Japanese.label -> stringResource(R.string.layout_basic_kana)
                                        layout&&label==Spoken.Vietnamese.label -> stringResource(R.string.layout_basic_telex)
                                        layout&&Spoken.entries.any{it.label==label&&!it.hasModel} -> stringResource(R.string.layout_literal_no_model)
                                        else -> null
                                    }
                                } else if (layout) stringResource(R.string.settings_layout_follows,(automatic.layout ?: Spoken.English).label)
                                else if (automaticChoices.size > 1) languageList
                                else languageList + " · " + stringResource(R.string.dictation_language_automatic_detail),
                                chosen, label == null) { pick(); back() }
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

}

/** What is chosen on a page of ours, before the arrow. */
@Composable private fun own(page: Page): String {
    val context = LocalContext.current
    return when (page) {
        Page.Appearance -> Themes.name(context) + "  ›"
        Page.Model -> if (Models.chosen(context).isEmpty()) stringResource(R.string.models_auto) else Models.name(context)
        Page.Scene -> stringResource(ly.anoma.hex.own.Moves.of(context).scene.title) + "  ›"
        Page.Words -> stringResource(ly.anoma.hex.own.Moves.of(context).words.title) + "  ›"
        else -> "›"
    }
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
