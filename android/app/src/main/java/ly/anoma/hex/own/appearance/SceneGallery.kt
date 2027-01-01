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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import ly.anoma.hex.own.hexColorResource as colorResource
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

/** Lifecycle-bound clock for the visible settings preview and the selected gallery tile. Changes to battery saver or
 * animation scale resume or stop it immediately; the draw phase alone reads the time, not the whole settings UI. */
@Composable
internal fun scenePreviewTime(scene:BackgroundScene,paused:Boolean,speed:Int,onScreen:Boolean=true):FloatState {
    val context=LocalContext.current;val lifecycle=LocalLifecycleOwner.current.lifecycle
    var visible by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
    var enabled by remember(context){mutableStateOf(SceneMotionSetting.enabled(context))}
    DisposableEffect(lifecycle,context){
        val policy=SceneMotionSetting(context){enabled=SceneMotionSetting.enabled(context)}
        val observer=LifecycleEventObserver{_,_->visible=lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED);if(visible)policy.start()else policy.stop()}
        lifecycle.addObserver(observer);if(visible)policy.start()
        onDispose{lifecycle.removeObserver(observer);policy.stop()}
    }
    val time=remember(scene){mutableFloatStateOf(4f)}
    LaunchedEffect(scene,paused,speed,visible,onScreen,enabled){
        val moving=scene!=BackgroundScene.Off&&!paused&&visible&&onScreen&&enabled
        if(!moving){time.floatValue=4f;return@LaunchedEffect}
        while(true){
            // Recompose only drawing, on a real frame, not from an unaligned timer.
            androidx.compose.runtime.withFrameNanos{time.floatValue=BackgroundFrames.time(context,scene,paused,speed)}
            delay(BackgroundFrames.FRAME_MS)
        }
    }
    return time
}

@Composable
internal fun SceneGallery(selected:BackgroundScene,paused:Boolean,speed:Int,strength:Int,choose:(BackgroundScene)->Unit) {
    val base = colorResource(R.color.keyboard); val accent = colorResource(R.color.accent)
    val context = LocalContext.current
    val baseInt = context.hexColor(R.color.keyboard); val inkInt = context.hexColor(R.color.ink); val accentInt = context.hexColor(R.color.accent)
    Label(stringResource(R.string.scene_gallery), size = 17, weight = FontWeight.Medium, mod = Modifier.padding(start = 7.dp, top = 8.dp))
    Label(stringResource(R.string.scene_description),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
    val reason=SceneMotionSetting.reason(context)
    if(selected!=BackgroundScene.Off&&reason!=0)Label(stringResource(reason),size=13,muted=true,mod=Modifier.padding(horizontal=8.dp))
    else if(selected!=BackgroundScene.Off&&!paused&&strength>0)Label(stringResource(R.string.scene_motion_live),size=13,muted=true,mod=Modifier.padding(horizontal=8.dp))
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val cols = if (maxWidth < 320.dp || LocalDensity.current.fontScale > 1.25f) 2 else 3
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BackgroundScene.entries.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (scene in row) {
                        val on = scene == selected; val shape = RoundedCornerShape(18.dp)
                        val painter=remember(scene,baseInt,inkInt,accentInt,on,strength){BackgroundPainter(scene,baseInt,inkInt,accentInt,if(on)strength else 90,false,vivid=true)}
                        var shown by remember(scene){mutableStateOf(false)}
                        val time=if(on)scenePreviewTime(scene,paused||strength==0,speed,shown)else null
                        Column(Modifier.weight(1f).clip(shape).background(colorResource(if(on) R.color.sheet else R.color.page))
                            .border(if(on) 2.dp else 1.dp, if(on) accent else colorResource(R.color.rule), shape)
                            .selectable(selected = on, role = Role.RadioButton, onClick = { choose(scene) }).padding(6.dp)) {
                            Canvas(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(12.dp)).onGloballyPositioned { pos->val rect=pos.boundsInWindow();shown=rect.width>1f&&rect.height>1f }) {
                                drawRect(base)
                                drawIntoCanvas { painter.draw(it.nativeCanvas,0f,0f,size.width,size.height,time?.floatValue?:4f) }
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
