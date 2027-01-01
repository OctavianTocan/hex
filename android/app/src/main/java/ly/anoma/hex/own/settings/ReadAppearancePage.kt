package ly.anoma.hex.own

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.ReadBar

/** Read-aloud uses its own appearance, and the sample is synthetic. Only an explicit
 * voice audition in the Model hub makes sound. */
@Composable
internal fun ReadAppearancePage(models: () -> Unit) {
    val context = LocalContext.current
    var look by remember { mutableStateOf(ReadLook.from(context)) }
    fun set(next: ReadLook) { look=next;next.save(context) }
    val language=context.resources.configuration.locales[0].language
    val sentence=voiceSample(language)
    val words=remember(sentence){sentence.split(Regex("\\s+")).size.coerceAtLeast(1)}
    var playing by remember { mutableStateOf(true) }
    var word by remember { mutableIntStateOf(0) }
    LaunchedEffect(playing,words) {
        while(playing) {
            delay(340)
            word=(word+1)%words
        }
    }
    SettingsSection(stringResource(R.string.read_appearance_title))
    Card {
        AndroidView(factory = {
            ReadBar(it,stop={playing=false;word=0},toggle={playing=!playing})
        },modifier=Modifier.fillMaxWidth().padding(horizontal=6.dp).height(50.dp),update={bar->
            bar.setLook(look)
            bar.preview(sentence,word.toFloat()/words,playing,newWord=true)
        })
        Label(stringResource(R.string.read_preview_visual),size=13,muted=true,mod=Modifier.padding(horizontal=16.dp,vertical=10.dp))
    }
    SettingsSection(stringResource(R.string.read_motion))
    Card(Modifier.selectableGroup()) {
        ReadMotion.entries.forEachIndexed { index, motion ->
            if(index!=0)Rule()
            ChoiceRow(stringResource(motion.title),selected=look.motion==motion,factory=motion==ReadMotion.Glow) {
                set(look.copy(motion=motion))
            }
        }
    }
    SettingsSection(stringResource(R.string.read_rail_shape))
    Card(Modifier.selectableGroup()) {
        ReadRailShape.entries.forEachIndexed { index, shape ->
            if(index!=0)Rule()
            ChoiceRow(stringResource(shape.title),selected=look.shape==shape,factory=shape==ReadRailShape.Capsule) {
                set(look.copy(shape=shape))
            }
        }
    }
    SettingsSection(stringResource(R.string.read_progress_color))
    Card(Modifier.selectableGroup()) {
        ReadColor.entries.forEachIndexed { index, color ->
            if(index!=0)Rule()
            ChoiceRow(stringResource(color.title),selected=look.color==color,factory=color==ReadColor.Accent) {
                set(look.copy(color=color))
            }
        }
    }
    Card {
        Percent(R.string.read_text_size,look.size,ReadLook.TEXT_SIZE,{set(look.copy(size=it))},done={})
    }
    Card {
        Entry(stringResource(R.string.read_models),stringResource(R.string.read_models_note),action=models)
    }
}
