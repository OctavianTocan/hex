package ly.anoma.hex.own

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ly.anoma.hex.Action
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.own.hexColorResource as colorResource

/** Unlike a once-sampled preference, this tracks actual system motion/battery changes while
 * the settings page remains visible. Animation never silently overrides the Android policy. */
@Composable internal fun buddyMotionAllowed():Boolean {
    val context=LocalContext.current
    var allowed by remember(context){mutableStateOf(SceneMotionSetting.enabled(context))}
    DisposableEffect(context){
        val setting=SceneMotionSetting(context){allowed=SceneMotionSetting.enabled(context)}
        setting.start();onDispose{setting.stop()}
    }
    return allowed
}

/** A little collection, not a settings list with generic icons. The real gallery renderer draws
 * the same bodies, articulated motions and key marks as the real keyboard. */
@Composable internal fun BuddyGallery(selected:TypingBuddy,replay:Int,showReplay:Boolean,replayBoth:()->Unit,choose:(TypingBuddy)->Unit) {
    val context=LocalContext.current
    val moving=buddyMotionAllowed()
    val base=colorResource(R.color.sheet);val rule=colorResource(R.color.rule);val muted=colorResource(R.color.quiet)
    val light=context.hexLightBars()
    val tint=if(selected==TypingBuddy.Off)base else lerp(base,Color(selected.tint),if(light) .34f else .17f)
    val backdrop by animateColorAsState(targetValue=tint,animationSpec=tween(if(moving)260 else 0),label="buddy habitat")
    var retiring by remember{mutableStateOf<TypingBuddy?>(null)}
    fun select(next:TypingBuddy){
        if(next==selected){if(next!=TypingBuddy.Off)replayBoth();return}
        retiring=selected.takeUnless{it==TypingBuddy.Off}
        choose(next)
    }
    val elapsed=remember(selected,replay){mutableLongStateOf(0L)}
    LaunchedEffect(selected,replay,moving){
        if(!moving){retiring=null;elapsed.longValue=BuddyHabitat.DURATION;return@LaunchedEffect}
        val duration=if(selected==TypingBuddy.Off){if(retiring!=null)BuddyHabitat.RETIRE_MS else 0L}else BuddyHabitat.DURATION
        if(duration==0L){elapsed.longValue=BuddyHabitat.DURATION;return@LaunchedEffect}
        val start=android.os.SystemClock.uptimeMillis()
        while(android.os.SystemClock.uptimeMillis()-start<duration&&SceneMotionSetting.enabled(context)){
            androidx.compose.runtime.withFrameNanos{elapsed.longValue=android.os.SystemClock.uptimeMillis()-start}
            if(elapsed.longValue>=BuddyHabitat.RETIRE_MS)retiring=null
            delay(if(elapsed.longValue<2360L)20 else 48L)
        }
        retiring=null;elapsed.longValue=BuddyHabitat.DURATION
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(backdrop).padding(10.dp).selectableGroup(),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Label(stringResource(R.string.typing_buddies),size=20,weight=FontWeight.SemiBold)
                Label(stringResource(selected.description),size=14,muted=true,lines=Int.MAX_VALUE)
            }
            if(showReplay&&selected!=TypingBuddy.Off)Action(stringResource(R.string.own_replay),replayBoth)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns=if(maxWidth<308.dp||LocalDensity.current.fontScale>1.3f)2 else 3
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                for(row in TypingBuddy.entries.drop(1).chunked(columns))Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    for(buddy in row){
                        val on=buddy==selected
                        val hibernating=retiring==buddy
                        val outline by animateColorAsState(if(on)Color(if(light)buddy.shade else buddy.tint)else rule.copy(alpha=if(light)0f else .36f),
                            animationSpec=tween(if(moving)220 else 0),label="companion outline")
                        val corner by animateDpAsState(if(on)24.dp else 21.dp,animationSpec=tween(if(moving)240 else 0),label="companion corner")
                        val edge by animateDpAsState(if(on)2.dp else 1.dp,animationSpec=tween(if(moving)220 else 0),label="companion border")
                        val shape=RoundedCornerShape(corner)
                        val demo=remember(buddy,if(on)replay else -1){BuddyPreviewRun()}
                        val tile by animateColorAsState(if(on)lerp(base,Color(buddy.tint),if(light).04f else .08f)else base,
                            animationSpec=tween(if(moving)220 else 0),label="companion card")
                        Column(Modifier.weight(1f).clip(shape).background(tile).border(edge,outline,shape)
                            .selectable(on,role=Role.RadioButton){select(buddy)}.padding(9.dp),
                            horizontalAlignment=Alignment.CenterHorizontally){
                            Canvas(Modifier.fillMaxWidth().height(94.dp)){
                                // Only the active card reads the animation clock; the sleeping
                                // cards do not continuously redraw while one companion performs.
                                val frame=if(on||hibernating)elapsed.longValue else BuddyHabitat.DURATION
                                drawIntoCanvas{canvas->
                                    demo.gallery(canvas.nativeCanvas,buddy,size.width,size.height,frame,on,moving,hibernating,tile.toArgb(),muted.toArgb(),buddy.tint)
                                }
                            }
                            Label(stringResource(buddy.title),size=14,weight=if(on)FontWeight.SemiBold else FontWeight.Medium,
                                mod=Modifier.padding(top=2.dp,bottom=4.dp))
                        }
                    }
                    repeat(columns-row.size){Spacer(Modifier.weight(1f))}
                }
            }
        }
        // Keep turning the effect off as clear as turning one on, without adding a separate panel.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(base)){
            ChoiceRow(stringResource(R.string.buddy_off),selected=selected==TypingBuddy.Off){select(TypingBuddy.Off)}
        }
    }
    if(!moving&&selected!=TypingBuddy.Off){
        val reason=SceneMotionSetting.reason(context)
        if(reason!=0)Label(stringResource(reason),size=13,muted=true,mod=Modifier.padding(horizontal=8.dp))
    }
    Label(stringResource(R.string.typing_buddies_help),size=13,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
}
