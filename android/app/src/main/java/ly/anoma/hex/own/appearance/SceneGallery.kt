package ly.anoma.hex.own

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import ly.anoma.hex.Label
import ly.anoma.hex.R

/** Only the chosen keyboard preview is alive; every gallery preview is a still rendering from the same renderer. */
@Composable
internal fun scenePreviewTime(scene: BackgroundScene, paused: Boolean, speed: Int): FloatState {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var visible by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> visible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        lifecycle.addObserver(observer); onDispose { lifecycle.removeObserver(observer) }
    }
    val time = remember(scene) { mutableFloatStateOf(4f) }
    LaunchedEffect(scene, paused, speed, visible) {
        if (!visible || !BackgroundFrames.moving(context, scene, paused)) { time.floatValue = 4f; return@LaunchedEffect }
        while (visible && BackgroundFrames.moving(context, scene, paused)) {
            time.floatValue = BackgroundFrames.time(context, scene, paused, speed)
            delay(BackgroundFrames.FRAME_MS)
        }
        time.floatValue = 4f
    }
    return time
}

@Composable
internal fun SceneGallery(selected: BackgroundScene, choose: (BackgroundScene) -> Unit) {
    val base = colorResource(R.color.keyboard); val accent = colorResource(R.color.accent)
    val context = LocalContext.current
    val baseInt = context.getColor(R.color.keyboard); val inkInt = context.getColor(R.color.ink); val accentInt = context.getColor(R.color.accent)
    Label(stringResource(R.string.scene_gallery), size = 17, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
    Label(stringResource(R.string.scene_description), size = 14, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 8.dp))
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val cols = if (maxWidth < 320.dp || LocalDensity.current.fontScale > 1.25f) 2 else 3
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BackgroundScene.entries.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (scene in row) {
                        val on = scene == selected; val shape = RoundedCornerShape(18.dp)
                        val painter = remember(scene, baseInt, inkInt, accentInt) { BackgroundPainter(scene, baseInt, inkInt, accentInt, 90, false) }
                        Column(Modifier.weight(1f).clip(shape).background(colorResource(if(on) R.color.sheet else R.color.page))
                            .border(if(on) 2.dp else 1.dp, if(on) accent else colorResource(R.color.rule), shape)
                            .selectable(selected = on, role = Role.RadioButton, onClick = { choose(scene) }).padding(6.dp)) {
                            Canvas(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(12.dp))) {
                                drawRect(base)
                                drawIntoCanvas { painter.draw(it.nativeCanvas,0f,0f,size.width,size.height,4.0f) }
                            }
                            Label(stringResource(scene.title), size = 14, lines = 2, weight = if(on) FontWeight.Bold else FontWeight.Medium, mod = Modifier.padding(horizontal = 4.dp, vertical = 7.dp))
                        }
                    }
                    repeat(cols-row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
