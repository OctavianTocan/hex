package ly.anoma.hex.own

import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import ly.anoma.hex.R

/** Full builds continue straight through; a future asset-only bootstrap must
 * never describe missing offline models as installed. The hosted provider is
 * not enabled until its exact data is published and verified. Only the user's
 * explicit Download action can start a selected-group install. */
@Composable
internal fun LeanTypingReadiness(){
    val context=LocalContext.current
    val chosen=LeanTyping.selectedGroups(context)
    var missing by remember(chosen){mutableStateOf<Pair<List<String>,Long>?>(null)}
    var running by remember(chosen){mutableStateOf(false)}
    var failed by remember(chosen){mutableStateOf(false)}
    var attempt by remember(chosen){mutableIntStateOf(0)}
    val count=remember(chosen,attempt){MutableStateFlow(0L)}
    val received by count.collectAsState()
    LaunchedEffect(chosen,running,attempt){
        val selection=withContext(Dispatchers.IO){
            val absent=LeanTyping.missing(context)
            absent to absent.sumOf{if(V3AssetTransfer.available)V3AssetTransfer.missingBytes(context,it)else LeanData.missingBytes(context,it)}
        }
        missing=selection
        if(!running)return@LaunchedEffect
        if(!V3AssetTransfer.available){running=false;return@LaunchedEffect}
        count.value=0L
        val success=withContext(Dispatchers.IO){
            val job=currentCoroutineContext()[Job]?:return@withContext false
            val wanted={job.isActive&&LeanTyping.selectedGroups(context)==chosen}
            selection.first.all{group->wanted()&&V3AssetTransfer.installGroup(context,group,wanted){n->count.value+=n}}&&
                wanted()&&LeanTyping.missing(context).isEmpty()
        }
        failed=!success
        running=false
    }
    val (absent,bytes)=missing?:return
    if(absent.isEmpty())return
    val language=absent.filter{it.startsWith("dictionary-")||it.startsWith("phrase-")}
        .map{it.substringAfter('-')}.distinct().map{java.util.Locale.forLanguageTag(it).getDisplayLanguage(context.resources.configuration.locales[0])}
    Text(stringResource(R.string.lean_typing_missing),style=MaterialTheme.typography.titleSmall)
    if(bytes>0)Text(stringResource(R.string.lean_typing_required_size,android.text.format.Formatter.formatShortFileSize(context,bytes)),style=MaterialTheme.typography.bodyMedium)
    if(language.isNotEmpty())Text(language.joinToString(", "),style=MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.lean_typing_missing_detail),style=MaterialTheme.typography.bodySmall)
    if(V3AssetTransfer.available){
        if(running){
            val percent=if(bytes>0)(100L*received/bytes).toInt().coerceIn(0,99)else 0
            Text(if(bytes>0L)stringResource(R.string.lean_typing_downloading,percent)else stringResource(R.string.lean_data_installing_cached),style=MaterialTheme.typography.bodyMedium)
            TextButton(onClick={running=false}){Text(stringResource(R.string.home_cancel))}
        }else{
            if(failed)Text(stringResource(R.string.lean_typing_download_failed),style=MaterialTheme.typography.bodySmall)
            TextButton(onClick={failed=false;attempt++;running=true}){Text(stringResource(if(bytes>0L)R.string.model_download else R.string.lean_data_install_cached))}
        }
    }
}
