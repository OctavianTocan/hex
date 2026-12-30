package ly.anoma.hex.own

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Fold
import ly.anoma.hex.Available
import ly.anoma.hex.Needs
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.CustomHeightRows
import ly.anoma.hex.Entry
import ly.anoma.hex.KeyClickRows
import ly.anoma.hex.KeyVibrationRows
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import android.net.Uri
import android.provider.Settings
import ly.anoma.hex.keyboard.ClipboardHistory
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.KeyClick
import ly.anoma.hex.label
import ly.anoma.hex.typing.AdaptiveTouchModel
import ly.anoma.hex.typing.AdaptiveTouchStore
import ly.anoma.hex.typing.TypingPreferences

/** Settings › Keyboard: everything the keyboard does while you type, by what it is about. How it looks is in Appearance, and
 * Hex's own trials, which are off until somebody wants them, stay in Labs. [layout] is Hex's rows for the layout and the height;
 * the others open the pages of their names. */
@Composable
internal fun KeyboardPage(typing: TypingPreferences, revision: Int, layout: @Composable () -> Unit, holds: () -> Unit) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    val profile = remember(revision) { ThumbProfiles(context).active }
    ThumbPage(typing,revision)
    // Everything that changes how a tap is read, in one place. None of it moves a key.
    Fold(R.string.accuracy_group, stringResource(R.string.accuracy_summary), initial = true) {
        Label(stringResource(R.string.accuracy_note), size = 13, muted = true, lines = Int.MAX_VALUE,
            mod = Modifier.padding(horizontal = 16.dp))
        Card { TouchRows(typing, revision) }
        Card { Needs(remember(revision) { typing.spatial }, R.string.settings_spatial) {
            val fast = remember(revision) { typing.fastTaps }
            Toggle(stringResource(R.string.fast_taps), stringResource(R.string.fast_taps_detail), fast,
                noteLines = Int.MAX_VALUE) { typing.fastTaps = it }
            if (!fast) ConfirmAction(stringResource(R.string.forget_gain)) { typing.forgetFastTapsGain() }
            Rule(); Toggle(stringResource(R.string.letter_spaces), stringResource(R.string.letter_spaces_detail),
                remember(revision) { typing.letterSpaces }) { typing.letterSpaces = it }
            Rule(); Toggle(stringResource(R.string.shifted_words), stringResource(R.string.shifted_words_detail),
                remember(revision) { typing.shiftedWords }) { typing.shiftedWords = it }
        } }
    }
    Fold(R.string.own_group_layout, stringResource(R.string.settings_keyboard_layout), initial = true) {
    Card {
        layout()
        Rule(); SecondLanguageRow(revision)
        Rule(); HoneyOption(look, profile)
        Rule()
        Toggle(stringResource(R.string.split_unfolded), stringResource(R.string.split_unfolded_detail),
            typing.splitUnfolded, noteLines = Int.MAX_VALUE, default = false) { typing.splitUnfolded = it }
        Rule(); CustomHeightRows(typing, revision)
        Rule(); Switch(R.string.number_row, R.string.number_row_detail, remember(revision) { typing.numberRow }) { typing.numberRow = it }
        Rule()
        Available(!look.honeycomb, stringResource(R.string.need_standard_keys)) {
            Switch(R.string.letter_symbols, R.string.letter_symbols_detail, remember(revision) { typing.letterSymbols }) { typing.letterSymbols = it }
        }
        Rule(); Switch(R.string.local_currency, R.string.local_currency_detail, remember(revision) { typing.localCurrency }) { typing.localCurrency = it }
    }
    }
    Fold(R.string.own_side_key, stringResource(R.string.help_side)) {
    Available(!look.honeycomb, stringResource(R.string.need_standard_keys)) {
    Label(stringResource(R.string.help_side), size = 13, muted = true)
    val sides = listOf(SideKey.Comma, SideKey.Emoji, SideKey.Switch, SideKey.None)
    Choice(listOf(R.string.own_side_comma, R.string.own_side_emoji, R.string.own_side_switch, R.string.own_side_none),
        sides.indexOf(remember(revision) { look.sideKey })) { look.sideKey = sides[it] }
    SettingTitle(R.string.own_voice_key, remember(revision) { look.voiceKey }, VoiceKey.None) { look.voiceKey = it }
    val voice = remember(revision) { look.voiceKey }
    Label(stringResource(R.string.help_voice), size = 13, muted = true)
    Card { VoiceKey.entries.forEachIndexed { i, one -> if (i > 0) Rule(); Pick(stringResource(one.title), one == voice, one == VoiceKey.None) { look.voiceKey = one } } }
    } }
    Fold(R.string.own_one_handed, stringResource(R.string.help_hand)) {
    Label(stringResource(R.string.help_hand),size = 13, muted = true)
    Available(HandColumn.reachable(context), stringResource(R.string.need_small_screen)) {
    val hands = listOf(Hand.Left, Hand.Both, Hand.Right)
    Choice(listOf(R.string.own_hand_left, R.string.own_hand_off, R.string.own_hand_right),
        hands.indexOf(remember(revision) { look.hand }), default = 1) { look.hand = hands[it] }
    }

    }
    Fold(R.string.own_group_touch, stringResource(R.string.settings_swipe)) {
    Card {
        Switch(R.string.settings_swipe, R.string.settings_swipe_detail, remember(revision) { typing.swipe }) { typing.swipe = it }
        Rule(); Entry(stringResource(R.string.own_futo), stringResource(R.string.own_futo_detail), noteLines = Int.MAX_VALUE)
        Rule(); val delay = remember(revision) { typing.holdDelay }
        ResetEntry(R.string.hold_delay, stringResource(R.string.hold_delay_detail),
            value = when (delay) {
                HoldDelay.Default -> stringResource(R.string.hold_delay_millis, delay.millis)
                HoldDelay.Custom -> stringResource(delay.label) + " · " + stringResource(R.string.hold_delay_millis, typing.holdKeysMillis)
                else -> stringResource(delay.label)
            },
            current = delay, default = HoldDelay.Default, action = holds,
            defaultLabel = stringResource(R.string.hold_delay_millis, HoldDelay.Default.millis)) { typing.holdDelay = it }
    }
    }

}

@Composable
internal fun AudioPage(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    run {
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { KeySounds.cancelPreview() } }
    SoundFamilyTitle(R.string.own_sounds, look.sounds, Sounds.Soft, Tonette.keys.keys, revision) { look.sounds = it }
    Label(stringResource(R.string.help_sound),size = 13, muted = true)
    Choice(listOf(R.string.own_sound_soft, R.string.own_sound_click, R.string.own_sound_bubble, R.string.own_sound_press, R.string.own_sound_phone,
        R.string.sfx_chip, R.string.sfx_laser, R.string.sfx_switch, R.string.sfx_forge, R.string.sfx_mana, R.string.sfx_bubblejet, R.string.sfx_glitch, R.string.sfx_radar, R.string.sfx_astro, R.string.sfx_rune),
        remember(revision) { look.sounds }.ordinal, showReset = false) {
        if (look.sounds != Sounds.entries[it]) {
            Tonette.clearFamily(context, Tonette.keys.keys)
            look.sounds = Sounds.entries[it]
        }
        KeyClick.preview(context, typing.clickPercent)
    }
    }
}

@Composable
internal fun HapticsPage(typing: TypingPreferences, revision: Int) {
    val motor = LocalContext.current.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
    Available(motor?.hasVibrator() == true, stringResource(R.string.need_vibrator)) {
    Card {
        Switch(R.string.settings_haptics, R.string.settings_haptics_detail, remember(revision) { typing.haptics }) { typing.haptics = it }
        Needs(typing.haptics, R.string.settings_haptics) {
        Rule(); KeyVibrationRows(typing, revision)
        Rule(); Switch(R.string.hold_click, R.string.hold_click_detail, remember(revision) { typing.holdClick }) { typing.holdClick = it }
        Rule(); Switch(R.string.slide_ticks, R.string.slide_ticks_detail, remember(revision) { typing.slideTicks }) { typing.slideTicks = it }
    }
    }
    Fold(R.string.settings_haptics, stringResource(R.string.tap_intro)) {
        Needs(typing.haptics, R.string.settings_haptics) { HapticChoices(typing.haptics, typing.vibrationPercent) }
    }
    }
}

/** One of several, of which one is chosen. */
@Composable
internal fun Pick(name: String, on: Boolean, factory: Boolean = false, choose: () -> Unit) =
    ly.anoma.hex.ChoiceRow(name, selected = on, factory = factory, action = choose)

/** What the rows below it are about. */
@Composable
private fun Group(title: Int) = Label(stringResource(title), size = 14, muted = true, lines = 2,
    mod = Modifier.padding(start = 16.dp, top = 8.dp).semantics { heading() })

@Composable
private fun Switch(title: Int, detail: Int, on: Boolean, change: (Boolean) -> Unit) =
    Toggle(stringResource(title), stringResource(detail), on, noteLines = Int.MAX_VALUE,
        default = title !in setOf(R.string.settings_swear_words, R.string.number_row, R.string.delete_words), change = change)

@Composable
internal fun touchPause(typing: TypingPreferences): String? {
    val context = LocalContext.current
    val spoken = ly.anoma.hex.speech.SpeechPreferences(context).spoken
    return when {
        PrivateTyping.on(context) -> "Private typing is on."
        !typing.autocorrect -> stringResource(R.string.need_option,stringResource(R.string.settings_autocorrect))
        !typing.spatial -> stringResource(R.string.need_option,stringResource(R.string.settings_spatial))
        ly.anoma.hex.speech.typingLayout(typing.pinnedLayout,spoken) == null ->
            "Choose a keyboard layout with a typing model."
        else -> null
    }
}

@Composable
private fun TouchRows(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val on = remember(revision) { typing.adaptiveTouch }
    val stored = remember(revision) { AdaptiveTouchStore.stored(context) }
    var resetting by remember { mutableStateOf(false) }
    val paused = touchPause(typing)
    val detail = stringResource(R.string.adaptive_touch_detail)
    Toggle(stringResource(R.string.adaptive_touch),
        if (on && paused != null) stringResource(R.string.fit_paused, detail, paused) else detail,
        on, default = true) {
        typing.adaptiveTouch = it
    }
    if (on && paused == null) {
        // How far it has learned: labelled taps on one key plane, and whether any reads your own centres.
        val (taps, active) = remember(revision) { AdaptiveTouchStore.get(context).let { it.taps to it.anyActive } }
        Label(if (active) "Personal centers are ready on at least one layout."
            else "Most taps on one layout · $taps. At least ${AdaptiveTouchModel.ACTIVE_TAPS} taps across " +
                "${AdaptiveTouchModel.ACTIVE_SESSIONS} sessions must improve accuracy.",
            muted = true, size = 13, mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
    }
    if (!stored) {
        if (ly.anoma.hex.LocalSearchTarget.current == stringResource(R.string.fit_reset_centres))
            Entry(stringResource(R.string.fit_reset_centres),"No learned centers to erase.")
        return
    }
    Rule()
    if (resetting) ConfirmDialog(stringResource(R.string.adaptive_touch_reset_action),
        { resetting = false }, "Erase learned letter centers on all layouts? Thumb practice and refinements stay.") {
        AdaptiveTouchStore.clear(context); resetting = false
    }
    Entry(stringResource(R.string.fit_reset_centres), action = { resetting = true })
}

@Composable
internal fun SoundMix(typing: TypingPreferences, family: Sounds) {
    val context = LocalContext.current
    val saved = remember { KeySounds.pref(context) }
    var reset by remember { mutableIntStateOf(0) }
    @Composable fun slider(title: Int, name: String, limits: IntRange, initial: Int, kind: Pressed = Pressed.Letter) {
        var current by remember(reset, name) { mutableIntStateOf(saved.getInt(name, initial)) }
        Percent(title, current, limits, { current = it }, default = initial, preview = { KeyClick.preview(context,typing.clickPercent,kind) }) {
            saved.edit().putInt(name, current).apply(); reset++
            if (KeyLook(context).sounds == family)
                KeyClick.preview(context, typing.clickPercent, kind)
        }
    }
    Available(family != Sounds.Phone || Tonette.keys.keys.any(Tonette.prefs(context)::contains),
        "Choose a sound set or assign a sound to a key.") {
        Card {
            slider(R.string.own_pitch, "pitch", 65..150, 100)
            Rule(); slider(R.string.own_variation, "variation", 0..15, 3)
        }
    }
    Fold(R.string.own_mix, stringResource(R.string.mix_detail)) {
    Card {
        val titles = listOf(R.string.own_mix_letter, R.string.own_mix_space, R.string.own_mix_delete,
            R.string.own_mix_enter, R.string.own_mix_word, R.string.own_mix_button)
        Pressed.entries.forEachIndexed { at, kind ->
            if (at > 0) Rule()
            slider(titles[at], kind.file, 0..100, 100, kind)
        }
        Rule()
        val values = remember(reset) {
            saved.all.mapNotNull { (name, value) ->
                if (value is Int && value != (if (name == "variation") 3 else 100)) name to value else null
            }.toMap()
        }
        SettingTitle(R.string.own_mix_restore, values, emptyMap()) { previous ->
            val editor = saved.edit().clear()
            previous.forEach { (name, value) -> editor.putInt(name, value) }
            editor.apply()
            reset++
        }
        }
    }
}


@Composable
internal fun SuggestionsPage(typing: TypingPreferences, revision: Int, dictionary: () -> Unit, phrases: () -> Unit) {
    val context = LocalContext.current
    Card {
        Entry(stringResource(R.string.own_phrase_title), stringResource(R.string.own_phrase_summary), action = phrases)
    }
    Fold(R.string.own_group_words, stringResource(R.string.settings_autocorrect), initial = true) {
    Card {
        Entry(stringResource(R.string.own_dictionary), stringResource(R.string.own_dictionary_detail), action = dictionary)
        val autocorrect = remember(revision) { typing.autocorrect }
        Rule(); Switch(R.string.settings_autocorrect, R.string.settings_autocorrect_detail, autocorrect) { typing.autocorrect = it }
        // Spatial rankings still feed suggestions while automatic replacement is off.
        Rule(); Switch(R.string.settings_spatial, R.string.settings_spatial_detail, remember(revision) { typing.spatial }) { typing.spatial = it }
        Rule()
        Needs(autocorrect, R.string.settings_autocorrect) {
            SentenceCheckRow()
            Rule(); CorrectionNotice()
        }
        Rule(); Switch(R.string.settings_auto_capitalisation, R.string.settings_auto_capitalisation_detail,
            remember(revision) { typing.autoCapitalize }) { typing.autoCapitalize = it }
        Rule(); Switch(R.string.marks_take_fix_space, R.string.own_marks_against,
            remember(revision) { typing.marksTakeFixSpace }) { typing.marksTakeFixSpace = it }
        Rule(); Switch(R.string.marks_keep_space, R.string.own_marks_space,
            remember(revision) { typing.marksKeepSpace }) { typing.marksKeepSpace = it }
        Rule(); Switch(R.string.closing_quote_takes_space, R.string.closing_quote_takes_space_detail,
            remember(revision) { typing.closingQuoteTakesSpace }) { typing.closingQuoteTakesSpace = it }
        Rule(); HabitRows()
        Rule(); Switch(R.string.learn_words, R.string.learn_words_detail, remember(revision) { typing.learnWords }) { typing.learnWords = it }
        Rule(); Switch(R.string.settings_swear_words, R.string.settings_swear_words_detail,
            remember(revision) { typing.suggestSwearWords }) { typing.suggestSwearWords = it }
        Rule(); Switch(R.string.emoji_suggestions, R.string.emoji_suggestions_detail,
            remember(revision) { typing.emojiSuggestions }) { typing.emojiSuggestions = it }
        Rule(); Switch(R.string.emoji_search, R.string.emoji_search_detail, remember(revision) { typing.emojiSearch }) { typing.emojiSearch = it }
    }
    }

}

@Composable
private fun HoneyOption(look: KeyLook, profile: String) {
    val context = LocalContext.current
    Available(look.honeycomb || profile.isEmpty(), stringResource(R.string.fit_standard)) {
        Toggle(stringResource(R.string.honey_grid), stringResource(R.string.honey_help), look.honeycomb, default = false) {
            look.honeycomb = it
            Themes.redress(context)
        }
    }
}

@Composable
internal fun ClipboardOptions(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    Card {
        var pictures by remember(revision) { mutableStateOf(Pictures.allowed(context)) }
        // Android that answers at once didn't ask: then only the phone's own settings can allow it.
        var asked by remember { mutableLongStateOf(0L) }
        fun phoneSettings() = runCatching {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            pictures = it
            if (!it && SystemClock.elapsedRealtime() - asked < 400) phoneSettings()
        }
        var confirmOff by remember { mutableStateOf(false) }
        Switch(R.string.clipboard_history, R.string.clipboard_history_detail, typing.clipboardHistory) {
            if (it) { typing.clipboardHistory = true; ClipboardHistory.begin(context) } else confirmOff = !confirmOff
        }
        if (confirmOff) ConfirmDialog(stringResource(R.string.confirm_history), { confirmOff = false }) {
            typing.clipboardHistory = false; ClipboardHistory.deleteAll(context); confirmOff = false
        }
        Rule()
        Needs(typing.clipboardHistory, R.string.clipboard_history) {
            Switch(R.string.offer_copied, R.string.offer_copied_detail, remember(revision) { typing.offerCopied }) { typing.offerCopied = it }
        }
        // Always offered, as Gboard does; a row only while Android keeps screenshots from Hex.
        if (!pictures) {
            Rule(); Entry(stringResource(R.string.own_pictures), stringResource(R.string.own_pictures_detail), action = {
                if (Pictures.partly(context)) phoneSettings()
                else { asked = SystemClock.elapsedRealtime(); ask.launch(Pictures.PERMISSION) }
            })
        }
        Rule(); Switch(R.string.password_manager_suggestions, R.string.password_manager_suggestions_detail,
            remember(revision) { typing.passwordManagerSuggestions }) { typing.passwordManagerSuggestions = it }
    }
}
