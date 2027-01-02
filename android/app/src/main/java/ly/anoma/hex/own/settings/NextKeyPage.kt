package ly.anoma.hex.own

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.keyboard.HintColor
import ly.anoma.hex.keyboard.HintFrame
import ly.anoma.hex.keyboard.HintLook
import ly.anoma.hex.keyboard.HintMotion
import ly.anoma.hex.keyboard.HintShape
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.keyboard.KeyPaints
import ly.anoma.hex.keyboard.KeyShape
import ly.anoma.hex.keyboard.NextKeyRenderer
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken

@Composable
internal fun NextKeyPage(typing: TypingPreferences, revision: Int) {
    val shape = remember(revision) { typing.nextKeyShape }
    val color = remember(revision) { typing.nextKeyColor }
    val motion = remember(revision) { typing.nextKeyMotion }
    var strength by remember(revision) { mutableIntStateOf(typing.nextKeyStrength) }
    var replay by remember { mutableIntStateOf(0) }
    val look = HintLook(shape, color, motion, strength)
    Card(Modifier.padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(stringResource(R.string.next_key_preview), weight = FontWeight.Medium, mod = Modifier.weight(1f))
            Action(stringResource(R.string.next_key_replay)) { replay++ }
        }
        NextKeySample(typing, look, replay, revision)
        Label(stringResource(R.string.next_key_sample), size = 13, muted = true, mod = Modifier.padding(16.dp))
    }
    ly.anoma.hex.Needs(remember(revision){typing.nextKey},R.string.next_key){
    Heading(R.string.next_key_shape)
    Card {
        for ((i, value) in HintShape.entries.withIndex()) {
            if (i != 0) Rule()
            ChoiceRow(stringResource(value.title), selected = value == shape, factory = value == HintShape.Outline) { typing.nextKeyShape = value }
        }
    }
    Heading(R.string.next_key_color)
    Card {
        Label(stringResource(R.string.next_key_color_note), muted = true, size = 13, mod = Modifier.padding(16.dp))
        for ((i, value) in HintColor.entries.withIndex()) {
            if (i != 0) Rule()
            ChoiceRow(stringResource(value.title), selected = value == color, factory = value == HintColor.Accent) { typing.nextKeyColor = value }
        }
        Rule()
        Percent(R.string.next_key_strength, strength, HintLook.STRENGTH, { strength = it }, default = HintLook.DEFAULT_STRENGTH) {
            typing.nextKeyStrength = strength
        }
    }
    Heading(R.string.next_key_animation)
    Card {
        Label(stringResource(R.string.next_key_motion_note), muted = true, size = 13, mod = Modifier.padding(16.dp))
        for ((i, value) in HintMotion.entries.withIndex()) {
            if (i != 0) Rule()
            ChoiceRow(stringResource(value.title), selected = value == motion, factory = value == HintMotion.Expand) { typing.nextKeyMotion = value }
        }
    }
    }
}

private val HintShape.title get() = when (this) {
    HintShape.Outline -> R.string.next_key_pose_outline; HintShape.Tint -> R.string.next_key_pose_tint
    HintShape.Underline -> R.string.next_key_pose_underline; HintShape.Corners -> R.string.next_key_pose_corners
}
private val HintColor.title get() = when (this) {
    HintColor.Accent -> R.string.next_key_accent; HintColor.Ink -> R.string.next_key_ink
    HintColor.Warm -> R.string.next_key_warm; HintColor.Cool -> R.string.next_key_cool
}
private val HintMotion.title get() = when (this) {
    HintMotion.Expand -> R.string.next_key_expand; HintMotion.Fade -> R.string.next_key_fade
    HintMotion.Pulse -> R.string.next_key_pulse; HintMotion.Sweep -> R.string.next_key_sweep; HintMotion.Still -> R.string.next_key_still
}

/** A short sample using actual key colours and faces and exactly the same renderer as the live keyboard. */
@Composable
private fun NextKeySample(typing: TypingPreferences, look: HintLook, replay: Int, revision: Int) {
    val context = LocalContext.current
    val paints = remember(context, revision) { KeyPaints(context, typing.drawnKeyColor) }
    val keyLook=remember(revision){KeyLook(context)}
    val rails=remember(revision){RailSample.from(context,typing,keyLook)}
    val palette=paints.knob?.rail?:keyLook.phonePalette.colors(context)?:Themes.all(context).firstOrNull{it.id==Themes.chosen(context)}?.let{if(context.hexLightBars())it.day else it.night}?:return
    val painters=railPainters(keyLook,rails,keyLook.effectiveIcons,keyLook.phoneIcons)
    val words=rememberTextMeasurer(16)
    val suggestionPreview=remember{SuggestionWordsPreview()}
    val suggestionFontRevision=if(keyLook.font.download!=null)FontAvailability.revision.collectAsState().value else 0
    val sideFont=remember(revision,suggestionFontRevision){keyLook.font.typeface(context,keyLook.weigh(450))}
    val centerFont=remember(revision,suggestionFontRevision){keyLook.font.typeface(context,keyLook.weigh(700))}
    val landscape=context.resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val editDp=if(rails.editing.isEmpty())0f else 44f*rails.editHeight/100
    val stripDp=if(landscape)KeyboardMetrics.STRIP_LANDSCAPE else KeyboardMetrics.STRIP
    val example=typing.pinnedLayout?:SpeechPreferences(context).spoken.layout?:Spoken.English
    val hint=context.getString(R.string.keyboard_hint_hold)
    val renderer = remember { NextKeyRenderer() }
    val keyFaces = remember(paints) { Array(5) { KeyFace.of(paints, KeyShape.Plain, paints.key, paints.pressed, context.resources.displayMetrics.density) } }
    val labels = remember(paints) { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = paints.letterInk; typeface = KeyLook(context).font.typeface(context, KeyLook(context).weigh(400))
    } }
    val bounds = remember { RectF() }
    val description = stringResource(R.string.next_key_preview)
    var allowed by remember(context) { mutableStateOf(SceneMotionSetting.enabled(context)) }
    DisposableEffect(context) {
        val policy = SceneMotionSetting(context) { allowed = SceneMotionSetting.enabled(context) }
        policy.start(); onDispose { policy.stop() }
    }
    var elapsed by remember { mutableLongStateOf(Long.MAX_VALUE) }
    LaunchedEffect(look, replay, allowed) {
        if (!allowed || look.motion == HintMotion.Still) { elapsed = Long.MAX_VALUE; return@LaunchedEffect }
        val start = withFrameNanos { it }; elapsed = 0
        while (elapsed < look.motion.durationMs) withFrameNanos { elapsed = (it - start) / 1_000_000L }
    }
    Canvas(Modifier.padding(horizontal = 12.dp).fillMaxWidth().height((104f+editDp+stripDp).dp).clip(RoundedCornerShape(16.dp))
        .background(Color(palette.keyboard)).semantics { contentDescription = description }) {
        val edit=editDp.dp.toPx();val strip=stripDp.dp.toPx()
        previewRails(rails,RailState.Suggestions,palette,painters,words,density,edit,strip,paints.google,Themes.gboard(context),keyLook.phoneIcons,landscape,false,example,hint,
            sideFont=sideFont,centerFont=centerFont,wordsPreview=suggestionPreview,knob=paints.knob)
        val bars=edit+strip
        val gap = 5.dp.toPx(); val width = (size.width - 6 * gap) / 5; val height = minOf(62.dp.toPx(), size.height - bars - 2 * gap)
        val top = bars+(size.height - bars-height) / 2f
        if (width <= 0f || height <= 0f) return@Canvas
        drawIntoCanvas { target ->
            val canvas = target.nativeCanvas
            labels.textSize = minOf(24.dp.toPx(), width * .45f)
            "QWERT".forEachIndexed { index, label ->
                val left = gap + index * (width + gap)
                keyFaces[index].setBounds(left.toInt(), top.toInt(), (left + width).toInt(), (top + height).toInt()); keyFaces[index].draw(canvas)
                canvas.drawText(label.toString(), left + width / 2, top + height / 2 + ((keyFaces[index] as? ly.anoma.hex.own.KnobFace)?.labelShift()?:0f) - (labels.ascent() + labels.descent()) / 2, labels)
                if (index == 2) {
                    bounds.set(left, top, left + width, top + height)
                    renderer.draw(canvas, bounds, density, if (paints.borders) paints.silhouette else Silhouette.Classic, paints.detail,
                        if (paints.borders) paints.corner * density else 10f * density, look, HintFrame.at(look.motion, elapsed, allowed),
                        palette.accent, if (paints.borders) paints.key else android.graphics.Color.TRANSPARENT,
                        paints.letterInk, palette.keyboard)
                }
            }
        }
    }
}
