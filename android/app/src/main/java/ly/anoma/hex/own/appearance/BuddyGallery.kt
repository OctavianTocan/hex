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
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R

/** The actual keyboard preview stays above this gallery. A choice replays a few ordinary preview keystrokes. */
@Composable
internal fun BuddyGallery(selected:TypingBuddy, choose:(TypingBuddy)->Unit) {
    Label(stringResource(R.string.typing_buddies_help), size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
    Card { Entry(stringResource(R.string.buddy_off),stringResource(R.string.buddy_off_help), value=if(selected==TypingBuddy.Off) "✓" else "",action={ choose(TypingBuddy.Off) }) }
    Label(stringResource(selected.description),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=8.dp))
    val painter=remember{BuddyPainter()}
    val context=LocalContext.current
    val pulse=remember(selected){mutableFloatStateOf(1f)}
    LaunchedEffect(selected){
        if(selected==TypingBuddy.Off)return@LaunchedEffect
        val start=android.os.SystemClock.uptimeMillis();var progress=0f
        while(progress<1f&&SceneMotionSetting.enabled(context)){
            androidx.compose.runtime.withFrameNanos{progress=((android.os.SystemClock.uptimeMillis()-start)/BuddyPainter.DURATION.toFloat()).coerceIn(0f,1f);pulse.floatValue=progress}
            delay(BuddyPainter.FRAME)
        }
        pulse.floatValue=1f
    }
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns=if(maxWidth<320.dp||LocalDensity.current.fontScale>1.3f)2 else 3
        Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
            for(row in TypingBuddy.entries.drop(1).chunked(columns)) Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                for(buddy in row){
                    val on=buddy==selected;val shape=RoundedCornerShape(18.dp)
                    Column(Modifier.weight(1f).clip(shape).background(colorResource(R.color.sheet))
                        .border(if(on)2.dp else 1.dp,if(on)colorResource(R.color.accent) else colorResource(R.color.rule),shape)
                        .selectable(on,role=Role.RadioButton){choose(buddy)}.padding(9.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                        Canvas(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(12.dp))) {
                            drawRect(Color(buddy.tint).copy(alpha=.16f))
                            drawIntoCanvas{
                                val t=if(on)pulse.floatValue else 1f
                                val half=minOf(size.width,size.height)*.31f
                                if(t<1f)painter.draw(it.nativeCanvas,buddy,size.width,size.height,half,size.width*.20f,size.height*.76f,t,size.width*.56f,size.height*.43f)
                                else painter.portrait(it.nativeCanvas,buddy,size.width/2,size.height/2,half)
                            }
                        }
                        Label(stringResource(buddy.title),size=14,weight=if(on)FontWeight.Bold else FontWeight.Medium,mod=Modifier.padding(top=6.dp,bottom=3.dp))
                    }
                }
                repeat(columns-row.size){Spacer(Modifier.weight(1f))}
            }
        }
    }
}
