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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ly.anoma.hex.Action
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.own.hexColorResource as colorResource

/** Unlike a once-sampled preference, this tracks actual system motion/battery changes while
 * the settings page remains visible. Animation never silently overrides the Android policy. */
@Composable internal fun buddyMotionAllowed():Boolean {
    val context=LocalContext.current;val lifecycle=LocalLifecycleOwner.current.lifecycle
    var visible by remember(lifecycle){mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
    var allowed by remember(context){mutableStateOf(SceneMotionSetting.enabled(context))}
    DisposableEffect(context,lifecycle){
        val setting=SceneMotionSetting(context){allowed=SceneMotionSetting.enabled(context)}
        val observer=LifecycleEventObserver{_,_->
            visible=lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if(visible){allowed=SceneMotionSetting.enabled(context);setting.start()}else setting.stop()
        }
        lifecycle.addObserver(observer);if(visible)setting.start()
        onDispose{lifecycle.removeObserver(observer);setting.stop()}
    }
    return visible&&allowed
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
    val awakenings=remember{BuddyGalleryAwakenings()}
    val visibleTiles=remember{mutableStateMapOf<TypingBuddy,Boolean>()}
    val galleryShown=visibleTiles.values.any{it}
    val selectedShown=visibleTiles[selected]==true
    val restClock=remember{mutableLongStateOf(android.os.SystemClock.uptimeMillis())}
    // Remember awake companions while this gallery is open. The only ambient wake-ups
    // are individual blink/sleep deadlines; closing or backgrounding the page cancels them.
    LaunchedEffect(selected,replay,moving,galleryShown){
        val start=android.os.SystemClock.uptimeMillis()
        awakenings.chooseReplay(selected.artwork,replay.toLong(),start);restClock.longValue=start
        if(!moving||!galleryShown)return@LaunchedEffect
        while(SceneMotionSetting.enabled(context)){
            val next=awakenings.delay(android.os.SystemClock.uptimeMillis())
            if(next<0)break
            delay(next)
            androidx.compose.runtime.withFrameNanos{restClock.longValue=android.os.SystemClock.uptimeMillis()}
        }
    }
    fun select(next:TypingBuddy){
        if(next==selected){if(next!=TypingBuddy.Off)replayBoth();return}
        choose(next)
    }
    val elapsed=remember(selected,replay){mutableLongStateOf(0L)}
    val played=remember(selected,replay){mutableStateOf(false)}
    LaunchedEffect(selected,replay,moving,selectedShown){
        if(!moving||selected==TypingBuddy.Off){elapsed.longValue=BuddyHabitat.DURATION;return@LaunchedEffect}
        if(!selectedShown){if(played.value)elapsed.longValue=BuddyHabitat.DURATION;return@LaunchedEffect}
        // Play a selection once. Scrolling it out of view cancels the demo;
        // scrolling back shows its settled portrait instead of replaying forever.
        if(played.value){elapsed.longValue=BuddyHabitat.DURATION;return@LaunchedEffect}
        played.value=true
        val duration=BuddyHabitat.DURATION
        val start=android.os.SystemClock.uptimeMillis()
        while(android.os.SystemClock.uptimeMillis()-start<duration&&SceneMotionSetting.enabled(context)){
            androidx.compose.runtime.withFrameNanos{elapsed.longValue=android.os.SystemClock.uptimeMillis()-start}
            delay(if(elapsed.longValue<BuddyHabitat.ACTIVE_PREVIEW_MS)BuddyPainter.FRAME else 48L)
        }
        elapsed.longValue=BuddyHabitat.DURATION
    }
    // A little species-coloured habitat that fades back to the app's sheet.
    // The cards remain quiet, solid reading surfaces in both palettes.
    val wash=Brush.verticalGradient(listOf(backdrop,lerp(backdrop,base,if(light).16f else .09f),lerp(backdrop,base,if(light).43f else .28f)))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(wash).padding(10.dp).selectableGroup(),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Label(stringResource(R.string.typing_buddies),size=20,weight=FontWeight.SemiBold)
                Label(stringResource(selected.description),size=14,muted=true,lines=Int.MAX_VALUE)
            }
            if(showReplay&&selected!=TypingBuddy.Off)Action(stringResource(R.string.own_replay),replayBoth)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns=if(maxWidth<308.dp||LocalDensity.current.fontScale>1.3f)2 else 3
            val cardWidth=(maxWidth-8.dp*(columns-1).toFloat())/columns.toFloat()
            // Give the same full toy portrait a little more breathing room on
            // unfolded/tablet cards, instead of leaving tiny figures stranded
            // in a very wide shallow tile. Narrow cards still have room to act.
            val stageHeight=(cardWidth*.80f).coerceIn(88.dp,128.dp)
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                for(row in TypingBuddy.entries.drop(1).chunked(columns))Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    for(buddy in row){
                        val on=buddy==selected
                        val outline by animateColorAsState(if(on)if(light)lerp(Color(buddy.shade),Color(buddy.tint),.42f)else Color(buddy.tint)else rule.copy(alpha=if(light)0f else .36f),
                            animationSpec=tween(if(moving)220 else 0),label="companion outline")
                        val corner by animateDpAsState(if(on)24.dp else 21.dp,animationSpec=tween(if(moving)240 else 0),label="companion corner")
                        val edge by animateDpAsState(if(on)2.dp else 1.dp,animationSpec=tween(if(moving)220 else 0),label="companion border")
                        val shape=RoundedCornerShape(corner)
                        // Each card keeps its warmed vector/gradient cache across selection and Replay.
                        val demo=remember(buddy){BuddyPreviewRun()}
                        val tile by animateColorAsState(if(on)lerp(base,Color(buddy.tint),if(light).04f else .08f)else base,
                            animationSpec=tween(if(moving)220 else 0),label="companion card")
                        Column(Modifier.weight(1f).clip(shape).background(tile).border(edge,outline,shape)
                            .selectable(on,role=Role.RadioButton){select(buddy)}.padding(vertical=9.dp),
                            horizontalAlignment=Alignment.CenterHorizontally){
                            Canvas(Modifier.fillMaxWidth().height(stageHeight).onGloballyPositioned { position->
                                val rect=position.boundsInWindow();val shown=rect.width>1f&&rect.height>1f
                                if(visibleTiles[buddy]!=shown)visibleTiles[buddy]=shown
                            }){
                                // Only the active visible card follows the demonstration clock;
                                // the rest share sparse blink/sleep deadlines.
                                val frame=if(on)elapsed.longValue else BuddyHabitat.DURATION
                                val kind=buddy.artwork?:return@Canvas
                                // Under a static Android motion policy the selected card is awake
                                // and every other portrait is settled, even immediately after Off.
                                val rest=if(on)0f else if(!moving)1f else awakenings.sleep(kind,restClock.longValue)
                                val blink=if(!moving)0f else awakenings.blink(kind,restClock.longValue)
                                drawIntoCanvas{canvas->
                                    demo.gallery(canvas.nativeCanvas,buddy,size.width,size.height,frame,on,moving,rest,blink,tile.toArgb(),muted.toArgb(),buddy.tint)
                                }
                            }
                            Label(stringResource(buddy.title),size=14,weight=if(on)FontWeight.SemiBold else FontWeight.Medium,muted=!on,
                                mod=Modifier.padding(start=5.dp,end=5.dp,top=2.dp,bottom=4.dp))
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
