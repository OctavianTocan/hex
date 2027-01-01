package ly.anoma.hex.own

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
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
    Card {AnnotationMicSetting(revision)}
}

@Composable internal fun AnnotationMicSetting(revision:Int=0){
    val context=LocalContext.current;val look=remember(context){AnnotateLook(context)}
    var on by remember(revision){mutableStateOf(look.microphone)}
    Toggle(stringResource(R.string.annotate_start_microphone),stringResource(R.string.annotate_start_microphone_note),on,default=true){
        on=it;look.microphone=it
    }
}
