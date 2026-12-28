package ly.anoma.hex.own

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import kotlin.reflect.KMutableProperty0

@Composable
private fun Dial(title: Int, setting: KMutableProperty0<Int>, range: IntRange, ms: Boolean = false, change: () -> Unit = {}) {
    var value by remember { mutableIntStateOf(setting.get()) }
    Percent(title, value, range, { value = it }, if (ms) R.string.hold_delay_millis else R.string.key_click_volume_percent,
        default = when (setting.name) {
            "wordStagger" -> 50
            "wordPause" -> 130
            "wordGlideTime" -> 170
            "liveStep" -> 45
            "liveStay" -> 0
            "cursorOpacity", "liveOpacity" -> 60
            "phraseLength" -> 3
            "phrasePause" -> 50
            else -> 100
        }.coerceIn(range)) {
        setting.set(value)
        change()
    }
}

@Composable
private fun Options(title: Int, setting: KMutableProperty0<Int>, vararg labels: Int, change: () -> Unit = {}) {
    var chosen by remember { mutableIntStateOf(setting.get()) }
    SettingTitle(title, chosen, when (setting.name) {
        "phraseThreshold", "lengthIndex" -> 1
        "wordStyle" -> WordMove.Letters.ordinal
        else -> 0
    }) { chosen = it; setting.set(it); change() }
    val help = if (title == R.string.own_incoming) incomingEffect(WordMove.entries[chosen]) else effect(title)
    if (help != 0) Label(stringResource(help),size = 13, muted = true, mod = Modifier.padding(horizontal = 8.dp))
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val columns = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f || labels.size == 4) 2 else minOf(3, labels.size)
        labels.toList().chunked(columns).forEachIndexed { index, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { i, label ->
                    val at = columns * index + i
                    val on = at == chosen
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .background(colorResource(if (on) R.color.accent else R.color.sheet))
                        .selectable(on, enabled = ly.anoma.hex.LocalAvailable.current, role = Role.RadioButton) { chosen = at; setting.set(at); change() }
                        .heightIn(min = 48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Label(stringResource(label), size = 15, weight = FontWeight.Medium, inverted = on)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Switch(title: Int, setting: KMutableProperty0<Boolean>, detail: Int? = null, change: () -> Unit = {}) {
    var on by remember { mutableStateOf(setting.get()) }
    Toggle(stringResource(title), detail?.let { stringResource(it) }, on, default = setting.name in listOf("wordsGlide", "liveGlow", "phrases", "liveCursor", "liveCompose", "phraseCompose", "acceptSpace", "spaceHint", "idlePredictions", "sentenceStarts"), noteLines = Int.MAX_VALUE) {
        on = it; setting.set(it); change()
    }
}

@Composable
private fun Controls(reset: () -> Unit, content: @Composable () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        key(version) { content() }
        Card { Entry(stringResource(R.string.own_motion_usual), action = { reset(); version++ }) }
    }
}

@Composable
internal fun WordsPage() {
    val moves = Moves.of(LocalContext.current)
    var revision by remember { mutableIntStateOf(0) }
    val refresh = { revision++; Unit }
    val chosen = remember(revision) { moves.words }
    AndroidView({ WordShow(it) }, Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
        .background(colorResource(R.color.keyboard))) { it.dress() }
    Controls({ moves.resetWords(); refresh() }) {
        Options(R.string.own_incoming, moves::wordStyle, *WordMove.entries.map { it.title }.toIntArray(), change = refresh)
        ly.anoma.hex.Fold(R.string.own_motion, stringResource(chosen.title)) {
        ly.anoma.hex.Available(chosen != WordMove.Still, stringResource(R.string.need_motion)) {
            Card {
                Dial(R.string.own_motion_speed, moves::wordSpeed, Moves.SPEEDS)
                Rule(); Dial(R.string.own_word_fade_length, moves::wordFade, 10..160)
                if (chosen != WordMove.Fade && chosen != WordMove.Letters) {
                    Rule(); Dial(R.string.own_word_distance, moves::wordDistance, 0..150)
                }
                if (chosen == WordMove.Cascade) { Rule(); Dial(R.string.own_word_stagger, moves::wordStagger, 0..85) }
            }
            if (chosen in setOf(WordMove.Slide, WordMove.Arc, WordMove.Fan))
                Options(R.string.own_word_direction, moves::wordDirection, R.string.own_word_forward, R.string.own_word_reverse, change = refresh)
            if (chosen == WordMove.Zoom || chosen == WordMove.Stretch)
                Card { Dial(R.string.own_word_zoom_amount, moves::wordZoom, 20..150, change = refresh) }
            Options(R.string.own_word_curve, moves::wordCurve, R.string.own_word_out, R.string.own_word_smooth, R.string.own_word_linear)
            Options(R.string.own_word_exit, moves::wordDeparture, R.string.own_word_match, R.string.own_word_fade, R.string.own_word_still, change = refresh)
            if (remember(revision) { moves.wordDeparture } != 2) Card { Dial(R.string.own_word_exit_duration, moves::wordExit, 25..200) }
            Card {
                Switch(R.string.own_word_glide, moves::wordsGlide, R.string.own_word_glide_detail, refresh)
                if (remember(revision) { moves.wordsGlide }) { Rule(); Dial(R.string.own_word_glide_time, moves::wordGlideTime, 50..400, true) }
            }
        } }
        Card {
            Switch(R.string.own_word_wait, moves::wordsWait, R.string.own_word_wait_detail, refresh)
            if (remember(revision) { moves.wordsWait }) { Rule(); Dial(R.string.own_word_pause, moves::wordPause, 50..350, true) }
        }
    }
}

private var Moves.wordStyle: Int
    get() = words.ordinal
    set(value) { words = WordMove.entries[value] }

@Composable
internal fun LivePage() {
    val context = LocalContext.current
    val moves = Moves.of(context)
    var revision by remember { mutableIntStateOf(0) }
    val refresh = { revision++; Unit }
    val sample = remember { LiveWords(context, View(context)) }
    Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.keyboard))) {
        AndroidView({ sample }, Modifier.fillMaxSize())
    }
    LaunchedEffect(revision) {
        if (!moves.liveWords || !android.animation.ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        while (true) {
            sample.begin()
            for (line in listOf(R.string.own_live_sample_one, R.string.own_live_sample_two, R.string.own_live_sample_three)) {
                sample.heard(context.getString(line)); delay(750)
            }
            sample.think(); delay(480)
            sample.settle(context.getString(R.string.own_live_sample_final))
            delay(moves.liveStay + 550L)
        }
    }
    ly.anoma.hex.Needs(moves.liveWords, R.string.own_live) {
    Controls({ moves.resetLive(); refresh() }) {
        ly.anoma.hex.Available(!moves.slimVoice, stringResource(R.string.need_full_voice)) {
        Options(R.string.own_live_style, moves::liveStyle, R.string.own_word_rise, R.string.own_word_fade, R.string.own_live_float,
            R.string.own_live_pop, R.string.own_live_drift, R.string.own_live_plain, change = refresh)
        Options(R.string.own_edit_position, moves::livePosition, R.string.own_live_top, R.string.own_live_middle, R.string.own_live_bottom, change = refresh)
        Card {
            Dial(R.string.own_live_size, moves::liveSize, 70..145, change = refresh)
            if (remember(revision) { moves.liveStyle } != 5) {
                Rule(); Dial(R.string.own_motion_speed, moves::liveSpeed, Moves.SPEEDS, change = refresh)
                Rule(); Dial(R.string.own_live_fade, moves::liveFade, 0..200, change = refresh)
                Rule(); Dial(R.string.own_live_tint, moves::liveTint, 0..100, change = refresh)
                Rule(); Dial(R.string.own_live_step, moves::liveStep, 0..100, true, refresh)
                Rule(); Switch(R.string.own_live_glow, moves::liveGlow, R.string.effect_glow, change = refresh)
            }
            Rule(); Dial(R.string.own_live_stay, moves::liveStay, 0..2000, true, refresh)
        }
        }
        Card {
            Switch(R.string.own_live_cursor, moves::liveCursor, R.string.own_live_cursor_detail, refresh)
            ly.anoma.hex.Needs(remember(revision) { moves.liveCursor }, R.string.own_live_cursor) {
                Rule(); Switch(R.string.preview_expand, moves::liveCompose, R.string.preview_expand_voice)
                Rule(); Dial(R.string.own_cursor_opacity, moves::liveOpacity, 35..85)
            }
            }
        }
    }
}

@Composable
internal fun PhrasePage(downloads: () -> Unit, models: () -> Unit) {
    val moves = Moves.of(LocalContext.current)
    var enabled by remember { mutableStateOf(moves.phrases) }
    Card { Switch(R.string.own_phrase_on, moves::phrases, R.string.own_phrase_detail) { enabled = moves.phrases } }
    val status = ly.anoma.hex.keyboard.DraftPreview.lastStatus
    if (enabled && status != 0) Label(stringResource(status), size = 14, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 8.dp))
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    val words by Language.words.store.state.collectAsState()
    val nano by PhoneWriter.status.collectAsState()
    val choice = remember(revision) { moves.phraseModel }
    val last by PhoneWriter.ghost.collectAsState()
    if (enabled && last.isNotBlank()) Label("Last keyboard suggestion · $last", size = 14, muted = true)
    val speech = remember { ly.anoma.hex.speech.SpeechPreferences(context) }
    val layout = ly.anoma.hex.speech.typingLayout(ly.anoma.hex.typing.TypingPreferences(context).pinnedLayout, speech.spoken)
    val state = phraseStatus(choice, nano, words, layout?.layoutCode)
    LaunchedEffect(Unit) { Language.words.store.refresh(context); PhoneWriter.check() }
    ly.anoma.hex.Needs(enabled, R.string.own_phrase_on) {
    SettingTitle(R.string.ghost_engine, choice, 0) { moves.phraseModel = it; revision++ }
    Card {
        listOf(R.string.ghost_local to R.string.ghost_local_detail, R.string.models_words to R.string.ghost_deep_detail,
            R.string.models_nano to R.string.ghost_nano_detail, R.string.ghost_classic to R.string.ghost_classic_detail).forEachIndexed { index, (title, detail) ->
            if (index > 0) Rule()
            Entry(stringResource(title), stringResource(detail), if (index == choice) "✓" else "",
                action = { moves.phraseModel = index; revision++ }, titleLines = 2, noteLines = Int.MAX_VALUE)
        }
    }
    }
    Label(if (enabled) state else stringResource(R.string.ghost_off), muted = true, size = 14, lines = Int.MAX_VALUE,
        mod = Modifier.padding(horizontal = 12.dp))
    if (choice == 1) Card {
        Entry(stringResource(R.string.models_predict), stringResource(R.string.ghost_download), action = downloads, noteLines = Int.MAX_VALUE)
    }
    if (choice == 2 && nano != PhoneWriter.Status.Ready) Card {
        Entry(stringResource(R.string.models_nano), stringResource(R.string.own_writing), action = models)
    }
    val start = stringResource(R.string.own_phrase_example)
    var example by remember { mutableStateOf<String?>(null) }
    var showHint by remember { mutableStateOf(moves.spaceHint && moves.acceptSpace) }
    var opacity by remember { mutableIntStateOf(moves.cursorOpacity) }
    LaunchedEffect(revision, enabled, words, nano) {
        example = null
        if (!enabled) return@LaunchedEffect
        val response = kotlinx.coroutines.CompletableDeferred<String?>()
        try {
            withContext(Dispatchers.Default) {
                val model = Sentence.join(context, TypingModel.sharedAsset(context.assets, "en"))
                repeat(40) { if (model.sentence == null) delay(50) }
                model.sentence?.predict(start, moves.phraseLength, moves.phraseThreshold, false, choice, { response.isActive }) {
                    response.complete(it)
                } ?: response.complete(null)
            }
            example = kotlinx.coroutines.withTimeoutOrNull(3500) { response.await() }
        } finally { response.cancel() }
    }
    ly.anoma.hex.Fold(R.string.own_phrase_title, stringResource(R.string.own_phrase_summary)) {
    ly.anoma.hex.Needs(enabled, R.string.own_phrase_on) {
    Options(R.string.own_phrase_length, moves::lengthIndex, R.string.own_two, R.string.own_three, R.string.own_four, R.string.own_five) { revision++ }
    Options(R.string.own_phrase_confidence, moves::phraseThreshold, R.string.own_phrase_frequent, R.string.own_phrase_normal, R.string.own_phrase_strict) { revision++ }
    Card {
        Dial(R.string.own_phrase_pause, moves::phrasePause, 20..600, true)
        Rule(); Switch(R.string.preview_expand, moves::phraseCompose, R.string.preview_expand_phrase)
        Rule(); Switch(R.string.pause_offers, moves::idlePredictions, R.string.help_idle)
        Rule(); Switch(R.string.sentence_offers, moves::sentenceStarts, R.string.help_starts)
    }
    Card {
        if (enabled) {
            val result = example?.takeIf { it.isNotBlank() }
            val sample = stringResource(R.string.hint_sample)
            Column(Modifier.padding(16.dp)) {
                Label(stringResource(if (result == null) R.string.hint_appearance else R.string.ghost_example),
                    size = 13, muted = true)
                Spacer(Modifier.height(6.dp))
                AndroidView(factory = { ly.anoma.hex.keyboard.PhraseExample(it) },
                    modifier = Modifier.fillMaxWidth(),
                    update = { it.update(if (result == null) "" else start, result ?: sample, opacity, showHint) })
            }
            Rule()
        }
        Switch(R.string.accept_space, moves::acceptSpace, R.string.accept_space_detail) {
            revision++
            showHint = moves.acceptSpace && moves.spaceHint
        }
        Rule(); ly.anoma.hex.Needs(remember(revision) { moves.acceptSpace }, R.string.accept_space) {
        Switch(R.string.hint_space_title, moves::spaceHint, R.string.help_hint) {
            showHint = moves.acceptSpace && moves.spaceHint
        }
        }
        Rule(); Dial(R.string.own_cursor_opacity, moves::cursorOpacity, 35..85) { opacity = moves.cursorOpacity }
    } }
    }
}

private var Moves.lengthIndex: Int
    get() = phraseLength - 2
    set(value) { phraseLength = value + 2 }
