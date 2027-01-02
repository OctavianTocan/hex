package ly.anoma.hex.own

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Fold
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.inter
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.typing.TypingPreferences
import kotlin.math.abs
import kotlin.math.sin

/** Settings › Keyboard › Key animations: how a letter pops up, how the key itself answers, and what follows a swiping finger. */
@Composable
internal fun MotionPage(typing: TypingPreferences, revision: Int, practice: @Composable () -> Unit) {
    val moves = Moves.of(LocalContext.current)
    var popups by remember(revision) { mutableStateOf(typing.popups) }
    var chosen by remember { mutableStateOf(moves.popup) }
    var speed by remember { mutableIntStateOf(moves.speed) }
    var strength by remember { mutableIntStateOf(moves.strength) }
    var size by remember { mutableIntStateOf(moves.size) }
    var stay by remember { mutableIntStateOf(moves.stay) }
    var release by remember { mutableIntStateOf(moves.pressRelease) }
    var force by remember { mutableIntStateOf(moves.pressStrength) }
    var press by remember { mutableStateOf(moves.press) }
    var width by remember { mutableIntStateOf(moves.trailWidth) }
    var length by remember { mutableIntStateOf(moves.trailLength) }
    var fade by remember { mutableIntStateOf(moves.trailFade) }
    var trail by remember { mutableStateOf(moves.trail) }
    // Counts how often the chosen one was to be shown again.
    var again by remember { mutableIntStateOf(0) }

    practice()
    Card { Toggle(stringResource(R.string.settings_popups), stringResource(R.string.settings_popups_note), popups, default = true) { popups = it; typing.popups = it } }
    Heading(R.string.press_presets)
    if (android.os.Build.VERSION.SDK_INT < 31) Label(stringResource(R.string.android10_blur_note), size = 13, muted = true, mod = Modifier.padding(horizontal = 8.dp))
    // Any control below that is moved away from a preset's value makes it the person's own.
    val preset = PressPreset.of(chosen, speed, strength, size, stay, press, force, release)
    Label(stringResource(preset?.detail ?: R.string.press_custom_note), size = 13, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 8.dp))
    if (!popups) Label(stringResource(R.string.press_popups_off), size = 13, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 8.dp))
    var played by remember { mutableIntStateOf(0) }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PressPreset.entries.chunked(3).forEachIndexed { row, three ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                three.forEachIndexed { at, one ->
                    MotionTile(one.popup, one == preset, one.speed, one.strength, one.size, one.stay, row * 3 + at, if (one == preset) played else 0,
                        Modifier.weight(1f), title = one.title, factory = one == PressPreset.Usual, face = one) {
                        moves.put(one)
                        chosen = one.popup; speed = one.speed; strength = one.strength; size = one.size; stay = one.stay
                        press = one.press; force = one.force; release = one.release
                        played++
                    }
                }
                repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (preset == null) Label(stringResource(R.string.press_custom), size = 14, weight = FontWeight.SemiBold, mod = Modifier.padding(horizontal = 8.dp))
    ly.anoma.hex.Fold(R.string.popup_options, stringResource(chosen.title)) {
    ly.anoma.hex.Needs(popups, R.string.settings_popups) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingTitle(R.string.own_motion, chosen, Motion.Rise) { chosen = it; moves.popup = it; again++ }
            Motion.entries.chunked(3).forEachIndexed { row, three ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    three.forEachIndexed { at, motion ->
                        MotionTile(motion, motion == chosen, speed, strength, size, stay, row * 3 + at, if (motion == chosen) again else 0, Modifier.weight(1f)) {
                            chosen = motion; moves.popup = motion; again++
                        }
                    }
                    repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Card {
            Percent(R.string.own_motion_speed, speed, Moves.SPEEDS, { speed = it }) { moves.speed = speed; again++ }
            Rule(); Percent(R.string.own_motion_strength, strength, Moves.STRENGTHS, { strength = it }) { moves.strength = strength; again++ }
            Rule(); Percent(R.string.own_motion_size, size, Moves.SIZES, { size = it }) { moves.size = size; again++ }
            Rule(); Percent(R.string.own_motion_stay, stay, Moves.STAYS, { stay = it }, unit = R.string.hold_delay_millis, default = 50) { moves.stay = stay; again++ }
            MotionReset("popup") {
                chosen = moves.popup; speed = moves.speed; strength = moves.strength; size = moves.size; stay = moves.stay; again++
            }
        }
    }
    }
    ly.anoma.hex.Fold(R.string.own_press, stringResource(press.title)) {
    PressExample(press, force, release)
    Label(stringResource(R.string.help_press),size = 13, muted = true)
    Choice(Press.entries.map { it.title }, press.ordinal) { press = Press.entries[it]; moves.press = press }
    ly.anoma.hex.Available(press != Press.Still, stringResource(R.string.need_press_motion)) {
    Card {
        Percent(R.string.effect_pressed, force, 25..150, { force = it }) { moves.pressStrength = force }
        Rule(); Percent(R.string.own_release, release, 60..400, { release = it }, R.string.hold_delay_millis, default = 240) { moves.pressRelease = release }
    }
    }
    }
    ly.anoma.hex.Fold(R.string.own_trail, stringResource(trail.title)) {
    ly.anoma.hex.Needs(typing.swipe, R.string.settings_swipe) {
    SwipeExample(trail, width, length, fade)
    Label(stringResource(R.string.help_swipe),size = 13, muted = true)
    Choice(Trail.entries.map { it.title }, trail.ordinal) { trail = Trail.entries[it]; moves.trail = trail }
    Card {
        Percent(R.string.own_trail_width, width, 30..200, { width = it }) { moves.trailWidth = width }
        Rule(); Percent(R.string.own_trail_length, length, 100..800, { length = it }, R.string.hold_delay_millis, default = 450) { moves.trailLength = length }
        Rule(); Percent(R.string.own_trail_fade, fade, 50..500, { fade = it }, R.string.hold_delay_millis, default = 200) { moves.trailFade = fade }
    }
    } }
}

@Composable
private fun PressExample(press: Press, force: Int, release: Int) {
    val context = LocalContext.current
    val key = remember(context) {
        android.widget.TextView(context).apply {
            text = "A"; textSize = 21f; gravity = android.view.Gravity.CENTER
        }
    }
    val normal = colorResource(R.color.key).toArgb()
    val pressed = colorResource(R.color.pressed).toArgb()
    val ink = colorResource(R.color.ink).toArgb()
    val radius = with(LocalDensity.current) { 8.dp.toPx() }
    var replay by remember { mutableIntStateOf(0) }
    LaunchedEffect(press, force, release, replay, normal, pressed) {
        val surface = android.graphics.drawable.GradientDrawable().apply { cornerRadius = radius }
        key.background = surface
        surface.setColor(pressed)
        ly.anoma.hex.keyboard.pressKey(key, press, force, release, true, .75f, -.6f)
        delay(195)
        surface.setColor(normal)
        ly.anoma.hex.keyboard.pressKey(key, press, force, release, false, 0f, 0f)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly) {
        AndroidView(factory = { key }, modifier = Modifier.size(44.dp, 52.dp), update = { it.setTextColor(ink) })
        ly.anoma.hex.Action(stringResource(R.string.own_replay)) { replay++ }
    }
}

@Composable
private fun SwipeExample(trail: Trail, width: Int, length: Int, fade: Int) {
    val ink = colorResource(R.color.ink).copy(alpha = .55f).toArgb()
    val accent = colorResource(R.color.accent).toArgb()
    val scale = LocalDensity.current.density
    val brush = remember(ink, accent, width, scale) { SwipeInk(ink, accent, 6f * scale * width / 100f) }
    val xs = remember { FloatArray(81) }
    val ys = remember { FloatArray(81) }
    var replay by remember { mutableIntStateOf(0) }
    var elapsed by remember { mutableIntStateOf(800) }
    LaunchedEffect(trail, width, length, fade, replay) {
        if (!ValueAnimator.areAnimatorsEnabled()) { elapsed = 800; return@LaunchedEffect }
        val start = withFrameMillis { it }
        do { elapsed = withFrameMillis { (it - start).toInt() } } while (elapsed < 800 + fade)
        delay(240)
        elapsed = 800
    }
    Row(Modifier.fillMaxWidth().background(colorResource(R.color.sheet), RoundedCornerShape(14.dp)),
        verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(80.dp).padding(horizontal = 22.dp)) {
            for (i in xs.indices) {
                val t = i / 80f
                xs[i] = size.width * t
                ys[i] = size.height * (.50f + .2f * sin(t * 11f) + .05f * sin(t * 25f))
            }
            val last = (elapsed / 10).coerceIn(1, 80)
            val alpha = (1f - (elapsed - 800) / fade.toFloat()).coerceIn(0f, 1f)
            drawIntoCanvas { brush.draw(it.nativeCanvas, trail, xs, ys, maxOf(0, last - length / 10), last + 1, alpha) }
        }
        ly.anoma.hex.Action(stringResource(R.string.own_replay)) { replay++ }
    }
}

@Composable
internal fun Heading(title: Int) {
    if (ly.anoma.hex.LocalSettingsSurface.current) ly.anoma.hex.SettingsSection(stringResource(title))
    else Label(stringResource(title), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp).semantics { heading() })
}

/** Something to choose, with [content] showing what it does. */
@Composable
internal fun ShowTile(name: String, on: Boolean, mod: Modifier, high: Int, choose: () -> Unit, factory: Boolean = false, content: @Composable () -> Unit) {
    Column(mod.selectable(on, enabled = ly.anoma.hex.LocalAvailable.current, interactionSource = null, indication = null, role = Role.RadioButton, onClick = choose), horizontalAlignment = Alignment.CenterHorizontally) {
        val ring = if (on) colorResource(R.color.accent) else Color.Transparent
        Box(Modifier.fillMaxWidth().border(2.dp, ring, RoundedCornerShape(18.dp)).padding(5.dp).height(high.dp)
            .clip(RoundedCornerShape(13.dp)).background(colorResource(R.color.keyboard)).clearAndSetSemantics {}, contentAlignment = Alignment.BottomCenter) { content() }
        Label(name, size = 14, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, muted = !on, mod = Modifier.padding(top = 4.dp, bottom = 2.dp))
        if (factory) Label(stringResource(R.string.choice_default), size = 12, muted = true)
    }
}

/** A key that is pressed once when the page opens, one tile after the other, and again whenever it is chosen or changed. */
@Composable
private fun MotionTile(motion: Motion, on: Boolean, speed: Int, strength: Int, size: Int, stay: Int, place: Int, again: Int, mod: Modifier,
                       title: Int = motion.title, factory: Boolean = motion == Motion.Rise,
                       /** A preset, whose key moves too. */ face: PressPreset? = null, choose: () -> Unit) {
    val pose = remember { Pose() }
    val before = remember { Pose() }
    // Moves on with every picture, and is 0 while nothing pops up.
    var picture by remember { mutableIntStateOf(0) }
    val up by remember { derivedStateOf { picture > 0 } }
    var opened by remember { mutableStateOf(false) }
    val available = ly.anoma.hex.LocalAvailable.current
    val context = LocalContext.current
    val key = remember(context, face) {
        if (face == null) null else android.widget.TextView(context).apply { text = motion.name.take(1).lowercase(); textSize = 17f; gravity = android.view.Gravity.CENTER }
    }
    LaunchedEffect(again,available) {
        if (!available) return@LaunchedEffect
        picture = 0
        // One that is chosen no longer has been seen already.
        if (again == 0 && opened) return@LaunchedEffect
        opened = true
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        if (again == 0) delay(350L + place * 130L)
        if (key != null && face != null) ly.anoma.hex.keyboard.pressKey(key, face.press, face.force, face.release, true, .75f, -.6f)
        // A little slower than on the keys, as nobody's own finger tells when to look.
        val pace = speed / 100f * .8f; val k = strength / 100f
        // The one that flies has to come from somewhere.
        val from = if (motion == Motion.Glide) -1.1f else 0f
        val began = withFrameMillis { it }; var now = began
        val goes = began + maxOf(motion.come / pace, 260f).toLong() + 160 + stay
        var lifted = false
        while (true) {
            // The key comes up first, and the pop-up stays as long after it as it does on the keyboard.
            if (!lifted && now >= goes - stay) {
                lifted = true
                if (key != null && face != null) ly.anoma.hex.keyboard.pressKey(key, face.press, face.force, face.release, false, 0f, 0f)
            }
            val arrived = ((now - began) * pace / motion.come).coerceIn(0f, 1f)
            pose.rest(); if (arrived < 1f) motion.coming(arrived, k, pose, from, 0f)
            if (now >= goes) {
                val left = (now - goes) * pace / motion.go
                if (left >= 1f) break
                before.rest(); before.after(pose); pose.rest(); motion.going(left, k, pose); pose.after(before)
            }
            picture++
            now = withFrameMillis { it }
        }
        picture = 0
    }
    val density = LocalDensity.current.density
    val plain = colorResource(R.color.key).toArgb(); val pushed = colorResource(R.color.pressed).toArgb(); val letter = colorResource(R.color.ink).toArgb()
    ShowTile(stringResource(title), on, mod, 104, choose, factory = factory) {
        val round = 38 * size / 100
        if (key != null) AndroidView({ key }, Modifier.padding(bottom = 10.dp).size(34.dp, 38.dp)) {
            it.setTextColor(letter)
            it.background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 7 * density; setColor(if (up) pushed else plain) }
        }
        else Box(Modifier.padding(bottom = 10.dp).size(34.dp, 38.dp).background(colorResource(if (up) R.color.pressed else R.color.key), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Label(motion.name.take(1).lowercase(), size = 17)
        }
        // Always there, so that the last key's place is right from the first picture on.
        Box(Modifier.padding(bottom = 50.dp).size(round.dp).graphicsLayer {
            alpha = if (picture > 0) pose.alpha.coerceIn(0f, 1f) else 0f
            scaleX = pose.wide; scaleY = pose.high; translationX = pose.x * this.size.height; translationY = pose.y * this.size.height
            rotationZ = pose.turn; rotationX = pose.lean; rotationY = pose.spin; cameraDistance = 12f
            transformOrigin = TransformOrigin(.5f, 1f)
            val blur = pose.blur * density
            renderEffect = if (android.os.Build.VERSION.SDK_INT < 31 || blur < .5f) null else BlurEffect(blur, blur, TileMode.Decal)
        }.drawWithContent {
            if (picture > 0 && pose.cut > 0f) clipRect(top = -this.size.height, bottom = this.size.height * (1 - pose.cut)) { this@drawWithContent.drawContent() } else drawContent()
        }.background(colorResource(R.color.key), CircleShape), contentAlignment = Alignment.Center) {
            Label(motion.name.take(1).lowercase(), size = 20 * size / 100, weight = FontWeight.Medium)
        }
    }
}

/** Render the actual native surface without editor ownership, grant, recorder or any action callbacks. */
@Composable
private fun FloatingSample(size: Int, width: Int, opacity: Int, recording: Boolean, scene: Scene,
                           thickness:Int, textSize:Int, shape:FloatingRailShape, transition:Boolean,words:CompactWordsLook,controls:FloatingControlShape,live:Boolean,idle:ly.anoma.hex.keyboard.IdleBubbleLook,pulse:Int) {
    val wanted = ly.anoma.hex.keyboard.FloatingLook.wanted(size, width, recording)
    val height = ly.anoma.hex.keyboard.FloatingLook.height(size, recording)
    val sample = stringResource(R.string.floating_preview_words)
    val lastPulse=remember{intArrayOf(pulse)}
    val wordSamples=listOf(stringResource(R.string.own_live_sample_one),stringResource(R.string.own_live_sample_two),stringResource(R.string.own_live_sample_three),sample)
    var partial by remember{mutableStateOf(sample)}
    val context=LocalContext.current
    LaunchedEffect(recording,sample){
        partial=sample
        if(recording&&SceneMotionSetting.enabled(context)){
            var next=0
            while(SceneMotionSetting.enabled(context)){partial=wordSamples[next%wordSamples.size];next++;delay(850)}
            partial=sample
        }
    }
    // The Settings card is its own small safe viewport; the real popup clamps to the actual editor viewport.
    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        androidx.compose.runtime.key(scene) {
            AndroidView(factory = { ly.anoma.hex.keyboard.FloatingSurface(it) }, modifier = Modifier.width(wanted.dp).height(height.dp),
                update = { view -> view.setLook(size, opacity,thickness,textSize,shape,transition,words,controls,idle); view.preview(recording, if(live)partial else "")
                    if(lastPulse[0]!=pulse){lastPulse[0]=pulse;view.previewIdleInteraction()} })
        }
    }
    Label(stringResource(R.string.floating_preview_note), size = 13, muted = true, mod = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
}

/** Settings › Dictation › While you speak: the picture in the bar, and the words that come while they are said. */
@Composable
internal fun FloatingAppearancePage() {
    val moves=Moves.of(LocalContext.current)
    val chosen=remember { moves.scene }
    var floating by remember { mutableStateOf(moves.floatingVoice) }
    var floatingSize by remember { mutableIntStateOf(moves.floatingSize) }
    var floatingWidth by remember { mutableIntStateOf(moves.floatingWidth) }
    var floatingOpacity by remember { mutableIntStateOf(moves.floatingOpacity) }
    var previewRecording by remember { mutableStateOf(false) }
    var railHeight by remember { mutableIntStateOf(moves.floatingRailHeight) }
    var railText by remember { mutableIntStateOf(moves.floatingRailText) }
    var railShape by remember { mutableStateOf(moves.floatingRailShape) }
    var railTransition by remember { mutableStateOf(moves.floatingRailTransition) }
    var controls by remember { mutableStateOf(moves.floatingControlShape) }
    var compactWords by remember { mutableStateOf(moves.compactWords) }
    var idle by remember { mutableStateOf(moves.floatingIdleLook) }
    var idleSize by remember { mutableIntStateOf(idle.size) }
    var idleSeconds by remember { mutableIntStateOf(idle.seconds) }
    var pulse by remember { mutableIntStateOf(0) }
    Card {
        Toggle(stringResource(R.string.floating_dictation), stringResource(R.string.floating_dictation_detail), floating, noteLines = Int.MAX_VALUE) { floating = it; moves.floatingVoice = it }
        run {
            Rule()
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(stringResource(R.string.floating_preview), mod = Modifier.weight(1f))
                ly.anoma.hex.Action(stringResource(if (previewRecording) R.string.floating_preview_idle else R.string.floating_preview_recording)) { previewRecording = !previewRecording }
            }
            FloatingSample(floatingSize, floatingWidth, floatingOpacity, previewRecording, chosen,railHeight,railText,railShape,railTransition,compactWords,controls,moves.liveWords,idle,pulse)
            if(idle.enabled&&!previewRecording)ly.anoma.hex.Action(stringResource(R.string.idle_floaty_preview)){pulse++}
        }
    }
    ly.anoma.hex.Fold(R.string.settings_group_floating_details, stringResource(R.string.settings_floating_appearance_note), initial = floating) {
    Card {
        Label(stringResource(R.string.floating_shared_appearance),size=13,muted=true,mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
        run {
            Rule(); Percent(R.string.floating_size, floatingSize, ly.anoma.hex.keyboard.FloatingLook.SIZE, { floatingSize = it }, default = ly.anoma.hex.keyboard.FloatingLook.DEFAULT_SIZE) { moves.floatingSize = floatingSize }
            ly.anoma.hex.Needs(floating,R.string.floating_dictation){
                Rule();Toggle(stringResource(R.string.idle_floaty),stringResource(R.string.idle_floaty_note),idle.enabled,default=false){moves.floatingTinyIdle=it;idle=idle.copy(enabled=it)}
                ly.anoma.hex.Needs(idle.enabled,R.string.idle_floaty){
                    Rule();Percent(R.string.idle_floaty_size,idle.size,ly.anoma.hex.keyboard.IdleBubbleLook.SIZE,{idleSize=it;idle=idle.copy(size=it)},default=ly.anoma.hex.keyboard.IdleBubbleLook.DEFAULT_SIZE){moves.floatingIdleSize=idleSize}
                    Rule();Percent(R.string.idle_floaty_delay,idle.seconds,ly.anoma.hex.keyboard.IdleBubbleLook.SECONDS,{idleSeconds=it;idle=idle.copy(seconds=it)},unit=R.string.idle_floaty_seconds,default=ly.anoma.hex.keyboard.IdleBubbleLook.DEFAULT_SECONDS){moves.floatingIdleSeconds=idleSeconds}
                }
            }
            Rule(); Percent(R.string.floating_width, floatingWidth, ly.anoma.hex.keyboard.FloatingLook.WIDTH, { floatingWidth = it }) { moves.floatingWidth = floatingWidth }
            Rule(); Percent(R.string.floating_rail_height,railHeight,ly.anoma.hex.keyboard.FloatingLook.RAIL_HEIGHT,{railHeight=it},unit=R.string.floating_rail_dp,default=ly.anoma.hex.keyboard.FloatingLook.DEFAULT_RAIL_HEIGHT){moves.floatingRailHeight=railHeight}
            Rule(); Percent(R.string.floating_rail_text,railText,ly.anoma.hex.keyboard.FloatingLook.TEXT_SIZE,{railText=it}){moves.floatingRailText=railText}
            Rule(); Label(stringResource(R.string.floating_rail_shape),mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
            Choice(FloatingRailShape.entries.map{it.title},railShape.ordinal){railShape=FloatingRailShape.entries[it];moves.floatingRailShape=railShape}
            Rule();Label(stringResource(R.string.floating_controls_shape),mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
            Choice(FloatingControlShape.entries.map{it.title},controls.ordinal){controls=FloatingControlShape.entries[it];moves.floatingControlShape=controls}
            Rule(); Toggle(stringResource(R.string.floating_rail_transition),stringResource(R.string.floating_rail_transition_note),railTransition,default=true){railTransition=it;moves.floatingRailTransition=it}
            Rule(); Entry(stringResource(R.string.floating_reset_position), action = { moves.floatingPosition = ly.anoma.hex.keyboard.FloatingPosition.DEFAULT })
            Fold(R.string.floating_rail_position) {
                val positions=listOf(R.string.floating_top_left to (0 to 0),R.string.floating_top_right to (1000 to 0),
                    R.string.floating_bottom_left to (0 to 1000),R.string.floating_bottom_right to (1000 to 1000))
                Card {positions.forEachIndexed{index,(title,anchor)->
                    if(index>0)Rule()
                    Entry(stringResource(title),action={moves.floatingPosition=ly.anoma.hex.keyboard.FloatingPosition(ly.anoma.hex.keyboard.FloatingAnchor(anchor.first,anchor.second),true)})
                }}
            }
        }
        Rule(); Percent(R.string.floating_opacity, floatingOpacity, ly.anoma.hex.keyboard.FloatingLook.OPACITY, { floatingOpacity = it }) { moves.floatingOpacity = floatingOpacity }
        Label(stringResource(R.string.floating_opacity_detail), size = 13, muted = true, mod = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
    }
    }
    FloatingGestureControls()
    CompactWordsControls(moves,compactWords,moves.liveWords){compactWords=it}
}

/** Actual interactive sample of both hold-record interactions, never a live
 * editor, permission request or capture. Also reachable from Anywhere. */
@Composable internal fun FloatingGestureControls(){
    val context=LocalContext.current;val moves=Moves.of(context)
    var style by remember{mutableStateOf(moves.floatingStartGesture)}
    var outcome by remember{mutableStateOf<Int?>(null)}
    val preview=remember(context){ly.anoma.hex.keyboard.FloatingGesturePreviewHost(context){outcome=it}}
    Fold(R.string.floating_start_gesture,stringResource(R.string.floating_gesture_preview_note)){
        Card{
            AndroidView(factory={preview},update={it.refresh(style)},modifier=Modifier.fillMaxWidth().height(116.dp))
            Label(stringResource(outcome?:R.string.floating_gesture_preview_note),size=13,muted=true,mod=Modifier.padding(12.dp))
            FloatingStartGesture.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),stringResource(item.note),selected=style==item,factory=item==FloatingStartGesture.Move){style=item;moves.floatingStartGesture=item;outcome=null;preview.refresh(item)}}
        }
    }
}

/** Actual shared style values. Both settings entry points edit the same saved choices. */
@Composable private fun CompactWordsControls(moves:Moves,selected:CompactWordsLook,available:Boolean,change:(CompactWordsLook)->Unit) {
    var draftSize by remember{mutableIntStateOf(selected.size)}
    var draftOpacity by remember{mutableIntStateOf(selected.opacity)}
    Fold(R.string.compact_words_title,stringResource(R.string.compact_words_note)){
        Card {
            Label(stringResource(R.string.compact_words_note),size=13,muted=true,mod=Modifier.padding(16.dp))
            ly.anoma.hex.Needs(available,R.string.own_live){
            Percent(R.string.compact_words_size,selected.size,85..140,{draftSize=it;change(selected.copy(size=it))}){moves.compactTextSize=draftSize}
            Rule();Label(stringResource(R.string.compact_words_font),mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
            Choice(CompactWordsFont.entries.map{it.title},selected.font.ordinal){val value=CompactWordsFont.entries[it];moves.compactTextFont=value;change(selected.copy(font=value))}
            Rule();Label(stringResource(R.string.compact_words_weight),mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
            Choice(CompactWordsWeight.entries.map{it.title},selected.weight.ordinal,default=CompactWordsWeight.Follow.ordinal){val value=CompactWordsWeight.entries[it];moves.compactTextWeight=value;change(selected.copy(weight=value))}
            Rule();Label(stringResource(R.string.compact_words_color),mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
            Choice(CompactWordsColor.entries.map{it.title},selected.color.ordinal){val value=CompactWordsColor.entries[it];moves.compactTextColor=value;change(selected.copy(color=value))}
            Rule();Percent(R.string.compact_words_opacity,selected.opacity,70..100,{draftOpacity=it;change(selected.copy(opacity=it))}){moves.compactTextOpacity=draftOpacity}
            Label(stringResource(R.string.compact_words_contrast),size=13,muted=true,mod=Modifier.padding(horizontal=16.dp,vertical=4.dp))
            Rule();Label(stringResource(R.string.compact_words_align),mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
            Choice(CompactWordsAlign.entries.map{it.title},selected.align.ordinal){val value=CompactWordsAlign.entries[it];moves.compactTextAlign=value;change(selected.copy(align=value))}
            Rule();Label(stringResource(R.string.compact_words_motion),mod=Modifier.padding(horizontal=16.dp,vertical=6.dp))
            Choice(CompactWordsMotion.entries.map{it.title},selected.motion.ordinal){val value=CompactWordsMotion.entries[it];moves.compactTextMotion=value;change(selected.copy(motion=value))}
            }
        }
    }
}

@Composable
internal fun ScenePage(customize: () -> Unit, floatingOptions: () -> Unit) {
    val moves = Moves.of(LocalContext.current)
    var chosen by remember { mutableStateOf(moves.scene) }
    var accent by remember { mutableStateOf(moves.sceneAccent) }
    var gain by remember { mutableIntStateOf(moves.sceneGain) }
    var pace by remember { mutableIntStateOf(moves.sceneSpeed) }
    var decay by remember { mutableIntStateOf(moves.sceneDecay) }
    var scale by remember { mutableIntStateOf(moves.sceneScale) }
    var mirror by remember { mutableStateOf(moves.sceneMirror) }
    var layout by remember { mutableIntStateOf(when {
        moves.slimVoice -> 1
        moves.expandedVoice -> 2
        else -> 0
    }) }
    var live by remember { mutableStateOf(moves.liveWords) }
    var compactWords by remember { mutableStateOf(moves.compactWords) }
    Heading(R.string.voice_layout)
    Choice(listOf(R.string.voice_standard, R.string.voice_compact, R.string.voice_expanded), layout) {
        layout = it
        moves.slimVoice = it == 1
        moves.expandedVoice = it == 2
    }
    Label(stringResource(when (layout) {
        1 -> R.string.own_voice_slim_detail
        2 -> R.string.voice_expanded_detail
        else -> R.string.voice_standard_detail
    }), size = 14, muted = true, mod = Modifier.padding(horizontal = 10.dp))
    Card {
        Toggle(stringResource(R.string.own_live), stringResource(R.string.own_live_detail), live, default = true, noteLines = Int.MAX_VALUE) { live = it; moves.liveWords = it }
        ly.anoma.hex.Needs(live, R.string.own_live) { Rule(); Entry(stringResource(R.string.own_live_style), value = "›", action = customize) }
        Rule(); Entry(stringResource(R.string.settings_floating_appearance), stringResource(R.string.settings_floating_appearance_note),
            value = stringResource(if(moves.floatingVoice) R.string.choice_on else R.string.choice_off), action = floatingOptions)
    }
    // One clock and one voice for them all.
    val heard = remember { Heard() }
    var sample by remember { mutableIntStateOf(R.string.own_live_sample_one) }
    var processing by remember { mutableStateOf(false) }
    var picture by remember { mutableIntStateOf(0) }
    LaunchedEffect(gain, pace, decay, scale, mirror) {
        heard.speed = pace / 100f; heard.decay = decay / 100f; heard.scale = scale / 100f; heard.mirror = mirror
        val began = withFrameMillis { it }; var pushed = 0L
        if (!ValueAnimator.areAnimatorsEnabled()) {
            // Draw one populated frame without playing the sample.
            heard.clear()
            processing = false
            sample = R.string.own_live_sample_final
            heard.push(.45f * gain / 100f, began)
            repeat(32) { heard.step(began + (it + 1) * Heard.EVERY.toLong()) }
            picture++
            return@LaunchedEffect
        }
        do {
            val now = withFrameMillis { it }
            // Preview the same transition as Accept in every scene tile.
            val elapsed = (now-began)%5400L
            processing = elapsed >= 3600L
            sample = when {
                elapsed >= 3000L -> R.string.own_live_sample_final
                elapsed >= 2000L -> R.string.own_live_sample_three
                elapsed >= 1000L -> R.string.own_live_sample_two
                else -> R.string.own_live_sample_one
            }
            if (heard.thinking && !processing) heard.clear()
            heard.thinking = processing
            if (!processing && now - pushed >= Heard.EVERY) {
                pushed = now; val at = (now - began) / 1000f
                // Something like a sentence: words, and now and then a breath.
                val word = abs(sin(at * 5.3f) * sin(at * 2.1f + 1) + .35f * sin(at * 13f)); val breath = if (at % 4.2f > 3.3f) .06f else 1f
                heard.push((.12f + .8f * word) * breath * gain / 100f, now)
            }
            heard.step(now); picture++
        } while (ValueAnimator.areAnimatorsEnabled())
    }
    if (!ValueAnimator.areAnimatorsEnabled()) {
        ly.anoma.hex.Action(if (processing) stringResource(R.string.settings_scene_listen) else stringResource(R.string.settings_scene_finish)) {
            processing = !processing
            heard.thinking = processing
            picture++
        }
    }
    val previewText = when {
        live -> sample
        processing -> R.string.home_transcribing
        else -> R.string.own_voice_heard
    }
    val topBar = KeyLook(LocalContext.current).editing
    var join by remember { mutableStateOf(moves.topJoin) }
    RecordingPreview(layout, live, stringResource(previewText), chosen, accent, heard, processing, join.takeIf { topBar },compactWords) { picture }
    CompactWordsControls(moves,compactWords,live){compactWords=it}
    if (topBar) ly.anoma.hex.Fold(R.string.top_join, stringResource(join.title)) {
        Choice(TopJoin.entries.map { it.title }, join.ordinal) { join = TopJoin.entries[it]; moves.topJoin = join }
        Label(stringResource(join.detail), size = 14, muted = true, mod = Modifier.padding(horizontal = 10.dp))
        Label(stringResource(R.string.top_join_typing), size = 14, weight = FontWeight.Medium, mod = Modifier.padding(start = 10.dp))
        TypingPreview(join)
        Label(stringResource(R.string.top_join_dictating), size = 14, weight = FontWeight.Medium, mod = Modifier.padding(start = 10.dp))
        RecordingPreview(0, false, "", chosen, accent, heard, processing, join) { picture }
    }
    ly.anoma.hex.Fold(R.string.voice_scenes, stringResource(chosen.title)) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingTitle(R.string.own_scene, chosen, Scene.Dots) { chosen = it; moves.scene = it }
        Scene.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { scene -> SceneTile(scene, scene == chosen, accent, heard, { picture }, Modifier.weight(1f)) { chosen = scene; moves.scene = scene } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    }
    ly.anoma.hex.Fold(R.string.voice_scene_controls, stringResource(R.string.voice_scene_summary)) {
    Card {
        Toggle(stringResource(R.string.own_scene_accent), stringResource(R.string.settings_scene_accent_note), accent) { accent = it; moves.sceneAccent = it }
        Rule(); Percent(R.string.own_scene_gain, gain, Moves.GAINS, { gain = it }) { moves.sceneGain = gain }
        Rule(); Percent(R.string.own_motion_speed, pace, Moves.SPEEDS, { pace = it }) { moves.sceneSpeed = pace }
        Rule(); Percent(R.string.own_scene_scale, scale, 50..135, { scale = it }) { moves.sceneScale = scale }
        Rule(); Percent(R.string.own_scene_decay, decay, 35..200, { decay = it }) { moves.sceneDecay = decay }
        Rule(); Toggle(stringResource(R.string.own_scene_mirror), stringResource(R.string.settings_scene_mirror_note), mirror) { mirror = it; moves.sceneMirror = it }
    }
    }
}

private fun Heard.previewSweep(): Float {
    if (!thinking) return 0f
    val remaining = 1800L - processingMs
    return (1f - remaining / RadianceScene.SWEEP_MS.toFloat()).coerceIn(0f, 1f)
}

private val cancelShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    addPath(VoiceShape.Scallop.path(size.width).asComposePath())
}
private val finishShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    addPath(VoiceShape.Square.path(size.width).asComposePath())
}

@Composable
private fun RecordingPreview(layout: Int, live: Boolean, words: String, scene: Scene, accent: Boolean,
                             heard: Heard, processing: Boolean, join: TopJoin? = null, compactWords:CompactWordsLook=CompactWordsLook(), picture: () -> Int) {
    val density = LocalDensity.current.density
    val stage = remember(density) { Stage(density) }
    val context=LocalContext.current
    val look = KeyLook(context)
    fun tone(id:Int)=Color(PhoneLook.color(context,id))
    val ink = tone(R.color.ink).toArgb();val base=tone(R.color.keyboard).toArgb()
    val tint = if (accent) tone(R.color.accent).toArgb() else ink
    @Composable fun signal(mod: Modifier, alreadyClipped: Boolean = false) {
        Canvas(if (alreadyClipped) mod else mod.clip(RoundedCornerShape(12.dp))) {
            if (picture() >= 0) drawIntoCanvas {
                stage.wide = size.width; stage.high = size.height
                stage.ink = ink; stage.accent = tint
                stage.previewSweep = heard.previewSweep()
                scene.render(it.nativeCanvas, stage, heard)
            }
        }
    }
    @Composable fun face(icon: Int, fill: Int, shape: androidx.compose.ui.graphics.Shape, mod: Modifier = Modifier) {
        Box(mod.size((if (shape == CircleShape) VoiceFace.ROUND else VoiceFace.FACE).dp).background(tone(fill), shape), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(look.icon(icon)),
                contentDescription = null, modifier = Modifier.size(look.voiceIcon(icon).dp),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color(ink)))
        }
    }
    @Composable fun cancel() = face(R.drawable.ic_cancel, R.color.modifier, cancelShape)
    @Composable fun hideKeys() = face(R.drawable.ic_own_collapse, R.color.key, CircleShape)
    @Composable fun finish() {
        Box(Modifier.size(VoiceFace.FACE.dp).background(tone(R.color.modifier), finishShape), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { FinishIcon(it).apply {
                    setImageResource(look.icon(R.drawable.ic_check))
                    imageTintList = android.content.res.ColorStateList.valueOf(ink)
                } },
                modifier = Modifier.size(look.voiceIcon(R.drawable.ic_check).dp),
                update = { it.processing(processing) }
            )
        }
    }
    /** The keyboard's own order around whatever the layout shows between the controls. */
    @Composable fun controls(middle: @Composable (Modifier) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            cancel(); hideKeys()
            middle(Modifier.weight(1f))
            finish()
        }
    }
    /** The bar as the keyboard has it: only Radiance and Tide run behind the controls. */
    @Composable fun strip(back: Modifier = Modifier, words: @Composable () -> Unit = {}) {
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            val behind = scene.fills
            if (behind) signal(back.fillMaxSize(), alreadyClipped = true)
            Box(Modifier.padding(horizontal = 6.dp)) {
                controls { mod ->
                    // With the row's own 6 dp this is the keyboard's gap.
                    Box(mod.height(48.dp).padding(horizontal = (ly.anoma.hex.keyboard.DotScopeView.GAP - 6).dp), contentAlignment = Alignment.CenterStart) {
                        if (!behind) signal(back.fillMaxSize(), alreadyClipped = true)
                        words()
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(tone(R.color.keyboard))) {
    if (join != null) TopBarPicture(join, dictating = true)
    Column(Modifier.fillMaxWidth().padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (layout) {
            1 -> strip(Modifier.graphicsLayer { alpha = if (!live) 1f else if (scene == Scene.Radiance) .65f else .4f }) {
                if(live)AndroidView(factory={android.widget.TextView(it)},modifier=Modifier.fillMaxSize(),update={view->
                    ly.anoma.hex.keyboard.CompactSpeechText.apply(view,ink,base,look=compactWords)
                    ly.anoma.hex.keyboard.CompactSpeechText.update(view,ly.anoma.hex.keyboard.CompactSpeechText.tail(words),compactWords)
                })
            }
            2 -> {
                controls { mod ->
                    AndroidView(factory = { PanelStatus(it) }, modifier = mod.height(34.dp),
                        update = { it.processing(processing) })
                }
                Box(Modifier.fillMaxWidth().height(204.dp)) {
                    if (live) Box(Modifier.fillMaxWidth().height(if (processing) 204.dp else 96.dp)
                        .padding(10.dp), contentAlignment = Alignment.Center) {
                        Label(words, size = 19)
                    }
                    if (!processing) {
                        signal(Modifier.fillMaxWidth().padding(top = if (live) 96.dp else 0.dp)
                            .height(if (live) 60.dp else 156.dp))
                        Box(Modifier.align(Alignment.BottomStart).size(48.dp), contentAlignment = Alignment.Center) {
                            face(R.drawable.ic_keyboard, R.color.modifier, cancelShape)
                        }
                    }
                }
            }
            else -> {
                strip()
                if (live) Label(words, size = 17, mod = Modifier.padding(vertical = 8.dp))
            }
        }
    }
    }
}

/** The top bar as the keyboard draws it with [join]. */
@Composable
private fun TopBarPicture(join: TopJoin, dictating: Boolean) {
    if (dictating && join == TopJoin.Hide) return
    val look = KeyLook(LocalContext.current)
    val ink = colorResource(R.color.ink)
    val line = Color(TopJoin.line(ink.toArgb()))
    Row(Modifier.fillMaxWidth().height(40.dp)
        .background(Color(join.fill(colorResource(R.color.keyboard).toArgb(), ink.toArgb())))
        .drawWithContent {
            drawContent()
            if (join == TopJoin.Line) drawRect(line, androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()),
                androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
        }, verticalAlignment = Alignment.CenterVertically) {
        if (!dictating || join != TopJoin.Fade) for ((tool, on) in EditTool.order(look)) if (on)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(look.icon(tool.icon)), contentDescription = null,
                    modifier = Modifier.size(19.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink))
            }
    }
}

/** The top bar over the strip while nothing is dictated. */
@Composable
private fun TypingPreview(join: TopJoin) {
    val look = KeyLook(LocalContext.current)
    val pixel = look.icons == Icons.Google
    val ink = androidx.compose.ui.graphics.ColorFilter.tint(colorResource(R.color.ink))
    @Composable fun key(icon: Int, faced: Boolean) = Box(Modifier.size(36.dp)
        .background(if (faced && pixel) colorResource(R.color.modifier) else Color.Transparent, cancelShape), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(icon), contentDescription = null,
            modifier = Modifier.size(20.dp), colorFilter = ink)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colorResource(R.color.keyboard))) {
        TopBarPicture(join, dictating = false)
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            key(look.icon(R.drawable.ic_tools), true)
            key(look.icon(R.drawable.ic_own_theme), false)
            key(look.icon(R.drawable.ic_settings), false)
            key(if (pixel) look.icon(R.drawable.ic_own_dictate) else R.drawable.hex_mark, true)
        }
    }
}

@Composable
private fun SceneTile(scene: Scene, on: Boolean, accent: Boolean, heard: Heard, picture: () -> Int, mod: Modifier, choose: () -> Unit) {
    val density = LocalDensity.current.density
    val stage = remember(density) { Stage(density) }
    val context=LocalContext.current
    val ink = PhoneLook.color(context,R.color.ink)
    val other = if (accent) PhoneLook.color(context,R.color.accent) else ink
    ShowTile(stringResource(scene.title), on, mod, 64, choose, factory = scene == Scene.Dots) {
        Box(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(18.dp)).background(Color(PhoneLook.color(context,R.color.sheet))).padding(horizontal = if (scene.fills) 0.dp else 8.dp)) {
                if (picture() >= 0) drawIntoCanvas {
                    stage.wide = size.width; stage.high = size.height; stage.ink = ink; stage.accent = other
                    stage.previewSweep = heard.previewSweep()
                    scene.render(it.nativeCanvas, stage, heard)
                }
            }
        }
    }
}
