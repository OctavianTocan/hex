package ly.anoma.hex.own

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The annotation that is being made, for the keyboard, the tile and the screens. Only the main thread uses it. */
internal object AnnotateLink {
    /** [began] is on [android.os.SystemClock.elapsedRealtime]; once [writing] nothing is recorded any more. */
    class Live(val id: String, val began: Long, val writing: Boolean, val paused:Boolean=false,val micMuted:Boolean=false)
    @Volatile var memoryCaptureActive=false;private set
    var live by mutableStateOf<Live?>(null)
        private set
    /** There while the pen is out. */
    var ink: AnnotateInk? = null
        private set
    /** How much of the screen's bottom h4x's keyboard takes. */
    var covered = 0
        private set
    var controlsVisible=false
        private set
    fun controls(on:Boolean){if(controlsVisible!=on){controlsVisible=on;call()}}
    val heard = LinkedHashSet<() -> Unit>()
    private var enableMic:Pair<String,()->Boolean>?=null
    fun microphone(id:String,enable:()->Boolean){enableMic=id to enable}
    fun clearMicrophone(id:String?){if(enableMic?.first==id)enableMic=null}
    // Only the explicit, resumed microphone Activity calls this. The service
    // upgrades its foreground type synchronously before opening AudioRecord.
    fun unmuteFromVisible(id:String):Boolean = live?.let { now ->
        if(now.id!=id||now.writing||!now.micMuted)return@let false
        enableMic?.takeIf{it.first==id}?.second?.invoke()==true
    }?:false
    fun requestMic(context:Context,id:String){
        runCatching{context.startActivity(AnnotateMicActivity.intent(context,id))}
            .onFailure{android.widget.Toast.makeText(context,ly.anoma.hex.R.string.annotate_mic_unavailable,android.widget.Toast.LENGTH_LONG).show()}
    }

    fun tell(context: Context, now: Live?) {
        memoryCaptureActive=now!=null
        live = now
        call()
        runCatching { TileService.requestListeningState(context, ComponentName(context, AnnotateTile::class.java)) }
    }
    fun draws(now: AnnotateInk?) { ink = now; call() }
    fun covers(now: Int) { if (now == covered) return; covered = now; if (live != null) call() }
    private fun call() = heard.toList().forEach { it() }
}
