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
import ly.anoma.hex.speech.SpeechOutcomeMetrics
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
    @Volatile private var muted=true
    @Volatile private var voiceBroken=false
    /** Incremented under monitor at each actual listening boundary. A blocked
     * read from an older epoch cannot commit after mute then rapid unmute. */
    private var micEpoch=0L
    private var projection: MediaProjection? = null
    private var stills: AnnotateStills? = null
    private var pen: AnnotatePen? = null
    private var lease:RecordingLease?=null
    private var captureEpisode=0L
    @Volatile private var recordingOutcome:SpeechOutcomeMetrics?=null
    private fun outcome():SpeechOutcomeMetrics? {
        val current=recordingOutcome?:return null
        if(PrivateTyping.on(this)||!current.active){
            current.finish(SpeechOutcomeMetrics.End.Protected);recordingOutcome=null;return null
        }
        return current
    }
    private var lastHeartbeat=0L
    private var lastAnalytics=0L
    private var lastNotificationCheck=0L
    private var missingNotificationAt=0L
    private var stopReason:AnnotateEnd?=null
    private var micInterrupted=false
    private val meter=RecorderMeter()
    private fun captureReceipt(open:Annotating,phase:String,reason:AnnotateEnd?=stopReason,issue:AnnotateEnd?=null){
        runCatching{AnnotateCaptureStatus.save(open.folder,phase,clock(),synchronized(monitor){committed},
            open.stillCount,reason,micInterrupted,issue)}
    }
    private fun analytics(open:Annotating,result:String){
        KeyboardStats.event(KeyboardStats.consent,"Annotate recording","capture",result,id=captureEpisode,
            details=mapOf("durationMs" to clock(),"audioSamples" to synchronized(monitor){committed},"stills" to open.stillCount.toLong()))
    }
    private fun heartbeat(now:Long){
        val open=made?:return
        if(now-lastHeartbeat>=HEARTBEAT_MS){
            lastHeartbeat=now;captureReceipt(open,if(paused())"paused"else"recording")
        }
        if(now-lastAnalytics>=ANALYTICS_MS){lastAnalytics=now;analytics(open,"heartbeat")}
    }
    /** The notification remains an independent way to see/stop a capture.
     * Android may dismiss an ongoing card. Repost it while actually recording,
     * but never bypass an unavailable/disabled notification permission. */
    private fun notificationPresent(now:Long):Boolean{
        if(now-lastNotificationCheck<NOTIFICATION_CHECK_MS)return true
        lastNotificationCheck=now
        val manager=getSystemService(NotificationManager::class.java)
        val active=runCatching{manager.activeNotifications.any{it.id==NOTE}}.getOrDefault(false)
        if(active){missingNotificationAt=0;return true}
        if(missingNotificationAt==0L)missingNotificationAt=now
        if(now-missingNotificationAt>=NOTIFICATION_GRACE_MS)return false
        notifyAgain();return true
    }
    private val guard=object:Runnable {
        override fun run(){
            if(stopping||made==null)return
            val now=SystemClock.elapsedRealtime()
            if(!Settings.canDrawOverlays(this@AnnotateService))return stop(AnnotateEnd.Overlay)
            if(!visible(this@AnnotateService)||!notificationPresent(now))return stop(AnnotateEnd.Notification)
            if(pen?.present()!=true)return stop(AnnotateEnd.Indicator)
            if(stills?.working()!=true)return stop(AnnotateEnd.Screen)
            if(filesDir.usableSpace<MeetingRules.STOP_ROOM)return stop(AnnotateEnd.Storage)
            if(!muted&&!micPermission(this@AnnotateService))mute(unavailable=true)
            heartbeat(now)
            main.postDelayed(this,250)
        }
    }
    private fun clock()=runClock.elapsed(SystemClock.elapsedRealtime())
    override fun paused()=runClock.state==CaptureClock.State.Paused
    override fun micMuted()=muted
    override fun level()=if(canListen())meter.current()else null
    private fun canListen()=!muted&&!voiceBroken&&!stopping&&!paused()&&!scopeChecking&&micPermission(this)
    /** monitor must be held; invalidate first, then unblock the owned read. */
    private fun breakListening(){micEpoch++;meter.clear();stopMicrophone();monitor.notifyAll()}
    private fun stopMicrophone(){runCatching{microphone?.stop()}}
    private fun changed(){
        val open=made?:return
        AnnotateLink.tell(this,AnnotateLink.Live(open.id,began,writing=stopping,paused=paused(),micMuted=muted))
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
            MUTE -> if(intent.getStringExtra(ID)==made?.id)mute()
            SHOW -> if (made != null) notifyAgain()
        }
        if (made == null) stopSelf(startId)
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent) {
        began = SystemClock.elapsedRealtime();runClock=CaptureClock(began);stopping=false;discarded=false;scopeChecking=false;captionEnabled=false;voiceBroken=false
        captureEpisode=KeyboardStats.id();lastHeartbeat=began;lastAnalytics=began
        recordingOutcome=if(!PrivateTyping.on(this))SpeechOutcomeMetrics.start(SpeechOutcomeMetrics.Route.Annotate,captureEpisode)else null
        lastNotificationCheck=began;missingNotificationAt=0;stopReason=null;micInterrupted=false
        val requestedMuted=intent.getBooleanExtra(MIC_MUTED,!AnnotateLook(this).microphone)
        muted=requestedMuted||!micPermission(this)
        synchronized(monitor) { committed=0;heard=false;seen=false;micEpoch++ }
        // Projection-only starts without mic permission or a microphone FGS.
        // Android wants the notification before it hands out the screen.
        try { startTypedForeground(NOTE,note(),captureTypes(!muted)) }
        catch (_: RuntimeException) {
            if(muted){startupFailure();return}
            muted=true
            try{startTypedForeground(NOTE,note(),captureTypes(false))}catch(_:RuntimeException){startupFailure();return}
        }
        val consent = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(CONSENT, Intent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(CONSENT)
        if(consent==null||!allowed(this)||filesDir.usableSpace<MeetingRules.START_ROOM){startupFailure();return leave()}
        lease=RecordingLease.take(this)?:run{startupFailure();return leave()}
        val screen = try { getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, consent) } catch (_: RuntimeException) { null } ?: run{startupFailure();return leave()}
        screen.registerCallback(object : MediaProjection.Callback() {
            // Somebody stopped it in Android's own sign, or the phone was locked.
            override fun onStop() = stop(AnnotateEnd.Projection)
            override fun onCapturedContentResize(width: Int, height: Int) { scope(width,height) }
        }, main)
        projection = screen
        val lying = AnnotatePen(this, ::clock, this)
        val size = lying.screen
        val new = runCatching{store.create(System.currentTimeMillis(), size.width(), size.height(), resources.displayMetrics.density, null, intent.getStringExtra(APP))}
            .getOrElse{startupFailure();release();return leave()}
        made = new
        captureReceipt(new,"recording");analytics(new,"start")
        try { new.micChanged(0,muted) } catch (_:IOException) { store.delete(new.id);made=null;screen.stop();startupFailure();return leave() }
        try { lying.open(); pen = lying } catch (_: RuntimeException) { store.delete(new.id); made = null; screen.stop(); startupFailure();return leave() }
        val withVideo=AnnotateLook(this).video
        outcome()?.stage(SpeechOutcomeMetrics.Stage.CaptureStarted,mapOf("videoRequested" to if(withVideo)1L else 0L,
            "micMuted" to if(muted)1L else 0L,"transcriptEditable" to 0L))
        if(withVideo)runCatching{new.videoRequested()}.onFailure{Crashes.note("annotate-video",it)}
        stills = AnnotateStills(screen,new,lying.dpi,::clock,{main.post{stop(AnnotateEnd.Screen)}},withVideo,{
            runCatching{new.videoFailed()};main.post{if(made===new&&!discarded){
                analytics(new,"video-unavailable");outcome()?.stage(SpeechOutcomeMetrics.Stage.VideoUnavailable);alert(new.id,R.string.annotate_video_interrupted,R.string.annotate_video_fallback,AnnotateAlerts.VIDEO)
            }}
        }).also{it.start(size.width(),size.height())}
        AnnotateLink.tell(this, AnnotateLink.Live(new.id, began, writing=false,micMuted=muted))
        AnnotateLink.microphone(new.id,::unmuteVisible)
        notifyAgain() // the exact session's notification now includes Mute/Unmute
        if(!requestedMuted&&muted)micUnavailable()
        // No audio file or AudioRecord until a permitted, current mic block.
        Thread({ listen(new) }, "h4x annotate").start()
        write(new)
        main.post(guard)
    }

    /** One that was cut off, by a crash or by the phone. The microphone stays closed. */
    private fun complete(id: String) {
        began=SystemClock.elapsedRealtime();runClock=CaptureClock(began);runClock.stop(began);stopping=true;discarded=false;muted=true;voiceBroken=false
        try {
            startTypedForeground(NOTE, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE)
        } catch (_: RuntimeException) { return }
        val old = store.open(id) ?: return leave()
        made = old
        captureEpisode=KeyboardStats.id()
        recordingOutcome=if(!PrivateTyping.on(this))SpeechOutcomeMetrics.start(SpeechOutcomeMetrics.Route.Annotate,captureEpisode)else null
        outcome()?.stage(SpeechOutcomeMetrics.Stage.Recovery,mapOf("recovery" to 1L,"transcriptEditable" to 0L))
        val previous=AnnotateCaptureStatus.read(old.folder)
        stopReason=previous?.reason;micInterrupted=previous?.micUnavailable==true
        committed = MeetingRules.repair(old.sound); heard = true; seen = true
        captureReceipt(old,"finalizing");analytics(old,"recovery-finish")
        try { old.cutOff(committed * 1000 / RATE,previous?.elapsedMs?:0L) } catch (_: IOException) {}
        AnnotateLink.tell(this, AnnotateLink.Live(id, began, writing=true,micMuted=true))
        write(old)
    }

    override fun pen(t: Long) { stills?.pen(t) }
    override fun drawing(now: Boolean) { stills?.drawing(now) }
    override fun stroke(one: JSONObject) { stills?.stroke(one) }
    override fun undo() { stills?.undo() }
    override fun turned() { pen?.screen?.let { if(!scopeChecking)stills?.size(it.width(),it.height()) } }
    override fun subtitles(on:Boolean){captionEnabled=on;synchronized(monitor){monitor.notifyAll()}}
    override fun mic(){
        val open=made?:return
        if(stopping)return
        if(muted)AnnotateLink.requestMic(this,open.id)else mute()
    }
    private fun captureTypes(withMic:Boolean)=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
        (if(withMic)ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
    private fun startupFailure(){android.widget.Toast.makeText(this,R.string.annotate_start_failed,android.widget.Toast.LENGTH_LONG).show()}
    private fun micUnavailable(){
        micInterrupted=true
        made?.let{captureReceipt(it,if(paused())"paused"else"recording");analytics(it,"microphone-unavailable")}
        alert(made?.id,R.string.annotate_mic_interrupted,R.string.annotate_mic_unavailable,AnnotateAlerts.MIC)
    }
    private fun mute(unavailable:Boolean=false){
        if(stopping||made==null||muted)return
        synchronized(monitor){muted=true;breakListening();runCatching{made?.micChanged(clock(),true)}}
        // Microphone is stopped before changing types. A platform refusal
        // to narrow the FGS must not stop projection or reopen the microphone.
        runCatching{startTypedForeground(NOTE,note(),captureTypes(false))}
        changed()
        outcome()?.stage(SpeechOutcomeMetrics.Stage.Pause,mapOf("micMuted" to 1L))
        if(unavailable)micUnavailable()
    }
    /** The only unmute path: invoked synchronously by the deliberate,
     * resumed non-exported Activity, with the live annotation matched. */
    private fun unmuteVisible():Boolean {
        if(stopping||made==null||!muted||voiceBroken||!micPermission(this)||!allowed(this))return false
        try{startTypedForeground(NOTE,note(),captureTypes(true))}catch(_:RuntimeException){return false}
        val at=clock()
        if(runCatching{made?.micChanged(at,false)}.isFailure){
            runCatching{startTypedForeground(NOTE,note(),captureTypes(false))};return false
        }
        synchronized(monitor){muted=false;breakListening()}
        changed();outcome()?.stage(SpeechOutcomeMetrics.Stage.Resume,mapOf("micMuted" to 0L));return true
    }
    override fun pause(){
        if(stopping||made==null)return
        synchronized(monitor){
            val now=SystemClock.elapsedRealtime()
            if(paused())runClock.resume(now)else runClock.pause(now)
            breakListening()
        }
        if(paused())stills?.pause()else if(!scopeChecking)stills?.resume()
        made?.let{captureReceipt(it,if(paused())"paused"else"recording");analytics(it,if(paused())"pause"else"resume")}
        changed()
        outcome()?.stage(if(paused())SpeechOutcomeMetrics.Stage.Pause else SpeechOutcomeMetrics.Stage.Resume)
    }
    /** A window-only or changed scope cannot silently become a full-screen annotation. Delay only for a normal rotation,
     * with neither microphone nor picture acquisition active while its dimensions are unconfirmed. */
    private var scopeGeneration=0
    private fun scope(w:Int,h:Int){
        if(stopping||made==null)return
        val generation=++scopeGeneration
        val same=pen?.screen?.let{it.width()==w&&it.height()==h}==true
        if(same){
            synchronized(monitor){if(scopeChecking){scopeChecking=false;breakListening()}}
            stills?.size(w,h);if(!paused())stills?.resume();return
        }
        synchronized(monitor){scopeChecking=true;breakListening()};stills?.pause()
        main.postDelayed({
            if(generation!=scopeGeneration||stopping)return@postDelayed
            val matches=pen?.screen?.let{it.width()==w&&it.height()==h}==true
            if(!matches)return@postDelayed stop(AnnotateEnd.Scope)
            synchronized(monitor){if(scopeChecking){scopeChecking=false;breakListening()}}
            stills?.size(w,h);if(!paused())stills?.resume()
        },250)
    }

    override fun stop()=stop(AnnotateEnd.User)
    override fun cancel(){if(made==null||stopping)return;discarded=true;words?.stop();stop(AnnotateEnd.Discard)}
    private fun stop(reason:AnnotateEnd) {
        val open = made ?: return
        if (stopping) return
        val lasted=synchronized(monitor){stopping=true;val at=runClock.stop(SystemClock.elapsedRealtime());breakListening();at}
        main.removeCallbacks(guard)
        stopReason=reason;captureReceipt(open,"finalizing",reason);analytics(open,"stop:"+reason.wire)
        outcome()?.stage(SpeechOutcomeMetrics.Stage.CaptureStopped,mapOf("captureMs" to lasted,"audioMs" to synchronized(monitor){committed}*1000/RATE,"stills" to open.stillCount.toLong(),"stop_${reason.name}" to 1L))
        if(reason.unexpected)alert(open.id,R.string.annotate_interrupted,reason.label,AnnotateAlerts.STOP)
        // Only a deliberate stop may open its review; interruption saves and
        // leaves both an actionable notification and durable local reason.
        if(reason==AnnotateEnd.User&&!discarded)runCatching {startActivity(Intent(this,AnnotateActivity::class.java).setAction(AnnotateActivity.LOOK).putExtra(ID,open.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
        val pictures = stills; stills = null
        val done = { try { open.lasted(lasted) } catch (_: IOException) {}; synchronized(monitor) { seen = true; monitor.notifyAll() } }
        // The last still comes before the pill goes, and the screen is let go right after it.
        if(pictures==null){done();release()}else pictures.close(save=!discarded){done();main.post(::release)}
        AnnotateLink.clearMicrophone(open.id)
        AnnotateLink.tell(this,AnnotateLink.Live(open.id,began,writing=true,micMuted=true))
        notifyAgain()
    }
    private fun release() {
        pen?.close(); pen = null
        projection?.let { projection = null; runCatching { it.stop() } }
    }

    /** Sparse WAV timestamps match the annotation clock, but only actual
     * captured spans are recognized. Muted/scope/paused intervals never open
     * AudioRecord or supply PCM to the decoder; a screen-only run has no WAV. */
    private fun listen(open: Annotating) {
        var written=0L
        var file:RandomAccessFile?=null
        var record:AudioRecord?=null
        var recordEpoch=-1L
        var spanOpen=false
        var fresh=true
        val block=ShortArray(RATE/10)
        val bytes=ByteBuffer.allocate(block.size*2).order(ByteOrder.LITTLE_ENDIAN)
        fun closeSpan(){
            if(spanOpen){open.closeAudioSpan(written);spanOpen=false}
        }
        fun closeMic(){
            val old=record;record=null;recordEpoch=-1
            try { synchronized(monitor){if(microphone===old)microphone=null;closeSpan();monitor.notifyAll()} }
            finally { runCatching{old?.let(MeetingWords::close)} }
        }
        fun unavailable(epoch:Long){main.post{
            if(synchronized(monitor){made===open&&!stopping&&!muted&&micEpoch==epoch})mute(unavailable=true)
        }}
        try {
            while(!stopping){
                val epoch=synchronized(monitor){micEpoch}
                if(!canListen()||(record!=null&&recordEpoch!=epoch)){
                    closeMic()
                    synchronized(monitor){if(!canListen()&&!stopping)monitor.wait(500)}
                    continue
                }
                val mic=record?:synchronized(monitor){
                    if(canListen()&&micEpoch==epoch)runCatching{MeetingWords.listen()}.getOrNull()?.also{
                        record=it;recordEpoch=epoch;microphone=it;fresh=true
                    }else null
                }
                if(mic==null){unavailable(epoch);synchronized(monitor){if(!stopping)monitor.wait(250)};continue}
                val n=runCatching{mic.read(block,0,block.size)}.getOrDefault(-1)
                if(n !in 1..block.size){
                    closeMic();unavailable(epoch)
                    synchronized(monitor){if(!stopping)monitor.wait(250)};continue
                }
                synchronized(monitor){
                    // Mute then immediate unmute, pause/resume, rotation and
                    // permission revocation all reject the obsolete block.
                    if(canListen()&&micEpoch==epoch&&recordEpoch==epoch&&microphone===mic){
                        val gap=if(fresh)(clock()*RATE/1000-written-n).coerceAtLeast(0L)
                            else MeetingRules.gap(written,n,clock()*RATE/1000,false)
                        val from=written+gap
                        if(!spanOpen||gap>0||fresh){
                            closeSpan();open.openAudioSpan(from,Models.name(this));spanOpen=true
                        }
                        val target=file?:RandomAccessFile(open.sound,"rw").also{it.write(MeetingRules.header(0));file=it}
                        fresh=false;bytes.clear();bytes.asShortBuffer().put(block,0,n)
                        target.seek(MeetingRules.HEADER+from*2);target.write(bytes.array(),0,n*2)
                        meter.accepted(block,n)
                        written=from+n;committed=written;monitor.notifyAll()
                    }
                }
                block.fill(0)
            }
        }catch(_:IOException){voiceBroken=true;main.post{if(made===open&&!stopping&&!muted)mute(unavailable=true)}}
        catch(_:SecurityException){voiceBroken=true;main.post{if(made===open&&!stopping&&!muted)mute(unavailable=true)}}
        catch(fault:RuntimeException){Crashes.note("annotate-mic",fault);voiceBroken=true;main.post{if(made===open&&!stopping&&!muted)mute(unavailable=true)}}
        finally {
            block.fill(0)
            val old=record;record=null
            synchronized(monitor){if(microphone===old)microphone=null;runCatching{closeSpan()}}
            runCatching{old?.let(MeetingWords::close)}
            file?.let{target->runCatching{target.use{it.setLength(MeetingRules.HEADER+written*2);it.seek(0);it.write(MeetingRules.header(written*2))}}}
            // Only our newly created empty file, if the first write failed.
            if(written==0L&&file!=null)open.sound.delete()
            synchronized(monitor){heard=true;monitor.notifyAll()}
        }
    }

    private fun write(open: Annotating) = Thread({
        // The words may fail; the pictures and the drawing are worth having without them.
        val why=if(discarded)null else try{words(open)}
            catch(_:IOException){getString(R.string.meeting_no_words)}
            catch(fault:RuntimeException){Crashes.note("annotate-words",fault);getString(R.string.meeting_no_words)}
            catch(fault:LinkageError){Crashes.note("annotate-words",fault);getString(R.string.meeting_no_words)}
        synchronized(monitor) { while (made === open && (!heard || !seen)) monitor.wait() }
        if (made !== open) return@Thread
        try {
            if(discarded){store.delete(open.id);outcome()?.finish(SpeechOutcomeMetrics.End.RecordingDiscarded)}else{
                open.missing(why);open.finishAudio(committed)
                val videoIncomplete=open.finishVideo(committed)
                if(videoIncomplete){
                    analytics(open,"video-incomplete");outcome()?.stage(SpeechOutcomeMetrics.Stage.VideoUnavailable);alert(open.id,R.string.annotate_video_interrupted,R.string.annotate_video_fallback,AnnotateAlerts.VIDEO)
                }
                open.finish()
                captureReceipt(open,"finished");analytics(open,"saved")
                outcome()?.finish(if(why!=null||videoIncomplete||micInterrupted)SpeechOutcomeMetrics.End.RecordingPartial else SpeechOutcomeMetrics.End.RecordingSaved,
                    mapOf("audioMs" to committed*1000/RATE,"stills" to open.stillCount.toLong(),"transcriptEditable" to 0L,"micInterrupted" to if(micInterrupted)1L else 0L)+open.videoOutcomeCounts())
                runCatching{AnnotateShare.enqueue(this,open.id)}.onFailure{Crashes.note("annotate-share",it)}
            }
        } catch (fault: Exception) {
            Crashes.note("annotate",fault);finalizationFailed(open)
        } catch (fault: LinkageError) {
            Crashes.note("annotate",fault);finalizationFailed(open)
        }
        main.post { if (made === open) leave() }
    }, "h4x annotate words").start()

    /** A piece that fails is tried again later, for the last time once nothing is recorded any more; then the others go on without
     * it. Returns why something is missing. */
    private fun words(open: Annotating): String? {
        var recognizer:MeetingWords?=null
        var input:RandomAccessFile?=null
        var done=open.heard
        var why:String?=null
        var again=true
        try {
            while(true){
                val work=synchronized(monitor){
                    var next=open.audioRanges(committed,heard).firstOrNull{it.to>done}
                    while(made===open&&!discarded&&!heard&&(next==null||(!next.closed&&next.to-maxOf(done,next.from)<=if(captionEnabled)CAPTION_PIECE else MeetingRules.LIVE_PIECE))){
                        monitor.wait();next=open.audioRanges(committed,heard).firstOrNull{it.to>done}
                    }
                    if(made!==open||discarded)return why
                    next?.let{Triple(it,micEpoch,if(captionEnabled)CAPTION_PIECE else MeetingRules.LIVE_PIECE)}
                }?:return why
                val (span,epoch,piece)=work
                // Advance across muted gaps without even passing them to the
                // decoder or constructing a recognizer for a screen-only run.
                done=maxOf(done,span.from)
                val file=input?:RandomAccessFile(open.sound,"r").also{input=it}
                val to=MeetingRules.cut(done,span.to,span.closed,piece){a,b->MeetingWords.quietest(file,a,b)}
                if(to<0){if(span.closed)break else continue}
                val voice=recognizer?:MeetingWords(this).also{recognizer=it;words=it}
                var said:MeetingWords.Said?=null
                val fault=try{said=voice.write(file,done,to,measure=outcome()!=null);null}catch(none:SpeechUnavailable){none.reason}
                    catch(_:Exception){getString(R.string.meeting_no_words)}catch(_:LinkageError){getString(R.string.meeting_no_words)}
                if(discarded)return why
                if(fault!=null&&(!span.closed||again)){
                    if(span.closed)again=false
                    SpeechModel.releaseNow()
                    val until=SystemClock.elapsedRealtime()+AGAIN_MS
                    synchronized(monitor){while(made===open&&!discarded&&!heard)monitor.wait((until-SystemClock.elapsedRealtime()).takeIf{it>0}?:break)}
                    continue
                }
                if(fault!=null)why=fault
                again=true;val from=done;done=to;open.heard(done,said)
                outcome()?.let{event->
                    said?.let{event.model(it.model,it.language)}
                    event.stage(SpeechOutcomeMetrics.Stage.SegmentSaved,mapOf("segments" to 1L,"segmentFailed" to if(fault!=null)1L else 0L,
                        "audioMs" to (to-from)*1000/RATE,"recognizedWords" to 0L,"formattedWords" to 0L)+said?.metrics.orEmpty())
                }
                if(captionEnabled&&!span.closed&&!said?.text.isNullOrBlank()){
                    val text=said!!.text
                    main.post{if(made===open&&!stopping&&!paused()&&!muted&&captionEnabled&&synchronized(monitor){micEpoch==epoch})pen?.caption(text)}
                }
            }
        }finally {runCatching{input?.close()}}
        return why
    }

    private fun finalizationFailed(open:Annotating,issue:AnnotateEnd=AnnotateEnd.Packaging){
        captureReceipt(open,"interrupted",stopReason?:issue,issue);analytics(open,"finalization-failed:"+issue.wire)
        outcome()?.finish(SpeechOutcomeMetrics.End.RecordingPartial)
        val show={alert(open.id,R.string.annotate_interrupted,issue.label,AnnotateAlerts.STOP)}
        if(Looper.myLooper()==Looper.getMainLooper())show()else main.post{show()}
    }
    /** Android's short-service finalization limit is not a capture-duration
     * limit. Keep the existing draft and explicitly report incomplete packing. */
    override fun onTimeout(startId: Int) {
        if(!stopping&&made!=null){stop(AnnotateEnd.PlatformTimeout);return}
        made?.let{finalizationFailed(it,AnnotateEnd.Timeout)}
        leave()
    }

    /** Whoever still writes words for it stops: only what [made] says is worked on. */
    private fun drop() {
        outcome()?.finish(SpeechOutcomeMetrics.End.RecordingInterrupted);recordingOutcome=null
        val id = made?.id
        made = null
        AnnotateLink.clearMicrophone(id)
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
        val open=made;val unexpected=open!=null&&!discarded&&!stopping
        val unfinishedPacking=open!=null&&!discarded&&stopping&&AnnotateCaptureStatus.read(open.folder)?.phase!="finished"
        synchronized(monitor){stopping=true;runClock.stop(SystemClock.elapsedRealtime());breakListening()}
        if(unexpected&&open!=null){
            stopReason=AnnotateEnd.Service;captureReceipt(open,"interrupted",stopReason);analytics(open,"stop:service")
            runCatching{open.lasted(clock())};alert(open.id,R.string.annotate_interrupted,AnnotateEnd.Service.label,AnnotateAlerts.STOP)
        }else if(unfinishedPacking&&open!=null){
            captureReceipt(open,"interrupted",stopReason?:AnnotateEnd.Service,AnnotateEnd.Service)
            analytics(open,"finalization-interrupted:service")
            alert(open.id,R.string.annotate_interrupted,R.string.annotate_finish_failed,AnnotateAlerts.STOP)
        }
        main.removeCallbacksAndMessages(null)
        stills?.close {}; stills = null
        release()
        drop()
    }

    private fun notifyAgain(){runCatching{getSystemService(NotificationManager::class.java).notify(NOTE,note())}}
    private fun alert(id:String?,title:Int,reason:Int,number:Int)=AnnotateAlerts.show(this,id,title,reason,number)
    private fun note(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.annotate), NotificationManager.IMPORTANCE_LOW))
        fun ask(action: String) = PendingIntent.getService(this, 0, Intent(this, AnnotateService::class.java).setAction(action).putExtra(ID,made?.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_own_annotate).setOngoing(true).setOnlyAlertOnce(true)
            .immediateForeground()
            .setContentTitle(getString(if(stopping)R.string.annotate_writing else if(paused())R.string.annotate_paused else if(muted)R.string.annotate_screen_only else R.string.annotate_recording))
            .setContentText(getString(if(stopping)R.string.annotate_writing_note else if(paused())R.string.recording_paused else if(muted)R.string.annotate_screen_only_note else R.string.annotate_recording_note))
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, AnnotateActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            // Since Android 14 it can be swiped away; whoever is recorded keeps seeing it.
            .setDeleteIntent(ask(SHOW))
            .apply {
                if (stopping) return@apply
                setUsesChronometer(!paused()).setShowWhen(!paused()).setWhen(System.currentTimeMillis()-clock())
                addAction(Notification.Action.Builder(Icon.createWithResource(this@AnnotateService,if(paused())R.drawable.ic_own_play else R.drawable.ic_own_pause),getString(if(paused())R.string.recording_resume else R.string.recording_pause),ask(if(paused())RESUME else PAUSE)).build())
                made?.id?.let { id ->
                    val intent=if(muted)PendingIntent.getActivity(this@AnnotateService,3,AnnotateMicActivity.intent(this@AnnotateService,id),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)else ask(MUTE)
                    addAction(Notification.Action.Builder(Icon.createWithResource(this@AnnotateService,if(muted)R.drawable.ic_mic else R.drawable.ic_own_mic_off),
                        getString(if(muted)R.string.annotate_unmute else R.string.annotate_mute),intent).build())
                }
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
        internal const val MUTE="ly.anoma.hex.annotate.MUTE"
        internal const val MIC_MUTED="microphoneMuted"
        private const val CAPTION_PIECE=RATE*5
        internal const val CONSENT = "consent"
        internal const val APP = "app"
        internal const val ID = "id"
        private const val CHANNEL = "annotate"
        private const val NOTE = 42
        private const val HEARTBEAT_MS=10_000L
        private const val ANALYTICS_MS=60_000L
        private const val NOTIFICATION_CHECK_MS=1_000L
        private const val NOTIFICATION_GRACE_MS=3_000L
        /** So long after a piece failed it is tried again, sooner when the recording ends. */
        private const val AGAIN_MS = 15_000L

        /** Nothing is recorded that can't be seen: not without the notification, and not without the pill. */
        internal fun micPermission(context:Context)=context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED
        internal fun allowed(context: Context) = Settings.canDrawOverlays(context) && visible(context)
        internal fun visible(context: Context) = MeetingService.visible(context, CHANNEL)
    }
}
