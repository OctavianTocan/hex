package ly.anoma.hex.own

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.KeyboardCaptureLink
import ly.anoma.hex.speech.OfflineScreen
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Only when the original explicit keyboard action can't promote a microphone service directly. A visible
 * authorization transition, not a writing sheet or a request to begin a different recording. */
class KeyboardSpeechLaunchActivity:ComponentActivity(),OfflineScreen{
    private var token=0L;private var submitted=false;private var asking=false
    private lateinit var card:LinearLayout
    private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){
        asking=false
        if(KeyboardSpeechService.controlsPossible(this))card.post(::advance)else fail()
    }
    private val poll=object:Runnable{override fun run(){val owner=KeyboardCaptureLink.find(token);if(owner==null||!owner.waitingForForeground){finish();return};card.postDelayed(this,100)}}
    private val timeout=Runnable{if(submitted){KeyboardCaptureLink.find(token)?.reject(getString(R.string.keyboard_continuation_unavailable));finish()}}
    private fun dp(value:Int)=(value*resources.displayMetrics.density).roundToInt()
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        token=intent.getLongExtra(TOKEN,0L)
        if(savedInstanceState!=null||intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY!=0||KeyboardCaptureLink.find(token)?.waitingForForeground!=true){finish();return}
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.08f)
        val root=FrameLayout(this).apply{setBackgroundColor(Color.TRANSPARENT);setPadding(dp(16),dp(20),dp(16),dp(20));setOnClickListener{cancel()}}
        card=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(12),dp(14),dp(12));background=GradientDrawable().apply{setColor(hexColor(R.color.sheet));cornerRadius=dp(24).toFloat()};isClickable=true}
        root.addView(card,FrameLayout.LayoutParams(minOf(dp(360),resources.displayMetrics.widthPixels-dp(32)),-2,Gravity.CENTER));setContentView(root)
        message(R.string.recorder_starting)
        onBackPressedDispatcher.addCallback(this){cancel()}
    }
    override fun onResume(){super.onResume();if(::card.isInitialized&&!submitted&&!asking)card.post(::advance)}
    private fun advance(){
        if(isFinishing||asking||submitted||!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return
        if(KeyboardCaptureLink.find(token)?.waitingForForeground!=true){finish();return}
        if(!KeyboardSpeechService.controlsPossible(this)){
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){asking=true;permission.launch(Manifest.permission.POST_NOTIFICATIONS);return}
            fail();return
        }
        submitted=true;message(R.string.recorder_starting)
        if(!KeyboardSpeechService.request(this,token)){fail();return}
        card.post(poll);card.postDelayed(timeout,4500)
    }
    private fun fail(){KeyboardCaptureLink.find(token)?.reject(getString(R.string.keyboard_continuation_unavailable));message(R.string.keyboard_continuation_unavailable);submitted=false}
    private fun cancel(){KeyboardCaptureLink.find(token)?.takeIf{it.waitingForForeground}?.reject(getString(R.string.keyboard_note_no_speech));finish()}
    override fun onStop(){super.onStop();if(!asking&&KeyboardCaptureLink.find(token)?.waitingForForeground==true)cancel()}
    override fun onDestroy(){if(::card.isInitialized){card.removeCallbacks(poll);card.removeCallbacks(timeout)}
        KeyboardCaptureLink.find(token)?.takeIf{it.waitingForForeground}?.reject(getString(R.string.keyboard_note_no_speech));super.onDestroy()}
    private fun message(text:Int){
        card.removeAllViews()
        card.addView(TextView(this).apply{useInter(650);textSize=18f;setTextColor(hexColor(R.color.ink));setText(R.string.home_dictate)})
        card.addView(TextView(this).apply{useInter(450);textSize=14f;setPadding(0,dp(8),0,dp(8));setTextColor(hexColor(R.color.ink));setText(text)})
        card.addView(TextView(this).apply{useInter(600);setText(R.string.home_cancel);gravity=Gravity.CENTER;minHeight=dp(48);setTextColor(hexColor(R.color.ink));isFocusable=true;isClickable=true;setOnClickListener{cancel()}})
    }
    companion object{const val TOKEN="keyboard-dictation-start"}
}
