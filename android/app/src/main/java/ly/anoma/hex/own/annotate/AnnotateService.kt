package ly.anoma.hex.own

import ly.anoma.hex.startTypedForeground
import ly.anoma.hex.immediateForeground
import android.Manifest
import android.app.Activity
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
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import ly.anoma.hex.R
import ly.anoma.hex.own.MeetingRules.RATE
import ly.anoma.hex.speech.SpeechModel
import org.json.JSONObject

/** Records an annotation: pictures of the screen, what is drawn on it, and the voice. It starts only from [RecorderLaunchActivity], after
 * a tap and Android's own question, and its pill and its notification are there for as long as it records. The words are written
 * while somebody still speaks, so little is left to do at the end. */
class AnnotateService : Service(), AnnotatePen.Told {
    private val main = Handler(Looper.getMainLooper())
    private val store by lazy { AnnotateStore(this) }
    private val monitor = Object()
    // Guarded by [monitor].
    private var committed = 0L
    /** The sound, and then also the pictures, are whole. */
    private var heard = false
    private var seen = false

    @Volatile private var made: Annotating? = null
    @Volatile private var words: MeetingWords? = null
    private var began = 0L
    @Volatile private var runClock=CaptureClock(0)
    @Volatile private var stopping = false
    @Volatile private var discarded=false
    @Volatile private var scopeChecking=false
    @Volatile private var captionEnabled=false
    @Volatile private var microphone:AudioRecord?=null
    private var projection: MediaProjection? = null
    private var stills: AnnotateStills? = null
    private var pen: AnnotatePen? = null
    private var lease:RecordingLease?=null
    private val over = Runnable { stop(showReview=false) }
    private val guard=object:Runnable {
        override fun run(){
            if(stopping||made==null)return
            if(!allowed(this@AnnotateService)||pen?.present()!=true||filesDir.usableSpace<MeetingRules.STOP_ROOM)return stop(showReview=false)
            main.postDelayed(this,250)
        }
    }
    private fun clock()=runClock.elapsed(SystemClock.elapsedRealtime())
    override fun paused()=runClock.state==CaptureClock.State.Paused
    private fun canListen()=!stopping&&!paused()&&!scopeChecking
    private fun stopMicrophone(){runCatching{microphone?.stop()}}
    private fun changed(){
        val open=made?:return
        AnnotateLink.tell(this,AnnotateLink.Live(open.id,began,writing=stopping,paused=paused()))
        pen?.state();notifyAgain()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (made == null) begin(intent)
            FINISH -> intent.getStringExtra(ID)?.let { if (made == null) complete(it) }
            STOP -> stop()
            PAUSE -> if(!paused())pause()
            RESUME -> if(paused())pause()
            SHOW -> if (made != null) notifyAgain()
        }
        if (made == null) stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent) {
        began = SystemClock.elapsedRealtime();runClock=CaptureClock(began);stopping=false;discarded=false;scopeChecking=false;captionEnabled=false
        synchronized(monitor) { committed = 0; heard = false; seen = false }
        // Android wants the notification before it hands out the screen.
        try { startTypedForeground(NOTE, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) }
        catch (_: RuntimeException) { return }
        val consent = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(CONSENT, Intent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(CONSENT)
        if(consent==null||!allowed(this)||filesDir.usableSpace<MeetingRules.START_ROOM)return leave()
        lease=RecordingLease.take(this)?:return leave()
        val screen = try { getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, consent) } catch (_: RuntimeException) { null } ?: return leave()
        screen.registerCallback(object : MediaProjection.Callback() {
            // Somebody stopped it in Android's own sign, or the phone was locked.
            override fun onStop() = stop(showReview=false)
            override fun onCapturedContentResize(width: Int, height: Int) { scope(width,height) }
        }, main)
        projection = screen
        val lying = AnnotatePen(this, ::clock, this)
        val size = lying.screen
        val new = store.create(System.currentTimeMillis(), size.width(), size.height(), resources.displayMetrics.density, Models.name(this), intent.getStringExtra(APP))
        made = new
        try { lying.open(); pen = lying } catch (_: RuntimeException) { store.delete(new.id); made = null; screen.stop(); return leave() }
        stills = AnnotateStills(screen,new,lying.dpi,::clock,{main.post{stop(showReview=false)}}).also{it.start(size.width(),size.height())}
        AnnotateLink.tell(this, AnnotateLink.Live(new.id, began, writing = false))
        RandomAccessFile(new.sound, "rw").use { it.write(MeetingRules.header(0)) }
        Thread({ listen(new) }, "h4x annotate").start()
        write(new)
        main.postDelayed(over,MOST_MS);main.post(guard)
    }

    /** One that was cut off, by a crash or by the phone. The microphone stays closed. */
    private fun complete(id: String) {
        began=SystemClock.elapsedRealtime();runClock=CaptureClock(began);runClock.stop(began);stopping=true;discarded=false
        try {
            startTypedForeground(NOTE, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE)
        } catch (_: RuntimeException) { return }
        val old = store.open(id) ?: return leave()
        made = old
        committed = MeetingRules.repair(old.sound); heard = true; seen = true
        try { old.cutOff(committed * 1000 / RATE) } catch (_: IOException) {}
        AnnotateLink.tell(this, AnnotateLink.Live(id, began, writing = true))
        write(old)
    }

    override fun pen(t: Long) { stills?.pen(t) }
    override fun drawing(now: Boolean) { stills?.drawing(now) }
    override fun stroke(one: JSONObject) { stills?.stroke(one) }
    override fun undo() { stills?.undo() }
    override fun turned() { pen?.screen?.let { if(!scopeChecking)stills?.size(it.width(),it.height()) } }
    override fun subtitles(on:Boolean){captionEnabled=on;synchronized(monitor){monitor.notifyAll()}}
    override fun pause(){
        if(stopping||made==null)return
        synchronized(monitor){
            val now=SystemClock.elapsedRealtime()
            if(paused())runClock.resume(now)else{runClock.pause(now);stopMicrophone()}
            monitor.notifyAll()
        }
        if(paused())stills?.pause()else if(!scopeChecking)stills?.resume()
        changed()
    }
    /** A window-only or changed scope cannot silently become a full-screen annotation. Delay only for a normal rotation,
     * with neither microphone nor picture acquisition active while its dimensions are unconfirmed. */
    private var scopeGeneration=0
    private fun scope(w:Int,h:Int){
        if(stopping||made==null)return
        val generation=++scopeGeneration
        val same=pen?.screen?.let{it.width()==w&&it.height()==h}==true
        if(same){
            synchronized(monitor){scopeChecking=false;monitor.notifyAll()}
            stills?.size(w,h);if(!paused())stills?.resume();return
        }
        synchronized(monitor){scopeChecking=true;stopMicrophone();monitor.notifyAll()};stills?.pause()
        main.postDelayed({
            if(generation!=scopeGeneration||stopping)return@postDelayed
            val matches=pen?.screen?.let{it.width()==w&&it.height()==h}==true
            if(!matches){android.widget.Toast.makeText(this,R.string.annotate_scope_changed,android.widget.Toast.LENGTH_LONG).show();return@postDelayed stop(showReview=false)}
            synchronized(monitor){scopeChecking=false;monitor.notifyAll()}
            stills?.size(w,h);if(!paused())stills?.resume()
        },250)
    }

    override fun stop()=stop(showReview=true)
    override fun cancel(){if(made==null||stopping)return;discarded=true;words?.stop();stop(showReview=false)}
    private fun stop(showReview:Boolean) {
        val open = made ?: return
        if (stopping) return
        val lasted=synchronized(monitor){stopping=true;val at=runClock.stop(SystemClock.elapsedRealtime());stopMicrophone();monitor.notifyAll();at}
        main.removeCallbacks(over);main.removeCallbacks(guard)
        // Only a deliberate stop may open its review; permission loss/interruption merely stops capture.
        if(showReview&&!discarded)runCatching {startActivity(Intent(this,AnnotateActivity::class.java).setAction(AnnotateActivity.LOOK).putExtra(ID,open.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
        val pictures = stills; stills = null
        val done = { try { open.lasted(lasted) } catch (_: IOException) {}; synchronized(monitor) { seen = true; monitor.notifyAll() } }
        // The last still comes before the pill goes, and the screen is let go right after it.
        if(pictures==null){done();release()}else pictures.close(save=!discarded){done();main.post(::release)}
        AnnotateLink.tell(this,AnnotateLink.Live(open.id,began,writing=true))
        notifyAgain()
    }
    private fun release() {
        pen?.close(); pen = null
        projection?.let { projection = null; runCatching { it.stop() } }
    }

    /** Fills the file, with silence where the microphone gave nothing, so that it keeps the time of the pictures. */
    private fun listen(open: Annotating) {
        var written = 0L
        try {
            RandomAccessFile(open.sound, "rw").use { file ->
                val block = ShortArray(RATE / 10)
                val bytes = ByteBuffer.allocate(block.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                var record: AudioRecord? = null
                var fresh = true
                try {
                    fun closeMic(){val old=record;record=null;synchronized(monitor){if(microphone===old)microphone=null};old?.let(MeetingWords::close)}
                    while(!stopping){
                        if(!canListen()){closeMic();synchronized(monitor){if(!canListen()&&!stopping)monitor.wait(500)};continue}
                        val mic=record?:synchronized(monitor){if(canListen())MeetingWords.listen()?.also{record=it;microphone=it;fresh=true}else null}
                        val n=runCatching{mic?.read(block,0,block.size)?:-1}.getOrDefault(-1)
                        if(n<=0){closeMic();synchronized(monitor){if(!stopping)monitor.wait(500)};continue}
                        synchronized(monitor){
                            // A block returned across pause/stop is not committed to the file.
                            if(canListen()){
                                written+=MeetingRules.gap(written,n,clock()*RATE/1000,fresh);fresh=false
                                bytes.clear();bytes.asShortBuffer().put(block,0,n);file.seek(MeetingRules.HEADER+written*2);file.write(bytes.array(),0,n*2);written+=n
                                committed=written;monitor.notifyAll()
                            }
                        }
                    }
                } finally {
                    synchronized(monitor){microphone=null};record?.let(MeetingWords::close)
                    file.setLength(MeetingRules.HEADER + written * 2)
                    file.seek(0); file.write(MeetingRules.header(written * 2))
                }
            }
        } catch (_: SecurityException) {} catch (_: IOException) {}
        synchronized(monitor) { heard = true; monitor.notifyAll() }
    }

    private fun write(open: Annotating) = Thread({
        // The words may fail; the pictures and the drawing are worth having without them.
        val why=if(discarded)null else try{words(open)}catch(_:IOException){getString(R.string.meeting_no_words)}
        synchronized(monitor) { while (made === open && (!heard || !seen)) monitor.wait() }
        if (made !== open) return@Thread
        try { if(discarded)store.delete(open.id)else{open.missing(why);open.finish()} } catch (fault: Exception) { Crashes.note("annotate", fault) } catch (fault: LinkageError) { Crashes.note("annotate", fault) }
        main.post { if (made === open) leave() }
    }, "h4x annotate words").start()

    /** A piece that fails is tried again later, for the last time once nothing is recorded any more; then the others go on without
     * it. Returns why something is missing. */
    private fun words(open: Annotating): String? {
        val words = MeetingWords(this).also { this.words = it }
        var done = open.heard
        var why: String? = null
        var again = true
        RandomAccessFile(open.sound, "r").use { file ->
            while (true) {
                val (ending, ready) = synchronized(monitor) {
                    while(made===open&&!heard&&!discarded&&committed-done<=if(captionEnabled)CAPTION_PIECE else MeetingRules.LIVE_PIECE)monitor.wait()
                    heard to committed
                }
                if(made!==open||discarded)return why
                val to=MeetingRules.cut(done,ready,ending,if(captionEnabled)CAPTION_PIECE else MeetingRules.LIVE_PIECE) { a, b -> MeetingWords.quietest(file, a, b) }
                if (to < 0) return why
                var said: MeetingWords.Said? = null
                val fault = try { said = words.write(file, done, to); null } catch (none: SpeechUnavailable) { none.reason
                    } catch (_: Exception) { getString(R.string.meeting_no_words) } catch (_: LinkageError) { getString(R.string.meeting_no_words) }
                if(discarded)return why
                if (fault != null && (!ending || again)) {
                    if (ending) again = false
                    SpeechModel.releaseNow()
                    val until = SystemClock.elapsedRealtime() + AGAIN_MS
                    synchronized(monitor) { while (made === open && !heard) monitor.wait((until - SystemClock.elapsedRealtime()).takeIf { it > 0 } ?: break) }
                    continue
                }
                if (fault != null) why = fault
                again = true
                done = to
                open.heard(done,said)
                if(captionEnabled&&!said?.text.isNullOrBlank()){
                    val text=said!!.text;main.post{if(made===open&&!stopping&&!paused()&&captionEnabled)pen?.caption(text)}
                }
            }
        }
    }

    /** Android's limit for one that is only finished. It stays as it is and can be finished again. */
    override fun onTimeout(startId: Int) = leave()

    /** Whoever still writes words for it stops: only what [made] says is worked on. */
    private fun drop() {
        val id = made?.id
        made = null
        words?.stop()
        synchronized(monitor) { monitor.notifyAll() }
        if(AnnotateLink.live?.id==id)AnnotateLink.tell(this,null)
        lease?.close();lease=null
    }
    private fun leave() {
        drop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy() {
        super.onDestroy()
        synchronized(monitor){stopping=true;runClock.stop(SystemClock.elapsedRealtime());stopMicrophone();monitor.notifyAll()}
        main.removeCallbacksAndMessages(null)
        stills?.close {}; stills = null
        release()
        drop()
    }

    private fun notifyAgain() = getSystemService(NotificationManager::class.java).notify(NOTE, note())
    private fun note(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.annotate), NotificationManager.IMPORTANCE_LOW))
        fun ask(action: String) = PendingIntent.getService(this, 0, Intent(this, AnnotateService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_own_annotate).setOngoing(true).setOnlyAlertOnce(true)
            .immediateForeground()
            .setContentTitle(getString(if(stopping)R.string.annotate_writing else if(paused())R.string.annotate_paused else R.string.annotate_recording))
            .setContentText(getString(if(stopping)R.string.annotate_writing_note else if(paused())R.string.recording_paused else R.string.annotate_recording_note))
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, AnnotateActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            // Since Android 14 it can be swiped away; whoever is recorded keeps seeing it.
            .setDeleteIntent(ask(SHOW))
            .apply {
                if (stopping) return@apply
                setUsesChronometer(!paused()).setShowWhen(!paused()).setWhen(System.currentTimeMillis()-clock())
                addAction(Notification.Action.Builder(Icon.createWithResource(this@AnnotateService,if(paused())R.drawable.ic_own_play else R.drawable.ic_own_pause),getString(if(paused())R.string.recording_resume else R.string.recording_pause),ask(if(paused())RESUME else PAUSE)).build())
                addAction(Notification.Action.Builder(Icon.createWithResource(this@AnnotateService, R.drawable.ic_own_stop), getString(R.string.annotate_stop),
                    // Through its screen: Android opens none from a service that a notification started.
                    PendingIntent.getActivity(this@AnnotateService, 2, Intent(this@AnnotateService, AnnotateActivity::class.java).setAction(AnnotateActivity.STOP), PendingIntent.FLAG_IMMUTABLE)).build())
            }.build()
    }

    companion object {
        internal const val START = "ly.anoma.hex.annotate.START"
        internal const val FINISH = "ly.anoma.hex.annotate.FINISH"
        internal const val STOP = "ly.anoma.hex.annotate.STOP"
        private const val SHOW="ly.anoma.hex.annotate.SHOW"
        internal const val PAUSE="ly.anoma.hex.annotate.PAUSE"
        internal const val RESUME="ly.anoma.hex.annotate.RESUME"
        private const val CAPTION_PIECE=RATE*5
        internal const val CONSENT = "consent"
        internal const val APP = "app"
        internal const val ID = "id"
        private const val CHANNEL = "annotate"
        private const val NOTE = 42
        /** It stops by itself after this long. */
        private const val MOST_MS = 10 * 60_000L
        /** So long after a piece failed it is tried again, sooner when the recording ends. */
        private const val AGAIN_MS = 15_000L

        /** Nothing is recorded that can't be seen: not without the notification, and not without the pill. */
        internal fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            Settings.canDrawOverlays(context) && visible(context)
        internal fun visible(context: Context) = MeetingService.visible(context, CHANNEL)
    }
}
