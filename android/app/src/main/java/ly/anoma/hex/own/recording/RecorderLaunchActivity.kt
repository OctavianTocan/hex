package ly.anoma.hex.own

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import ly.anoma.hex.R
import ly.anoma.hex.speech.OfflineScreen
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Direct explicit recorder start, not a recordings browser. The only visible intermediate state is
 * the first real disclosure, the OS permissions/consent, or a specific failure. Existing recording
 * services remain the capture owners, with their exclusive lease, notification, timers and Stop. */
internal object RecorderLauncher {
    enum class Kind(val action:String,val title:Int) { Meeting("ly.anoma.hex.recording.MEETING",R.string.meeting), Annotate("ly.anoma.hex.recording.ANNOTATE",R.string.annotate), Dictate("ly.anoma.hex.recording.DICTATE",R.string.home_dictate) }
    fun intent(context:Context,kind:Kind,anywhere:Boolean=false,app:String?=null)=Intent(context,RecorderLaunchActivity::class.java)
        .setAction(kind.action).putExtra(AnywhereService.FROM,anywhere).putExtra(AnnotateActivity.APP,app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    fun open(context:Context,kind:Kind,anywhere:Boolean=false,app:String?=null)=context.startActivity(intent(context,kind,anywhere,app))
}

class RecorderLaunchActivity:ComponentActivity(),OfflineScreen {
    private var kind:RecorderLauncher.Kind?=null
    private var anywhere=false
    private var app:String?=null
    private var annotationMic=true
    private var ready=false;private var asking=false;private var waitingOverlay=false;private var submitted=false
    private var projection:Intent?=null
    private lateinit var root:FrameLayout
    private lateinit var card:LinearLayout
    private val returnToStart=Runnable{if(!isFinishing&&lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)&&ready){ready=false;advance()}}
    private val permission=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){
        asking=false
        val target=kind?:return@registerForActivityResult
        val refused=if(needsMic(target)&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)micError(target)
            else if(!notifications(target))notificationError(target)else null
        if(refused!=null){
            if(target==RecorderLauncher.Kind.Annotate&&refused==R.string.annotate_no_microphone){
                message(R.string.annotate,refused,R.string.annotate_continue_screen_only){annotationMic=false;continueWhenVisible()}
            }else failure(refused,true)
        }else continueWhenVisible()
    }
    private val screen=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){ result->
        asking=false
        if(isFinishing||kind!=RecorderLauncher.Kind.Annotate)return@registerForActivityResult
        if(result.resultCode!=RESULT_OK||result.data==null){failure(R.string.annotate_no_screen);return@registerForActivityResult}
        projection=result.data;continueWhenVisible()
    }
    private val meetingStarted:()->Unit={if(submitted&&kind==RecorderLauncher.Kind.Meeting&&MeetingLink.live!=null)finish()}
    private val speechStarted:()->Unit={if(submitted&&kind==RecorderLauncher.Kind.Dictate&&AnywhereLink.detachedRecording)finish()}
    private val meetingTimeout=Runnable{if(submitted&&kind==RecorderLauncher.Kind.Meeting&&MeetingLink.live==null){submitted=false;AnywhereDock.clear(this);failure(R.string.meeting_not_started)}else if(submitted&&kind==RecorderLauncher.Kind.Dictate&&!AnywhereLink.detachedRecording){submitted=false;failure(R.string.audio_foreground_failed)}}
    private fun dp(value:Int)=(value*resources.displayMetrics.density).roundToInt()
    private fun surface(color:Int,radius:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val explicit=savedInstanceState==null&&intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY==0
        kind=RecorderLauncher.Kind.entries.firstOrNull{it.action==intent.action}
        if(!explicit||kind==null){finish();return}
        annotationMic=AnnotateLook(this).microphone
        anywhere=intent.getBooleanExtra(AnywhereService.FROM,false)
        app=intent.getStringExtra(AnnotateActivity.APP)?.let{name->runCatching{packageManager.getApplicationLabel(packageManager.getApplicationInfo(name,0)).toString()}.getOrNull()}
        intent.action=null
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.08f)
        root=FrameLayout(this).apply{setBackgroundColor(Color.TRANSPARENT);setPadding(dp(16),dp(24),dp(16),dp(24));setOnClickListener{if(!submitted)finish()}}
        card=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(12),dp(14),dp(12));background=surface(hexColor(R.color.sheet),24);isClickable=true}
        root.addView(card,FrameLayout.LayoutParams(minOf(dp(360),resources.displayMetrics.widthPixels-dp(32)),WindowManager.LayoutParams.WRAP_CONTENT,Gravity.CENTER));setContentView(root)
        // This is a brief, visible authorization transition, not a library. A ready recorder starts without a second H4X tap.
        message(kind!!.title,R.string.recorder_starting,button=null)
        MeetingLink.heard+=meetingStarted;AnywhereLink.heard+=speechStarted
        onBackPressedDispatcher.addCallback(this){if(submitted&&kind==RecorderLauncher.Kind.Meeting)MeetingService.send(this@RecorderLaunchActivity,MeetingService.STOP);if(submitted&&kind==RecorderLauncher.Kind.Dictate)stopService(Intent(this@RecorderLaunchActivity,AnywhereDictationService::class.java));finish()}
        continueWhenVisible()
    }
    override fun onStart(){super.onStart();if(anywhere)AnywhereLink.panel(this,true)}
    override fun onResume(){super.onResume();if(waitingOverlay){waitingOverlay=false;if(Settings.canDrawOverlays(this))continueWhenVisible()else overlayQuestion()};rootIfReady()}
    private fun rootIfReady(){if(::root.isInitialized&&ready){root.removeCallbacks(returnToStart);root.post(returnToStart)}}
    private fun continueWhenVisible(){ready=true;rootIfReady()}
    override fun onStop(){super.onStop();if(!asking&&!waitingOverlay&&!submitted){AnywhereLink.panel(this,false);if(!isFinishing)finish()}}
    override fun onDestroy(){
        if(::root.isInitialized){root.removeCallbacks(returnToStart);root.removeCallbacks(meetingTimeout)}
        MeetingLink.heard-=meetingStarted;AnywhereLink.heard-=speechStarted;AnywhereLink.panel(this,false)
        if(!submitted&&anywhere)AnywhereDock.clear(this)
        projection=null;super.onDestroy()
    }
    private fun advance(){
        val target=kind?:return
        if(asking||submitted||isFinishing)return
        if(NativeFeatures.recorderMissing(this,target,annotationMic).isNotEmpty()){failure(R.string.feature_missing_recorder);return}
        if(AnywhereLink.captureActive()){
            if((target==RecorderLauncher.Kind.Meeting&&MeetingLink.live!=null)||(target==RecorderLauncher.Kind.Annotate&&AnnotateLink.live!=null)){finish();return}
            failure(R.string.audio_busy);return
        }
        val told=when(target){RecorderLauncher.Kind.Meeting->MeetingStore(this).told;RecorderLauncher.Kind.Annotate->AnnotateStore(this).told;RecorderLauncher.Kind.Dictate->true}
        if(!told){
            val meeting=target==RecorderLauncher.Kind.Meeting
            message(if(meeting)R.string.meeting_tell else R.string.annotate_tell,if(meeting)R.string.meeting_tell_note else R.string.annotate_tell_note,
                if(meeting)R.string.meeting_told else R.string.annotate_told){
                if(meeting)MeetingStore(this).told=true else AnnotateStore(this).told=true
                continueWhenVisible()
            };return
        }
        val wanted=buildList{
            if(needsMic(target))add(Manifest.permission.RECORD_AUDIO)
            if(Build.VERSION.SDK_INT>=33)add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
        if(wanted.isNotEmpty()){asking=true;permission.launch(wanted.toTypedArray());return}
        if(!notifications(target)){failure(notificationError(target),true);return}
        if(target==RecorderLauncher.Kind.Dictate){startDictation();return}
        if(filesDir.usableSpace<MeetingRules.START_ROOM){failure(R.string.meeting_no_room);return}
        if(target==RecorderLauncher.Kind.Meeting){startMeeting();return}
        if(!Settings.canDrawOverlays(this)){projection=null;overlayQuestion();return}
        val grant=projection
        if(grant!=null){projection=null;startAnnotation(grant);return}
        val manager=getSystemService(MediaProjectionManager::class.java)
        // Each annotation requests fresh native whole-screen consent, as the pen actually covers that display.
        asking=true
        runCatching{screen.launch(if(Build.VERSION.SDK_INT>=34)manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())else manager.createScreenCaptureIntent())}
            .onFailure{asking=false;failure(R.string.annotate_no_screen)}
    }
    private fun needsMic(target:RecorderLauncher.Kind)=target!=RecorderLauncher.Kind.Annotate||annotationMic
    private fun notifications(target:RecorderLauncher.Kind)=when(target){RecorderLauncher.Kind.Meeting->MeetingService.visible(this);RecorderLauncher.Kind.Annotate->AnnotateService.visible(this);RecorderLauncher.Kind.Dictate->AnywhereDictationService.visible(this)}
    private fun micError(target:RecorderLauncher.Kind)=when(target){RecorderLauncher.Kind.Meeting->R.string.meeting_no_microphone;RecorderLauncher.Kind.Annotate->R.string.annotate_no_microphone;RecorderLauncher.Kind.Dictate->R.string.keyboard_hint_microphone}
    private fun notificationError(target:RecorderLauncher.Kind)=when(target){RecorderLauncher.Kind.Meeting->R.string.meeting_no_notification;RecorderLauncher.Kind.Annotate->R.string.annotate_no_notification;RecorderLauncher.Kind.Dictate->R.string.anywhere_notifications_note}
    private fun overlayQuestion(){message(R.string.annotate_over,R.string.annotate_over_note,R.string.annotate_over_open){
        waitingOverlay=true
        runCatching{startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))}.onFailure{waitingOverlay=false;failure(R.string.anywhere_window_failed)}
    }}
    private fun handoff(action:AnywhereAction){if(anywhere){AnywhereDock.mark(this,action);AnywhereLink.pending(action)}}
    private fun startDictation(){
        if(submitted||!AnywhereLink.enabled||!Settings.canDrawOverlays(this)){failure(R.string.anywhere_window_failed);return}
        submitted=true;AnywhereLink.pending(AnywhereAction.Dictate);message(R.string.home_dictate,R.string.recorder_starting,null)
        runCatching{startForegroundService(Intent(this,AnywhereDictationService::class.java).setAction(AnywhereDictationService.START))}
            .onSuccess{root.postDelayed(meetingTimeout,4500)}.onFailure{submitted=false;failure(R.string.audio_foreground_failed)}
    }
    private fun startMeeting(){
        if(submitted||MeetingLink.live!=null)return finish()
        submitted=true;handoff(AnywhereAction.Meeting)
        message(R.string.meeting,R.string.recorder_starting,null)
        runCatching{startForegroundService(RecordingOutcomes.offer(this,Intent(this,MeetingService::class.java).setAction(MeetingService.START)))}
            .onSuccess{root.postDelayed(meetingTimeout,4500)}.onFailure{submitted=false;AnywhereDock.clear(this);failure(R.string.meeting_not_started)}
    }
    private fun startAnnotation(consent:Intent){
        if(submitted||AnnotateLink.live!=null)return finish()
        submitted=true;handoff(AnywhereAction.Annotate)
        runCatching{startForegroundService(Intent(this,AnnotateService::class.java).setAction(AnnotateService.START).putExtra(AnnotateService.CONSENT,consent).putExtra(AnnotateService.APP,app).putExtra(AnnotateService.MIC_MUTED,!annotationMic))}
            .onSuccess{finish()}.onFailure{submitted=false;AnywhereDock.clear(this);failure(R.string.meeting_not_started)}
    }
    private fun failure(reason:Int,settings:Boolean=false){
        message(kind?.title?:R.string.anywhere_title,reason,if(settings)R.string.setup_settings else null){
            runCatching{startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}
        }
    }
    private fun message(title:Int,note:Int,button:Int?,act:()->Unit={}){
        if(!::card.isInitialized||isFinishing)return
        card.removeAllViews()
        val heading=TextView(this).apply{useInter(650);textSize=18f;setTextColor(hexColor(R.color.ink));setText(title)}
        val description=TextView(this).apply{useInter(450);textSize=14f;setTextColor(hexColor(R.color.ink));setText(note);setPadding(0,dp(7),0,dp(8))}
        card.addView(heading);card.addView(description)
        if(button!=null||!submitted){
            val actions=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.END}
            fun key(label:Int,strong:Boolean,run:()->Unit)=TextView(this).apply{
                useInter(600);setText(label);textSize=14f;gravity=Gravity.CENTER;minHeight=dp(48);setPadding(dp(10),0,dp(10),0)
                setTextColor(hexColor(if(strong)R.color.accent_ink else R.color.ink));background=surface(hexColor(if(strong)R.color.accent else R.color.key),20)
                isClickable=true;isFocusable=true;setOnClickListener{run()}
            }
            actions.addView(key(R.string.home_cancel,false){finish()},LinearLayout.LayoutParams(0,dp(48),1f))
            if(button!=null)actions.addView(key(button,true,act),LinearLayout.LayoutParams(0,dp(48),1.35f).apply{marginStart=dp(6)})
            card.addView(actions)
        }
    }
}
