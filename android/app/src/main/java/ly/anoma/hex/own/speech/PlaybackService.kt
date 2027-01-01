package ly.anoma.hex.own

import ly.anoma.hex.startTypedForeground
import ly.anoma.hex.immediateForeground
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import ly.anoma.hex.R

/** Only an explicitly started, still-visible editor reader can hold this process-local authorization. No words,
 * app identities or editor information are put into a service intent, notification or storage. */
internal object Playback {
    private val main = Handler(Looper.getMainLooper())
    private val rules = PlaybackRules(SystemClock.elapsedRealtimeNanos())
    private class Reader(val ticket: Long, val ready: () -> Unit, val ended: (Boolean) -> Unit, val title: Int, val detail: Int) {
        var service: PlaybackService? = null
        var timeout: Runnable? = null
    }
    private var reader: Reader? = null

    fun start(context: Context, ready: () -> Unit, ended: (Boolean) -> Unit, title: Int = R.string.read_aloud, detail: Int = R.string.read_note): Long {
        val prior = reader
        val next = Reader(rules.open(), ready, ended, title, detail)
        reader = next
        if (prior != null) { prior.timeout?.let(main::removeCallbacks); prior.ended(true); prior.service?.retire(prior.ticket) }
        // A current IME can launch a foreground service. Playback, unlike capture, needs no microphone grant.
        try { context.applicationContext.startForegroundService(PlaybackService.intent(context, next.ticket)) }
        catch (_: RuntimeException) { main.post { finish(next.ticket, true) }; return next.ticket }
        next.timeout = Runnable { finish(next.ticket, true) }.also { main.postDelayed(it, 4_000L) }
        return next.ticket
    }
    fun labels(ticket: Long): Pair<Int, Int> = reader?.takeIf { it.ticket == ticket }?.let { it.title to it.detail } ?: (R.string.read_aloud to R.string.read_note)
    fun owns(ticket: Long) = rules.owns(ticket)
    fun started(ticket: Long) = rules.started(ticket)
    fun ready(ticket: Long, service: PlaybackService) {
        val current = reader ?: return
        if (current.ticket != ticket || !rules.ready(ticket)) return
        current.timeout?.let(main::removeCallbacks); current.timeout = null
        current.service = service
        runCatching { current.ready() }.onFailure { finish(ticket, true) }
    }
    fun finish(ticket: Long, failed: Boolean) {
        val current = reader ?: return
        if (current.ticket != ticket) return
        close(ticket)
        current.ended(failed)
    }
    fun close(ticket: Long) {
        val current = reader ?: return
        if (!rules.close(ticket)) return
        reader = null
        current.timeout?.let(main::removeCallbacks)
        current.service?.retire(ticket)
    }
}

/** Media playback foreground service for the current IME only, not a recorder or persistent background reader.
 * Android 17 can suppress background audio/focus even on older targets. Start this normally as the visible IME
 * receives the Read aloud tap; if Android refuses, the UI explains that playback is unavailable. */
class PlaybackService : Service() {
    private var ticket = 0L
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val wanted = intent?.getLongExtra(TICKET, 0) ?: 0L
        if (intent?.action == STOP) {
            if (wanted == ticket && Playback.owns(wanted)) Playback.finish(wanted, false)
            if (ticket == 0L) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action != START || wanted == 0L) { if (ticket == 0L) stopSelf(startId); return START_NOT_STICKY }
        // A canceled start still balances startForegroundService promptly, without granting playback. Do not retire a
        // newer active service for a stale command. Notifications contain only the generic action and opaque ticket.
        if (!Playback.owns(wanted) && ticket != 0L && Playback.owns(ticket)) return START_NOT_STICKY
        ticket = wanted
        try { startTypedForeground(NOTE, note(wanted), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) }
        catch (_: RuntimeException) { Playback.finish(wanted, true); retire(wanted, startId); return START_NOT_STICKY }
        if (Playback.owns(wanted)) Playback.ready(wanted, this) else retire(wanted, startId)
        return START_NOT_STICKY
    }
    internal fun retire(owner: Long, startId: Int? = null) {
        if (ticket != owner) return
        ticket = 0; runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        if (startId == null) stopSelf() else stopSelf(startId)
    }
    override fun onDestroy() {
        val old = ticket; ticket = 0
        super.onDestroy()
        if (old != 0L) Playback.finish(old, true)
    }
    private fun note(owner: Long): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.read_aloud), NotificationManager.IMPORTANCE_LOW))
        val stop = Intent(this, PlaybackService::class.java).setAction(STOP).setData(Uri.parse("h4x:read/$owner")).putExtra(TICKET, owner)
        val action = PendingIntent.getService(this, 0, stop, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val (title, detail) = Playback.labels(owner)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.h4x_brand_mark).setContentTitle(getString(title))
            .setContentText(getString(detail)).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_SECRET)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_cancel), getString(R.string.read_stop), action).build()).build()
    }
    companion object {
        private const val START = "h4x.read.start"
        private const val STOP = "h4x.read.stop"
        private const val TICKET = "ticket"
        private const val CHANNEL = "h4x.read"
        private const val NOTE = 8021
        internal fun intent(context: Context, ticket: Long) = Intent(context, PlaybackService::class.java).setAction(START).putExtra(TICKET, ticket)
    }
}
