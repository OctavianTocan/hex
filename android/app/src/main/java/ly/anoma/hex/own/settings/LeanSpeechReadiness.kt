package ly.anoma.hex.own

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.Action
import ly.anoma.hex.Entry
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore.State

/** Actual missing support behind the current choice. No automatic download
 * on opening settings or listening. Explicit download uses the same pinned
 * HTTPS, Wi-Fi-first, SHA/length/atomic installation as other local models. */
@Composable
internal fun LeanSpeechReadiness(){
    val context=LocalContext.current
    val chosen=Models.chosen(context)
    val dependencies=LeanSpeechAssets.needs(context,chosen).filterNot{it.bundled(context)}
    if(dependencies.isEmpty())return
    LaunchedEffect(dependencies){dependencies.forEach{it.store.refresh(context)}}
    for(asset in dependencies)key(asset.path){
        val state by asset.store.state.collectAsState()
        val name=stringResource(asset.name)
        val title="$name · ${android.text.format.Formatter.formatShortFileSize(context,asset.store.size)}"
        Entry(title,FileStatus(state),noteLines=Int.MAX_VALUE)
        if(state==State.Available)Action(stringResource(R.string.model_download)){asset.store.download(context)}
        else Downloading(asset.store,state,name){asset.store.delete(context)}
    }
}
