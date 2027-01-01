package ly.anoma.hex.own

import androidx.compose.foundation.clickable

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asComposePath
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import kotlinx.coroutines.delay
import ly.anoma.hex.Action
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.revealMatch
import ly.anoma.hex.typing.TypingPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal enum class LookPart(val title: Int) {
    Start(R.string.own_appearance), Keys(R.string.own_key_style), Letters(R.string.own_lettering),
    Background(R.string.own_background), Buddies(R.string.typing_buddies), Phone(R.string.phone_style)
}

internal data class KeySample(
    val ground: Ground, val veil: Int, val borders: Boolean, val round: Boolean, val font: KeyFont,
    val letters: Int, val corners: Int, val depth: Depth, val icons: Icons, val silhouette: Silhouette,
    val spaceName: Boolean, val detail: Int, val intensity: Int, val gradient: Int, val hints: Boolean, val honeycomb: Boolean, val weight: Int = KeyLook.REGULAR,
    val scene: BackgroundScene = BackgroundScene.Off, val sceneSpeed: Int = 100, val sceneStrength: Int = 75,
    val scenePaused: Boolean = false, val sceneThrough: Boolean = true, val buddy: TypingBuddy = TypingBuddy.Off,
    val phone: PhoneSample = PhoneSample(),val rails:RailSample=RailSample(),
    val buddyMicrophone:Boolean=false,val buddyTypingEffects:Boolean=true
)

/** Settings › Appearance: how the keyboard looks, under a picture of it that follows every change.
 * [practice] is Hex's field to try the keyboard in, [theme] opens that page. What the keys do is in Settings › Keyboard. */
@Composable
internal fun AppearancePage(typing: TypingPreferences, revision: Int, part: LookPart, edit: (LookPart) -> Unit, theme: () -> Unit, paint: () -> Unit, practice: @Composable () -> Unit) {
    val activity = LocalContext.current as? Activity ?: return
    val look = remember { KeyLook(activity) }
    // The picture follows the slider while it moves; what it chose is saved when it is let go.
    var letters by remember(revision) { mutableIntStateOf(look.letters) }
    val borders = remember(revision) { look.borders }
    val round = remember(revision) { look.round }
    val font = remember(revision) { look.font }
    val weight = remember(revision) { look.weight }
    var corners by remember(revision) { mutableIntStateOf(look.corners) }
    val icons = remember(revision) { look.icons }
    val silhouette = remember(revision) { look.silhouette }
    val depth = remember(revision) { look.depth }
    val spaceName = remember(revision) { look.spaceName }
    val sideKey = remember(revision) { look.sideKey }
    val voice = remember(revision) { look.voiceKey }
    val hand = remember(revision) { look.hand }
    val numberRow = remember(revision) { typing.numberRow }
    val hints = remember(revision) { typing.letterSymbols }
    var detail by remember(revision) { mutableIntStateOf(look.detail) }
    var intensity by remember(revision) { mutableIntStateOf(look.intensity) }
    var gradient by remember(revision) { mutableIntStateOf(look.gradient) }

    val ground = remember(revision) { look.ground }
    var buddy by remember(revision) { mutableStateOf(look.typingBuddy) }
    var buddyMicrophone by remember(revision){mutableStateOf(look.buddyMicrophone)}
    var buddyTypingEffects by remember(revision){mutableStateOf(look.buddyTypingEffects)}
    var scene by remember(revision){mutableStateOf(look.backgroundScene)}
    var sceneSpeed by remember(revision) { mutableIntStateOf(look.sceneSpeed) }
    var sceneStrength by remember(revision) { mutableIntStateOf(look.sceneStrength) }
    var scenePaused by remember(revision){mutableStateOf(look.scenePaused)}
    var sceneThrough by remember(revision){mutableStateOf(look.sceneThroughKeys)}
    var veil by remember(revision) { mutableIntStateOf(look.veil) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) scope.launch { if (withContext(Dispatchers.IO) { Backdrop.keep(activity, picked) }) look.photo() }
    }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    val phone = remember(revision) { PhoneSample.from(look) }
    val phoneControls = remember(revision) { PhoneControlAvailability.from(look) }
    val rails=remember(revision){RailSample.from(activity,typing,look)}
    val now = KeySample(ground, veil, borders, round, font, letters, corners, depth, icons, silhouette,
        spaceName, detail, intensity, gradient, hints, look.honeycomb, weight, scene, sceneSpeed, sceneStrength, scenePaused, sceneThrough, buddy, phone,rails,buddyMicrophone,buddyTypingEffects)
    val before = remember { now }
    var comparing by remember { mutableStateOf(false) }
    var railState by remember(part){mutableStateOf(if(part==LookPart.Buddies)RailState.Suggestions else RailState.Tools)}
    LaunchedEffect(rails.editing.isEmpty()) {
        if (rails.editing.isEmpty() && railState == RailState.Selecting) railState = RailState.Tools
    }
    var replay by remember { mutableIntStateOf(0) }
    var pressed by remember { mutableStateOf<Char?>(null) }
    LaunchedEffect(part) {
        // Opening the companion habitat with an existing selection should show
        // the same coordinated demonstration as tapping its card. Never force
        // motion when Android has asked that this artwork stay still.
        if(part==LookPart.Buddies&&buddy!=TypingBuddy.Off&&SceneMotionSetting.enabled(activity))replay++
    }
    LaunchedEffect(replay) {
        val language = typing.pinnedLayout ?: ly.anoma.hex.speech.SpeechPreferences(activity).spoken.layout ?: ly.anoma.hex.speech.Spoken.English
        val companion=buddy!=TypingBuddy.Off
        val sampleWord=if(companion){
            val page=ly.anoma.hex.keyboard.KeyboardPage(language,false,false,false,false,ly.anoma.hex.keyboard.EnterKey.from(null),
                numberRow=numberRow,swiftKey=typing.swiftKeyLayout,
                currency=if(typing.localCurrency)ly.anoma.hex.keyboard.LocalCurrency.local()else null,
                compactGerman=typing.compactGerman,hungarianQwerty=typing.hungarianQwerty)
            BuddyPreviewSample.keys(language,page.lines)
        }else when(language.code){
            "ru" -> "привет"
            "ar" -> "مرحبا"
            "ko" -> "ㅇㅏㄴㄴㅕㅇ"
            else -> "hello"
        }
        val sequence=if(companion)sampleWord+" \b" else sampleWord
        // The gallery and the actual keyboard sample greet together, then perform their
        // real animations. Do not have a second independent replay that misses the preview.
        pressed=null
        try {
            if(replay>0&&companion&&SceneMotionSetting.enabled(activity))delay(BuddyHabitat.FIRST_TOUCH_MS)
            if (replay > 0) for (c in sequence) {
                pressed = c
                // A normal held Delete demonstrates the character's separate
                // acting pose. A configured editing ruler keeps its own behavior.
                delay(if(companion&&c=='\b'&&!typing.slideDelete)BuddyHabitat.PREVIEW_DELETE_HOLD_MS else 145L)
                pressed = null; delay(60)
            }
        } finally {pressed=null}
    }
    // Reserve room for the controls even with a large system font or a keyboard in front.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tight = maxHeight < 320.dp
        val width = minOf(maxWidth, maxHeight * (if (numberRow) .46f else .53f))
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!tight) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(colorResource(R.color.sheet)).padding(top = 12.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(width).padding(horizontal = 8.dp)) {
                    KeyPicture(look, if (comparing) before else now, sideKey, voice, numberRow, hand,
                        typing, pressed, replay, edit, showCompanionRail = part == LookPart.Buddies, railState=railState)
                }
                Row(Modifier.fillMaxWidth().selectableGroup(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceEvenly){
                    RailState.entries.forEach{state->Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                        val available = state != RailState.Selecting || rails.editing.isNotEmpty()
                        Label(stringResource(state.title),size=12,weight=if(railState==state)FontWeight.SemiBold else FontWeight.Normal,muted=railState!=state,
                            mod=Modifier.heightIn(min=48.dp).alpha(if(available)1f else .45f).selectable(selected=railState==state,enabled=available,role=Role.RadioButton,onClick={railState=state}).padding(6.dp))
                    }}
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    Box(Modifier.weight(.36f), contentAlignment = Alignment.Center) {
                        Action(stringResource(R.string.own_replay)) { replay++ }
                    }
                    val compare = stringResource(R.string.own_compare)
                    Box(Modifier.weight(.64f).heightIn(min = 48.dp).pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            comparing = true
                            try { tryAwaitRelease() } finally { comparing = false }
                        })
                    }.semantics {
                        role = Role.Button
                        onClick(compare) { comparing = !comparing; true }
                    }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                        Label(compare, size = if (LocalDensity.current.fontScale > 1.25f) 13 else 15, weight = FontWeight.Medium, muted = comparing)
                    }
                }
                }
                Spacer(Modifier.height(12.dp))
            }
            key(part) {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (part) {
                        LookPart.Start -> {
                            Card { Entry(stringResource(R.string.own_theme),
                                note=if(phone.palette!=PhonePalette.Off)stringResource(R.string.phone_palette_overrides_theme)else null,
                                value = Themes.name(activity) + "  ›", action = theme) }
                            for (item in LookPart.entries.drop(1)) {
                                Card {
                                    val value = when (item) {
                                        LookPart.Keys -> {
                                            val savedStyle=if (borders) stringResource(silhouette.title) else stringResource(R.string.own_bare)
                                            if(phone.uniform)stringResource(R.string.phone_uniform_saved_style,savedStyle)else savedStyle
                                        }
                                        LookPart.Letters -> font.title ?: stringResource(R.string.own_phone_font)
                                        LookPart.Background -> stringResource(listOf(R.string.own_background_plain,
                                            R.string.own_background_gradient, R.string.own_background_photo)[ground.ordinal]) +
                                            if (scene == BackgroundScene.Off) "" else " · " + stringResource(scene.title)
                                        LookPart.Buddies -> stringResource(buddy.title)
                                        LookPart.Phone -> stringResource(phone.palette.title)
                                        else -> ""
                                    }
                                    Entry(stringResource(item.title), value = if (value.isEmpty()) "›" else "$value  ›", action = { edit(item) })
                                }
                            }
                            if (!tight) Label(stringResource(R.string.own_studio_hint), size = 14, muted = true, mod = Modifier.padding(horizontal = 10.dp))
                            practice()
                        }
                        LookPart.Keys -> {
                            Card {
                                Entry(stringResource(R.string.key_color_link), stringResource(R.string.key_color_help), action = paint)
                            }
                            if(phone.uniform) Card {
                                Entry(stringResource(R.string.phone_uniform_caps),stringResource(R.string.phone_uniform_saved_note),
                                    value=stringResource(R.string.choice_on)+"  ›",action={edit(LookPart.Phone)})
                            }
                            KeyControls(look, phoneControls, borders, silhouette, round, corners, depth, detail, intensity,
                            { corners = it }, { detail = it }, { intensity = it },
                            { look.corners = corners }, { look.detail = detail }, { look.intensity = intensity })
                        }
                        LookPart.Letters -> {
                Label(stringResource(R.string.own_icons), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
                if(phone.uniform&&phoneControls.baseIcons)Label(stringResource(R.string.phone_uniform_icons_legacy),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
                else if(phone.icons&&!phone.uniform)Label(stringResource(R.string.phone_icons_base_note),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
                ly.anoma.hex.Available(phoneControls.baseIcons,stringResource(R.string.phone_uniform_icons_locked)) {
                    Choice(listOf(R.string.own_icons_google, R.string.app_name, R.string.own_icons_opencode), icons.ordinal) { look.icons = Icons.entries[it] }
                }
                Card { Entry(stringResource(R.string.phone_icons), stringResource(R.string.phone_icons_note),
                    value = stringResource(if(phone.icons) R.string.choice_on else R.string.choice_off), action = { edit(LookPart.Phone) }) }
                ly.anoma.hex.Fold(R.string.own_font, font.title ?: stringResource(R.string.own_phone_font)) {
                val pick = { it: KeyFont -> SmartFont.forget(activity); look.font = it }
                SettingTitle(R.string.own_font, font, KeyFont.Google, pick)
                Label(stringResource(R.string.smart_about), size = 14, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 8.dp))
                SmartFont.earlier(activity)?.takeIf { font.smart == null }?.let { one ->
                    Label(stringResource(R.string.smart_earlier, KeyFont.entries.first { it.smart == one }.title!!), size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 8.dp))
                }
                FontChoice(font, pick)
                font.smart?.let { SmartTry(it) }
                }
                SettingTitle(R.string.own_font_weight, weight, KeyLook.REGULAR) { look.weight = it }
                WeightChoice(font, font.nearest(weight)) { look.weight = it }
                Label(stringResource(if (weight != font.nearest(weight)) R.string.own_weight_missing else R.string.own_weight_note, font.title ?: stringResource(R.string.own_phone_font)),
                    size = 13, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 8.dp))
                Card {
                    Percent(R.string.own_letter_size, letters, KeyLook.SIZES, { letters = it }) { look.letters = letters }
                }
                Card {
                    ly.anoma.hex.Available(!look.honeycomb,stringResource(R.string.need_standard_keys)) {
                    Toggle(stringResource(R.string.own_space_name), "Show the typing language on the space bar.", spaceName, default = true) { look.spaceName = it }
                    }
                }
                        }
                        LookPart.Phone -> { PhoneSettings(look,phone); practice() }
                        LookPart.Buddies -> {
                            BuddyGallery(buddy,replay,tight,{replay++}) {
                                buddy=it;look.typingBuddy=it;replay=if(it==TypingBuddy.Off)0 else replay+1
                            }
                            ly.anoma.hex.Available(buddy!=TypingBuddy.Off,stringResource(R.string.buddy_choose_first)){Card{
                                Toggle(stringResource(R.string.buddy_microphone),stringResource(R.string.buddy_microphone_help),buddyMicrophone){
                                    buddyMicrophone=it;look.buddyMicrophone=it
                                }
                                Rule()
                                Toggle(stringResource(R.string.buddy_typing_effects),stringResource(R.string.buddy_typing_effects_help),buddyTypingEffects,default=true){
                                    buddyTypingEffects=it;look.buddyTypingEffects=it
                                }
                            }}
                            practice()
                        }
                        LookPart.Background -> {
                Label(stringResource(R.string.own_background), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
                Choice(listOf(R.string.own_background_plain, R.string.own_background_gradient, R.string.own_background_photo), ground.ordinal) {
                    if (it != Ground.Photo.ordinal) look.ground = Ground.entries[it]
                    else if (Backdrop.photo(activity) == null) pick() else look.photo()
                }
                ly.anoma.hex.Available(ground == Ground.Photo,"Choose Photo to change the picture or its opacity.") { Card {
                    Entry(stringResource(R.string.own_background_another), action = pick)
                    Rule(); Percent(R.string.own_background_fade, veil, KeyLook.VEILS, { veil = it }, default = 45) { look.veil = veil }
                } }
                ly.anoma.hex.Available(ground == Ground.Gradient,"Choose Gradient to adjust its strength.") { Card {
                    Percent(R.string.own_gradient_amount, gradient, 0..65, { gradient = it }, default = 32) { look.gradient = gradient }
                } }
                SceneGallery(scene,scenePaused,sceneSpeed,sceneStrength){scene=it;look.backgroundScene=it}
                if (scene != BackgroundScene.Off) Card {
                    Percent(R.string.scene_strength, sceneStrength, 0..100, { sceneStrength = it }, default = 75) { look.sceneStrength = sceneStrength }
                    Rule(); ly.anoma.hex.Available(sceneStrength>0&& !scenePaused,stringResource(if(sceneStrength==0)R.string.scene_strength_required else R.string.scene_resume_required)) {
                        Percent(R.string.scene_speed, sceneSpeed, 25..200, { sceneSpeed = it }, default = 100) { look.sceneSpeed = sceneSpeed }
                    }
                    Rule(); ly.anoma.hex.Available(sceneStrength>0,stringResource(R.string.scene_strength_required)) {
                        Toggle(stringResource(R.string.scene_paused), stringResource(R.string.scene_paused_help), scenePaused, default = false) {scenePaused=it;look.scenePaused=it}
                        Rule(); Toggle(stringResource(R.string.scene_through_keys), stringResource(R.string.scene_through_help), sceneThrough, default = true) {sceneThrough=it;look.sceneThroughKeys=it}
                    }
                }

                        }

                    }
                }
            }
        }
    }
}

@Composable
private fun KeyControls(look: KeyLook, phone:PhoneControlAvailability, borders: Boolean, silhouette: Silhouette, round: Boolean, corners: Int,
                        depth: Depth, detail: Int, intensity: Int, setCorners: (Int) -> Unit, setDetail: (Int) -> Unit,
                        setIntensity: (Int) -> Unit, saveCorners: () -> Unit, saveDetail: () -> Unit,
                        saveIntensity: () -> Unit) {
    ly.anoma.hex.Available(!look.honeycomb,stringResource(R.string.need_standard_keys)) {
        ly.anoma.hex.Available(phone.capStyle,stringResource(R.string.phone_uniform_shape_locked)) {
            ly.anoma.hex.Needs(borders,R.string.own_borders) {
                SettingTitle(R.string.own_shape, silhouette, Silhouette.Classic) { look.silhouette = it }
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (row in Silhouette.entries.chunked(if (LocalDensity.current.fontScale > 1.15f) 2 else 4)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (cut in row) {
                            val on = cut == silhouette
                            val tint = colorResource(if (on) R.color.accent_ink else R.color.ink)
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(colorResource(if (on) R.color.accent else R.color.sheet))
                                .selectable(on, enabled = ly.anoma.hex.LocalAvailable.current, role = Role.RadioButton) { look.silhouette = cut }.padding(vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Canvas(Modifier.size(24.dp, 28.dp)) {
                                    val path = android.graphics.Path()
                                    cut.trace(path, 0f, 0f, size.width, size.height)
                                    drawPath(path.asComposePath(), tint)
                                }
                                Label(stringResource(cut.title), size = 13, inverted = on)
                                if (cut == Silhouette.Classic) Label(stringResource(R.string.choice_default), size = 12, inverted = on, muted = !on)
                            }
                        }
                    }
                }
            }
        }
        Card {
            ly.anoma.hex.Available(phone.capStyle, stringResource(R.string.phone_uniform_borders_locked)) {
                Toggle(stringResource(R.string.own_borders), "Draw a separate face behind each key.", borders, default = true) { look.borders = it }
            }
            // Standard caps have fixed corners, but the live editing keypad still reads this saved setting.
            val cornerReason=if(phone.uniform)stringResource(R.string.phone_uniform_corners_unavailable)else "Turn on key borders and choose Classic to change corners."
            ly.anoma.hex.Available(borders && silhouette == Silhouette.Classic,cornerReason) {
                Rule()
                if(phone.uniform)Label(stringResource(R.string.phone_uniform_corners_editing),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=16.dp,vertical=8.dp))
                Percent(R.string.own_corners, corners, KeyLook.SHARES, setCorners, default = KeyLook.CORNERS, done = saveCorners)
            }
            Rule()
            ly.anoma.hex.Available(phone.actionRounding, stringResource(R.string.phone_uniform_round_locked)) {
                val roundNote = if (phone.uniform && phone.actionRounding) stringResource(R.string.phone_uniform_round_legacy)
                else "Use rounded action keys even when letter keys have a different shape."
                Toggle(stringResource(R.string.own_round), roundNote, round, default = true) { look.round = it }
            }
            if (borders && silhouette != Silhouette.Classic) {
                Rule()
                val name = when (silhouette) {
                    Silhouette.Capsule -> R.string.own_shape_curve
                    Silhouette.Bevel -> R.string.own_shape_cut
                    Silhouette.Pixel -> R.string.own_shape_pixel_step
                    Silhouette.Slash -> R.string.own_shape_slant
                    Silhouette.Leaf -> R.string.own_shape_leaf_tip
                    Silhouette.Shield -> R.string.own_shape_shield_tip
                    Silhouette.Hexagon -> R.string.own_shape_hex_side
                    else -> R.string.own_style_size
                }
                ly.anoma.hex.Available(phone.capStyle,stringResource(R.string.phone_uniform_shape_locked)) {
                    key(silhouette) {
                        Percent(name, detail, KeyLook.SHARES, setDetail, default = if (silhouette == Silhouette.Capsule) 100 else 50, done = saveDetail)
                    }
                }
            }
        }
    }
    ly.anoma.hex.Available(phone.capStyle,stringResource(R.string.phone_uniform_depth_locked)) {
        ly.anoma.hex.Fold(R.string.own_depth, stringResource(depth.title)) {
            ly.anoma.hex.Needs(borders,R.string.own_borders) {
                Choice(Depth.entries.map { it.title }, depth.ordinal) { look.depth = Depth.entries[it] }
                val finish = when (depth) {
                    Depth.Flat -> R.string.own_key_tint
                    Depth.Shadow -> R.string.own_shade_size
                    Depth.Edge -> R.string.own_edge_size
                    Depth.Outline -> R.string.own_line_size
                    else -> R.string.key_strength
                }
                key(depth) { Card { Percent(finish, intensity, KeyLook.SHARES, setIntensity, default = if (depth == Depth.Flat) 0 else 50, done = saveIntensity) } }
            }
        }
    }
}

@Composable
private fun FontChoice(chosen: KeyFont, choose: (KeyFont) -> Unit) {
    val cols = if (LocalDensity.current.fontScale > 1.35f) 1 else 2
    val resources = LocalContext.current.resources
    Card {
        for (row in KeyFont.entries.chunked(cols)) Row(Modifier.fillMaxWidth().padding(3.dp)) {
            for (font in row) {
                val on = font == chosen
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) colorResource(R.color.accent) else Color.Transparent)
                    .selectable(on, enabled = ly.anoma.hex.LocalAvailable.current, role = Role.RadioButton) { choose(font) }.padding(6.dp), contentAlignment = Alignment.Center) {
                    val name = font.title ?: stringResource(R.string.own_phone_font)
                    Text(if (font == KeyFont.Google) stringResource(R.string.choice_usual, name) else if (font.smart != null) "$name ✦" else name, modifier = Modifier.revealMatch(name), fontSize = 16.sp,
                        fontFamily = remember(font) { font.family(resources, KeyLook.REGULAR) }, color = colorResource(if (on) R.color.accent_ink else R.color.ink))
                }
            }
            if (row.size < cols) Spacer(Modifier.weight(1f))
        }
    }
}

/** The weights [font] has, each written in itself. */
@Composable
private fun WeightChoice(font: KeyFont, chosen: Int, choose: (Int) -> Unit) {
    val resources = LocalContext.current.resources
    val cols = if (LocalDensity.current.fontScale > 1.35f) 2 else 3
    // A font without the exact weight shows the nearest one it offers.
    val on = font.choices.minByOrNull { kotlin.math.abs(it - chosen) }
    Card {
        for (row in font.choices.chunked(cols)) Row(Modifier.fillMaxWidth().padding(3.dp)) {
            for (weight in row) {
                val picked = weight == on
                val name = stringResource(WEIGHT_NAMES[weight / 100 - 1])
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (picked) colorResource(R.color.accent) else Color.Transparent)
                    .selectable(picked, enabled = ly.anoma.hex.LocalAvailable.current, role = Role.RadioButton) { choose(weight) }.padding(6.dp), contentAlignment = Alignment.Center) {
                    Text(if (weight == KeyLook.REGULAR) stringResource(R.string.choice_usual, name) else name, modifier = Modifier.revealMatch(name), fontSize = 16.sp,
                        fontFamily = remember(font, weight) { font.family(resources, weight) }, color = colorResource(if (picked) R.color.accent_ink else R.color.ink))
                }
            }
            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
private val WEIGHT_NAMES = listOf(R.string.weight_thin, R.string.weight_extra_light, R.string.weight_light, R.string.weight_regular, R.string.weight_medium,
    R.string.weight_semibold, R.string.weight_bold, R.string.weight_extra_bold, R.string.weight_black)

@Composable
internal fun Choice(names: List<Int>, chosen: Int, default: Int? = 0, showReset: Boolean = true, choose: (Int) -> Unit) {
    val scale = LocalDensity.current.fontScale
    val labels = names.map { stringResource(it) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    BoxWithConstraints(Modifier.weight(1f)) {
        val widest = (labels.maxOfOrNull { it.length } ?: 0) * 8f + 24f
        val cols = (maxWidth.value / (widest * scale)).toInt().coerceIn(1, if (names.size == 4) 2 else 3)
        Column(Modifier.fillMaxWidth().selectableGroup().background(colorResource(R.color.sheet), RoundedCornerShape(14.dp)).padding(4.dp)) {
            for (indexes in names.indices.chunked(cols)) Row(Modifier.fillMaxWidth()) {
                for (at in indexes) {
                    val on = at == chosen
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (on) colorResource(R.color.accent) else Color.Transparent)
                        .selectable(on, enabled = ly.anoma.hex.LocalAvailable.current, role = Role.RadioButton) { choose(at) }.padding(6.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Label(labels[at], size = 15, weight = FontWeight.Medium, inverted = on)
                            if (at == default) Label(stringResource(R.string.choice_default), size = 12, muted = !on, inverted = on)
                        }
                    }
                }
            }
        }
    }
    if (showReset && default != null) ResetValue(labels[default], chosen, default, choose)
    }
}

/** A slider with its value beside its name, usually in percent. [change] hears of every step and [done] of the last. */
@Composable
internal fun Percent(title: Int, percent: Int, range: IntRange, change: (Int) -> Unit, unit: Int = R.string.key_click_volume_percent, default: Int = 100, preview: (() -> Unit)? = null, done: () -> Unit) {
    val name = stringResource(title)
    val ink = colorResource(R.color.ink)
    val track = colorResource(R.color.modifier)
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
        Row(Modifier.then(if (preview != null && ly.anoma.hex.LocalAvailable.current) Modifier.clickable(role = Role.Button,onClick = preview) else Modifier).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(name, weight = FontWeight.Medium)
                Label(stringResource(R.string.choice_factory, stringResource(unit, default)), muted = true, size = 13)
            }
            Label(stringResource(unit, percent), size = 15, weight = FontWeight.Medium)
            ResetValue(name, percent, default) { change(it); done() }
        }
        if (effect(title) != 0) Label(stringResource(effect(title)), size = 13, muted = true)
        val step = if (range.last - range.first < 20 || default % STEP != 0 ||
            range.first % STEP != 0 || range.last % STEP != 0) 1 else STEP
        Slider(enabled = ly.anoma.hex.LocalAvailable.current, value = percent.toFloat(),
            onValueChange = { change(((it / step).roundToInt() * step).coerceIn(range)) }, onValueChangeFinished = done,
            valueRange = range.first.toFloat()..range.last.toFloat(),
            colors = SliderDefaults.colors(thumbColor = ink, activeTrackColor = ink, inactiveTrackColor = track),
            modifier = Modifier.semantics { contentDescription = name })
    }
}

private const val STEP = 5
