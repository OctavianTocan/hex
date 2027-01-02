package ly.anoma.hex.own

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import ly.anoma.hex.Action
import ly.anoma.hex.ChoiceRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.Card
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle

@Composable internal fun RecorderLookRows(revision:Int){
    val context=LocalContext.current;val look=remember{RecorderLook(context)}
    var width by remember(revision){mutableIntStateOf(look.width)};var opacity by remember(revision){mutableIntStateOf(look.opacity)}
    Card{
        Label(stringResource(R.string.recording_compact_note),size=14,muted=true,lines=Int.MAX_VALUE,mod=androidx.compose.ui.Modifier.padding(horizontal=16.dp,vertical=10.dp))
        Percent(R.string.recording_compact_width,width,RecorderLook.WIDTH,{width=it},unit=R.string.recording_width_dp,default=RecorderLook.DEFAULT){look.width=width}
        Rule();Percent(R.string.recording_compact_opacity,opacity,RecorderLook.OPACITY,{opacity=it},default=100){look.opacity=opacity}
    }
    RecorderStyleControls(revision,width,opacity)
    Card {AnnotationMicSetting(revision);Rule();AnnotationVideoSetting(revision);Rule();Label(stringResource(R.string.annotate_pen_how),size=13,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=16.dp,vertical=10.dp))}
    AnnotationShareSettings()
}

@Composable internal fun AnnotationMicSetting(revision:Int=0){
    val context=LocalContext.current;val look=remember(context){AnnotateLook(context)}
    var on by remember(revision){mutableStateOf(look.microphone)}
    Toggle(stringResource(R.string.annotate_start_microphone),stringResource(R.string.annotate_start_microphone_note),on,default=true){
        on=it;look.microphone=it
    }
}

@Composable internal fun AnnotationVideoSetting(revision:Int=0){
    val context=LocalContext.current;val look=remember{AnnotateLook(context)}
    var video by remember(revision){mutableStateOf(look.video)}
    Toggle(stringResource(R.string.annotate_video),stringResource(R.string.annotate_video_note),video,default=false){video=it;look.video=it}
}

/** Both settings entry points edit one recorder appearance preference. */
@Composable internal fun RecorderStyleControls(revision:Int=0,width:Int?=null,opacity:Int?=null){
    val context=LocalContext.current;val look=remember(context){RecorderLook(context)}
    var style by remember(revision){mutableStateOf(look.style)}
    val preview=remember(context){RecorderPreviewHost(context)}
    Card{
        Label(stringResource(R.string.recorder_style),size=17,mod=Modifier.padding(horizontal=16.dp,vertical=8.dp))
        AndroidView(factory={preview},update={it.refresh(width,opacity)},modifier=Modifier.fillMaxWidth().height(80.dp).background(hexColorResource(R.color.keyboard)))
        Rule();Label(stringResource(R.string.recorder_preview_note),size=13,muted=true,mod=Modifier.padding(horizontal=16.dp,vertical=8.dp))
        Action(stringResource(R.string.recorder_preview_replay)){preview.replay()}
        RecorderStyle.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),stringResource(item.note),selected=style==item,factory=item==RecorderStyle.Classic){style=item;look.style=item;preview.replay()}}
    }
}
