package ly.anoma.hex.own

import ly.anoma.hex.phoneVibrator
import ly.anoma.hex.effectSupport
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.Tap
import ly.anoma.hex.keyboard.tap
import ly.anoma.hex.speech.*

@Composable
internal fun CueLevels(enabled: Boolean, set: SoundSet) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("own.cues", 0)
    DisposableEffect(Unit) { onDispose { DictationSounds.endPreview() } }
    Fold(R.string.cue_levels, stringResource(set.label)) {
    val names = listOf(R.string.cue_start, R.string.cue_stop, R.string.cue_done, R.string.cue_cancel, R.string.cue_error)
    Card {
        for (cue in SoundCue.entries) key(cue) {
            if (cue.ordinal != 0) Rule()
            var level by remember { mutableIntStateOf(prefs.getInt(cue.file, 100)) }
            val present = soundAsset(set, cue) != null || Tonette.prefs(context).contains(cue.file)
            Available(present, stringResource(R.string.cue_none)) {
            Percent(names[cue.ordinal], level, 0..100, { level = it },
                preview = { DictationSounds.audition(context,set,cue) }) {
                prefs.edit().putInt(cue.file, level).apply()
                if (enabled) DictationSounds.audition(context, set, cue)
            }
            }
        }
        }
    }
}

@Composable
internal fun HapticChoices(enabled: Boolean, strength: Int?) {
    val c = LocalContext.current
    val prefs = c.getSharedPreferences("own.haptics", 0)
    val motor = c.phoneVibrator()
    Entry(stringResource(if (motor?.hasAmplitudeControl() == true) R.string.tap_motor else R.string.tap_fallback),
        stringResource(R.string.tap_intro))
    Label(stringResource(R.string.help_feedback),size = 13, muted = true)
    if (android.os.Build.VERSION.SDK_INT < 31) Label(stringResource(R.string.android10_haptic_note), size = 13, muted = true)
    val events = listOf(R.string.tap_press, R.string.tap_release, R.string.tap_start, R.string.tap_end, R.string.tap_word)
    val options = listOf(R.string.tap_default, R.string.tap_light, R.string.tap_click, R.string.tap_heavy, R.string.tap_double, R.string.tap_mute)
    for (event in listOf(Tap.Press, Tap.Release, Tap.Word, Tap.Start, Tap.End)) key(event) {
        var choice by remember { mutableIntStateOf(prefs.getInt(event.name, 0)) }
        Heading(events[event.ordinal])
        Choice(options, choice) {
            choice = it
            prefs.edit().putInt(event.name, it).apply()
            if (enabled) tap(c, true, event, strength)
        }
    }
}
