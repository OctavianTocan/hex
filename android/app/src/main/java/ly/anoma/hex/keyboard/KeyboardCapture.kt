package ly.anoma.hex.keyboard

import android.content.Intent
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.Toast
import ly.anoma.hex.R
import ly.anoma.hex.own.AnywhereLink
import ly.anoma.hex.own.KeyboardSpeechLaunchActivity
import ly.anoma.hex.own.KeyboardSpeechService
import ly.anoma.hex.speech.*
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

/** Main-thread registry of the one keyboard session. Contains neither an editor's text nor audio. */
internal object KeyboardCaptureLink {
    var current:KeyboardCapture?=null;private set
    fun claim(owner:KeyboardCapture):Boolean {
        if(current!=null&&current!==owner)return false
        current=owner;AnywhereLink.keyboardCapture(true);return true
    }
    fun release(owner:KeyboardCapture){if(current===owner){current=null;AnywhereLink.keyboardControls(false);AnywhereLink.keyboardCapture(false)}}
    fun find(id:Long)=current?.takeIf{it.id==id}
    private val tokens=AtomicLong()
    fun token()=tokens.incrementAndGet()
}

/** Retains the actual MicCapture and its accepted ticket across UI/IME visibility changes. UI callbacks
 * use a weak owner and exact editor connection. The foreground service holds this bridge, not an IME view. */
internal class KeyboardCapture(ime:HexKeyboard){
    private val context=ime.applicationContext
    private val owner=WeakReference(ime)
    val id=KeyboardCaptureLink.token()
    private class Take(val id:Long,val field:Int,val connection:WeakReference<InputConnection>,val options:SpeechOptions,
                       val live:Boolean,val command:((String,Int)->Unit)?,val outcome:SpeechOutcomeMetrics?){
        @Volatile var contextAllowed=true
        var fallbackTried=false
    }
    private val takes=LinkedHashMap<Long,Take>()
    private var pending:Take?=null
    private var service:KeyboardSpeechService?=null
    private var shown=false
    private var destroyed=false
    private var closed=false
    private var reviewPending=false
    private var lastWords=""
    private var lastLevel=0f
    private var currentAnywhere=false
    private fun latest()=pending?:takes.values.lastOrNull()
    private fun valid(take:Take?,ime:HexKeyboard?=owner.get())=take!=null&&ime!=null&&!destroyed&&
        take.connection.get()?.let{ime.acceptsSpeech(take.field,it)}==true
    private val actual=MicCapture(context,LocalSpeech(context),DictationPlace.Keyboard,
        mayMeasure={shown&&valid(latest())&&owner.get()?.canMeasureSpeech()==true},
        mayLogHistory={shown&&valid(latest())&&owner.get()?.canLogSpeech()==true},
        update=::changed,meter=::level,insert=::delivered,partly=::words)
    val actualPhase get()=if(pending!=null)SpeechPhase.Opening else actual.phase
    /** A new editor must not show, start, or accept another field's live session. */
    val phase get()=actualPhase.takeIf{it==SpeechPhase.Idle||valid(latest())}?:SpeechPhase.Idle
    val canStart get()=!closed&&!destroyed&&pending==null&&actual.canStart&&!reviewPending&&service?.hasReview!=true&&
        (KeyboardCaptureLink.current==null||KeyboardCaptureLink.current===this)&&(!actual.hasNewerRecording||valid(latest()))
    val awaitingEarlier get()=actual.awaitingEarlier&&valid(latest())
    val spokenLanguage get()=pending?.options?.spoken?:actual.spokenLanguage
    val hasNewerRecording get()=pending!=null||actual.hasNewerRecording
    val originalVisible get()=shown&&owner.get()?.isInputViewShown==true&&valid(latest())
    val anywhereOrigin get()=pending?.options?.anywhereOrigin?:takes.values.lastOrNull()?.options?.anywhereOrigin?:currentAnywhere
    val wordsNow get()=lastWords
    val levelNow get()=lastLevel
    val awaitingReview get()=reviewPending
    val waitingForForeground get()=pending!=null
    fun ownsGlobal(ime:HexKeyboard)=owner.get()===ime&&anywhereOrigin&&valid(latest(),ime)&&actualPhase!=SpeechPhase.Idle

    /** Actual recorder start is gated on the already-promoted, user-visible microphone service. */
    fun start(options:SpeechOptions,field:Int,live:Boolean=false,command:((String,Int)->Unit)?=null){
        val ime=owner.get()?:return
        val input=ime.currentInputConnection?:return
        if(!canStart||!ime.acceptsSpeech(field,input)||!KeyboardCaptureLink.claim(this))return
        val token=KeyboardCaptureLink.token()
        val outcome=if(command==null&&options.mayLearn&&ime.canLogSpeech())SpeechOutcomeMetrics.start(options.outcomeRoute)else null
        val origin=Take(token,field,WeakReference(input),options.copy(keyboardTakeId=token),live,command,outcome)
        pending=origin;currentAnywhere=options.anywhereOrigin;lastWords="";lastLevel=0f
        changed(SpeechPhase.Opening,null)
        val foreground=service
        if(foreground!=null){activate(foreground);return}
        if(!KeyboardSpeechService.request(context,id))foregroundDenied()
    }
    fun activate(foreground:KeyboardSpeechService):Boolean {
        val take=pending?:return false
        if(closed||KeyboardCaptureLink.current!==this)return false
        service=foreground;pending=null;takes[take.id]=take
        val options=take.options.copy(nearby={if(take.contextAllowed)take.options.nearby()else emptyList()})
        val accepted=runCatching{actual.start(options,take.field,live=take.live,command=take.command?.let{command(take,it)},originOutcome=take.outcome)}.getOrDefault(false)
        if(!accepted){take.outcome?.finish(SpeechOutcomeMetrics.End.Failed);takes.remove(take.id)
            // MicCapture already published the precise primary/backup refusal.
            if(!actual.modelUnavailable)changed(actual.phase,context.getString(R.string.keyboard_note_microphone))
        }
        return accepted
    }
    /** Android checks while-in-use permission separately from a background-start exemption. If the direct
     * visible keyboard cannot promote, only the original explicit request may open a normal visible activity. */
    fun foregroundDenied(){
        val take=pending?:return
        val ime=owner.get()
        if(!take.fallbackTried&&shown&&valid(take,ime)){
            take.fallbackTried=true
            if(runCatching{ime!!.startActivity(Intent(ime,KeyboardSpeechLaunchActivity::class.java).putExtra(KeyboardSpeechLaunchActivity.TOKEN,id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.isSuccess)return
        }
        reject(context.getString(R.string.keyboard_continuation_unavailable))
    }
    fun reject(note:String,end:SpeechOutcomeMetrics.End=SpeechOutcomeMetrics.End.Failed){
        val take=pending?:return
        take.outcome?.finish(end)
        pending=null;changed(actual.phase,note)
        if(!actual.hasNewerRecording&&service==null){KeyboardCaptureLink.release(this);if(destroyed)closeActual()}
    }
    fun finishFrom(panel:View?){
        if(pending!=null){reject(context.getString(R.string.keyboard_note_no_speech),SpeechOutcomeMetrics.End.Empty);return}
        actual.finishFrom(panel)
    }
    fun finishAs(panel:View?,next:(String,Int)->Unit){
        val take=latest()?:return
        if(pending!=null){reject(context.getString(R.string.keyboard_note_no_speech),SpeechOutcomeMetrics.End.Empty);return}
        actual.finishAs(panel,command(take,next))
    }
    private fun command(take:Take,action:(String,Int)->Unit):(String,Int)->Unit={text,field->
        takes.remove(take.id)
        // Delivery already occurs on the main thread. Keep the service alive until the exact visible
        // origin has been rechecked after MicCapture publishes its new phase.
        val foreground=service
        reviewPending=true
        android.os.Handler(android.os.Looper.getMainLooper()).post{
            val ime=owner.get()
            if(shown&&valid(take,ime)&&!actual.hasNewerRecording&&ime?.isInputViewShown==true)action(text,field)
            else foreground?.keep(text,text,take.options.copy(postPlan=null,mayLearn=false,learnFixes=false))
            reviewPending=false;foreground?.refresh()
        }
    }
    fun cancelLatest(){
        if(pending!=null){reject(context.getString(R.string.keyboard_note_no_speech),SpeechOutcomeMetrics.End.Canceled);return}
        latest()?.let{takes.remove(it.id)};actual.cancelLatest()
    }
    fun cancel(){pending?.outcome?.finish(SpeechOutcomeMetrics.End.Canceled);pending=null;takes.clear();actual.cancel()}

    /** These transitions intentionally do not call MicCapture.start, leave, finish, cancel or close. */
    fun show(){shown=true;service?.refresh()}
    fun replayVisible(){
        if(!originalVisible||actualPhase==SpeechPhase.Idle)return
        val ime=owner.get()?:return
        ime.speechStatus(actualPhase,null)
        if(lastWords.isNotBlank())latest()?.let{ime.speechWords(lastWords,it.field)}
        ime.speechLevel(lastLevel)
    }
    fun hide(){shown=false;pending?.contextAllowed=false;takes.values.forEach{it.contextAllowed=false};service?.refresh()}
    fun fieldChanged(){pending?.contextAllowed=false;takes.values.forEach{it.contextAllowed=false};service?.refresh()}
    fun detach(){
        destroyed=true;hide();owner.clear()
        if(service==null&&!hasNewerRecording){closeActual();KeyboardCaptureLink.release(this)}
    }
    fun postReview(on:Boolean){reviewPending=on;service?.refresh()}
    fun discardPostReview(){owner.get()?.finishPostReview(null,null);reviewPending=false;service?.refresh()}
    fun keepReview(original:String,raw:String,options:SpeechOptions):Boolean{
        val foreground=service?:return false
        // Publish the retained result first; the service cannot retire between abandoning review and keeping text.
        if(!foreground.keep(original,raw,options.copy(postPlan=null,mayLearn=false,learnFixes=false,measurement=null)))return false
        reviewPending=false;foreground.refresh();return true
    }
    fun serviceEnded(foreground:KeyboardSpeechService){
        if(service!==foreground)return
        service=null;reviewPending=false
        if(hasNewerRecording){pending?.outcome?.finish(SpeechOutcomeMetrics.End.RecordingInterrupted);pending=null;takes.clear();actual.cancel(interrupted=true)
            Toast.makeText(context,R.string.keyboard_continuation_stopped,Toast.LENGTH_LONG).show()}
        KeyboardCaptureLink.release(this)
        if(destroyed)closeActual()
    }
    private fun closeActual(){if(!closed){closed=true;actual.close()}}
    private fun changed(next:SpeechPhase,note:String?){
        val ime=owner.get()
        if(!destroyed&&ime!=null){
            // The current editor's strip is a presentation only, always idle for an unrelated field.
            if(shown)ime.speechStatus(if(next==SpeechPhase.Idle||valid(latest(),ime))next else SpeechPhase.Idle,if(valid(latest(),ime)||next==SpeechPhase.Idle)note else null)
            else if(note!=null)Toast.makeText(context,ime.speechNote(note)?:note,Toast.LENGTH_LONG).show()
        }else if(note!=null)Toast.makeText(context,context.speechNote(note)?:note,Toast.LENGTH_LONG).show()
        if(next==SpeechPhase.Idle){lastWords="";lastLevel=0f;if(pending==null&&!actual.hasNewerRecording)takes.clear()}
        service?.refresh()
        if(next==SpeechPhase.Idle&&pending==null&&service==null)KeyboardCaptureLink.release(this)
    }
    private fun words(text:String,field:Int){
        val take=latest()?.takeIf{it.field==field}?:return
        lastWords=text
        if(shown&&valid(take))owner.get()?.speechWords(text,field)
        service?.words(text)
    }
    private fun level(value:Float){lastLevel=value;if(shown&&valid(latest()))owner.get()?.speechLevel(value);service?.level(value)}
    private fun delivered(text:String,raw:String,options:SpeechOptions,field:Int){
        val take=takes[options.keyboardTakeId]?:run{options.measurement?.event("delivery original unavailable");options.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.RecoveryUnavailable);return}
        val ime=owner.get()
        // Valid hidden field may receive the explicit Finish, but an optional rewrite must be reviewed visibly.
        if(valid(take,ime)&&(shown&&ime?.isInputViewShown==true||options.postPlan==null))ime?.speechDelivered(text,raw,options,field)
        else {
            val kept=service?.keep(text,raw,options.copy(mayLearn=false,learnFixes=false,measurement=null))==true
            options.measurement?.event(if(kept)"retained for explicit recovery" else "recovery unavailable")
            options.measurement?.outcome?.finish(if(kept)SpeechOutcomeMetrics.End.RecoveryRetained else SpeechOutcomeMetrics.End.RecoveryUnavailable)
        }
        takes.remove(take.id)
    }
}
