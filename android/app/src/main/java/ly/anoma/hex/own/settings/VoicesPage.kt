package ly.anoma.hex.own

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import ly.anoma.hex.SettingsSection
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.ModelStore.State

/** Model overview › Read-aloud voices: explicitly choose or audition a voice for each language. */
@Composable
internal fun VoicesPage(appearance: () -> Unit) {
    val context = LocalContext.current
    val all = remember { Voices.all(context) }
    val languages = remember { all.flatMap { it.languages }.distinct().sortedWith(compareByDescending<String> { it in own }.thenBy { called(it) }) }
    var at by rememberSaveable { mutableStateOf(Locale.getDefault().language.takeIf { it in languages } ?: "en") }
    var revision by remember { mutableIntStateOf(0) }
    val task = remember(at) { Task.Reading(at) }
    val picked = remember(at, revision, OneModel.changes) { Voices.choice(context, at) }
    val next = remember(at, OneModel.changes) { OneModel.next(context, task) }
    val take = { id: String -> OneModel.take(context, task, id) }
    var trying by remember { mutableStateOf<ReadAloud?>(null) }
    var said by remember { mutableStateOf<ReadAloud.State?>(null) }
    var tryingId by remember { mutableStateOf<String?>(null) }
    val speaking = said in setOf(ReadAloud.State.Reading, ReadAloud.State.Starting, ReadAloud.State.Paused)
    fun quiet() { trying?.stop(); trying = null; said = null; tryingId = null }
    fun audition(id: String, voice: ReadAloud.Audition? = null) {
        if (tryingId == id && speaking) { quiet(); return }
        quiet()
        tryingId = id
        trying = ReadAloud(context, voiceSample(at), at, tell = {
            if (trying === it) said = it.state
        }, word = {}, trial = true, audition = voice).also { said = it.state }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(at, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) quiet() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); quiet() }
    }
    LaunchedEffect(Unit) { all.forEach { model -> model.everything.forEach { it.refresh(context) } } }

    val usableVoice = Voices.picked(context, at)
    val voiceName = usableVoice?.second?.name ?: stringResource(R.string.voices_phone)
    val unavailable = picked != null && usableVoice == null
    val sample = voiceSample(at)
    val status = auditionStatus(said.takeIf { tryingId == "current" })
        ?: if (unavailable) stringResource(R.string.settings_voice_fallback) else null
    SettingsSection(stringResource(R.string.settings_voice_current))
    VoiceSample(voiceName, sample, status, tryingId == "current" && speaking) { audition("current") }
    Card {
        Entry(stringResource(R.string.read_appearance_title), stringResource(R.string.read_appearance_note),
            action = { quiet(); appearance() })
    }
    var chooseLanguage by rememberSaveable { mutableStateOf(false) }
    Card {
        Entry(stringResource(R.string.settings_voice_language), value = called(at), action = { chooseLanguage = true }, dropdown = true)
    }
    if (chooseLanguage) Dialog(onDismissRequest = { chooseLanguage = false }) {
        Card {
            Label(stringResource(R.string.settings_voice_language), size = 18, weight = FontWeight.SemiBold,
                mod = Modifier.padding(horizontal = 16.dp, vertical = 13.dp))
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                languages.forEachIndexed { index, language ->
                    if (index != 0) Rule()
                    ChoiceRow(called(language), selected = at == language) {
                        if (at != language) { quiet(); at = language }
                        chooseLanguage = false
                    }
                }
            }
        }
    }
    Label(stringResource(R.string.voices_about), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    SettingsSection(stringResource(R.string.settings_voice_available))
    Card(Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.voices_phone), stringResource(R.string.voices_phone_note), picked == null, factory = true) {
            quiet(); take("")
        }
        AuditionAction(tryingId == "phone" && speaking, said.takeIf { tryingId == "phone" }) {
            audition("phone", ReadAloud.Audition.Phone)
        }
    }
    Label(stringResource(R.string.one_reading), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    Spares(task)
    if (!Voices.able) {
        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(stringResource(R.string.settings_voice_unsupported), size = 16, weight = FontWeight.Medium)
                Label(stringResource(R.string.guide_cpu), size = 14, muted = true)
            }
        }
        return
    }
    for (model in all.filter { it.speaks(at) }) key(model.id, at) {
        val states = model.files.map { it.state.collectAsState().value }
        val whole = remember(states, revision) { model.files.all { it.installed(context) != null } }
        val speakers = model.speakers.filter { it.speaks(at) }
        val facts = remember(model) { ModelCatalogFacts.voice(context, model) }
        val mine = listOfNotNull(picked, next).any { it.substringBefore('/') == model.id }
        var open by rememberSaveable { mutableStateOf(false) }
        val title: @Composable () -> Unit = {
            Entry(model.name, listOfNotNull(pluralStringResource(R.plurals.voices_count, speakers.size, speakers.size) + " · " + size(model.bytes),
                model.note?.let { stringResource(it) }).joinToString("\n"), if (open) "⌃" else "⌄", noteLines = Int.MAX_VALUE, action = { open = !open })
        }
        Card {
            if (whole) InstalledModel(model.name, R.string.voices_delete_effect, remove = {
                quiet(); Voices.forget(); model.everything.forEach { it.delete(context) }; revision++
            }, content = title) else title()
            if (open) GuideDetails(summary = facts?.summary()) {
                ArtifactDetails(facts, showTests = false)
                Label(stringResource(R.string.read_model_memory, size(model.bytes + model.room)), size = 14, muted = true)
            }
            if((open||mine)&&model.spelled&&NativeFeatures.has(context,NativeFeature.Voice)&&!Voices.phonemesReady(context)){
                Label(stringResource(R.string.lean_phonemes_missing),size=14,muted=true,mod=Modifier.padding(horizontal=16.dp))
                LeanGroupInstall("voice-phonemes"){revision++}
            }
            if (open || mine) Column(Modifier.selectableGroup()) {
                for (speaker in speakers) key(speaker.id) {
                    val id = "${model.id}/${speaker.id}"
                    // Of a closed one only the voice that reads, or will.
                    if (open || id == picked || id == next) {
                        Rule()
                        SpeakerRow(model, speaker, picked == id, next == id, revision, { OneModel.leave(context, task) },
                            tryingId == id && speaking, said.takeIf { tryingId == id },
                            preview = { audition(id, ReadAloud.Audition.Downloaded(model, speaker)) },
                            choose = { quiet(); take(id) })
                    }
                }
            }
        }
    }
}

/** Inspecting/choosing a model never starts audio. The explicit preview uses a fixed sample. */
@Composable
private fun VoiceSample(name: String, sample: String, status: String?, playing: Boolean, play: () -> Unit) {
    val iconLook = KeyLook(LocalContext.current)
    val action = stringResource(if (playing) R.string.read_stop else R.string.voices_try)
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(46.dp).background(colorResource(R.color.modifier), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_phone_wave), null, Modifier.size(27.dp),
                        colorFilter = ColorFilter.tint(colorResource(R.color.ink)))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Label(name, size = 17, weight = FontWeight.SemiBold)
                    Label(status ?: action, size = 14, muted = true)
                }
                Box(Modifier.size(52.dp).clip(CircleShape).background(colorResource(R.color.accent))
                    .clickable(onClickLabel = action, role = Role.Button, onClick = play), contentAlignment = Alignment.Center) {
                    Image(painterResource(iconLook.phoneIcon(if (playing) R.drawable.ic_own_stop else R.drawable.ic_own_play)), action, Modifier.size(23.dp),
                        colorFilter = ColorFilter.tint(colorResource(R.color.accent_ink)))
                }
            }
            Label(sample, size = 15, muted = true, lines = 3)
        }
    }
}

@Composable internal fun auditionStatus(state: ReadAloud.State?): String? = when (state) {
    ReadAloud.State.Starting -> stringResource(R.string.read_starting)
    ReadAloud.State.Paused -> stringResource(R.string.read_paused)
    ReadAloud.State.NoVoice -> stringResource(R.string.read_preview_no_voice)
    ReadAloud.State.Failed -> stringResource(R.string.read_failed)
    ReadAloud.State.Blocked -> stringResource(R.string.read_blocked)
    ReadAloud.State.Stalled -> stringResource(R.string.read_stalled)
    else -> null
}

@Composable
private fun AuditionAction(active: Boolean, state: ReadAloud.State?, play: () -> Unit) {
    Action(stringResource(if (active) R.string.read_stop else R.string.voices_try), play)
    auditionStatus(state)?.let { Label(it, size = 13, muted = true, mod = Modifier.padding(horizontal = 16.dp)) }
}

/** A download for an audition is not a selection. The sample never starts on file arrival. */
@Composable
private fun SpeakerRow(model: VoiceModel, speaker: Speaker, on: Boolean, next: Boolean, revision:Int, stop: () -> Unit,
                       active: Boolean, auditionState: ReadAloud.State?, preview: () -> Unit, choose: () -> Unit) {
    val context = LocalContext.current
    val files = model.files + listOfNotNull(speaker.store)
    val states = files.map { it.state.collectAsState().value }
    val phonemes=!model.spelled||Voices.phonemesReady(context)
    val engine=NativeFeatures.has(context,NativeFeature.Voice)
    val here = remember(states,phonemes,engine,revision) { Voices.here(context, model, speaker) }
    val busy = files.zip(states).firstOrNull { (_, state) -> state != State.Ready && state != State.Available }
    val missing = files.filter { it.installed(context) == null }
    val note = when (val now = busy?.second) {
        is State.Loading -> stringResource(R.string.own_model_loading, now.percent, size(model.bytes))
        State.WaitingForWifi -> stringResource(R.string.own_model_wifi, size(model.bytes))
        is State.Retry -> stringResource(when (now.problem) {
            ModelStore.Problem.Connection -> R.string.own_model_offline
            ModelStore.Problem.Space -> R.string.own_model_space
            ModelStore.Problem.Server -> R.string.own_model_stopped
        }, size(model.bytes))
        else -> if(!engine)stringResource(R.string.feature_missing_names,stringResource(NativeFeature.Voice.label)) else if(!phonemes)stringResource(R.string.lean_phonemes_missing) else if (here) null else stringResource(R.string.voices_download)
    }
    ChoiceRow(speaker.name, note, on, action = {if(phonemes&&engine)choose()})
    if (here) AuditionAction(active, auditionState, preview)
    else {
        val missingBytes = missing.sumOf { it.size }
        if (missing.isNotEmpty() && missing.any { it.state.value == State.Available || it.state.value is State.Retry })
            Action(stringResource(R.string.read_preview_download, size(missingBytes))) {
                missing.forEach { it.download(context) }
            }
        if (busy != null) {
            if (on || next) Downloading(busy.first, busy.second, speaker.name) {
                if (next) stop() else files.filter { it.installed(context) == null }.forEach { it.delete(context) }
            } else {
                // Audition files may also belong to a different language/task. Do not remove them here.
                if (busy.second is State.Loading) {
                    val loading = busy.second as State.Loading
                    ProgressMeter(loading.received, busy.first.size)
                }
                files.filter { it.state.value == State.WaitingForWifi }.takeIf { it.isNotEmpty() }?.let { waiting ->
                    Action(stringResource(R.string.own_model_mobile)) { waiting.forEach { it.useMobileData(context) } }
                }
            }
        }
    }
}

private val own = setOf("en", "es", "ro")
private fun called(language: String) = Locale.forLanguageTag(language).let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.titlecase(it) } }
internal fun voiceSample(language: String) = samples[language] ?: samples.getValue("en")
private val samples = mapOf(
    "en" to "Good morning. The kettle is on, the window is open, and the first train leaves at seven twenty-five. Do you want to come along?",
    "es" to "Buenos días. El agua ya está hirviendo, la ventana está abierta y el primer tren sale a las siete y veinticinco. ¿Quieres venir?",
    "ro" to "Bună dimineața. Apa fierbe deja, fereastra este deschisă, iar primul tren pleacă la șapte și douăzeci și cinci. Vrei să vii și tu?",
    "de" to "Guten Morgen. Das Wasser kocht schon, das Fenster ist offen, und der erste Zug fährt um sieben Uhr fünfundzwanzig. Kommst du mit?",
    "fr" to "Bonjour. L’eau est déjà chaude, la fenêtre est ouverte et le premier train part à sept heures vingt-cinq. Tu viens avec moi ?",
    "it" to "Buongiorno. L’acqua bolle già, la finestra è aperta e il primo treno parte alle sette e venticinque. Vieni anche tu?",
    "pt" to "Bom dia. A água já está a ferver, a janela está aberta e o primeiro comboio sai às sete e vinte e cinco. Queres vir?",
    "ar" to "صباح الخير. الماء يغلي، والنافذة مفتوحة، والقطار الأول ينطلق في السابعة وخمس وعشرين دقيقة. هل تريد أن تأتي معنا؟",
    "da" to "Godmorgen. Vandet koger, vinduet er åbent, og det første tog kører klokken syv femogtyve. Vil du med?",
    "el" to "Καλημέρα. Το νερό βράζει, το παράθυρο είναι ανοιχτό και το πρώτο τρένο φεύγει στις επτά και είκοσι πέντε. Θέλεις να έρθεις μαζί;",
    "fi" to "Hyvää huomenta. Vesi kiehuu jo, ikkuna on auki, ja ensimmäinen juna lähtee kello seitsemän kaksikymmentäviisi. Haluatko tulla mukaan?",
    "he" to "בוקר טוב. המים כבר רותחים, החלון פתוח, והרכבת הראשונה יוצאת בשבע עשרים וחמש. רוצה לבוא איתנו?",
    "ja" to "おはようございます。お湯が沸いていて、窓は開いています。始発の電車は七時二十五分に出ます。一緒に行きませんか。",
    "ko" to "좋은 아침이에요. 물이 끓고 있고 창문은 열려 있어요. 첫 기차는 일곱 시 이십오 분에 떠나요. 같이 갈래요?",
    "nl" to "Goedemorgen. Het water kookt al, het raam staat open en de eerste trein vertrekt om vijf voor half acht. Ga je mee?",
    "pl" to "Dzień dobry. Woda już się gotuje, okno jest otwarte, a pierwszy pociąg odjeżdża o siódmej dwadzieścia pięć. Chcesz pojechać z nami?",
    "sv" to "God morgon. Vattnet kokar redan, fönstret är öppet och det första tåget går klockan sju och tjugofem. Vill du följa med?",
    "tr" to "Günaydın. Su kaynıyor, pencere açık ve ilk tren yediyi yirmi beş geçe kalkıyor. Sen de gelmek ister misin?",
    "zh" to "早上好。水已经开了，窗户开着，第一班火车七点二十五分出发。你想一起去吗？")
