package ly.anoma.hex.own

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.dp
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.ModelStore.State

@Composable
internal fun ProgressMeter(received: Long, total: Long) {
    val ctx = LocalContext.current
    fun size(n: Long) = android.text.format.Formatter.formatShortFileSize(ctx, n)
    val fraction = if (total > 0) (received.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        if (total > 0) Box(Modifier.fillMaxWidth().height(6.dp).background(colorResource(R.color.modifier), RoundedCornerShape(6.dp))) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(colorResource(R.color.accent), RoundedCornerShape(6.dp)))
        }
        Label(when {
            total > 0 -> stringResource(R.string.models_bytes, size(received), size(total), (fraction * 100).toInt())
            received > 0 -> stringResource(R.string.models_received, size(received))
            else -> stringResource(R.string.models_pending)
        }, size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(vertical = 6.dp))
    }
}

internal fun writingName(context: android.content.Context, grammar: Boolean): String {
    val writer = PhoneWriter.local(context, grammar)
    return context.getString(when {
        PhoneWriter.ready(context, grammar) -> R.string.models_nano
        writer != null -> writer.title
        PhoneWriter.shortOfMemory(context, grammar) -> if (grammar) R.string.model_rules_memory else R.string.model_low_memory
        PhoneWriter.choice(context, grammar) != null -> R.string.models_missing
        grammar -> R.string.models_rules
        else -> R.string.models_none
    })
}

@Composable
internal fun WritingPage(speech: () -> Unit, grammarPage: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Language.refresh(context) }
    var revision by remember { mutableIntStateOf(0) }
    val changed = { revision++; Unit }
    val nano by PhoneWriter.status.collectAsState()
    val words by Language.words.store.state.collectAsState()
    val files = Writer.entries.map { it.model.store.state.collectAsState().value }
    Heading(R.string.models_roles)
    Card {
        val standard by ModelStore.small.state.collectAsState()
        val fast by ModelStore.english.state.collectAsState()
        val preferences = remember { ly.anoma.hex.speech.SpeechPreferences(context) }
        val options = remember { preferences.options(null) }
        val picked = Models.picked(context)
        val speechModel = Models.of(context, options)
        val english = ly.anoma.hex.speech.engineFor(options) == ly.anoma.hex.speech.Engine.English && fast == State.Ready
        val voice = speechModel?.name ?: stringResource(when {
            english -> R.string.model_fast
            standard == State.Ready -> R.string.model_whisper
            else -> R.string.model_bundled
        })
        val fallback = if (speechModel == null && picked != null)
            "\n" + stringResource(R.string.model_wrong_language, picked.name) else ""
        Entry(stringResource(R.string.settings_dictation), voice + fallback, noteLines = Int.MAX_VALUE, action = speech)
        if (standard is State.Loading) ProgressMeter((standard as State.Loading).received, 190085487L)
        if (fast is State.Loading) ProgressMeter((fast as State.Loading).received, 135373280L)
        Rule()
        val layout = ly.anoma.hex.speech.typingLayout(ly.anoma.hex.typing.TypingPreferences(context).pinnedLayout, preferences.spoken)
        Entry(stringResource(R.string.models_predict), stringResource(if (layout?.layoutCode in Sentence.KNOWN &&
            words == State.Ready && Language.words.here(context))
            R.string.models_words else R.string.models_basic))
        key(revision, nano, files) {
            for (grammar in listOf(true, false)) {
                Rule()
                val choice = PhoneWriter.choice(context, grammar)
                val note = if (choice == null) stringResource(R.string.models_auto) + " · " else ""
                Entry(stringResource(if (grammar) R.string.models_grammar else R.string.own_rewrite),
                    note + writingName(context, grammar), action = if (grammar) grammarPage else null)
                if (choice != null) Action(stringResource(R.string.models_auto)) { PhoneWriter.choose(context, grammar, null); changed() }
            }
        }
    }
    Heading(R.string.models_writing)
    PhoneWriterCard(changed)
    Label(stringResource(R.string.models_auto_detail), size = 14, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 12.dp))
    if (!Language.able) Card { Entry(stringResource(R.string.models_device)) }
    Heading(R.string.models_predict)
    Card { Fetch(Language.words, R.string.models_words, R.string.models_predict_detail, changed = changed) }
    Heading(R.string.own_local_writing)
    Writer.entries.forEach { writer ->
        key(writer) { Card { Fetch(writer.model, writer.title, writer.detail, writer, changed, revision) } }
    }
    Label(stringResource(R.string.own_writing_private), size = 14, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun Fetch(model: Language, title: Int, detail: Int, writer: Writer? = null, changed: () -> Unit = {}, revision: Int = 0) {
    val context = LocalContext.current
    val state by model.store.state.collectAsState()
    var broken by remember { mutableStateOf(model.broken(context)) }
    val size = if (model.bytes < 1_000_000_000) stringResource(R.string.own_model_mb, model.store.megabytes)
        else stringResource(R.string.own_model_gb, model.bytes / 1_000_000_000f)
    val note = when (val now = state) {
        State.Available -> if (!model.roomy(context)) stringResource(R.string.own_writing_small, size) else size
        State.Ready -> stringResource(R.string.models_installed, size) + when {
            broken -> " · " + stringResource(R.string.own_writing_broken)
            !model.canLoad(context) -> " · " + stringResource(R.string.model_low_memory)
            else -> ""
        }
        State.WaitingForWifi -> stringResource(R.string.own_model_wifi, size)
        is State.Loading -> stringResource(R.string.own_model_loading, now.percent, size)
        is State.Retry -> stringResource(when (now.problem) {
            ModelStore.Problem.Connection -> R.string.own_model_offline
            ModelStore.Problem.Space -> R.string.own_model_space
            ModelStore.Problem.Server -> R.string.own_model_stopped
        }, size)
    }
    Column {
        Entry(stringResource(title), stringResource(detail) + "\n" + note, noteLines = Int.MAX_VALUE)
        if (!Language.able) return@Column
        if (state is State.Loading) ProgressMeter((state as State.Loading).received, model.bytes)
        Column(Modifier.padding(start = 4.dp, bottom = 4.dp)) {
            when (state) {
                State.Available -> Action(stringResource(R.string.models_download, size)) { model.store.download(context) }
                State.Ready -> {
                    if (broken) Action(stringResource(R.string.own_model_again)) { model.forgive(context); broken = false; changed() }
                    if (!broken && writer != null) {
                        for (grammar in listOf(true, false)) {
                            if (!grammar && writer.grammarOnly) continue
                            val role = stringResource(if (grammar) R.string.grammar else R.string.own_rewrite)
                            val chosen = remember(revision, state, grammar) { PhoneWriter.choice(context, grammar) == writer }
                            Pick(stringResource(if (chosen) R.string.models_now else R.string.models_action, role), chosen) {
                                PhoneWriter.choose(context, grammar, writer); changed()
                            }
                        }
                    }
                    HoldAction(stringResource(R.string.own_model_delete)) {
                        model.delete(context); broken = false
                        if (writer != null) PhoneWriter.removed(context, writer)
                        changed()
                    }
                }
                State.WaitingForWifi -> {
                    Action(stringResource(R.string.own_model_mobile)) { model.store.useMobileData(context) }
                    Action(stringResource(R.string.own_model_stop)) { model.delete(context) }
                }
                is State.Loading -> Action(stringResource(R.string.own_model_stop)) { model.delete(context) }
                is State.Retry -> Action(stringResource(R.string.own_model_again)) { model.store.download(context) }
            }
        }
    }
}
