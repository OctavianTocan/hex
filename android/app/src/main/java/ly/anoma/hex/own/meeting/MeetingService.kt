package ly.anoma.hex.own

import android.Manifest
import android.annotation.SuppressLint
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
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileLock
import ly.anoma.hex.R
import ly.anoma.hex.own.MeetingRules.Control
import ly.anoma.hex.own.MeetingRules.Hold
import ly.anoma.hex.own.MeetingRules.RATE
import ly.anoma.hex.speech.LocalSpeech
import ly.anoma.hex.speech.SpeechModel
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.SpokenText
import ly.anoma.hex.speech.VoiceTrack
import ly.anoma.hex.speech.speechSpan

/** Records a meeting from the phone's microphone and writes its words, in a process of its own, so that nothing the keyboard does
 * ends it. It starts only from [MeetingActivity], after a tap; it never starts itself again. One thread listens and one writes:
 * the listener never waits for the writer. */
class MeetingService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { MeetingStore(this) }
    private val monitor = Object()
    // Guarded by [monitor].
    private var control = Control()
    private var committed = 0L
    private var finished = false
    private var yielding = false
    private var silenced = false
    /** Until when somebody reads along, on [SystemClock.elapsedRealtime]. */
    private var watched = 0L
    private val gaps = ArrayList<MeetingGap>()

    private var meeting: Meeting? = null
    private var held: FileLock? = null
    private var began = 0L
    private var warned = false
    private val dictationOver = Runnable { change { it.release(Hold.Dictation) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (meeting == null) begin()
            FINISH -> intent.getStringExtra(ID)?.let { if (meeting == null) complete(it) }
            PAUSE -> change { it.hold(Hold.Person) }
            RESUME -> change { it.release(Hold.Person) }
            STOP -> change { it.stop() }
            DICTATING -> { change { it.hold(Hold.Dictation) }; main.removeCallbacks(dictationOver); main.postDelayed(dictationOver, MeetingRules.DICTATION_MS) }
            DICTATED -> { main.removeCallbacks(dictationOver); dictationOver.run() }
            WATCH -> synchronized(monitor) { watched = SystemClock.elapsedRealtime() + MeetingRules.WATCH_MS; monitor.notifyAll() }
            SHOW -> if (meeting != null) notifyAgain()
        }
        if (meeting == null) stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun begin() {
        // Android closes the app when a foreground service doesn't say so at once, also one that then can't record.
        began = SystemClock.elapsedRealtime()
        try { startForeground(NOTE, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) } catch (_: RuntimeException) { return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            !visible(this) || filesDir.usableSpace < MeetingRules.START_ROOM) return leave()
        held = store.lock()
        val new = store.create(System.currentTimeMillis())
        meeting = new
        tell()
        Thread({ listen(new.id) }, "h4x meeting").start()
        write(new.id, 0)
    }

    /** The words that a crash, a full memory or Android's time limit left unwritten. The microphone stays closed. */
    private fun complete(id: String) {
        began = SystemClock.elapsedRealtime()
        control = Control(stopping = true)
        try {
            startForeground(NOTE, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE)
        } catch (_: RuntimeException) { return }
        held = store.lock()
        val old = store.read(id) ?: return leave()
        val samples = MeetingRules.repair(store.audio(id))
        val open = old.with(MeetingState.Transcribing, old.endedAt ?: (old.startedAt + samples * 1000 / RATE), samples)
        store.save(open)
        meeting = open
        gaps += old.gaps
        committed = samples; finished = true
        tell()
        write(id, store.mend(id).lastOrNull()?.to ?: 0)
    }

    private fun change(by: (Control) -> Control) {
        synchronized(monitor) {
            val next = by(control)
            if (next == control) return
            control = next
            monitor.notifyAll()
        }
        if (meeting != null) { tell(); notifyAgain() }
    }

    /** Fills the file. Every way out of here leaves a whole one behind and lets the writer finish. */
    @SuppressLint("MissingPermission")
    private fun listen(id: String) {
        var error: String? = null
        try {
            RandomAccessFile(store.audio(id), "rw").use { file ->
                file.write(MeetingRules.header(0))
                val block = ShortArray(RATE / 10)
                val bytes = ByteBuffer.allocate(block.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                var written = 0L
                var saved = SystemClock.elapsedRealtime()
                var record: AudioRecord? = null
                var reopened = false
                var wait = RETRY
                var why = "start"
                try {
                    while (true) {
                        val now = synchronized(monitor) { control }
                        if (now.stopping) break
                        if (!now.open) {
                            // Closed, not only ignored: Android's microphone sign goes out and dictation can have it.
                            record?.let(::close); record = null
                            why = if (Hold.Person in now.holds) "paused" else "dictation"
                            synchronized(monitor) { if (!control.open && !control.stopping) monitor.wait(1_000) }
                            if (limits(id)) break
                            continue
                        }
                        val mic = record ?: open()?.also { record = it; reopened = true }
                        val n = mic?.read(block, 0, block.size) ?: -1
                        if (n <= 0) {
                            // Taken away or not there yet: again and again, more slowly, for as long as the meeting lasts.
                            record?.let(::close); record = null
                            why = "microphone"
                            synchronized(monitor) { if (control.open) monitor.wait(wait) }
                            wait = (wait * 2).coerceAtMost(RETRY_MOST)
                            if (limits(id)) break
                            continue
                        }
                        wait = RETRY
                        val quiet = MeetingRules.gap(written, n, (SystemClock.elapsedRealtime() - began) * RATE / 1000, reopened)
                        if (quiet > 0) {
                            // Skipped, not written: the file system keeps no zeros.
                            synchronized(monitor) { gaps += MeetingGap(written * 1000 / RATE, quiet * 1000 / RATE, why) }
                            written += quiet
                        }
                        reopened = false
                        bytes.clear(); bytes.asShortBuffer().put(block, 0, n)
                        file.seek(MeetingRules.HEADER + written * 2)
                        file.write(bytes.array(), 0, n * 2)
                        written += n
                        synchronized(monitor) { committed = written; monitor.notifyAll() }
                        val time = SystemClock.elapsedRealtime()
                        if (time - saved >= SAVE_MS) {
                            saved = time
                            hush(mic?.activeRecordingConfiguration?.isClientSilenced == true, written)
                            file.seek(0); file.write(MeetingRules.header(written * 2)); file.fd.sync()
                            save(MeetingState.Recording, written)
                            if (limits(id)) break
                        }
                    }
                } finally {
                    record?.let(::close)
                    hush(false, written)
                    file.setLength(MeetingRules.HEADER + written * 2)
                    file.seek(0); file.write(MeetingRules.header(written * 2)); file.fd.sync()
                }
            }
        } catch (_: SecurityException) { error = getString(R.string.meeting_no_microphone)
        } catch (_: Exception) { error = getString(R.string.meeting_no_file) }
        synchronized(monitor) { control = control.stop(); finished = true; monitor.notifyAll() }
        runCatching { save(MeetingState.Transcribing, synchronized(monitor) { committed }, System.currentTimeMillis(), error) }
        main.post { tell(); notifyAgain() }
    }

    @SuppressLint("MissingPermission")
    private fun open(): AudioRecord? {
        val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = try {
            AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                // Five seconds, for a phone that is busy with something else.
                .setBufferSizeInBytes(maxOf(least, RATE * 2 * 5)).build()
        } catch (_: UnsupportedOperationException) { return null }
        try {
            if (record.state == AudioRecord.STATE_INITIALIZED) record.startRecording()
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) return record
        } catch (_: IllegalStateException) {}
        record.release()
        return null
    }
    private fun close(record: AudioRecord) { runCatching { record.stop() }; record.release() }

    private var hushedAt = -1L
    /** A call or another app has the microphone: Android sends silence, and the person should know. Only the listener's thread. */
    private fun hush(now: Boolean, written: Long) {
        if (now == (hushedAt >= 0)) return
        if (now) hushedAt = written else {
            synchronized(monitor) { gaps += MeetingGap(hushedAt * 1000 / RATE, (written - hushedAt) * 1000 / RATE, "taken") }
            hushedAt = -1
        }
        synchronized(monitor) { silenced = now }
        main.post { tell(); notifyAgain() }
    }

    private fun limits(id: String): Boolean {
        val lasted = SystemClock.elapsedRealtime() - began
        if (!warned && lasted >= MeetingRules.MOST_MS - MeetingRules.WARN_MS) { warned = true; main.post { notifyAgain() } }
        return lasted >= MeetingRules.MOST_MS || store.folder(id).usableSpace < MeetingRules.STOP_ROOM
    }

    private fun save(state: MeetingState, samples: Long, endedAt: Long? = null, error: String? = null) = synchronized(monitor) {
        val next = (meeting ?: return@synchronized).with(state, endedAt ?: meeting?.endedAt, samples, gaps.toList(), error)
        meeting = next
        store.save(next)
    }

    private fun write(id: String, from: Long) = Thread({ transcribe(id, from) }, "h4x meeting words").apply { priority = Thread.MIN_PRIORITY }.start()

    /** Writes the words of what the listener has put in the file, piece by piece. A piece that fails while the meeting goes on is
     * tried again with the next batch; at the end it is said, and the sound stays for another try. */
    private fun transcribe(id: String, start: Long) {
        val speech = LocalSpeech(applicationContext)
        val options = SpeechPreferences(this).options(false)
        var done = start
        var error: String? = null
        while (true) {
            val (ending, ready) = synchronized(monitor) {
                while (!finished && !yielding && committed - done <= if (reading()) MeetingRules.LIVE_PIECE.toLong() else MeetingRules.BATCH) monitor.wait()
                if (yielding) return@synchronized null
                finished to committed
            } ?: break
            error = null
            try {
                RandomAccessFile(store.audio(id), "r").use { file ->
                    while (synchronized(monitor) { !yielding }) {
                        val to = MeetingRules.cut(done, ready, ending, if (!ending && synchronized(monitor) { reading() }) MeetingRules.LIVE_PIECE else MeetingRules.PIECE) { a, b -> quietest(file, a, b) }
                        if (to < 0) break
                        val pcm = read(file, done, to)
                        val track = VoiceTrack(quietInput = false)
                        for (at in 0 until pcm.size - 639 step 640) track.observe(pcm, at, 640)
                        val text = if (track.edges.first < 0) "" else {
                            val span = speechSpan(track.edges.first, track.edges.last, pcm.size)
                            val part = pcm.copyOfRange(span.first, span.last + 1).let { if (it.size < RATE) it.copyOf(RATE) else it }
                            val heard = speech.decode(part, part.size, options)
                            SpokenText.format(checkNotNull(heard.text), heard.spoken?.let(options::writtenIn) ?: options)
                        }
                        store.append(id, MeetingRules.Line(done, to, text))
                        done = to
                    }
                }
            } catch (why: SpeechUnavailable) { error = why.reason
            } catch (_: Exception) { error = getString(R.string.meeting_no_words)
            } catch (_: LinkageError) { error = getString(R.string.meeting_no_words) }
            // The model gives its memory back between two batches, but not while somebody waits for every line.
            if (ending || synchronized(monitor) { !reading() }) SpeechModel.releaseNow()
            if (ending) break
            // Not at once again: the next batch brings the pieces that are missing.
            if (error != null) synchronized(monitor) { if (!finished) monitor.wait(60_000) }
        }
        val stays = synchronized(monitor) { yielding }
        runCatching {
            val samples = synchronized(monitor) { committed }
            if (!stays) save(if (error == null) MeetingState.Complete else MeetingState.Failed, samples, error = error ?: meeting?.error)
            meeting?.let(store::publish)
        }
        if (!stays && error == null) shrink(id)
        main.post(::leave)
    }
    private fun reading() = SystemClock.elapsedRealtime() < watched

    /** The words are safe by now, so a small file is enough. The large one goes only once the small one is whole. */
    private fun shrink(id: String) {
        val wav = store.audio(id)
        if (!wav.exists()) return
        val done = store.small(id).exists() || MeetingSound.shrink(wav, store.small(id)) { synchronized(monitor) { !yielding } }
        if (done) { wav.delete(); runCatching { meeting?.let(store::save) } }
    }
    private fun read(file: RandomAccessFile, from: Long, to: Long): ShortArray {
        val bytes = ByteArray(((to - from) * 2).toInt())
        file.seek(MeetingRules.HEADER + from * 2); file.readFully(bytes)
        return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }
    /** The middle of the quietest 200 ms. */
    private fun quietest(file: RandomAccessFile, from: Long, to: Long): Long {
        val pcm = read(file, from, to)
        val wide = RATE / 5
        var best = Long.MAX_VALUE; var at = 0
        for (i in 0..pcm.size - wide step RATE / 50) {
            var sum = 0L
            for (k in i until i + wide) sum += Math.abs(pcm[k].toInt())
            if (sum < best) { best = sum; at = i }
        }
        return from + at + wide / 2
    }

    /** Android gives a service without the microphone three minutes. What is left is written when the meetings are opened again. */
    override fun onTimeout(startId: Int) { synchronized(monitor) { yielding = true; monitor.notifyAll() } }

    private fun leave() {
        runCatching { store.tell(null) }
        meeting = null
        runCatching { held?.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    /** The next meeting starts afresh, with the settings of its day and none of the model's memory. */
    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacksAndMessages(null)
        Process.killProcess(Process.myPid())
    }

    private fun tell() {
        val id = meeting?.id ?: return
        val live = synchronized(monitor) { LiveMeeting(id, began, control.holds.isNotEmpty(), silenced, control.stopping) }
        runCatching { store.tell(live) }
    }
    private fun notifyAgain() = getSystemService(NotificationManager::class.java).notify(NOTE, note())
    private fun note(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.meeting), NotificationManager.IMPORTANCE_LOW))
        val (now, quiet) = synchronized(monitor) { control to silenced }
        fun act(text: Int, intent: PendingIntent) = Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_mic), getString(text), intent).build()
        fun ask(action: String) = PendingIntent.getService(this, 0, Intent(this, MeetingService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mic).setOngoing(true).setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentTitle(getString(when {
                now.stopping -> R.string.meeting_writing
                Hold.Person in now.holds -> R.string.meeting_paused
                now.holds.isNotEmpty() -> R.string.meeting_dictating
                else -> R.string.meeting_recording
            }))
            .setContentText(getString(when {
                now.stopping -> R.string.meeting_writing_note
                quiet -> R.string.meeting_taken
                warned -> R.string.meeting_soon_over
                else -> R.string.meeting_open
            }))
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, MeetingActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            // Since Android 14 it can be swiped away; a running microphone keeps its notification.
            .setDeleteIntent(ask(SHOW))
            .apply {
                if (now.stopping) return@apply
                setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - (SystemClock.elapsedRealtime() - began))
                if (Hold.Person in now.holds) addAction(act(R.string.meeting_resume, ask(RESUME))) else addAction(act(R.string.meeting_pause, ask(PAUSE)))
                addAction(act(R.string.meeting_stop, PendingIntent.getActivity(this@MeetingService, 2,
                    Intent(this@MeetingService, MeetingActivity::class.java).setAction(MeetingActivity.STOP), PendingIntent.FLAG_IMMUTABLE)))
            }.build()
    }

    companion object {
        internal const val START = "ly.anoma.hex.meeting.START"
        internal const val FINISH = "ly.anoma.hex.meeting.FINISH"
        internal const val PAUSE = "ly.anoma.hex.meeting.PAUSE"
        internal const val RESUME = "ly.anoma.hex.meeting.RESUME"
        internal const val STOP = "ly.anoma.hex.meeting.STOP"
        internal const val DICTATING = "ly.anoma.hex.meeting.DICTATING"
        internal const val DICTATED = "ly.anoma.hex.meeting.DICTATED"
        internal const val WATCH = "ly.anoma.hex.meeting.WATCH"
        private const val SHOW = "ly.anoma.hex.meeting.SHOW"
        internal const val ID = "id"
        private const val CHANNEL = "meeting"
        private const val NOTE = 41
        private const val RETRY = 500L
        private const val RETRY_MOST = 5_000L
        private const val SAVE_MS = 5_000L

        /** A recording nobody can see in the notifications is not made. */
        internal fun visible(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }
        internal fun send(context: Context, action: String) = runCatching {
            context.startService(Intent(context, MeetingService::class.java).setAction(action))
        }.isSuccess
    }
}
