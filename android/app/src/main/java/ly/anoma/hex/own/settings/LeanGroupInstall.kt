package ly.anoma.hex.own

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import ly.anoma.hex.R

/** An explicit, exact shared optional data dependency; neither selection nor
 * playback is a side effect of completion. Until public readback activates
 * the route this button is absent, not a misleading no-op. */
@Composable internal fun LeanGroupInstall(group:String,ready:()->Unit){
    if(!V3AssetTransfer.available)return
    val context=LocalContext.current
    var bytes by remember(group){mutableLongStateOf(-1L)}
    var failed by remember(group){mutableStateOf(false)}
    var running by remember(group){mutableStateOf(false)}
    var attempt by remember(group){mutableIntStateOf(0)}
    val count=remember(group,attempt){MutableStateFlow(0L)}
    val received by count.collectAsState()
    val finished by rememberUpdatedState(ready)
    LaunchedEffect(group,running,attempt){
        bytes=withContext(Dispatchers.IO){LeanData.missingBytes(context,group)}
        if(!running)return@LaunchedEffect
        val success=withContext(Dispatchers.IO){
            val job=currentCoroutineContext()[Job]?:return@withContext false
            V3AssetTransfer.installGroup(context,group,{job.isActive}){n->count.value+=n}
        }
        failed=!success;running=false
        if(success)finished()
    }
    if(bytes<0L)return
    if(running){
        Text(stringResource(R.string.lean_typing_downloading,if(bytes>0L)(100L*received/bytes).toInt().coerceIn(0,99)else 0),style=MaterialTheme.typography.bodyMedium)
        TextButton(onClick={running=false}){Text(stringResource(R.string.home_cancel))}
    }else if(bytes>0L){
        if(failed)Text(stringResource(R.string.lean_typing_download_failed),style=MaterialTheme.typography.bodySmall)
        TextButton(onClick={failed=false;attempt++;running=true}){
            Text(stringResource(R.string.lean_data_download_size,android.text.format.Formatter.formatShortFileSize(context,bytes)))
        }
    }
}
