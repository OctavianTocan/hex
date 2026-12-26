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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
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
    var press by remember { mutableStateOf(moves.press) }
    var trail by remember { mutableStateOf(moves.trail) }
    // Counts how often the chosen one was to be shown again.
    var again by remember { mutableIntStateOf(0) }

    practice()
    Card { Toggle(stringResource(R.string.settings_popups), null, popups) { popups = it; typing.popups = it } }
    if (popups) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Motion.entries.chunked(3).forEachIndexed { row, three ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    three.forEachIndexed { at, motion ->
                        MotionTile(motion, motion == chosen, speed, strength, size, stay, row * 3 + at, if (motion == chosen) again else 0, Modifier.weight(1f)) {
                            chosen = motion; moves.popup = motion; again++
                        }
                    }
                }
            }
        }
        Card {
            Percent(R.string.own_motion_speed, speed, Moves.SPEEDS, { speed = it }) { moves.speed = speed; again++ }
            Rule(); Percent(R.string.own_motion_strength, strength, Moves.STRENGTHS, { strength = it }) { moves.strength = strength; again++ }
            Rule(); Percent(R.string.own_motion_size, size, Moves.SIZES, { size = it }) { moves.size = size; again++ }
            Rule(); Percent(R.string.own_motion_stay, stay, Moves.STAYS, { stay = it }, unit = R.string.hold_delay_millis) { moves.stay = stay; again++ }
            if (!(chosen == Motion.Rise && speed == 100 && strength == 100 && size == 100 && stay == 50)) {
                Rule(); Entry(stringResource(R.string.own_motion_usual), value = "", action = {
                    moves.usual(); chosen = moves.popup; speed = moves.speed; strength = moves.strength; size = moves.size; stay = moves.stay; again++
                })
            }
        }
    }
    Heading(R.string.own_press)
    Choice(Press.entries.map { it.title }, press.ordinal) { press = Press.entries[it]; moves.press = press }
    Heading(R.string.own_trail)
    Choice(Trail.entries.map { it.title }, trail.ordinal) { trail = Trail.entries[it]; moves.trail = trail }
}

@Composable
internal fun Heading(title: Int) = Label(stringResource(title), size = 15, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp).semantics { heading() })

/** Something to choose, with [content] showing what it does. */
@Composable
internal fun ShowTile(name: String, on: Boolean, mod: Modifier, high: Int, choose: () -> Unit, content: @Composable () -> Unit) {
    Column(mod.selectable(on, interactionSource = null, indication = null, role = Role.RadioButton, onClick = choose), horizontalAlignment = Alignment.CenterHorizontally) {
        val ring = if (on) colorResource(R.color.accent) else Color.Transparent
        Box(Modifier.fillMaxWidth().border(2.dp, ring, RoundedCornerShape(18.dp)).padding(5.dp).height(high.dp)
            .clip(RoundedCornerShape(13.dp)).background(colorResource(R.color.keyboard)).clearAndSetSemantics {}, contentAlignment = Alignment.BottomCenter) { content() }
        Label(name, size = 14, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, muted = !on, mod = Modifier.padding(top = 4.dp, bottom = 2.dp))
    }
}

/** A key that is pressed once when the page opens, one tile after the other, and again whenever it is chosen or changed. */
@Composable
private fun MotionTile(motion: Motion, on: Boolean, speed: Int, strength: Int, size: Int, stay: Int, place: Int, again: Int, mod: Modifier, choose: () -> Unit) {
    val pose = remember { Pose() }
    val before = remember { Pose() }
    // Moves on with every picture, and is 0 while nothing pops up.
    var picture by remember { mutableIntStateOf(0) }
    val up by remember { derivedStateOf { picture > 0 } }
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(again) {
        picture = 0
        // One that is chosen no longer has been seen already.
        if (again == 0 && opened) return@LaunchedEffect
        opened = true
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        if (again == 0) delay(350L + place * 130L)
        // A little slower than on the keys, as nobody's own finger tells when to look.
        val pace = speed / 100f * .8f; val k = strength / 100f
        // The one that flies has to come from somewhere.
        val from = if (motion == Motion.Glide) -1.1f else 0f
        val began = withFrameMillis { it }; var now = began
        val goes = began + maxOf(motion.come / pace, 260f).toLong() + 160 + stay
        while (true) {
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
    ShowTile(stringResource(motion.title), on, mod, 104, choose) {
        val round = 38 * size / 100
        Box(Modifier.padding(bottom = 10.dp).size(34.dp, 38.dp).background(colorResource(if (up) R.color.pressed else R.color.key), RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Label(motion.name.take(1).lowercase(), size = 17)
        }
        // Always there, so that the last key's place is right from the first picture on.
        Box(Modifier.padding(bottom = 50.dp).size(round.dp).graphicsLayer {
            alpha = if (picture > 0) pose.alpha.coerceIn(0f, 1f) else 0f
            scaleX = pose.wide; scaleY = pose.high; translationX = pose.x * this.size.height; translationY = pose.y * this.size.height
            rotationZ = pose.turn; rotationX = pose.lean; rotationY = pose.spin; cameraDistance = 12f
            transformOrigin = TransformOrigin(.5f, 1f)
            val blur = pose.blur * density
            renderEffect = if (blur < .5f) null else BlurEffect(blur, blur, TileMode.Decal)
        }.drawWithContent {
            if (picture > 0 && pose.cut > 0f) clipRect(top = -this.size.height, bottom = this.size.height * (1 - pose.cut)) { this@drawWithContent.drawContent() } else drawContent()
        }.background(colorResource(R.color.key), CircleShape), contentAlignment = Alignment.Center) {
            Label(motion.name.take(1).lowercase(), size = 20 * size / 100, weight = FontWeight.Medium)
        }
    }
}

/** Settings › Dictation › While you speak: the picture in the bar, and the words that come while they are said. */
@Composable
internal fun ScenePage() {
    val moves = Moves.of(LocalContext.current)
    var chosen by remember { mutableStateOf(moves.scene) }
    var accent by remember { mutableStateOf(moves.sceneAccent) }
    var gain by remember { mutableIntStateOf(moves.sceneGain) }
    var live by remember { mutableStateOf(moves.liveWords) }
    Card { Toggle(stringResource(R.string.own_live), stringResource(R.string.own_live_detail), live, noteLines = Int.MAX_VALUE) { live = it; moves.liveWords = it } }
    // One clock and one voice for them all.
    val heard = remember { Heard() }
    var picture by remember { mutableIntStateOf(0) }
    LaunchedEffect(gain) {
        val began = withFrameMillis { it }; var pushed = 0L
        do {
            val now = withFrameMillis { it }
            if (now - pushed >= Heard.EVERY) {
                pushed = now; val at = (now - began) / 1000f
                // Something like a sentence: words, and now and then a breath.
                val word = abs(sin(at * 5.3f) * sin(at * 2.1f + 1) + .35f * sin(at * 13f)); val breath = if (at % 4.2f > 3.3f) .06f else 1f
                heard.push((.12f + .8f * word) * breath * gain / 100f, now)
            }
            heard.step(now); picture++
        } while (ValueAnimator.areAnimatorsEnabled() || now - began < 1500)
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Scene.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { scene -> SceneTile(scene, scene == chosen, accent, heard, { picture }, Modifier.weight(1f)) { chosen = scene; moves.scene = scene } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    Card {
        Toggle(stringResource(R.string.own_scene_accent), null, accent) { accent = it; moves.sceneAccent = it }
        Rule(); Percent(R.string.own_scene_gain, gain, Moves.GAINS, { gain = it }) { moves.sceneGain = gain }
    }
}

@Composable
private fun SceneTile(scene: Scene, on: Boolean, accent: Boolean, heard: Heard, picture: () -> Int, mod: Modifier, choose: () -> Unit) {
    val density = LocalDensity.current.density
    val stage = remember(density) { Stage(density) }
    val ink = colorResource(R.color.ink).toArgb()
    val other = if (accent) colorResource(R.color.accent).toArgb() else ink
    ShowTile(stringResource(scene.title), on, mod, 64, choose) {
        Box(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(18.dp)).background(colorResource(R.color.sheet)).padding(horizontal = 8.dp)) {
                if (picture() >= 0) drawIntoCanvas {
                    stage.wide = size.width; stage.high = size.height; stage.ink = ink; stage.accent = other
                    scene.draw(it.nativeCanvas, stage, heard)
                }
            }
        }
    }
}

/** Settings › Labs › Suggestion animations: a line that is typed over and over, and how its words take each other's place. */
@Composable
internal fun WordsPage() {
    val moves = Moves.of(LocalContext.current)
    var chosen by remember { mutableStateOf(moves.words) }
    var speed by remember { mutableIntStateOf(moves.wordSpeed) }
    var glide by remember { mutableStateOf(moves.wordsGlide) }
    var wait by remember { mutableStateOf(moves.wordsWait) }
    AndroidView({ WordShow(it) }, Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.keyboard))) { it.dress() }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WordMove.entries.chunked(3).forEach { three ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                three.forEach { move ->
                    val on = move == chosen
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(colorResource(if (on) R.color.accent else R.color.sheet))
                        .selectable(on, role = Role.RadioButton) { chosen = move; moves.words = move }.heightIn(min = 48.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        Label(stringResource(move.title), size = 15, weight = FontWeight.Medium, inverted = on)
                    }
                }
                repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (chosen != WordMove.Still) Card {
        Percent(R.string.own_motion_speed, speed, Moves.SPEEDS, { speed = it }) { moves.wordSpeed = speed }
        Rule(); Toggle(stringResource(R.string.own_word_glide), stringResource(R.string.own_word_glide_detail), glide, noteLines = Int.MAX_VALUE) { glide = it; moves.wordsGlide = it }
    }
    Card { Toggle(stringResource(R.string.own_word_wait), stringResource(R.string.own_word_wait_detail), wait, noteLines = Int.MAX_VALUE) { wait = it; moves.wordsWait = it } }
}
