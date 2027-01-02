package ly.anoma.hex.own

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.ModelStore
import java.util.Locale

@Composable
internal fun GuideDetails(title: Int = R.string.guide_details, summary: String? = null,
                          content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Entry(stringResource(title), summary, if (open) "⌃" else "⌄", action = { open = !open })
    if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        content()
    }
}

@Composable
private fun Study.result(id: String): String {
    val rate = wer.getValue(id).replace('.', java.text.DecimalFormatSymbols.getInstance().decimalSeparator)
    return stringResource(R.string.guide_rank, wer.keys.indexOf(id) + 1, wer.size, rate)
}

@Composable
internal fun Comparisons(all: List<Model>) {
    Card {
        GuideDetails(R.string.guide_compare, stringResource(R.string.guide_review)) {
            Label(stringResource(R.string.guide_wer), size = 14)
            for (study in studies) {
                if (!study.current(all)) {
                    Label(stringResource(study.title) + " · " + stringResource(R.string.guide_unranked), size = 14)
                    continue
                }
                GuideDetails(study.title) {
                    Label(stringResource(study.conditions), size = 14, muted = true)
                    for (id in study.wer.keys) {
                        Label(all.first { it.id == id }.name + "\n" + study.result(id), size = 14)
                    }
                    Label(study.source, size = 12, muted = true)
                }
            }
        }
    }
}

@Composable
private fun Evidence(record: Review?, comparisons: List<Study> = emptyList(),hasPublished:Boolean=false) {
    val releaseLabel = when (record?.id) {
        "WhisperLargeV3Turbo" -> R.string.guide_announcement
        "GraniteSpeech5", "GraniteSpeech5Q4KM" -> R.string.guide_revision
        else -> R.string.guide_release
    }
    Label(record?.release?.let { stringResource(releaseLabel, it) }
        ?: stringResource(R.string.guide_unknown), size = 14)
    if (comparisons.isEmpty()&&!hasPublished) Label(stringResource(R.string.guide_unranked), size = 14)
    if (record != null) {
        record.example?.let {
            Label(stringResource(R.string.guide_example) + "\n" + stringResource(it), size = 14)
        }
        for (study in comparisons) {
            Label(stringResource(study.title) + " · " + study.result(record.id), size = 14)
            Label(stringResource(R.string.guide_wer) + "\n" + stringResource(study.conditions) +
                "\n" + study.source, size = 13, muted = true)
        }
        Label(record.source, size = 12, muted = true)
    }
    Label(stringResource(R.string.guide_device) + "\n" + stringResource(R.string.guide_review), size = 13, muted = true)
}

@Composable
internal fun BuiltInGuide(detail: Int) {
    GuideDetails {
        Label(stringResource(detail), size = 14)
        Evidence(null)
    }
}

@Composable
private fun Memory(bytes: Long, enough: Boolean) {
    Label(stringResource(R.string.guide_memory, bytes / 1_000_000) + "\n" +
        stringResource(if (enough) R.string.guide_ready else R.string.model_low_memory), size = 14)
}

@Composable
internal fun SpeechDetails(model: Model, record: Review?,language:DictationLanguage?=null) {
    val context = LocalContext.current
    val comparisons = studies.filter { model.id in it.wer && it.current(Models.all(context)) }
    GuideDetails {
        record?.use?.let { Label(stringResource(it), size = 14) }
        val locale = Locale.getDefault()
        val languages = if ("*" in model.languages) DictationLanguage.entries.joinToString { it.label }
            else model.languages.joinToString { Locale.forLanguageTag(it).getDisplayLanguage(locale).ifBlank { it } }
        Label(languages, size = 14)
        Label(stringResource(when { model.requiresBlood -> R.string.granite_q4_no_hint; model.hint -> R.string.guide_hint; else -> R.string.guide_detect }), size = 14)
        if ("*" in model.languages || model.languages.containsAll(listOf("en", "es")))
            Label(stringResource(R.string.guide_mixed), size = 14)
        Label(stringResource(R.string.guide_pin), size = 14)
        Memory(OwnSpeech.needs(model), OwnSpeech.holds(model) || OwnSpeech.fits(context, model))
        val facts=ModelCatalogFacts.speech(context,model)
        Evidence(record, comparisons,facts?.benchmarks?.isNotEmpty()==true)
        ArtifactDetails(facts,language?.code)
    }
}

@Composable
internal fun WritingDetails(model: Language, task: Purpose) {
    val context = LocalContext.current
    GuideDetails {
        Label(stringResource(when {
            model === Language.words -> R.string.guide_layouts
            model.name == "loqira-gec" -> R.string.guide_grammar_lang
            else -> R.string.guide_writer
        }), size = 14)
        if (!Language.able) Label(stringResource(R.string.guide_cpu), size = 14)
        Memory(model.requiredMemory, model.canLoad(context))
        Evidence(review(task, model.name, model.store))
    }
}

@Composable
internal fun FileStatus(state: ModelStore.State): String = when (state) {
    ModelStore.State.Ready -> stringResource(R.string.voice_downloaded)
    ModelStore.State.Available -> stringResource(R.string.guide_no_file)
    is ModelStore.State.Loading -> stringResource(R.string.guide_loading, state.percent)
    ModelStore.State.WaitingForWifi -> stringResource(R.string.guide_waiting)
    is ModelStore.State.Retry -> stringResource(R.string.guide_stopped)
}

@Composable
internal fun AutomaticFiles() {
    GuideDetails(R.string.guide_auto) {
        Label(stringResource(if(LeanSpeechAssets.tiny.bundled(LocalContext.current))R.string.guide_tiny else R.string.lean_speech_tiny), size = 14)
        Evidence(bundledWhisper)
        for ((id, store, title) in listOf(
            Triple("whisper-small", ModelStore.small, R.string.guide_small),
            Triple("parakeet-tdt_ctc-110m", ModelStore.english, R.string.guide_fast)
        )) {
            val state by store.state.collectAsState()
            Label(stringResource(title) + "\n" + FileStatus(state), size = 14)
            Evidence(review(Purpose.Speech, id, store))
            ArtifactDetails(ModelCatalogFacts.automatic(LocalContext.current,id))
        }
    }
}
