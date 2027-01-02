package ly.anoma.hex.own

import ly.anoma.hex.startTypedForeground
import ly.anoma.hex.immediateForeground
import ly.anoma.hex.newMediaRecorder
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaRecorder
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import java.io.File
import ly.anoma.hex.R

/** Owns one microphone only after an explicit local request; the IME is free to close. Pause really closes the
 * microphone and the next explicit Resume starts another AAC segment. Every completed segment stays local. */
class AudioAttachmentService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var id: String? = null
    private var clock: CaptureClock? = null
    private var lease: RecordingLease? = null
    private var recorder: MediaRecorder? = null
    private var part: File? = null
    private var index = 0
    private val parts = mutableListOf<File>()
    private var dock: RecordingOverlay? = null
    private var anywhereDock=false
    private var retryDockAt = 0L
    private var finishing = false
    private var began = 0L
    private val guard = object : Runnable {
        override fun run() {
            if (id == null || finishing) return
            if (!visible(this@AudioAttachmentService) || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
                elapsed() >= MAX_MS || SystemClock.elapsedRealtime() - began >= MAX_WALL_MS) { finish(); return }
            syncDock()
            main.postDelayed(this, 500)
        }
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val requested = intent?.getStringExtra(ID)
        val action = intent?.action
        if (action == START && requested != null && id == null && AudioAttachmentLink.claim(requested)) begin(requested)
        else if (requested != null && id == requested && !finishing) when (action) {
            PAUSE -> if (clock?.state == CaptureClock.State.Recording) pause()
            RESUME -> if (clock?.state == CaptureClock.State.Paused) resume()
            STOP -> finish()
            DISCARD -> discard()
            SHOW -> notifyAgain()
        }
        if (id == null) stopSelf(startId)
        return START_NOT_STICKY
    }
    private fun begin(owner: String) {
        id = owner; began = SystemClock.elapsedRealtime()
        if (!visible(this) || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return failed(R.string.audio_permission)
        // A foreground microphone cannot be obtained merely because an IME is active. Android can reject the
        // while-in-use start; leave an explicit visible Activity retry instead of attempting a hidden workaround.
        try { startTypedForeground(NOTE, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) }
        catch (_: RuntimeException) { return failed(R.string.audio_foreground_failed) }
        lease = RecordingLease.take(this) ?: return failed(R.string.audio_busy)
        if (cacheDir.usableSpace < 10 * 1024 * 1024L) return failed(R.string.audio_record_failed)
        AudioAttachmentFiles.sweep(this)
        if (!openPart()) return failed(R.string.audio_record_failed)
        clock = CaptureClock(SystemClock.elapsedRealtime()); update(AudioAttachmentLink.Phase.Recording)
        syncDock(); main.post(guard); notifyAgain()
    }
    /** A visible keyboard/review has the controls; only promote the compact overlay when that view disappears.
     * Notification Stop remains available independently throughout the foreground session. */
    private fun syncDock() {
        val owner = id ?: return
        if (finishing || AudioAttachmentLink.controlsShown(owner) || !Settings.canDrawOverlays(this)) {
            dock?.close(); dock = null; retryDockAt = 0; return
        }
        if (dock?.showing == true || SystemClock.elapsedRealtime() < retryDockAt) return
        retryDockAt = SystemClock.elapsedRealtime() + 5000
        dock = runCatching { RecordingOverlay(this,AnywhereAction.Audio,anywhereDock) { context ->
            RecorderDock(context, R.string.audio_attachment, ::elapsed, { clock?.state == CaptureClock.State.Paused },
                { if (clock?.state == CaptureClock.State.Paused) resume() else pause() }, ::finish, ::discard,
                level={if(finishing||clock?.state!=CaptureClock.State.Recording)null else runCatching{recorder?.maxAmplitude?.let{RecorderMeter.normalized(it)}}.getOrNull()})
        }.also { it.open();anywhereDock=it.fromAnywhere } }.getOrNull()
    }
    private fun openPart(): Boolean {
        val owner = id ?: return false
        val next = AudioAttachmentFiles.part(this, owner, index++)
        part = next
        return runCatching {
            newMediaRecorder().also { active ->
                recorder = active
                active.setAudioSource(MediaRecorder.AudioSource.MIC)
                active.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                active.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                active.setAudioChannels(1); active.setAudioSamplingRate(44100); active.setAudioEncodingBitRate(96000)
                active.setOutputFile(next.absolutePath)
                active.setOnErrorListener { failed, _, _ -> if (recorder === failed) finish() }
                active.prepare(); active.start()
            }
        }.isSuccess.also { if (!it) closePart(false) }
    }
    private fun closePart(keep: Boolean) {
        val active = recorder; recorder = null; val file = part; part = null
        if (active == null) { file?.delete(); return }
        val saved = runCatching { active.stop() }.isSuccess
        runCatching { active.release() }
        if (file != null) {
            val ready = if (keep && saved) AudioAttachmentFiles.completed(file) else null
            if (ready != null) parts += ready else file.delete()
        }
    }
    private fun elapsed() = clock?.elapsed(SystemClock.elapsedRealtime()) ?: 0L
    private fun update(phase: AudioAttachmentLink.Phase, files: List<File> = emptyList(), problem: Int = 0) {
        val owner = id ?: return
        AudioAttachmentLink.update(AudioAttachmentLink.Take(owner, phase, elapsed(), files = files, problem = problem))
    }
    private fun pause() {
        if (clock?.pause(SystemClock.elapsedRealtime()) != true || finishing) return
        closePart(true); update(AudioAttachmentLink.Phase.Paused); notifyAgain()
    }
    private fun resume() {
        if (finishing || clock?.state != CaptureClock.State.Paused) return
        if (!visible(this) || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || !openPart()) return finish()
        clock?.resume(SystemClock.elapsedRealtime()); update(AudioAttachmentLink.Phase.Recording); notifyAgain()
    }
    private fun finish() {
        val owner = id ?: return
        if (finishing) return
        finishing = true; main.removeCallbacks(guard); clock?.stop(SystemClock.elapsedRealtime()); closePart(true)
        dock?.close(); dock = null; lease?.close(); lease = null
        update(AudioAttachmentLink.Phase.Finishing); notifyAgain()
        if (parts.isEmpty()) return failed(R.string.audio_record_failed)
        val ready = parts.toList()
        Thread({
            val files = AudioAttachmentFiles.join(this, owner, ready)
            main.post {
                if (id == owner) {
                    update(AudioAttachmentLink.Phase.Ready, files, if (files.size > 1) R.string.audio_parts_kept else 0)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    if (visible(this)) getSystemService(NotificationManager::class.java).notify(READY_NOTE, readyNote(owner))
                    id = null; stopSelf()
                }
            }
        }, "h4x audio finish").start()
    }
    private fun discard() {
        val owner = id ?: return
        if (finishing) return
        finishing = true; closePart(false); parts.forEach(File::delete); parts.clear()
        AudioAttachmentLink.cleared(owner); leave()
    }
    private fun failed(problem: Int) {
        val owner = id ?: return
        AudioAttachmentLink.fail(owner, problem); leave()
    }
    private fun leave() {
        main.removeCallbacks(guard); closePart(false); dock?.close(); dock = null; lease?.close(); lease = null
        stopForeground(STOP_FOREGROUND_REMOVE); id = null; stopSelf()
    }
    override fun onDestroy() {
        val owner = id
        if (owner != null && !finishing) {
            clock?.stop(SystemClock.elapsedRealtime()); closePart(true)
            if (parts.isNotEmpty()) update(AudioAttachmentLink.Phase.Ready, parts.toList()) else AudioAttachmentLink.fail(owner, R.string.audio_record_failed)
        }
        main.removeCallbacks(guard); dock?.close(); lease?.close(); lease = null
        super.onDestroy()
    }
    private fun notifyAgain() { getSystemService(NotificationManager::class.java).notify(NOTE, note()) }
    private fun openIntent(owner: String) = PendingIntent.getActivity(this, 1,
        Intent(this, AudioAttachmentActivity::class.java).setData(Uri.parse("h4x-audio:$owner/review")), PendingIntent.FLAG_IMMUTABLE)
    private fun ask(owner: String, action: String) = PendingIntent.getService(this, 0,
        Intent(this, AudioAttachmentService::class.java).setAction(action).setData(Uri.parse("h4x-audio:$owner/$action")).putExtra(ID, owner), PendingIntent.FLAG_IMMUTABLE)
    private fun note(): Notification {
        val owner = id.orEmpty(); val held = clock?.state == CaptureClock.State.Paused
        val title = if (finishing) R.string.audio_finishing else if (clock == null) R.string.audio_starting else if (held) R.string.recording_paused else R.string.audio_recording
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle(getString(title))
            .setContentText(getString(R.string.audio_attachment)).setOngoing(true).setOnlyAlertOnce(true)
            .immediateForeground().setContentIntent(openIntent(owner)).setDeleteIntent(ask(owner, SHOW))
            .apply {
                if (!finishing) {
                    if (!held && clock != null) { setWhen(System.currentTimeMillis() - elapsed()); setUsesChronometer(true) }
                    addAction(Notification.Action.Builder(Icon.createWithResource(this@AudioAttachmentService, R.drawable.ic_mic),
                        getString(if (held) R.string.recording_resume else R.string.recording_pause), ask(owner, if (held) RESUME else PAUSE)).build())
                    addAction(Notification.Action.Builder(Icon.createWithResource(this@AudioAttachmentService, R.drawable.ic_own_stop), getString(R.string.audio_stop), ask(owner, STOP)).build())
                }
            }.build()
    }
    private fun readyNote(owner: String) = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mic)
        .setContentTitle(getString(R.string.audio_ready)).setContentText(getString(R.string.audio_review_note))
        .setContentIntent(openIntent(owner)).setAutoCancel(true).build()
    companion object {
        const val START = "ly.anoma.hex.audio.START"; const val STOP = "ly.anoma.hex.audio.STOP"
        const val PAUSE = "ly.anoma.hex.audio.PAUSE"; const val RESUME = "ly.anoma.hex.audio.RESUME"
        const val DISCARD = "ly.anoma.hex.audio.DISCARD"; const val ID = "audio-id"; private const val SHOW = "ly.anoma.hex.audio.SHOW"
        private const val CHANNEL = "audio-attachment"; private const val NOTE = 61; const val READY_NOTE = 62
        private const val MAX_MS = 5 * 60 * 1000L; private const val MAX_WALL_MS = 30 * 60 * 1000L
        fun visible(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.audio_attachment), NotificationManager.IMPORTANCE_LOW))
            return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }
    }
}
