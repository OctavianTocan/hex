package ly.anoma.hex

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import ly.anoma.hex.keyboard.CursorRuler
import ly.anoma.hex.keyboard.HeldDeleteWords
import ly.anoma.hex.keyboard.TrackScale
import ly.anoma.hex.typing.TypingPreferences

/** Labs › Keyboard › Delete words when held (#3007), inside the Keyboard group's card: the toggle and, while it is on,
 * its Initial delay (200–1000 ms) and Acceleration (0–50%) sliders (#3032). Both are kept while the lab is off. */
@Composable
internal fun DeleteWordsRows(typing: TypingPreferences, revision: Int) {
    val on = remember(revision) { typing.deleteWords }
    // Saved when the drag ends, so the settings listener doesn't recompose the page at every step.
    var delay by remember(revision) { mutableIntStateOf(typing.deleteWordsDelay) }
    var speedup by remember(revision) { mutableIntStateOf(typing.deleteWordsSpeedup) }
    val slides = remember(revision) { typing.slideDelete }
    var step by remember(revision) { mutableIntStateOf(typing.slideDeleteStep) }
    Toggle(stringResource(R.string.slide_delete), stringResource(R.string.slide_delete_detail), slides, noteLines = Int.MAX_VALUE) {
        typing.slideDelete = it
    }
    Needs(slides, R.string.slide_delete) {
        Toggle(stringResource(R.string.slide_word_snap), stringResource(R.string.slide_word_snap_detail),
            remember(revision) { typing.slideWordSnap }, noteLines = Int.MAX_VALUE) { typing.slideWordSnap = it }
    }
    Toggle(stringResource(R.string.swipe_clear), stringResource(R.string.swipe_clear_detail), remember(revision) { typing.swipeClear }, noteLines = Int.MAX_VALUE) { typing.swipeClear = it }
    Needs(slides, R.string.slide_delete) { StepSlider(stringResource(R.string.slide_delete_step), stringResource(R.string.slide_delete_step_dp, step), step,
        TrackScale.MIN, TrackScale.MAX, 1, TrackScale.DEFAULT, change = { step = it }, done = { typing.slideDeleteStep = step },
        detail = stringResource(R.string.slide_delete_step_detail), unit = R.string.slide_delete_step_dp) }
    Rule()
    // Holding Delete can do one of the two.
    Available(!slides, stringResource(R.string.slide_delete_instead)) {
    Toggle(stringResource(R.string.delete_words), stringResource(R.string.delete_words_detail), on) {
        typing.deleteWords = it
    }
    Needs(on, R.string.delete_words) {
    StepSlider(stringResource(R.string.delete_words_delay), stringResource(R.string.delete_words_delay_ms, delay), delay,
        HeldDeleteWords.DELAY_MIN, HeldDeleteWords.DELAY_MAX, HeldDeleteWords.DELAY_STEP, HeldDeleteWords.FIRST_GAP,
        change = { delay = it }, done = { typing.deleteWordsDelay = delay }, unit = R.string.delete_words_delay_ms)
    StepSlider(stringResource(R.string.delete_words_speedup), stringResource(R.string.delete_words_speedup_percent, speedup),
        speedup, HeldDeleteWords.SPEEDUP_MIN, HeldDeleteWords.SPEEDUP_MAX, HeldDeleteWords.SPEEDUP_STEP, HeldDeleteWords.SPEEDUP,
        change = { speedup = it }, done = { typing.deleteWordsSpeedup = speedup },unit = R.string.delete_words_speedup_percent)
    }
    }
}

/** Gestures › Cursor ruler, and how far a character is on it. */
@Composable
internal fun CursorRulerRows(typing: TypingPreferences, revision: Int) {
    val on = remember(revision) { typing.cursorRuler }
    val nub=remember(revision){typing.cursorNub}
    Toggle(stringResource(R.string.cursor_nub),stringResource(R.string.cursor_nub_detail),nub,noteLines=Int.MAX_VALUE){typing.cursorNub=it}
    Rule()
    var step by remember(revision) { mutableIntStateOf(typing.cursorRulerStep) }
    Toggle(stringResource(R.string.cursor_ruler), stringResource(R.string.cursor_ruler_detail), on, noteLines = Int.MAX_VALUE) { typing.cursorRuler = it }
    Needs(on, R.string.cursor_ruler) { StepSlider(stringResource(R.string.cursor_ruler_step), stringResource(R.string.slide_delete_step_dp, step), step,
        CursorRuler.MIN, CursorRuler.MAX, 1, CursorRuler.DEFAULT, change = { step = it }, done = { typing.cursorRulerStep = step },
        detail = stringResource(R.string.cursor_ruler_step_detail), unit = R.string.slide_delete_step_dp) }
}

/** A titled slider from [min] to [max] in steps of [step], with its value shown at the end. */
@Composable
internal fun StepSlider(name: String, shown: String, value: Int, min: Int, max: Int, step: Int, default: Int,
                       change: (Int) -> Unit, done: () -> Unit, detail: String? = null,
                       unit: Int = R.string.custom_height_percent) {
    val ink = colorResource(R.color.ink)
    val track = colorResource(R.color.modifier)
    val help = detail ?: when (name) {
        stringResource(R.string.settings_keyboard_height) -> stringResource(R.string.effect_height)
        stringResource(R.string.delete_words_delay) -> stringResource(R.string.effect_delete)
        stringResource(R.string.delete_words_speedup) -> stringResource(R.string.effect_acceleration)
        else -> stringResource(R.string.effect_hold)
    }
    val factory = stringResource(R.string.choice_factory, stringResource(unit, default))
    val slider: @Composable (Modifier) -> Unit = { mod ->
        Slider(value = value.toFloat(), enabled = LocalAvailable.current,
            onValueChange = { v ->
                val n = ((v - min) / step).roundToInt() * step + min
                if (n != value) change(n.coerceIn(min, max))
            },
            onValueChangeFinished = done,
            valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min) / step - 1,
            colors = SliderDefaults.colors(thumbColor = ink, activeTrackColor = ink, inactiveTrackColor = track,
                activeTickColor = track, inactiveTickColor = ink),
            modifier = mod.semantics { contentDescription = name })
    }
    if (LocalSettingsSurface.current) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Label(name, size = 16, weight = androidx.compose.ui.text.font.FontWeight.Medium)
                    Label(factory, size = 12, muted = true)
                }
                Label(shown, size = 15, muted = true)
                ly.anoma.hex.own.ResetValue(name, value, default) { change(it); done() }
            }
            Label(help, size = 14, muted = true, mod = Modifier.padding(top = 5.dp))
            slider(Modifier.fillMaxWidth())
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(name, size = 14)
            Label(factory, size = 13, muted = true)
        }
        ly.anoma.hex.own.ResetValue(name, value, default) { change(it); done() }
    }
    Label(help, size = 13, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        slider(Modifier.weight(1f))
        Label(shown, size = 14, mod = Modifier.widthIn(min = 64.dp))
    }
}
