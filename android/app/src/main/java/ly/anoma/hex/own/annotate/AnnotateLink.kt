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
    class Live(val id: String, val began: Long, val writing: Boolean, val paused:Boolean=false)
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

    /** What a tap on the tile or the keyboard's button asks [AnnotateActivity] for. */
    val next get() = live.let { if (it == null) AnnotateActivity.START else if (it.writing) null else AnnotateActivity.STOP }

    fun tell(context: Context, now: Live?) {
        live = now
        call()
        runCatching { TileService.requestListeningState(context, ComponentName(context, AnnotateTile::class.java)) }
    }
    fun draws(now: AnnotateInk?) { ink = now; call() }
    fun covers(now: Int) { if (now == covered) return; covered = now; if (live != null) call() }
    private fun call() = heard.toList().forEach { it() }
}
