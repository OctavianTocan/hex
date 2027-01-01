package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.R

/** One explicit Settings operation. Superseding/closing never commits a stale
 * selection or plays a late sample. The actual IME has no reference to this. */
internal class TonetteRequests(context:Context,private val scope:CoroutineScope) {
    private val app=context.applicationContext
    private var ticket=0L
    private var job:Job?=null
    var busy by mutableStateOf(false);private set
    var note by mutableIntStateOf(0);private set
    fun cancel(){ticket++;job?.cancel();job=null;busy=false;note=0}
    fun refused(){cancel();note=R.string.tonette_unavailable}
    fun changed(){cancel();note=R.string.tonette_choice_changed}

    fun choose(effects:List<Tonette.Effect>,preview:Tonette.Effect?=null,
               unchanged:()->Boolean,commit:(downloaded:Boolean)->Unit) {
        cancel()
        val needed=effects.distinctBy{it.sha256}
        fun finish(downloaded:Boolean) {
            if(unchanged())commit(downloaded) else note=R.string.tonette_choice_changed
        }
        // Bundled release, or already installed: the exact old local flow.
        if(needed.isEmpty()||TonetteAssets.hasBank(app)||needed.all{TonetteAssets.installed(app,it)!=null}) {
            finish(false);return
        }
        val mine=ticket;busy=true;note=R.string.tonette_downloading
        job=scope.launch {
            val ok=withContext(Dispatchers.IO){
                val task=currentCoroutineContext()
                try { needed.all{effect->task.ensureActive();TonetteAssets.explicitInstall(app,effect,preview){task.isActive}} }
                catch(_:Exception){task.ensureActive();false}
            }
            if(ticket!=mine)return@launch
            busy=false;note=0
            if(ok)finish(true) else note=R.string.tonette_download_failed
        }
    }

    /** The Listen tap authorizes this exact sample. Pending cache files are
     * removed even if a coroutine is cancelled between IO and main delivery. */
    fun preview(effect:Tonette.Effect,play:(Tonette.Effect)->Unit) {
        cancel()
        if(TonetteAssets.hasBank(app)||TonetteAssets.installed(app,effect)!=null){play(effect);return}
        val mine=ticket;busy=true;note=R.string.tonette_downloading
        job=scope.launch {
            var pending:java.io.File?=null
            try {
                val loaded=withContext(Dispatchers.IO){
                    val task=currentCoroutineContext()
                    try { TonetteAssets.explicitPreview(app,effect)?.also{pending=it.previewFile} }
                    catch(_:Exception){task.ensureActive();null}
                }
                if(ticket!=mine)return@launch
                busy=false;note=0
                if(loaded==null)note=R.string.tonette_download_failed
                else{play(loaded);pending=null}
            }finally{pending?.delete()}
        }
    }
}
