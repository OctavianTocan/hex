package ly.anoma.hex.own

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.hexClip
import ly.anoma.hex.keyboard.speechNote
import ly.anoma.hex.speech.*
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** A tiny, local, user-owned text field. Never impersonates another app, sends text or auto-copies it. */
class AnywhereScratchpadActivity:ComponentActivity(),OfflineScreen {
    private lateinit var capture:MicCapture;private lateinit var edit:EditText;private lateinit var listen:TextView;private lateinit var cancel:TextView;private lateinit var note:TextView
    private var lease:RecordingLease?=null
    private var phase=SpeechPhase.Idle;private var startOnResume=false;private var keyboardOnResume=false;private var asking=false
    private val speech by lazy{SpeechPreferences(this)}
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestPermission()){granted->asking=false;note.setText(if(granted)R.string.anywhere_dictate_ready else R.string.keyboard_hint_microphone)}
    private fun dp(value:Int)=(value*resources.displayMetrics.density).roundToInt()
    private fun surface(color:Int,radius:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
    private fun key(title:Int,accent:Boolean=false,action:()->Unit)=TextView(this).apply{
        setText(title);useInter(550);textSize=14f;gravity=Gravity.CENTER;minHeight=dp(48);setPadding(dp(8),dp(4),dp(8),dp(4));setTextColor(hexColor(if(accent)R.color.accent_ink else R.color.ink));background=surface(hexColor(if(accent)R.color.accent else R.color.key),15);isFocusable=true;isClickable=true;setOnClickListener{action()}
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val explicit=savedInstanceState==null&&intent.getBooleanExtra(AnywhereService.FROM,false)&&intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY==0
        startOnResume=explicit&&intent.action==DICTATE;keyboardOnResume=explicit&&intent.action==WRITE;intent.action=null
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.28f);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val root=FrameLayout(this).apply{setPadding(dp(12),dp(12),dp(12),dp(18));setOnClickListener{finish()}}
        val sheet=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(13),dp(13),dp(13),dp(13));background=surface(hexColor(R.color.sheet),24);isClickable=true}
        val title=TextView(this).apply{useInter(650);textSize=19f;setText(R.string.anywhere_scratchpad);setTextColor(hexColor(R.color.ink))};sheet.addView(title)
        note=TextView(this).apply{useInter(400);textSize=13f;setText(R.string.anywhere_scratchpad_note);setTextColor(hexColor(R.color.quiet));setPadding(0,dp(6),0,dp(4))};sheet.addView(note)
        edit=EditText(this).apply{
            useInter(450);textSize=17f;setTextColor(hexColor(R.color.ink));setHintTextColor(hexColor(R.color.quiet));setHint(R.string.anywhere_write_hint)
            inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE;imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;gravity=Gravity.TOP or Gravity.START;minLines=3;maxLines=6
            setPadding(dp(12),dp(10),dp(12),dp(10));background=surface(hexColor(R.color.page),15);isSaveEnabled=false
        };sheet.addView(edit,LinearLayout.LayoutParams(-1,-2))
        val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setPadding(0,dp(9),0,0)}
        listen=key(R.string.home_dictate,true,::primary);cancel=key(R.string.home_cancel){if(phase!=SpeechPhase.Idle)capture.cancel()else finish()}
        actions.addView(listen,LinearLayout.LayoutParams(0,dp(48),1f));actions.addView(cancel,LinearLayout.LayoutParams(0,dp(48),1f).apply{marginStart=dp(5)})
        sheet.addView(actions)
        val editActions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setPadding(0,dp(5),0,0)}
        editActions.addView(key(R.string.anywhere_copy){if(edit.text.isNotBlank()){getSystemService(ClipboardManager::class.java)?.setPrimaryClip(hexClip(getString(R.string.anywhere_scratchpad),edit.text.toString()));note.setText(R.string.quick_copied)}},LinearLayout.LayoutParams(0,dp(48),1f))
        editActions.addView(key(R.string.anywhere_clear){if(phase==SpeechPhase.Idle)edit.text.clear()},LinearLayout.LayoutParams(0,dp(48),1f).apply{marginStart=dp(5)})
        editActions.addView(key(R.string.quick_close){finish()},LinearLayout.LayoutParams(0,dp(48),1f).apply{marginStart=dp(5)})
        sheet.addView(editActions);root.addView(sheet,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));setContentView(root)
        capture=MicCapture(applicationContext,LocalSpeech(applicationContext),DictationPlace.QuickSettings,
            update={next,why->phase=next;if(next==SpeechPhase.Idle)release();window.keepAwake(next);note.text=speechNote(why).orEmpty().ifEmpty{getString(if(next==SpeechPhase.Idle)R.string.anywhere_scratchpad_note else R.string.quick_hint)};showPhase()},
            meter={},insert={text,_,_,_->if(!isFinishing&&edit.isAttachedToWindow){val at=edit.selectionStart.coerceIn(0,edit.text.length);val end=edit.selectionEnd.coerceIn(0,edit.text.length);edit.text.replace(minOf(at,end),maxOf(at,end),text);edit.setSelection((minOf(at,end)+text.length).coerceIn(0,edit.text.length))}})
        sheet.isFocusableInTouchMode=true;sheet.requestFocus();showPhase()
    }
    override fun onStart(){super.onStart();AnywhereLink.panel(this,true)}
    override fun onResume(){super.onResume();if(keyboardOnResume){keyboardOnResume=false;edit.requestFocus();edit.post{getSystemService(InputMethodManager::class.java)?.showSoftInput(edit,InputMethodManager.SHOW_IMPLICIT)}}
        if(startOnResume){startOnResume=false;edit.post{if(!isFinishing)begin()}}}
    private fun primary(){when(phase){SpeechPhase.Idle->begin();SpeechPhase.Opening,SpeechPhase.Listening->capture.finish();else->Unit}}
    private fun begin(){
        if(phase!=SpeechPhase.Idle||AnywhereLink.captureActive()||!capture.canStart)return
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(edit.windowToken,0);edit.clearFocus()
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){asking=true;permissions.launch(Manifest.permission.RECORD_AUDIO);return}
        lease=RecordingLease.take(this)?:run{note.setText(R.string.audio_busy);return}
        AnywhereLink.scratch(true)
        runCatching{capture.start(speech.options(null).copy(mayLearn=false,learnFixes=false,nearby={emptyList()}))}.onFailure{release();note.setText(R.string.anywhere_launch_failed)}
        if(capture.phase==SpeechPhase.Idle)release()
    }
    private fun release(){lease?.close();lease=null;AnywhereLink.scratch(false)}
    private fun showPhase(){edit.isEnabled=phase==SpeechPhase.Idle;listen.setText(when(phase){SpeechPhase.Idle->R.string.home_dictate;SpeechPhase.Opening,SpeechPhase.Listening->R.string.home_finish;SpeechPhase.Transcribing->R.string.home_transcribing});listen.isEnabled=phase!=SpeechPhase.Transcribing;cancel.setText(if(phase==SpeechPhase.Idle)R.string.quick_close else R.string.home_cancel)}
    override fun onStop(){super.onStop();if(::capture.isInitialized&&phase!=SpeechPhase.Idle&&!asking)capture.cancel();release();AnywhereLink.panel(this,false)}
    override fun onDestroy(){if(::capture.isInitialized)capture.close();release();AnywhereLink.panel(this,false);super.onDestroy()}
    companion object{const val DICTATE="ly.anoma.hex.anywhere.DICTATE";const val WRITE="ly.anoma.hex.anywhere.WRITE"}
}
