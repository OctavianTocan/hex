package ly.anoma.hex.own

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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

/** Settings › Read aloud: for each language, the phone's own voice or a downloaded one, and a way to hear it. */
@Composable
internal fun VoicesPage() {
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
    fun quiet() { trying?.stop(); trying = null; said = null }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(at, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) quiet() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); quiet() }
    }
    LaunchedEffect(Unit) { all.forEach { model -> model.everything.forEach { it.refresh(context) } } }

    Label(stringResource(R.string.voices_about), size = 14, muted = true, mod = Modifier.padding(horizontal = 8.dp))
    Tabs(languages.map(::called), languages.indexOf(at)) { at = languages[it] }
    Card {
        Action(stringResource(when (said) {
            null, ReadAloud.State.Over -> R.string.voices_try
            ReadAloud.State.Starting -> R.string.read_starting
            ReadAloud.State.NoVoice -> R.string.read_no_voice
            ReadAloud.State.Failed -> R.string.read_failed
            ReadAloud.State.Blocked -> R.string.read_blocked
            ReadAloud.State.Stalled -> R.string.read_stalled
            else -> R.string.read_stop
        })) {
            if (said == ReadAloud.State.Reading || said == ReadAloud.State.Starting || said == ReadAloud.State.Paused) quiet()
            else {
                quiet()
                trying = ReadAloud(context, samples[at] ?: samples.getValue("en"), at, tell = { said = it.state }, word = {}, trial = true).also { said = it.state }
            }
        }
    }
    Card(Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.voices_phone), stringResource(R.string.voices_phone_note), picked == null, factory = true) {
            quiet(); take("")
        }
    }
    Label(stringResource(R.string.one_reading), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    Spares(task)
    if (!Voices.able) { Label(stringResource(R.string.guide_cpu), size = 14); return }
    for (model in all.filter { it.speaks(at) }) key(model.id, at) {
        val states = model.files.map { it.state.collectAsState().value }
        val whole = remember(states, revision) { model.files.all { it.installed(context) != null } }
        val speakers = model.speakers.filter { it.speaks(at) }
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
            if (open || mine) Column(Modifier.selectableGroup()) {
                for (speaker in speakers) key(speaker.id) {
                    val id = "${model.id}/${speaker.id}"
                    // Of a closed one only the voice that reads, or will.
                    if (open || id == picked || id == next) {
                        Rule()
                        SpeakerRow(model, speaker, picked == id, next == id, { OneModel.leave(context, task) }) { quiet(); take(id) }
                    }
                }
            }
        }
    }
}

/** Choosing a voice downloads what it needs, and it reads as soon as that is there. */
@Composable
private fun SpeakerRow(model: VoiceModel, speaker: Speaker, on: Boolean, next: Boolean, stop: () -> Unit, choose: () -> Unit) {
    val context = LocalContext.current
    val files = model.files + listOfNotNull(speaker.store)
    val states = files.map { it.state.collectAsState().value }
    val here = remember(states) { Voices.here(context, model, speaker) }
    val busy = files.zip(states).firstOrNull { (_, state) -> state != State.Ready && state != State.Available }?.takeIf { on || next }
    val note = when (val now = busy?.second) {
        is State.Loading -> stringResource(R.string.own_model_loading, now.percent, size(model.bytes))
        State.WaitingForWifi -> stringResource(R.string.own_model_wifi, size(model.bytes))
        is State.Retry -> stringResource(when (now.problem) {
            ModelStore.Problem.Connection -> R.string.own_model_offline
            ModelStore.Problem.Space -> R.string.own_model_space
            ModelStore.Problem.Server -> R.string.own_model_stopped
        }, size(model.bytes))
        else -> if (here) null else stringResource(R.string.voices_download)
    }
    ChoiceRow(speaker.name, note, on, action = choose)
    if (busy != null) Downloading(busy.first, busy.second, speaker.name) {
        if (next) stop() else files.filter { it.installed(context) == null }.forEach { it.delete(context) }
    }
}

private val own = setOf("en", "es", "ro")
private fun called(language: String) = Locale.forLanguageTag(language).let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.titlecase(it) } }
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
