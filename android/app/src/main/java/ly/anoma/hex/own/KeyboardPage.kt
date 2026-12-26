package ly.anoma.hex.own

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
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
internal fun KeyboardPage(typing: TypingPreferences, revision: Int, layout: @Composable () -> Unit, dictionary: () -> Unit,
                          writing: () -> Unit, bar: () -> Unit, holds: () -> Unit) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }

    Group(R.string.own_group_words)
    Card {
        Entry(stringResource(R.string.own_dictionary), stringResource(R.string.own_dictionary_detail), action = dictionary)
        Rule(); Entry(stringResource(R.string.own_writing), stringResource(R.string.own_writing_detail), action = writing)
        var hints by remember { mutableStateOf(Grammar.live(context)) }
        Rule(); Toggle(stringResource(R.string.grammar_hints), stringResource(R.string.grammar_detail), hints, noteLines = Int.MAX_VALUE) {
            hints = it; Grammar.live(context, it)
        }
        val autocorrect = remember(revision) { typing.autocorrect }
        Rule(); Switch(R.string.settings_autocorrect, R.string.settings_autocorrect_detail, autocorrect) { typing.autocorrect = it }
        // Shown under Autocorrect while it is on, as on iPhone (it was alone on an Experiments page, on by default).
        if (autocorrect) {
            Rule(); Switch(R.string.settings_spatial, R.string.settings_spatial_detail, remember(revision) { typing.spatial }) { typing.spatial = it }
            Rule(); SentenceCheckRow()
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

    Group(R.string.own_group_layout)
    Card {
        SecondLanguageRow()
        Rule(); layout()
        Rule(); CustomHeightRows(typing, revision)
        Rule(); Switch(R.string.number_row, R.string.number_row_detail, remember(revision) { typing.numberRow }) { typing.numberRow = it }
        Rule(); Switch(R.string.letter_symbols, R.string.letter_symbols_detail, remember(revision) { typing.letterSymbols }) { typing.letterSymbols = it }
        Rule(); Switch(R.string.local_currency, R.string.local_currency_detail, remember(revision) { typing.localCurrency }) { typing.localCurrency = it }
    }
    Group(R.string.own_side_key)
    val sides = listOf(SideKey.Comma, SideKey.Emoji, SideKey.Switch, SideKey.None)
    Choice(listOf(R.string.own_side_comma, R.string.own_side_emoji, R.string.own_side_switch, R.string.own_side_none),
        sides.indexOf(remember(revision) { look.sideKey })) { look.sideKey = sides[it] }
    Group(R.string.own_voice_key)
    val voice = remember(revision) { look.voiceKey }
    Card { VoiceKey.entries.forEachIndexed { i, one -> if (i > 0) Rule(); Pick(stringResource(one.title), one == voice) { look.voiceKey = one } } }
    Group(R.string.own_one_handed)
    val hands = listOf(Hand.Left, Hand.Both, Hand.Right)
    Choice(listOf(R.string.own_hand_left, R.string.own_hand_off, R.string.own_hand_right),
        hands.indexOf(remember(revision) { look.hand })) { look.hand = hands[it] }

    Group(R.string.own_group_bar)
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
        Switch(R.string.keyboard_tools, R.string.keyboard_tools_detail, remember(revision) { typing.keyboardTools }) { typing.keyboardTools = it }
        Rule(); Entry(stringResource(R.string.own_bar), stringResource(R.string.own_bar_detail), action = bar)
        // Off deletes every kept text at once, as its line says.
        Rule(); Switch(R.string.clipboard_history, R.string.clipboard_history_detail, remember(revision) { typing.clipboardHistory }) {
            typing.clipboardHistory = it
            if (it) ClipboardHistory.begin(context) else ClipboardHistory.deleteAll(context)
        }
        Rule(); Switch(R.string.offer_copied, R.string.offer_copied_detail, remember(revision) { typing.offerCopied }) { typing.offerCopied = it }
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

    Group(R.string.own_group_touch)
    Card {
        Switch(R.string.settings_swipe, R.string.settings_swipe_detail, remember(revision) { typing.swipe }) { typing.swipe = it }
        Rule(); Entry(stringResource(R.string.own_futo), stringResource(R.string.own_futo_detail), noteLines = Int.MAX_VALUE)
        Rule(); val delay = remember(revision) { typing.holdDelay }
        Entry(stringResource(R.string.hold_delay), stringResource(R.string.hold_delay_detail),
            value = if (delay == HoldDelay.Custom) stringResource(R.string.hold_delay_millis, typing.holdKeysMillis) else stringResource(delay.label),
            action = holds)
        Rule(); TouchRows(typing, revision)
    }

}

@Composable
internal fun AudioPage(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    Card { KeyClickRows(typing, revision) }
    if (remember(revision) { KeyClick.audible(typing.clickPercent) }) {
    Group(R.string.own_sounds)
    Choice(listOf(R.string.own_sound_soft, R.string.own_sound_click, R.string.own_sound_bubble, R.string.own_sound_press, R.string.own_sound_phone),
        remember(revision) { look.sounds }.ordinal) {
        look.sounds = Sounds.entries[it]
        KeyClick.preview(context, typing.clickPercent ?: KeyClick.DEFAULT)
    }
        if (look.sounds != Sounds.Phone) SoundMix(typing, look.sounds)
    }
}

@Composable
internal fun HapticsPage(typing: TypingPreferences, revision: Int) {
    Card {
        Switch(R.string.settings_haptics, R.string.settings_haptics_detail, remember(revision) { typing.haptics }) { typing.haptics = it }
        Rule(); KeyVibrationRows(typing, revision)
        Rule(); Switch(R.string.hold_click, R.string.hold_click_detail, remember(revision) { typing.holdClick }) { typing.holdClick = it }
        Rule(); Switch(R.string.slide_ticks, R.string.slide_ticks_detail, remember(revision) { typing.slideTicks }) { typing.slideTicks = it }
    }
}

/** One of several, of which one is chosen. */
@Composable
internal fun Pick(name: String, on: Boolean, choose: () -> Unit) =
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = choose).heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(name, lines = 2, mod = Modifier.weight(1f).padding(vertical = 10.dp))
        if (on) Image(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(colorResource(R.color.accent)))
    }

/** What the rows below it are about. */
@Composable
private fun Group(title: Int) = Label(stringResource(title), size = 14, muted = true, lines = 2,
    mod = Modifier.padding(start = 16.dp, top = 8.dp).semantics { heading() })

@Composable
private fun Switch(title: Int, detail: Int, on: Boolean, change: (Boolean) -> Unit) =
    Toggle(stringResource(title), stringResource(detail), on, noteLines = Int.MAX_VALUE, change = change)

/** Adaptive touch: off, the keys read the drawn centres and learn nothing; what was learned stays on the phone until it is reset
 * here or by Delete what Hex learned in Labs. */
@Composable
private fun TouchRows(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val on = remember(revision) { typing.adaptiveTouch }
    val stored = remember(revision) { AdaptiveTouchStore.stored(context) }
    var resetting by remember { mutableStateOf(false) }
    Switch(R.string.adaptive_touch, R.string.adaptive_touch_detail, on) { typing.adaptiveTouch = it }
    if (on) {
        // How far it has learned: labelled taps on one key plane, and whether any reads your own centres.
        val (taps, active) = remember(revision) { AdaptiveTouchStore.get(context).let { it.taps to it.anyActive } }
        Label(if (active) stringResource(R.string.adaptive_touch_active) else stringResource(R.string.adaptive_touch_learning,
            minOf(taps, AdaptiveTouchModel.ACTIVE_TAPS), AdaptiveTouchModel.ACTIVE_TAPS),
            muted = true, size = 13, mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
    }
    if (!on && !stored) return
    Rule()
    if (resetting) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(stringResource(R.string.adaptive_touch_reset_confirm), size = 14, lines = 2, mod = Modifier.weight(1f))
        Action(stringResource(R.string.learn_fixes_cancel)) { resetting = false }
        Action(stringResource(R.string.adaptive_touch_reset_action)) { AdaptiveTouchStore.clear(context); resetting = false }
    } else Entry(stringResource(R.string.adaptive_touch_reset), action = { resetting = true })
}

@Composable
private fun SoundMix(typing: TypingPreferences, family: Sounds) {
    val context = LocalContext.current
    val saved = remember { KeySounds.pref(context) }
    var reset by remember { mutableIntStateOf(0) }
    @Composable fun slider(title: Int, name: String, limits: IntRange, initial: Int, kind: Pressed = Pressed.Letter) {
        var current by remember(reset, name) { mutableIntStateOf(saved.getInt(name, initial)) }
        Percent(title, current, limits, { current = it }) {
            saved.edit().putInt(name, current).apply()
            if (KeyLook(context).sounds == family)
                KeyClick.play(context, android.media.AudioManager.FX_KEYPRESS_STANDARD, typing.clickPercent ?: KeyClick.DEFAULT, kind, true)
        }
    }
    Card {
        slider(R.string.own_pitch, "pitch", 65..150, 100)
        Rule(); slider(R.string.own_variation, "variation", 0..15, 3)
    }
    Group(R.string.own_mix)
    Card {
        val titles = listOf(R.string.own_mix_letter, R.string.own_mix_space, R.string.own_mix_delete,
            R.string.own_mix_enter, R.string.own_mix_word, R.string.own_mix_button)
        Pressed.entries.forEachIndexed { at, kind ->
            if (at > 0) Rule()
            slider(titles[at], kind.file, 0..100, 100, kind)
        }
        Rule()
        ly.anoma.hex.Action(stringResource(R.string.own_mix_restore)) { saved.edit().clear().apply(); reset++ }
    }
}
