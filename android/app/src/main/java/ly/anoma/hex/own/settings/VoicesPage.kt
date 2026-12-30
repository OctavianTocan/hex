package ly.anoma.hex.own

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.ChoiceRow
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
    val picked = remember(at, revision) { Voices.choice(context, at) }
    var trying by remember { mutableStateOf<ReadAloud?>(null) }
    var said by remember { mutableStateOf<ReadAloud.State?>(null) }
    fun quiet() { trying?.stop(); trying = null; said = null }
    DisposableEffect(at) { onDispose { quiet() } }
    LaunchedEffect(Unit) { all.forEach { model -> model.store.refresh(context); model.speakers.forEach { it.store?.refresh(context) } } }

    Label(stringResource(R.string.voices_about), size = 14, muted = true, mod = Modifier.padding(horizontal = 8.dp))
    Tabs(languages.map(::called), languages.indexOf(at)) { at = languages[it] }
    Card {
        Action(stringResource(when (said) {
            null, ReadAloud.State.Over -> R.string.voices_try
            ReadAloud.State.Starting -> R.string.read_starting
            ReadAloud.State.NoVoice -> R.string.read_no_voice
            ReadAloud.State.Failed -> R.string.read_failed
            else -> R.string.read_stop
        })) {
            if (said == ReadAloud.State.Reading || said == ReadAloud.State.Starting) quiet()
            else {
                quiet()
                trying = ReadAloud(context, samples[at] ?: samples.getValue("en"), at, tell = { said = it.state }, word = {}, trial = true).also { said = it.state }
            }
        }
    }
    Card(Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.voices_phone), stringResource(R.string.voices_phone_note), picked == null, factory = true) {
            quiet(); Voices.choose(context, at, null, null); revision++
        }
    }
    if (!Voices.able) { Label(stringResource(R.string.guide_cpu), size = 14); return }
    for (model in all.filter { it.speaks(at) }) key(model.id, at) {
        val title: @Composable () -> Unit = {
            Label(model.name + " · " + size(model.bytes), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 16.dp, top = 8.dp))
        }
        val state by model.store.state.collectAsState()
        if (state == State.Ready || model.store.installed(context) != null)
            InstalledModel(model.name, R.string.voices_delete_effect, remove = {
                quiet(); Voices.forget(); model.store.delete(context); model.speakers.forEach { it.store?.delete(context) }; revision++
            }, content = title) else title()
        if (model.inOneGo) Label(stringResource(R.string.voices_slow), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
        Card(Modifier.selectableGroup()) {
            model.speakers.filter { it.speaks(at) }.forEachIndexed { i, speaker ->
                if (i > 0) Rule()
                key(speaker.id) {
                    SpeakerRow(model, speaker, picked == "${model.id}/${speaker.id}") {
                        quiet(); Voices.choose(context, at, model, speaker); revision++
                    }
                }
            }
        }
    }
}

/** Choosing a voice downloads what it needs, and it reads as soon as that is there. */
@Composable
private fun SpeakerRow(model: VoiceModel, speaker: Speaker, on: Boolean, choose: () -> Unit) {
    val context = LocalContext.current
    val file by model.store.state.collectAsState()
    val extra = speaker.store?.state?.collectAsState()?.value
    val here = remember(file, extra) { Voices.here(context, model, speaker) }
    fun fetch() { listOfNotNull(model.store, speaker.store).filter { it.installed(context) == null }.forEach { it.download(context) } }
    val busy = listOf(model.store to file, speaker.store to extra).firstOrNull { (store, state) -> store != null && state != null && state != State.Ready && state != State.Available }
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
    ChoiceRow(speaker.name, note, on) { choose(); if (!here) fetch() }
    if (on && busy?.second == State.WaitingForWifi) Action(stringResource(R.string.voices_mobile)) { busy.first?.useMobileData(context) }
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
    "pt" to "Bom dia. A água já está a ferver, a janela está aberta e o primeiro comboio sai às sete e vinte e cinco. Queres vir?")
