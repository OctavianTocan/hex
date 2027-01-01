package ly.anoma.hex.own

import android.os.SystemClock
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.speech.SpeechPhase
import java.lang.ref.WeakReference

/** Main-process visibility coordination; no editor text or service capture data is stored here. */
internal object AnywhereLink {
    val heard=LinkedHashSet<()->Unit>()
    var enabled=false;private set
    var keyboardRecording=false;private set
    var keyboardExternalControls=false;private set
    fun keyboardCapture(on:Boolean){if(keyboardRecording!=on){keyboardRecording=on;tell()}}
    fun keyboardControls(on:Boolean){if(keyboardExternalControls!=on){keyboardExternalControls=on;editor.get()?.anywhereRefresh();tell()}}
    var detachedRecording=false;private set
    fun detached(on:Boolean){detachedRecording=on;tell()}
    private var editor=WeakReference<HexKeyboard>(null)
    private var dictated=WeakReference<HexKeyboard>(null)
    private var owner=-1
    private var pendingUntil=0L
    private var launched:AnywhereAction?=null
    private val panels=HashSet<Any>()
    val focused get()=editor.get()
    val pending get()=SystemClock.elapsedRealtime()<pendingUntil
    val visiblePanel get()=panels.isNotEmpty()
    fun tell(){heard.toList().forEach{it()}}
    fun enabled(on:Boolean){enabled=on;if(!on){pendingUntil=0;launched=null};editor.get()?.anywhereRefresh();tell()}
    fun editor(ime:HexKeyboard){editor=WeakReference(ime);if(ime.anywhereOwnsCapture()){dictated=WeakReference(ime);owner=ime.editorSession};ime.anywhereRefresh();tell()}
    fun leave(ime:HexKeyboard){if(editor.get()===ime)editor.clear();if(dictated.get()===ime){dictated.clear();owner=-1};tell()}
    fun owns(ime:HexKeyboard)=dictated.get()===ime&&owner==ime.editorSession
    fun begin():Boolean {
        val ime=editor.get()?:return false
        if(!ime.anywhereReady())return false
        dictated=WeakReference(ime);owner=ime.editorSession;pendingUntil=0;tell()
        if(ime.beginSpeech(fromAnywhere=true))return true
        dictated.clear();owner=-1;ime.anywhereRefresh();tell();return false
    }
    fun phase(ime:HexKeyboard,phase:SpeechPhase){
        if(phase==SpeechPhase.Idle&&dictated.get()===ime){dictated.clear();owner=-1}
        if(phase!=SpeechPhase.Idle)pendingUntil=0
        tell()
    }
    fun pending(action:AnywhereAction?=null){if(action!=null)launched=action;pendingUntil=SystemClock.elapsedRealtime()+3000;tell()}
    fun ownsRecorder(action:AnywhereAction)=enabled&&launched==action&&when(action){AnywhereAction.Meeting->MeetingLink.live!=null;AnywhereAction.Annotate->AnnotateLink.live!=null;AnywhereAction.Audio->AudioAttachmentLink.busy;else->false}
    fun retireLaunch(){if(!captureActive()&&!pending&&!visiblePanel)launched=null}
    fun panel(key:Any,visible:Boolean){if(visible){panels.add(key);pendingUntil=0}else panels.remove(key);tell()}
    fun captureActive()=keyboardRecording||detachedRecording||editor.get()?.anywhereRecording()==true||dictated.get()!=null||MeetingLink.live!=null||AnnotateLink.live?.writing==false||AnnotateLink.controlsVisible||AudioAttachmentLink.busy
}
