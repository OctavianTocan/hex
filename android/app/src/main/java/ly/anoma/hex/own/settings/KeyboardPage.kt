package ly.anoma.hex.own

import ly.anoma.hex.phoneVibrator
import ly.anoma.hex.effectSupport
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

/** Settings › Keyboard: the keys themselves, their languages, layout and size. What typing on them does has pages of its own
 * (TypingPages.kt). How it looks is in Appearance, and Hex's own trials, which are off until somebody wants them, stay in Labs.
 * [layout] is Hex's rows for the layout and the height. */
@Composable
internal fun KeyboardPage(typing: TypingPreferences, revision: Int, layout: @Composable () -> Unit,
                          height: @Composable () -> Unit, arrangement: () -> Unit) {
    ly.anoma.hex.SettingsSection(stringResource(R.string.own_group_layout))
    layout()
    Card { SecondLanguageRow(revision) }
    ly.anoma.hex.SettingsSection(stringResource(R.string.settings_keyboard_size_group))
    height()
    ly.anoma.hex.SettingsSection(stringResource(R.string.settings_group_key_content))
    Card {
        Switch(R.string.number_row, R.string.number_row_detail, remember(revision) { typing.numberRow }) { typing.numberRow = it }
        Rule(); Entry(stringResource(R.string.settings_keyboard_arrangement), stringResource(R.string.settings_keyboard_arrangement_note), action = arrangement)
    }
}

@Composable
internal fun KeyArrangementPage(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val look = remember { KeyLook(context) }
    val profile = remember(revision) { ThumbProfiles(context).active }
    ly.anoma.hex.SettingsSection(stringResource(R.string.settings_key_arrangement_group))
    Card {
        HoneyOption(look, profile)
        Rule(); Toggle(stringResource(R.string.split_unfolded), stringResource(R.string.split_unfolded_detail),
            typing.splitUnfolded, noteLines = Int.MAX_VALUE, default = false) { typing.splitUnfolded = it }
    }
    ly.anoma.hex.SettingsSection(stringResource(R.string.settings_group_key_content))
    Card {
        Available(!look.honeycomb, stringResource(R.string.need_standard_keys)) {
            Switch(R.string.letter_symbols, R.string.letter_symbols_detail, remember(revision) { typing.letterSymbols }) { typing.letterSymbols = it }
        }
        Rule(); Switch(R.string.local_currency, R.string.local_currency_detail, remember(revision) { typing.localCurrency }) { typing.localCurrency = it }
    }
    ly.anoma.hex.SettingsSection(stringResource(R.string.own_side_key))
    Available(!look.honeycomb, stringResource(R.string.need_standard_keys)) {
        Label(stringResource(R.string.help_side), size = 13, muted = true)
        val sides = listOf(SideKey.Comma, SideKey.Emoji, SideKey.Switch, SideKey.None)
        Choice(listOf(R.string.own_side_comma, R.string.own_side_emoji, R.string.own_side_switch, R.string.own_side_none),
            sides.indexOf(remember(revision) { look.sideKey })) { look.sideKey = sides[it] }
        SettingTitle(R.string.own_voice_key, remember(revision) { look.voiceKey }, VoiceKey.None) { look.voiceKey = it }
        val voice = remember(revision) { look.voiceKey }
        Label(stringResource(R.string.help_voice), size = 13, muted = true)
        Card { VoiceKey.entries.forEachIndexed { i, one -> if (i > 0) Rule(); Pick(stringResource(one.title), one == voice, one == VoiceKey.None) { look.voiceKey = one } } }
    }
    ly.anoma.hex.SettingsSection(stringResource(R.string.own_one_handed))
    Label(stringResource(R.string.help_hand), size = 13, muted = true)
    Available(HandColumn.reachable(context), stringResource(R.string.need_small_screen)) {
        val hands = listOf(Hand.Left, Hand.Both, Hand.Right)
        Choice(listOf(R.string.own_hand_left, R.string.own_hand_off, R.string.own_hand_right),
            hands.indexOf(remember(revision) { look.hand }), default = 1) { look.hand = hands[it] }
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
    val motor = LocalContext.current.phoneVibrator()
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
internal fun Switch(title: Int, detail: Int, on: Boolean, change: (Boolean) -> Unit) =
    Toggle(stringResource(title), stringResource(detail), on, noteLines = Int.MAX_VALUE,
        default = title !in setOf(R.string.settings_swear_words, R.string.number_row, R.string.delete_words), change = change)

@Composable
internal fun touchPause(typing: TypingPreferences): String? {
    val context = LocalContext.current
    val spoken = ly.anoma.hex.speech.SpeechPreferences(context).spoken
    return when {
        PrivateTyping.on(context) -> stringResource(R.string.settings_touch_private)
        !typing.autocorrect -> stringResource(R.string.need_option,stringResource(R.string.settings_autocorrect))
        !typing.spatial -> stringResource(R.string.need_option,stringResource(R.string.settings_spatial))
        ly.anoma.hex.speech.typingLayout(typing.pinnedLayout,spoken) == null ->
            stringResource(R.string.settings_touch_layout)
        else -> null
    }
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
        stringResource(R.string.settings_need_sound)) {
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
        Rule()
        if (android.os.Build.VERSION.SDK_INT >= 30) Switch(R.string.password_manager_suggestions, R.string.password_manager_suggestions_detail,
            remember(revision) { typing.passwordManagerSuggestions }) { typing.passwordManagerSuggestions = it }
        else Entry(stringResource(R.string.password_manager_suggestions), stringResource(R.string.android10_autofill_note))
    }
}
