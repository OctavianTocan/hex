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
    val writer = PhoneWriter.candidate(context, grammar)
    return context.getString(when {
        PhoneWriter.ready(context, grammar) -> R.string.models_nano
        writer != null -> writer.title
        PhoneWriter.choice(context, grammar) != null -> R.string.models_missing
        grammar -> R.string.models_rules
        else -> R.string.models_none
    })
}

/** Every card opens the choices for just that task. Downloads are shared by both writing tools. */
@Composable
internal fun WritingPage(speech: () -> Unit, predictions: () -> Unit, grammar: () -> Unit, rewrite: () -> Unit, ghost: () -> Unit, reading: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Language.refresh(context); PhoneWriter.check() }
    val nano by PhoneWriter.status.collectAsState()
    val words by Language.words.store.state.collectAsState()
    val files = Writer.entries.map { it.model.store.state.collectAsState().value }
    val preferences = remember { ly.anoma.hex.speech.SpeechPreferences(context) }
    val route = speechRoute(preferences)
    val selected = Models.chosen(context)
    val preferred = Models.all(context).find { it.id == selected }
    @Composable fun task(title: Int, detail: Int, using: String, open: () -> Unit) {
        Card {
            Entry(stringResource(title), stringResource(detail) + "\n" + using, noteLines = Int.MAX_VALUE, action = open)
        }
    }
    val voice = if (route.reason != null)
        stringResource(R.string.selected_model,preferred?.name ?: route.active) + "\n" + route.reason
    else stringResource(R.string.using_model,route.active)
    ly.anoma.hex.updates.Updates.ComponentsCard()
    Heading(R.string.read_model_group_voice)
    task(R.string.settings_dictation, R.string.role_voice, voice, speech)
    val readModels = remember { Voices.all(context) }
    val readLanguage = context.resources.configuration.locales[0].language
        .takeIf { language -> readModels.any { it.speaks(language) } } ?: "en"
    val readLocale = java.util.Locale.forLanguageTag(readLanguage)
    val readLanguageName = readLocale.getDisplayLanguage(readLocale).replaceFirstChar { it.titlecase(readLocale) }
    val chosenVoice = Voices.choice(context, readLanguage)
    val usableVoice = Voices.picked(context, readLanguage)
    val chosenName = chosenVoice?.let { id ->
        readModels.firstOrNull { it.id == id.substringBefore('/') }?.speakers?.firstOrNull { it.id == id.substringAfter('/') }?.name
    }
    val phone = stringResource(R.string.voices_phone)
    val voiceStatus = if (chosenVoice != null && usableVoice == null)
        stringResource(R.string.selected_model, chosenName ?: stringResource(R.string.models_missing)) + "\n" + stringResource(R.string.settings_voice_fallback)
    else stringResource(R.string.using_model, usableVoice?.second?.name ?: phone)
    task(R.string.read_models, R.string.voices_note, readLanguageName + " · " + voiceStatus, reading)
    Heading(R.string.read_model_group_typing)
    LeanTypingReadiness()
    val layout = ly.anoma.hex.speech.typingLayout(ly.anoma.hex.typing.TypingPreferences(context).pinnedLayout, preferences.spoken)
    val prediction = when {
        !Sentence.useDownload(context) || layout?.layoutCode !in Sentence.KNOWN || words != State.Ready ||
            !Language.words.here(context) -> R.string.models_basic
        Language.words.canLoad(context) -> R.string.models_words
        else -> R.string.prediction_low_memory
    }
    task(R.string.models_predict, R.string.role_predict,
        if (layout == null) stringResource(R.string.no_prediction_layout)
        else stringResource(R.string.using_model, stringResource(prediction)), predictions)
    val moves = Moves.of(context)
    val preference = moves.phraseModel
    task(R.string.own_phrase_title, R.string.role_ghost, when {
        !moves.phrases -> stringResource(R.string.ghost_off)
        else -> phraseStatus(preference, nano, words, layout?.layoutCode)
    }, ghost)
    Heading(R.string.read_model_group_writing)
    var revision by remember { mutableIntStateOf(0) }
    key(nano, files, revision, OneModel.changes) {
        for (review in listOf(true, false)) {
            val name = writingName(context, review)
            val chosen = PhoneWriter.choice(context, review)
            val status = when {
                chosen == null && PhoneWriter.ready(context,review) -> stringResource(R.string.read_model_nano_first)
                chosen == null -> stringResource(R.string.role_auto, name)
                name != stringResource(chosen.title) -> stringResource(chosen.title) + "\n" + name
                else -> stringResource(R.string.using_model, name)
            }
            task(if (review) R.string.grammar else R.string.own_rewrite,
                if (review) R.string.role_grammar else R.string.role_rewrite, status, if (review) grammar else rewrite)
        }
    }
    Heading(R.string.auto_options)
    ly.anoma.hex.Fold(R.string.models_nano, stringResource(R.string.own_nano)) {
        PhoneWriterCard { revision++ }
    }
    Label(stringResource(R.string.own_writing_private), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
}

@Composable
internal fun phraseStatus(choice: Int, nano: PhoneWriter.Status, words: State, language: String?): String {
    val context = LocalContext.current
    val preferred = stringResource(when (choice) {
        1 -> R.string.models_words
        2 -> R.string.models_nano
        Sentence.CLASSIC -> R.string.ghost_classic
        else -> R.string.ghost_local
    })
    val available = when (choice) {
        1 -> words == State.Ready && Language.words.here(context) && Language.words.canLoad(context)
        2 -> nano == PhoneWriter.Status.Ready
        Sentence.CLASSIC -> language == "en"
        else -> true
    }
    return when {
        language == null -> stringResource(R.string.no_prediction_layout)
        language !in Sentence.KNOWN -> stringResource(R.string.ghost_word_only, preferred)
        !available -> stringResource(R.string.ghost_backup, preferred)
        choice == 2 -> stringResource(R.string.read_model_nano_phrase)
        else -> stringResource(R.string.using_model, preferred)
    }
}

@Composable
internal fun PredictionPage(phrases: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Language.words.store.refresh(context) }
    var enabled by remember { mutableStateOf(Sentence.useDownload(context)) }
    val state by Language.words.store.state.collectAsState()
    val speech = remember { ly.anoma.hex.speech.SpeechPreferences(context) }
    val layout = ly.anoma.hex.speech.typingLayout(ly.anoma.hex.typing.TypingPreferences(context).pinnedLayout, speech.spoken)
    val match = layout?.layoutCode in Sentence.KNOWN
    val preferred = stringResource(if (enabled) R.string.guide_prediction else R.string.models_basic)
    val active = when {
        layout == null -> stringResource(R.string.no_prediction_layout)
        !enabled -> stringResource(R.string.models_basic)
        !match -> stringResource(R.string.models_basic) + " · " + stringResource(R.string.guide_layout_missing)
        !Language.able -> stringResource(R.string.models_basic) + " · " + stringResource(R.string.guide_cpu)
        state != State.Ready -> stringResource(R.string.models_basic) + " · " + FileStatus(state)
        !Language.words.here(context) -> stringResource(R.string.models_basic) + " · " + stringResource(R.string.own_writing_broken)
        !Language.words.canLoad(context) -> stringResource(R.string.prediction_low_memory)
        else -> stringResource(R.string.models_words)
    }
    Card {
        Entry(stringResource(R.string.selected_model, preferred),
            stringResource(R.string.using_model, active) + "\n" + stringResource(R.string.guide_default, stringResource(R.string.guide_prediction)))
        Rule()
        Entry(stringResource(R.string.models_basic), stringResource(R.string.basic_detail), noteLines = Int.MAX_VALUE)
        BuiltInGuide(R.string.guide_local)
        Rule()
        Entry(stringResource(R.string.own_phrase_title), stringResource(R.string.phrase_model_detail), noteLines = Int.MAX_VALUE, action = phrases)
    }
    ly.anoma.hex.Fold(R.string.one_prediction_download, stringResource(R.string.models_words)) {
    Card {
        Fetch(Language.words, R.string.models_words, R.string.prediction_detail)
        ly.anoma.hex.Available(state == State.Ready && Language.able,
            if (Language.able) stringResource(R.string.settings_need_prediction_download) else stringResource(R.string.models_device)) {
            Rule()
            Toggle(stringResource(R.string.use_prediction), stringResource(R.string.use_prediction_detail),
                enabled, default = true, noteLines = Int.MAX_VALUE) {
                enabled = it
                context.getSharedPreferences("own.typing", 0).edit().putBoolean("usePredictionModel", it).apply()
                if (!it) Language.words.free()
            }
        }
    }
    }
    if (!Language.able) Card { Entry(stringResource(R.string.models_device)) }
}

@Composable
internal fun WriterPage(grammar: Boolean) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Language.refresh(context) }
    var revision by remember(grammar) { mutableIntStateOf(0) }
    val changed = { revision++; Unit }
    val nano by PhoneWriter.status.collectAsState()
    val files = Writer.entries.map { it.model.store.state.collectAsState().value }
    val task = if (grammar) Task.grammar else Task.rewrite
    val choice = remember(grammar, revision, files, OneModel.changes) { PhoneWriter.choice(context, grammar) }
    val role = stringResource(if (grammar) R.string.grammar else R.string.own_rewrite)
    key(nano, files, revision, OneModel.changes) {
        Card {
            Entry(stringResource(if (grammar) R.string.grammar_model_task else R.string.rewrite_model_task),
                stringResource(if (grammar) R.string.grammar_model_detail else R.string.rewrite_model_detail), noteLines = Int.MAX_VALUE)
            Rule()
            ly.anoma.hex.ChoiceRow(stringResource(R.string.models_auto), if (choice == null) writingName(context, grammar) else null, choice == null, factory = true) {
                OneModel.take(context, task, "")
            }
            if (choice != null) {
                val reason = when {
                    !Language.able -> stringResource(R.string.guide_cpu)
                    choice.model.broken(context) -> stringResource(R.string.own_writing_broken)
                    !choice.model.here(context) -> FileStatus(choice.model.store.state.value)
                    !choice.model.canLoad(context) -> stringResource(R.string.model_low_memory)
                    else -> stringResource(R.string.using_model, stringResource(choice.title))
                }
                Entry(stringResource(R.string.selected_model, stringResource(choice.title)), reason, noteLines = Int.MAX_VALUE)
            }
        }
    }
    if (!grammar) MyVoiceCard()
    Card {
        Entry(stringResource(R.string.models_nano), stringResource(if (nano == PhoneWriter.Status.Ready)
            R.string.guide_nano_ready else R.string.guide_nano_wait))
        BuiltInGuide(R.string.guide_nano)
        if (grammar) {
            Rule()
            Entry(stringResource(R.string.models_rules), stringResource(R.string.guide_rules))
            BuiltInGuide(R.string.guide_local)
        }
    }
    Heading(R.string.local_for_role)
    Label(stringResource(R.string.one_writing, role, stringResource(if (grammar) R.string.own_rewrite else R.string.grammar)) + "\n" + stringResource(R.string.writer_order),
        size = 14, muted = true, mod = Modifier.padding(horizontal = 12.dp))
    Spares(task)
    if (!Language.able) Card { Entry(stringResource(R.string.models_device)) }
    // Nobody has scored these on one test, so they stand by size: the downloaded ones, those the phone has room for, the rest.
    val offered = remember(files) { Writer.entries.filter { grammar || !it.grammarOnly }.sortedByDescending { it.model.bytes } }
    val general = offered.filter { !it.grammarOnly && it.model.roomy(context) }
    offered.sortedBy { if (it.model.store.state.value == State.Ready) 0 else if (it.model.roomy(context)) 1 else 2 }.forEach { writer ->
        val badges = if (general.size < 2) emptyList() else listOfNotNull(R.string.writer_largest.takeIf { writer == general.first() },
            R.string.model_smallest.takeIf { writer == general.last() })
        key(writer) { Card {
            if (badges.isNotEmpty()) Column(Modifier.padding(start = 16.dp, top = 12.dp)) { Badges(badges) }
            Fetch(writer.model, writer.title, writer.detail, writer, changed, revision, grammar)
        } }
    }
}

@Composable
private fun Fetch(model: Language, title: Int, detail: Int, writer: Writer? = null, changed: () -> Unit = {}, revision: Int = 0, grammar: Boolean = false) {
    val context = LocalContext.current
    val state by model.store.state.collectAsState()
    var broken by remember { mutableStateOf(model.broken(context)) }
    val size = stringResource(R.string.own_model_mb, model.store.megabytes)
    val task = if (grammar) Task.grammar else Task.rewrite
    val chosen = if (writer == null) null else remember(revision, state, grammar, OneModel.changes) { PhoneWriter.choice(context, grammar) }
    val next = writer != null && remember(grammar, OneModel.changes) { OneModel.next(context, task) } == writer.name
    val note = when (val now = state) {
        State.Available -> FileStatus(state) + " · " +
            if (!model.roomy(context)) stringResource(R.string.own_writing_small, size) else size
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
        @Composable fun description() {
            val language = when {
                writer == null -> null
                writer.grammarOnly -> stringResource(R.string.guide_grammar_lang)
                else -> stringResource(R.string.guide_writer_short)
            }
            val after = if (next) stringResource(R.string.one_next, stringResource(chosen?.title ?: R.string.models_auto)) else null
            Entry(stringResource(title), listOfNotNull(stringResource(detail), language, note, after).joinToString("\n"),
                noteLines = Int.MAX_VALUE)
        }
        if (state == State.Ready) {
            val effect = when {
                writer == null -> R.string.guide_remove_words
                writer.grammarOnly -> R.string.guide_remove_grammar
                else -> R.string.guide_remove_writer
            }
            InstalledModel(stringResource(title), effect, {
                model.delete(context)
                broken = false
                if (writer != null) PhoneWriter.removed(context, writer)
                changed()
            }) { description() }
        } else description()
        WritingDetails(model, when {
            writer == null -> Purpose.Prediction
            grammar -> Purpose.Grammar
            else -> Purpose.Rewrite
        })
        if (!Language.able) return@Column
        Column(Modifier.padding(start = 4.dp, bottom = 4.dp)) {
            if (state == State.Available) {
                if (writer == null) Action(stringResource(R.string.models_download, size)) { model.store.download(context) }
                else Action(stringResource(R.string.one_download, size)) { OneModel.take(context, task, writer.name) }
            }
            if (state == State.Ready) {
                if (broken) Action(stringResource(R.string.own_model_again)) { model.forgive(context); broken = false; changed() }
                else if (writer != null) {
                    val role = stringResource(if (grammar) R.string.grammar else R.string.own_rewrite)
                    val on = chosen == writer
                    Pick(stringResource(if (on) R.string.models_now else R.string.models_action, role), on) { OneModel.take(context, task, writer.name) }
                    if (!writer.grammarOnly && PhoneWriter.choice(context, !grammar) == writer)
                        Label(stringResource(R.string.used_by_other, stringResource(if (grammar) R.string.own_rewrite else R.string.grammar)), size = 14, muted = true)
                }
            }
            Downloading(model.store, state, stringResource(title)) { if (next) OneModel.leave(context, task) else model.delete(context) }
        }
    }
}
