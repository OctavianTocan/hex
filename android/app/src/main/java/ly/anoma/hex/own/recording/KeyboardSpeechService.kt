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
import ly.anoma.hex.immediateForeground
import ly.anoma.hex.keyboard.KeyboardCapture
import ly.anoma.hex.keyboard.KeyboardCaptureLink
import ly.anoma.hex.keyboard.KeyboardContinuation
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.startTypedForeground

/** Foreground owner for an explicitly initiated keyboard dictation. The same MicCapture remains in
 * its KeyboardCapture bridge; changing presentation never opens or replaces a microphone. */
class KeyboardSpeechService:Service(){
    private val main=Handler(Looper.getMainLooper())
    private var capture:KeyboardCapture?=null
    private var window:AnywhereSpeechWindow?=null
    private var result:AnywhereSpeechResult?=null
    private var running=false;private var retired=false;private var short=false;private var refreshing=false
    private data class Completion(val original:String,val raw:String,val options:SpeechOptions)
    private val waiting=ArrayDeque<Completion>()
    private val review by lazy{DictationReview(this,main,::reviewChanged)}
    internal val hasReview get()=result?.active==true||waiting.isNotEmpty()
    private var surfacePhase=SpeechPhase.Idle
    private var notifiedReview=false
    private var windowRejected=false
    private val guard=object:Runnable{override fun run(){
        val owner=capture?:return
        if(!running)return
        val active=owner.actualPhase==SpeechPhase.Opening||owner.actualPhase==SpeechPhase.Listening
        if(active){
            // These are actual privacy/control limitations, never just a hide or an editor epoch change.
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||locked()||
                AnywhereLink.focused?.anywhereProtected()==true||(!visible(this@KeyboardSpeechService)&&!Settings.canDrawOverlays(this@KeyboardSpeechService))){
                Toast.makeText(this@KeyboardSpeechService,R.string.keyboard_continuation_stopped,Toast.LENGTH_LONG).show()
                owner.finishFrom(null)
            }
        }
        refresh();if(running)main.postDelayed(this,450)
    }}
    private fun locked()=getSystemService(KeyguardManager::class.java)?.isKeyguardLocked==true
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val token=intent?.getLongExtra(TOKEN,0L)?:0L
        if(intent?.action==START){
            val owner=KeyboardCaptureLink.find(token)
            if(owner!=null&&owner.waitingForForeground&&capture==null)begin(owner)else if(!running)stopSelf(startId)
        }else if(capture?.id==token&&running){
            when(intent?.action){
                FINISH->capture?.finishFrom(null)
                COPY->if(!locked()&&AnywhereLink.focused?.anywhereProtected()!=true)result?.copy()
                CANCEL->if(hasReview)advanceResult()else if(capture?.awaitingReview==true)capture?.discardPostReview()else capture?.cancelLatest()
            }
        }else if(!running)stopSelf(startId)
        return START_NOT_STICKY
    }
    private fun begin(owner:KeyboardCapture){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED||!controlsPossible(this)){
            owner.foregroundDenied();stopSelf();return
        }
        // Only this original, explicit keyboard request can promote the service. Permission denial is
        // handled before starting a microphone, never by re-opening one when the keyboard disappears.
        try{startTypedForeground(NOTE,note(owner,false),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)}
        catch(_:RuntimeException){owner.foregroundDenied();stopSelf();return}
        capture=owner;running=true
        if(!owner.activate(this)){refresh();return}
        refresh();if(running)main.post(guard)
    }
    internal fun refresh(){
        val owner=capture?:return
        if(!running||refreshing)return
        refreshing=true
        try {
            val phase=owner.actualPhase
            if(phase!=SpeechPhase.Idle){
                val surface=KeyboardContinuation.surface(true,owner.originalVisible,Settings.canDrawOverlays(this)&&!windowRejected&&!locked()&&AnywhereLink.focused?.anywhereProtected()!=true,visible(this))
                if(surface==KeyboardContinuation.Surface.Floating){
                    var dock=window
                    if(dock==null){dock=AnywhereSpeechWindow(this,{owner.finishFrom(null)},owner::cancelLatest,{},owner.anywhereOrigin);dock.view.status(phase,false)
                        if(owner.wordsNow.isNotBlank())dock.view.heard(owner.wordsNow);dock.view.level(owner.levelNow)
                        if(dock.open()){window=dock;surfacePhase=phase}else{
                            dock.close();windowRejected=true
                            if(!visible(this)&&(phase==SpeechPhase.Opening||phase==SpeechPhase.Listening)){
                                Toast.makeText(this,R.string.keyboard_continuation_stopped,Toast.LENGTH_LONG).show();owner.finishFrom(null)
                            }
                        }
                    }else if(phase!=surfacePhase){dock.view.status(phase);surfacePhase=phase}
                    AnywhereLink.keyboardControls(window?.showing==true)
                }else{if(surface==KeyboardContinuation.Surface.Keyboard)windowRejected=false;hideDock();if(surface==KeyboardContinuation.Surface.Unavailable&&(phase==SpeechPhase.Opening||phase==SpeechPhase.Listening)){
                    Toast.makeText(this,R.string.keyboard_continuation_stopped,Toast.LENGTH_LONG).show();owner.finishFrom(null)
                }}
                return
            }
            hideDock()
            if(result?.active!=true&&waiting.isNotEmpty())showNext()
            if(hasReview||owner.awaitingReview){
                if(!short){
                    short=true
                    val type=if(Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE
                    if(runCatching{startTypedForeground(NOTE,note(owner,hasReview),type)}.isFailure){
                        // The microphone is already closed. Keep an existing visible result/notification as possible.
                        if(visible(this))getSystemService(NotificationManager::class.java).notify(NOTE,note(owner,hasReview))
                    }
                }
                if(hasReview){
                    if(!locked()&&AnywhereLink.focused?.anywhereProtected()!=true)result?.display()else result?.hide()
                    if(!notifiedReview){notifiedReview=true;getSystemService(NotificationManager::class.java).notify(NOTE,note(owner,true))}
                }
                return
            }
            retire()
        }finally{refreshing=false}
    }
    private fun hideDock(){window?.close();window=null;surfacePhase=SpeechPhase.Idle;AnywhereLink.keyboardControls(false)}
    internal fun words(words:String){window?.view?.heard(words)}
    internal fun level(level:Float){window?.view?.level(level)}
    internal fun keep(text:String,raw:String,options:SpeechOptions):Boolean{
        if(!running||text.isBlank())return false
        waiting.addLast(Completion(text,raw,options.copy(measurement=null)));refresh();return true
    }
    private fun showNext(){
        val completion=waiting.removeFirstOrNull()?:return
        val plan=completion.options.postPlan?.takeIf{!PrivateTyping.on(this)&&it.accepts(completion.original)}
        val next=AnywhereSpeechResult(this,main,::advanceResult,completion.options.anywhereOrigin,{true})
        result=next
        next.offer(completion.original,completion.raw,plan!=null)
        if(plan!=null){val take=DictationReview.Take(completion.original,completion.raw,completion.options.copy(postPlan=null),null,0,null,plan)
            if(review.offer(take))review.begin(take)else next.processed(null,R.string.post_failed)}
    }
    private fun reviewChanged(){val take=review.current?:return
        when(take.state){DictationReview.State.Ready->result?.processed(take.result)
            DictationReview.State.Failed->result?.processed(null,R.string.post_failed)
            DictationReview.State.Stopped->result?.processed(null,R.string.post_stopped)
            else->Unit}
    }
    private fun advanceResult(){result?.retire();result=null;review.retire();refresh()}
    private fun retire(){
        if(retired)return;retired=true;running=false;main.removeCallbacksAndMessages(null);hideDock()
        result?.retire();result=null;waiting.clear();review.retire()
        val owner=capture;capture=null;owner?.serviceEnded(this)
        stopForeground(STOP_FOREGROUND_REMOVE);getSystemService(NotificationManager::class.java).cancel(NOTE);stopSelf()
    }
    override fun onConfigurationChanged(next:Configuration){super.onConfigurationChanged(next);windowRejected=false;window?.reload();result?.reload();refresh()}
    override fun onDestroy(){retire();super.onDestroy()}
    override fun onTimeout(startId:Int){retire()}
    private fun note(owner:KeyboardCapture,ready:Boolean):Notification{
        val manager=getSystemService(NotificationManager::class.java);manager.createNotificationChannel(NotificationChannel(CHANNEL,getString(R.string.home_dictate),NotificationManager.IMPORTANCE_LOW))
        val reviewOnly=owner.awaitingReview&&!ready
        fun action(id:Int,title:Int,verb:String)=Notification.Action.Builder(null,getString(title),PendingIntent.getService(this,id,Intent(this,KeyboardSpeechService::class.java).setAction(verb).putExtra(TOKEN,owner.id).setData(android.net.Uri.parse("hex://keyboard-dictation/${owner.id}/$verb")),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        val builder=Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_mic).setContentTitle(getString(if(ready)R.string.anywhere_dictation_result else if(reviewOnly)R.string.post_review else R.string.home_dictate))
            .immediateForeground().setOngoing(!ready).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_SECRET).setShowWhen(false)
        if(!reviewOnly)builder.addAction(action(31,if(ready)R.string.anywhere_copy else R.string.home_finish,if(ready)COPY else FINISH))
        builder.addAction(action(32,if(ready||reviewOnly)R.string.quick_close else R.string.home_cancel,CANCEL))
        return builder.build()
    }
    companion object{
        private const val START="ly.anoma.hex.keyboard.dictation.START";private const val FINISH="ly.anoma.hex.keyboard.dictation.FINISH"
        private const val COPY="ly.anoma.hex.keyboard.dictation.COPY";private const val CANCEL="ly.anoma.hex.keyboard.dictation.CANCEL"
        const val TOKEN="keyboard-dictation-owner";private const val CHANNEL="keyboard-dictation";private const val NOTE=9823
        fun visible(context:Context):Boolean{val nm=context.getSystemService(NotificationManager::class.java);nm.createNotificationChannel(NotificationChannel(CHANNEL,context.getString(R.string.home_dictate),NotificationManager.IMPORTANCE_LOW));return nm.areNotificationsEnabled()&&nm.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE}
        fun controlsPossible(context:Context)=visible(context)||Settings.canDrawOverlays(context)
        fun request(context:Context,id:Long):Boolean=controlsPossible(context)&&runCatching{context.startForegroundService(Intent(context,KeyboardSpeechService::class.java).setAction(START).putExtra(TOKEN,id))}.isSuccess
    }
}
