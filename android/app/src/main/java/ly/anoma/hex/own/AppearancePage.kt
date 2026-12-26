package ly.anoma.hex.own

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.Card
import ly.anoma.hex.CustomHeightRows
import ly.anoma.hex.Entry
import ly.anoma.hex.KeyClickRows
import ly.anoma.hex.KeyVibrationRows
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.label
import ly.anoma.hex.typing.TypingPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Settings › Appearance: how the keyboard looks, sounds and feels, under a picture of it that follows every change.
 * [practice] is Hex's field to try the keyboard in, [theme] and [bar] open the pages of those names. */
@Composable
internal fun AppearancePage(typing: TypingPreferences, revision: Int, theme: () -> Unit, bar: () -> Unit, practice: @Composable () -> Unit) {
    val activity = LocalContext.current as? Activity ?: return
    val look = remember { KeyLook(activity) }
    // The picture follows the slider while it moves; what it chose is saved when it is let go.
    var letters by remember(revision) { mutableIntStateOf(look.letters) }
    val borders = remember(revision) { look.borders }
    val round = remember(revision) { look.round }
    val font = remember(revision) { look.font }
    var corners by remember(revision) { mutableIntStateOf(look.corners) }
    val solid = remember(revision) { look.solid }
    val spaceName = remember(revision) { look.spaceName }
    val sideKey = remember(revision) { look.sideKey }
    val delay = remember(revision) { typing.holdDelay }
    val hand = remember(revision) { look.hand }
    val numberRow = remember(revision) { typing.numberRow }
    val symbols = remember(revision) { typing.letterSymbols }
    val popups = remember(revision) { typing.popups }

    val ground = remember(revision) { look.ground }
    var veil by remember(revision) { mutableIntStateOf(look.veil) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) scope.launch { if (withContext(Dispatchers.IO) { Backdrop.keep(activity, picked) }) look.photo() }
    }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    key(solid) { KeyPicture(look, ground, veil, borders, round, font, letters, corners, sideKey, numberRow, hand) }
    practice()
    val pictures = remember(revision) { look.pictures && Pictures.allowed(activity) }
    val askPictures = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) look.pictures = true }
    val chosen = Themes.chosen(activity)
    Choice(listOf(R.string.own_look_gboard, R.string.app_name), when {
        look.isHex && chosen == Themes.HEX -> 1
        look.isGboard && popups && chosen == GoogleThemes.PHONE -> 0
        else -> -1
    }) {
        if (it == 1) look.hex() else { look.gboard(); typing.popups = true }
        Themes.choose(activity, id = if (it == 1) Themes.HEX else GoogleThemes.PHONE)
    }
    Card {
        Entry(stringResource(R.string.own_theme), value = Themes.name(activity) + "  ›", action = theme)
        Rule(); Entry(stringResource(R.string.own_bar), action = bar)
        Rule(); Toggle(stringResource(R.string.own_pictures), null, pictures) {
            if (it && !Pictures.allowed(activity)) askPictures.launch(Pictures.PERMISSION) else look.pictures = it
        }
    }
    Card {
        Toggle(stringResource(R.string.own_borders), null, borders) { look.borders = it }
        if (borders) { Rule(); Percent(R.string.own_corners, corners, KeyLook.SHARES, { corners = it }) { look.corners = corners } }
        Rule(); Toggle(stringResource(R.string.own_round), null, round) { look.round = it }
        Rule(); Toggle(stringResource(R.string.own_solid), null, solid) { look.solid = it }
    }
    Label(stringResource(R.string.own_font), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
    FontChoice(font) { look.font = it }
    Card {
        Percent(R.string.own_letter_size, letters, KeyLook.SIZES, { letters = it }) { look.letters = letters }
    }
    Label(stringResource(R.string.own_background), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
    Choice(listOf(R.string.own_background_plain, R.string.own_background_gradient, R.string.own_background_photo), ground.ordinal) {
        if (it != Ground.Photo.ordinal) look.ground = Ground.entries[it]
        else if (Backdrop.photo(activity) == null) pick() else look.ground = Ground.Photo
    }
    if (ground == Ground.Photo) Card {
        Entry(stringResource(R.string.own_background_another), action = pick)
        Rule(); Percent(R.string.own_background_fade, veil, KeyLook.VEILS, { veil = it }) { look.veil = veil }
    }
    Card {
        Toggle(stringResource(R.string.number_row), null, numberRow) { typing.numberRow = it }
        Rule(); Toggle(stringResource(R.string.letter_symbols), null, symbols) { typing.letterSymbols = it }
        Rule(); Toggle(stringResource(R.string.own_space_name), null, spaceName) { look.spaceName = it }
        Rule(); CustomHeightRows(typing, revision)
    }
    Label(stringResource(R.string.own_side_key), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
    val sides = listOf(SideKey.Comma, SideKey.Emoji, SideKey.Switch, SideKey.None)
    Choice(listOf(R.string.own_side_comma, R.string.own_side_emoji, R.string.own_side_switch, R.string.own_side_none), sides.indexOf(sideKey)) { look.sideKey = sides[it] }
    Label(stringResource(R.string.own_one_handed), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
    val hands = listOf(Hand.Left, Hand.Both, Hand.Right)
    Choice(listOf(R.string.own_hand_left, R.string.own_hand_off, R.string.own_hand_right), hands.indexOf(hand)) { look.hand = hands[it] }
    Card {
        Toggle(stringResource(R.string.settings_popups), null, popups) { typing.popups = it }
        Rule(); KeyClickRows(typing, revision)
        Rule(); KeyVibrationRows(typing, revision)
    }
    Label(stringResource(R.string.hold_delay), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
    // One's own number of milliseconds stays in Labs; with it none of these is marked.
    val delays = HoldDelay.entries - HoldDelay.Custom
    Choice(delays.map { it.label }, delays.indexOf(delay)) { typing.holdDelay = delays[it] }
}

/** The fonts, each written in itself, in a row to scroll through. */
@Composable
private fun FontChoice(chosen: KeyFont, choose: (KeyFont) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.sheet))
        .horizontalScroll(rememberScrollState()).selectableGroup().padding(4.dp)) {
        for (font in KeyFont.entries) {
            val on = font == chosen
            Box(Modifier.height(44.dp).clip(RoundedCornerShape(10.dp))
                .background(if (on) colorResource(R.color.accent) else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { choose(font) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                Text(font.title ?: stringResource(R.string.own_phone_font), fontSize = 16.sp, maxLines = 1,
                    fontFamily = remember(font) { font.family }, color = colorResource(if (on) R.color.accent_ink else R.color.ink))
            }
        }
    }
}

/** One of a few, side by side. */
@Composable
internal fun Choice(names: List<Int>, chosen: Int, choose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().background(colorResource(R.color.sheet), RoundedCornerShape(14.dp)).padding(4.dp)) {
        names.forEachIndexed { at, name ->
            val on = at == chosen
            Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp))
                .background(if (on) colorResource(R.color.accent) else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { choose(at) }, contentAlignment = Alignment.Center) {
                Label(stringResource(name), size = 15, weight = FontWeight.Medium, inverted = on)
            }
        }
    }
}

@Composable
private fun Percent(title: Int, percent: Int, range: IntRange, change: (Int) -> Unit, done: () -> Unit) {
    val name = stringResource(title)
    val ink = colorResource(R.color.ink)
    val track = colorResource(R.color.modifier)
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row {
            Label(name, weight = FontWeight.Medium, mod = Modifier.weight(1f))
            Label(stringResource(R.string.key_click_volume_percent, percent), size = 15, muted = true, mod = Modifier.widthIn(min = 44.dp))
        }
        Slider(value = percent.toFloat(), onValueChange = { change((it / STEP).roundToInt() * STEP) }, onValueChangeFinished = done,
            valueRange = range.first.toFloat()..range.last.toFloat(),
            colors = SliderDefaults.colors(thumbColor = ink, activeTrackColor = ink, inactiveTrackColor = track),
            modifier = Modifier.semantics { contentDescription = name })
    }
}

private const val STEP = 5
