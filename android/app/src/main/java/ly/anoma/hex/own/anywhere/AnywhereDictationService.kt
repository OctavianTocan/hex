package ly.anoma.hex.own

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.speechNote
import ly.anoma.hex.speech.*
import ly.anoma.hex.startTypedForeground
import ly.anoma.hex.immediateForeground

/** Detached voice is an explicit, visible foreground microphone session. Does not read an editor, send, or learn. */
class AnywhereDictationService:Service(){
    private val main=Handler(Looper.getMainLooper());private var lease:RecordingLease?=null
    private var window:AnywhereSpeechWindow?=null;private var running=false;private var closing=false
    private var phase=SpeechPhase.Idle;private var detaching=false
    private lateinit var capture:MicCapture
    private var outcome:SpeechOutcomeMetrics?=null
    private val result by lazy{AnywhereSpeechResult(this,main,::retire,copiedWords={words->
        if(!PrivateTyping.on(this))outcome?.finish(SpeechOutcomeMetrics.End.Copied,mapOf("copiedWords" to words))
    })}
    private val review by lazy{DictationReview(this,main,::reviewChanged)}
    private val guard=object:Runnable{override fun run(){
        if(!running)return
        val locked=getSystemService(KeyguardManager::class.java)?.isKeyguardLocked==true
        val protected=AnywhereLink.focused?.anywhereProtected()==true
        if(protected||PrivateTyping.on(this@AnywhereDictationService)){outcome?.finish(SpeechOutcomeMetrics.End.Protected);outcome=null;capture.retireOutcome()}
        if(phase==SpeechPhase.Opening||phase==SpeechPhase.Listening){
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!visible(this@AnywhereDictationService)||protected){fail(R.string.anywhere_dictation_stopped);return}
            // Losing the overlay or closing the launcher ends the microphone, but a completed take
            // remains explicitly copyable from its existing visible notification. No automatic copy.
            if(locked||!Settings.canDrawOverlays(this@AnywhereDictationService)||!AnywhereLink.enabled){capture.finish();window?.close();window=null}
        }
        if(locked||protected){window?.close();window=null}
        if(!locked&&!protected&&phase==SpeechPhase.Transcribing&&window==null&&AnywhereLink.enabled&&Settings.canDrawOverlays(this@AnywhereDictationService)){
            val dock=AnywhereSpeechWindow(this@AnywhereDictationService,{},::retire,{});dock.view.status(phase,false);if(dock.open())window=dock else dock.close()
        }
        if(result.active){if(locked||protected)result.hide()else if(!result.display()&&!visible(this@AnywhereDictationService)){retire();return}}
        if(running)main.postDelayed(this,450)
    }}
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        when(intent?.action){
            START->if(!running)begin()
            FINISH->if(running&&(phase==SpeechPhase.Opening||phase==SpeechPhase.Listening))capture.finish()
            COPY->if(running&&result.active&&AnywhereLink.focused?.anywhereProtected()!=true)result.copy()
            CANCEL->retire()
            else->retire()
        }
        return START_NOT_STICKY
    }
    private fun begin(){
        if(AnywhereLink.captureActive()||!AnywhereLink.enabled||!visible(this)||!Settings.canDrawOverlays(this)||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){fail(R.string.anywhere_dictation_stopped);return}
        try{startTypedForeground(NOTE,note(false),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)}catch(_:RuntimeException){fail(R.string.audio_foreground_failed);return}
        lease=RecordingLease.take(this)?:run{fail(R.string.audio_busy);return}
        running=true
        // Make Stop and Cancel visible before opening the microphone; a failed overlay never starts recording.
        val dock=AnywhereSpeechWindow(this,{if(::capture.isInitialized)capture.finish()},::retire,{})
        window=dock;dock.view.status(SpeechPhase.Opening,false)
        if(!dock.open()){fail(R.string.anywhere_window_failed);return}
        capture=MicCapture(applicationContext,LocalSpeech(applicationContext),DictationPlace.QuickSettings,
            measureDetached={ !PrivateTyping.on(this)&&AnywhereLink.focused?.anywhereProtected()!=true },
            update=::phaseChanged,meter={window?.view?.level(it)},insert=::received,partly={words,_->window?.view?.heard(words)})
        val base=SpeechPreferences(this).options(null).copy(mayLearn=false,learnFixes=false,nearby={emptyList()})
        val options=base.copy(postPlan=if(!PrivateTyping.on(this)&&base.style!=Style.Verbatim)DictationProcess(this).plan(null)else null)
        runCatching{capture.start(options,live=Moves.of(this).liveWords)}.onFailure{fail(R.string.audio_record_failed);return}
        if(running&&phase!=SpeechPhase.Idle){detaching=true;AnywhereLink.detached(true);main.post(guard)}
    }
    private fun phaseChanged(next:SpeechPhase,why:String?){
        if(!running||closing)return
        phase=next
        if(next==SpeechPhase.Idle){
            window?.close();window=null;lease?.close();lease=null
            if(!result.active){speechNote(why)?.let{Toast.makeText(this,it,Toast.LENGTH_LONG).show()};retire();return}
            // The explicit backup note belongs to this result, even without a focused editor.
            speechNote(why)?.let{Toast.makeText(this,it,Toast.LENGTH_LONG).show()}
            // No microphone remains. Android 14+ limits this short, local review to its normal foreground deadline.
            if(Build.VERSION.SDK_INT>=34){runCatching{startTypedForeground(NOTE,note(true),ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)}.onFailure{retire();return}}
            else {stopForeground(STOP_FOREGROUND_REMOVE);if(visible(this))getSystemService(NotificationManager::class.java).notify(NOTE,note(true))}
        }else {window?.view?.status(next);speechNote(why)?.let{Toast.makeText(this,it,Toast.LENGTH_LONG).show()}}
    }
    private fun received(text:String,raw:String,options:SpeechOptions,field:Int){
        if(!running||closing)return
        outcome=options.measurement?.outcome
        if(PrivateTyping.on(this)||AnywhereLink.focused?.anywhereProtected()==true){outcome?.finish(SpeechOutcomeMetrics.End.Protected);outcome=null}
        outcome?.stage(SpeechOutcomeMetrics.Stage.Recovery,mapOf("detachedResultWords" to OutcomeWords.count(text)))
        val plan=options.postPlan?.takeIf{!PrivateTyping.on(this)&&it.accepts(text)}
        window?.close();window=null
        if(!result.offer(text,raw,plan!=null)){Toast.makeText(this,R.string.anywhere_dictation_notification,Toast.LENGTH_SHORT).show()}
        if(plan!=null){val take=DictationReview.Take(text,raw,options.copy(postPlan=null),null,field,null,plan)
            if(review.offer(take))review.begin(take)else result.processed(null,R.string.post_failed)}
    }
    private fun reviewChanged(){val take=review.current?:return
        when(take.state){DictationReview.State.Ready->{take.result?.let{chosen->outcome?.stage(SpeechOutcomeMetrics.Stage.Review,
            mapOf("reviewWords" to OutcomeWords.count(chosen))+OutcomeWords.compare(take.original,chosen)?.fields("review").orEmpty())}
            result.processed(take.result)}
            DictationReview.State.Failed->result.processed(null,R.string.post_failed)
            DictationReview.State.Stopped->result.processed(null,R.string.post_stopped)
            else->Unit}
    }
    private fun fail(reason:Int){Toast.makeText(this,reason,Toast.LENGTH_LONG).show();retire()}
    private fun retire(){
        if(closing)return;closing=true;running=false;main.removeCallbacksAndMessages(null)
        outcome?.finish(if(PrivateTyping.on(this))SpeechOutcomeMetrics.End.Protected else SpeechOutcomeMetrics.End.Closed);outcome=null
        window?.close();window=null;result.retire();review.retire()
        if(::capture.isInitialized)capture.close();lease?.close();lease=null;if(detaching){detaching=false;AnywhereLink.detached(false)}
        stopForeground(STOP_FOREGROUND_REMOVE);getSystemService(NotificationManager::class.java).cancel(NOTE);stopSelf()
    }
    override fun onConfigurationChanged(next:Configuration){super.onConfigurationChanged(next);window?.reload();if(result.active)result.reload()}
    override fun onDestroy(){retire();super.onDestroy()}
    private fun note(ready:Boolean):Notification{
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,getString(R.string.home_dictate),NotificationManager.IMPORTANCE_LOW))
        fun action(id:Int,title:Int,verb:String)=Notification.Action.Builder(null,getString(title),PendingIntent.getService(this,id,Intent(this,AnywhereDictationService::class.java).setAction(verb),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle(getString(if(ready)R.string.anywhere_dictation_result else R.string.home_dictate))
            .immediateForeground().setOngoing(!ready).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_SECRET).setShowWhen(false)
            .addAction(action(20,if(ready)R.string.anywhere_copy else R.string.home_finish,if(ready)COPY else FINISH))
            .addAction(action(21,if(ready)R.string.quick_close else R.string.home_cancel,CANCEL)).build()
    }
    companion object{
        const val START="ly.anoma.hex.anywhere.dictation.START";private const val FINISH="ly.anoma.hex.anywhere.dictation.FINISH"
        private const val COPY="ly.anoma.hex.anywhere.dictation.COPY";const val CANCEL="ly.anoma.hex.anywhere.dictation.CANCEL"
        private const val CHANNEL="anywhere-dictation";private const val NOTE=9822
        fun visible(context:Context):Boolean{val nm=context.getSystemService(NotificationManager::class.java);nm.createNotificationChannel(NotificationChannel(CHANNEL,context.getString(R.string.home_dictate),NotificationManager.IMPORTANCE_LOW));return nm.areNotificationsEnabled()&&nm.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE}
    }
}
