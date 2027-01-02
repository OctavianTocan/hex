package ly.anoma.hex.own

import ly.anoma.hex.startTypedForeground
import ly.anoma.hex.immediateForeground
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
import android.media.AudioRecord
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
import ly.anoma.hex.speech.SpeechModel
import ly.anoma.hex.speech.SpeechOutcomeMetrics

/** Records a meeting from the phone's microphone and writes its words, in a process of its own, so that nothing the keyboard does
 * ends it. It starts only from [MeetingStart] or [RecorderLaunchActivity], after a tap; it never starts itself again. One thread listens and one writes:
 * the listener never waits for the writer. */
class MeetingService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { MeetingStore(this) }
    private val monitor = Object()
    // Guarded by [monitor].
    private var control = Control()
    private val meter=RecorderMeter()
    private val boundary = MeetingBoundary()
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
    private var warned=false
    private var lease:RecordingLease?=null
    private var overlay:RecordingOverlay?=null
    private var overlayWasShown=false
    private var discarding=false
    @Volatile private var outcomeToken:String?=null
    @Volatile private var outcomeStop="stopUser"
    private fun outcome(stage:SpeechOutcomeMetrics.Stage,details:Map<String,Long> = emptyMap(),said:MeetingWords.Said?=null){
        RecordingOutcomes.send(this,outcomeToken,stage=stage,model=said?.model.orEmpty(),language=said?.language.orEmpty(),details=details+said?.metrics.orEmpty())
    }
    private fun outcomeEnd(end:SpeechOutcomeMetrics.End,details:Map<String,Long> = emptyMap()){
        RecordingOutcomes.send(this,outcomeToken,end=end,details=details);outcomeToken=null
    }
    private val guard=object:Runnable {
        override fun run(){
            if(meeting==null||synchronized(monitor){control.stopping})return
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!visible(this@MeetingService)||
                (overlayWasShown&&(!android.provider.Settings.canDrawOverlays(this@MeetingService)||overlay?.showing!=true))){outcomeStop="stopGuard";return change{it.stop()}}
            main.postDelayed(this,500)
        }
    }
    private val dictationOver = Runnable { change { it.release(Hold.Dictation) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (meeting == null) {outcomeToken=RecordingOutcomes.token(intent);begin()}
            FINISH -> intent.getStringExtra(ID)?.let { if (meeting == null) {outcomeToken=RecordingOutcomes.token(intent);complete(it)} }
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
        try { startTypedForeground(NOTE, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) } catch (_: RuntimeException) { return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            !visible(this) || filesDir.usableSpace < MeetingRules.START_ROOM) return leave()
        lease=RecordingLease.take(this)?:return leave()
        held = store.lock()
        val new = store.create(System.currentTimeMillis())
        meeting=new
        outcome(SpeechOutcomeMetrics.Stage.CaptureStarted,mapOf("recovery" to 0L,"transcriptEditable" to 0L))
        if(android.provider.Settings.canDrawOverlays(this)){
            overlay=runCatching{RecordingOverlay(this,AnywhereAction.Meeting){ctx->RecorderDock(ctx,R.string.meeting_recording,{SystemClock.elapsedRealtime()-began},
                {synchronized(monitor){control.holds.isNotEmpty()}},
                {change{if(Hold.Unknown in it.holds)it else if(Hold.Person in it.holds)it.release(Hold.Person)else it.hold(Hold.Person)}},
                {change{it.stop()}},::discard,
                manualPaused={synchronized(monitor){Hold.Person in control.holds}},
                statusTitle={synchronized(monitor){meetingTitle(control.holds)}},
                canPause={synchronized(monitor){Hold.Unknown !in control.holds}},level={if(synchronized(monitor){control.open})meter.current()else null})}}.getOrNull()
            overlayWasShown=overlay?.open()==true
        }
        tell()
        main.post(guard)
        Thread({ listen(new.id) }, "h4x meeting").start()
        write(new.id, 0)
    }

    /** The words that a crash, a full memory or Android's time limit left unwritten. The microphone stays closed. */
    private fun complete(id: String) {
        began = SystemClock.elapsedRealtime()
        control = Control(stopping = true)
        boundary.end()
        try {
            startTypedForeground(NOTE, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE)
        } catch (_: RuntimeException) { return }
        held = store.lock()
        val old = store.read(id) ?: return leave()
        val samples = MeetingRules.repair(store.audio(id))
        val pending = old.pendingReasons - GapCause.Start
        val recovered = old.gaps + if (pending.isEmpty()) emptyList() else listOf(MeetingGap(samples * 1000 / RATE, 0, pending))
        val open = old.with(MeetingState.Transcribing, old.endedAt ?: (old.startedAt + samples * 1000 / RATE), samples,
            gaps = recovered, pendingReasons = emptySet())
        store.save(open)
        meeting = open
        outcome(SpeechOutcomeMetrics.Stage.Recovery,mapOf("recovery" to 1L,"audioMs" to samples*1000/RATE,"transcriptEditable" to 0L))
        gaps += recovered
        committed = samples; finished = true
        tell()
        write(id, store.mend(id).lastOrNull()?.to ?: 0)
    }

    private fun change(by: (Control) -> Control) {
        val transition=synchronized(monitor) {
            val next = by(control)
            if (next == control) return
            val transition=if(next.open!=control.open&&!next.stopping)if(next.open)SpeechOutcomeMetrics.Stage.Resume else SpeechOutcomeMetrics.Stage.Pause else null
            boundary.changed(control, next)
            if(next.open!=control.open||next.stopping)meter.clear()
            control = next
            monitor.notifyAll()
            // Persist an explicit pause even if the process dies before the next audio block reopens the file.
            if (meeting?.state == MeetingState.Recording && !control.stopping) runCatching { save(MeetingState.Recording, committed) }
            transition
        }
        transition?.let{outcome(it)}
        if(meeting!=null){if(synchronized(monitor){control.stopping})hideOverlay();tell();notifyAgain()}
    }
    private fun hideOverlay(){main.removeCallbacks(guard);overlay?.close();overlay=null}
    private fun discard(){
        if(meeting==null)return
        synchronized(monitor){if(control.stopping)return;discarding=true;outcomeStop="stopDiscard";val stopped=control.stop();boundary.changed(control,stopped);control=stopped;yielding=true;monitor.notifyAll()}
        words?.stop();hideOverlay();tell();notifyAgain()
    }

    /** Fills the file. Every way out of here leaves a whole one behind and lets the writer finish. */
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
                try {
                    while (true) {
                        val (now, ticket) = synchronized(monitor) { control to boundary.epoch }
                        if (now.stopping) break
                        if (!now.open) {
                            // Closed, not only ignored: Android's microphone sign goes out and dictation can have it.
                            record?.let(MeetingWords::close); record = null
                            synchronized(monitor) { if (!control.open && !control.stopping) monitor.wait(1_000) }
                            if (limits(id)) break
                            continue
                        }
                        if (!synchronized(monitor) { control.open && boundary.epoch == ticket }) continue
                        val mic = record ?: MeetingWords.listen()?.also { record = it; reopened = true }
                        if (!synchronized(monitor) { control.open && boundary.epoch == ticket }) {
                            record?.let(MeetingWords::close); record = null
                            continue
                        }
                        val n = mic?.read(block, 0, block.size) ?: -1
                        if (n <= 0) {
                            // Taken away or not there yet: again and again, more slowly, for as long as the meeting lasts.
                            record?.let(MeetingWords::close); record = null
                            synchronized(monitor) {
                                boundary.microphoneFailed(ticket, control)
                                if (control.open) monitor.wait(wait)
                            }
                            wait = (wait * 2).coerceAtMost(RETRY_MOST)
                            if (limits(id)) break
                            continue
                        }
                        wait = RETRY
                        val quiet = MeetingRules.gap(written, n, (SystemClock.elapsedRealtime() - began) * RATE / 1000, reopened)
                        val causes = synchronized(monitor) { boundary.accept(ticket, control, quiet) }
                        if (causes == null) {
                            // A pause/resume/stop crossed the in-flight read. None of that block belongs to the file.
                            record?.let(MeetingWords::close); record = null
                            continue
                        }
                        if (quiet > 0 || causes.isNotEmpty()) {
                            // Skipped, not written: the file system keeps no zeros. A short hold may just leave a boundary marker.
                            synchronized(monitor) { gaps += MeetingGap(written * 1000 / RATE, quiet * 1000 / RATE, causes) }
                            written += quiet
                        }
                        reopened = false
                        bytes.clear(); bytes.asShortBuffer().put(block, 0, n)
                        file.seek(MeetingRules.HEADER + written * 2)
                        file.write(bytes.array(), 0, n * 2)
                        synchronized(monitor){if(control.open&&boundary.epoch==ticket)meter.accepted(block,n)}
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
                    record?.let(MeetingWords::close)
                    hush(false, written)
                    synchronized(monitor) { val causes = boundary.end(); if (causes.isNotEmpty()) gaps += MeetingGap(written * 1000 / RATE, 0, causes) }
                    file.setLength(MeetingRules.HEADER + written * 2)
                    file.seek(0); file.write(MeetingRules.header(written * 2)); file.fd.sync()
                }
            }
        } catch (_: SecurityException) { error = getString(R.string.meeting_no_microphone)
        } catch (_: Exception) { error = getString(R.string.meeting_no_file) }
        synchronized(monitor) {
            val causes = boundary.end()
            if (causes.isNotEmpty()) gaps += MeetingGap(committed * 1000 / RATE, 0, causes)
            val stopped=control.stop(); boundary.changed(control,stopped); control=stopped
        }
        // A discard is not deleted until both the audio writer and the transcript worker have finished.
        if(!synchronized(monitor){discarding})runCatching{save(MeetingState.Transcribing,synchronized(monitor){committed},System.currentTimeMillis(),error)}
        outcome(SpeechOutcomeMetrics.Stage.CaptureStopped,mapOf("audioMs" to synchronized(monitor){committed}*1000/RATE,
            (if(error!=null)"stopFailure" else outcomeStop) to 1L,"gapCount" to synchronized(monitor){gaps.size.toLong()}))
        synchronized(monitor){finished=true;monitor.notifyAll()}
        main.post{hideOverlay();tell();notifyAgain()}
    }

    private var hushedAt = -1L
    /** A call or another app has the microphone: Android sends silence, and the person should know. Only the listener's thread. */
    private fun hush(now: Boolean, written: Long) {
        if (now == (hushedAt >= 0)) return
        if (now) hushedAt = written else {
            synchronized(monitor) { gaps += MeetingGap(hushedAt * 1000 / RATE, (written - hushedAt) * 1000 / RATE, setOf(GapCause.Taken)) }
            hushedAt = -1
        }
        synchronized(monitor) { silenced = now }
        main.post { tell(); notifyAgain() }
    }

    private fun limits(id: String): Boolean {
        val lasted = SystemClock.elapsedRealtime() - began
        if (!warned && lasted >= MeetingRules.MOST_MS - MeetingRules.WARN_MS) { warned = true; main.post { notifyAgain() } }
        return (lasted >= MeetingRules.MOST_MS || store.folder(id).usableSpace < MeetingRules.STOP_ROOM).also{if(it)outcomeStop="stopLimit"}
    }

    private fun save(state: MeetingState, samples: Long, endedAt: Long? = null, error: String? = null) = synchronized(monitor) {
        val next = (meeting ?: return@synchronized).with(state, endedAt ?: meeting?.endedAt, samples, gaps.toList(), error, pendingReasons = boundary.pending)
        meeting = next
        store.save(next)
    }

    @Volatile private var words: MeetingWords? = null
    private fun write(id: String, from: Long) = Thread({ transcribe(id, from) }, "h4x meeting words").apply { priority = Thread.MIN_PRIORITY }.start()

    /** Writes the words of what the listener has put in the file, piece by piece. A piece that fails while the meeting goes on is
     * tried again with the next batch; at the end it is said, and the sound stays for another try. */
    private fun transcribe(id: String, start: Long) {
        val words = MeetingWords(this).also { this.words = it }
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
                        val to = MeetingRules.cut(done, ready, ending, if (!ending && synchronized(monitor) { reading() }) MeetingRules.LIVE_PIECE else MeetingRules.PIECE) { a, b -> MeetingWords.quietest(file, a, b) }
                        if (to < 0) break
                        val said=words.write(file,done,to,measure=outcomeToken!=null)
                        store.append(id,MeetingRules.Line(done,to,said?.text.orEmpty()))
                        outcome(SpeechOutcomeMetrics.Stage.SegmentSaved,mapOf("segments" to 1L,"audioMs" to (to-done)*1000/RATE,
                            "recognizedWords" to 0L,"formattedWords" to 0L),said)
                        done = to
                    }
                }
            } catch (why: SpeechUnavailable) { error = why.reason
            } catch (_: Exception) { error = getString(R.string.meeting_no_words)
            } catch (_: LinkageError) { error = getString(R.string.meeting_no_words) }
            // The model gives its memory back between two batches, but not while somebody waits for every line.
            if (ending || synchronized(monitor) { !reading() }) SpeechModel.releaseNow()
            if (ending) break
            // Not at once again: the next batch brings the pieces that are missing. The recorder wakes everybody with each block.
            if (error != null) synchronized(monitor) {
                val until = SystemClock.elapsedRealtime() + 60_000
                while (!finished && !yielding) monitor.wait((until - SystemClock.elapsedRealtime()).takeIf { it > 0 } ?: break)
            }
        }
        val discard=synchronized(monitor){while(discarding&&!finished)monitor.wait();discarding}
        if(discard){val deleted=runCatching{store.delete(id)}.isSuccess;outcomeEnd(if(deleted)SpeechOutcomeMetrics.End.RecordingDiscarded else SpeechOutcomeMetrics.End.RecordingPartial);main.post(::leave);return}
        val stays=synchronized(monitor){yielding}
        val saved=runCatching {
            val samples = synchronized(monitor) { committed }
            if (!stays) save(if (error == null) MeetingState.Complete else MeetingState.Failed, samples, error = error ?: meeting?.error)
            meeting?.let(store::publish)
        }
        if (!stays && error == null) shrink(id)
        outcomeEnd(if(stays||error!=null||saved.isFailure)SpeechOutcomeMetrics.End.RecordingPartial else SpeechOutcomeMetrics.End.RecordingSaved,
            mapOf("audioMs" to synchronized(monitor){committed}*1000/RATE,"transcriptEditable" to 0L))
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

    /** Android gives a service without the microphone three minutes. What is left is written when the meetings are opened again. */
    override fun onTimeout(startId: Int) { outcomeStop="stopTimeout";synchronized(monitor) { yielding = true; monitor.notifyAll() }; words?.stop() }

    private fun leave() {
        outcomeEnd(SpeechOutcomeMetrics.End.RecordingInterrupted)
        hideOverlay();runCatching{store.tell(null)}
        meeting=null;lease?.close();lease=null
        runCatching{held?.release()}
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    /** The next meeting starts afresh, with the settings of its day and none of the model's memory. */
    override fun onDestroy() {
        super.onDestroy()
        outcomeEnd(SpeechOutcomeMetrics.End.RecordingInterrupted)
        main.removeCallbacksAndMessages(null);overlay?.close();lease?.close()
        Process.killProcess(Process.myPid())
    }

    private fun tell() {
        val id = meeting?.id ?: return
        val live = synchronized(monitor) { LiveMeeting(id, began, control.holds, silenced, control.stopping,overlay?.showing==true) }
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
            .immediateForeground()
            .setContentTitle(getString(when {
                now.stopping -> R.string.meeting_writing
                else -> meetingTitle(now.holds)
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
                if (Hold.Unknown !in now.holds) {
                    if (Hold.Person in now.holds) addAction(act(R.string.meeting_resume, ask(RESUME))) else addAction(act(R.string.meeting_pause, ask(PAUSE)))
                }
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
        internal fun visible(context: Context, channel: String = CHANNEL): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            return manager.areNotificationsEnabled() && manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
        }
        internal fun send(context: Context, action: String) = runCatching {
            context.startService(Intent(context, MeetingService::class.java).setAction(action))
        }.isSuccess
    }
}
