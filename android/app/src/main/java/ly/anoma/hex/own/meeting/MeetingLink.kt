package ly.anoma.hex.own

import android.content.Context
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.content.ComponentName
import java.util.concurrent.Executors

/** What the keyboard and the app know of a meeting that records in the other process. It is told in a file, so nothing has to be
 * bound to it, and whether it is still true is asked of the lock. */
internal object MeetingLink {
    @Volatile var live: LiveMeeting? = null
        private set
    /** When a recorder last said that it is there, on [SystemClock.elapsedRealtime]. */
    @Volatile var seen = 0L
        private set
    /** Told on the main thread. */
    val heard = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "h4x meeting link").apply { isDaemon = true } }
    private var watch: FileObserver? = null
    private var dictating = false

    fun start(context: Context) {
        val app = context.applicationContext
        worker.execute {
            val store = MeetingStore(app)
            store.root.mkdirs()
            watch = object : FileObserver(store.root, FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or FileObserver.DELETE) {
                override fun onEvent(event: Int, path: String?) { if (path == MeetingStore.LIVE) look(app) }
            }.also { it.startWatching() }
        }
        look(app)
    }
    /** Also when the keyboard opens: a recorder that crashed leaves its file behind. */
    fun look(context: Context) {
        val app = context.applicationContext
        worker.execute {
            val now = runCatching { MeetingStore(app).live() }.getOrNull()
            if (now == null && live == null) return@execute
            live = now
            if (now != null) seen = SystemClock.elapsedRealtime()
            main.post { heard.forEach { it() } }
            runCatching { TileService.requestListeningState(app, ComponentName(app, MeetingTile::class.java)) }
        }
    }
    /** Dictation has the microphone, or gives it back. Only the main thread asks. */
    fun dictation(context: Context, on: Boolean) {
        if (on == dictating || on && live == null) return
        dictating = on
        MeetingService.send(context, if (on) MeetingService.DICTATING else MeetingService.DICTATED)
    }
}
