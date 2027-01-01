package ly.anoma.hex.own

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import ly.anoma.hex.R
import ly.anoma.hex.startTypedForeground

/** Foreground owner of the explicit, dismissible system-wide menu. It never owns a microphone or screen projection. */
class AnywhereService:Service() {
    private val main=Handler(Looper.getMainLooper());private var window:AnywhereWindow?=null
    private val heard:()->Unit={sync()}
    private var running=false;private var listening=false
    private val screens=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){sync()}}
    private val guard=object:Runnable{override fun run(){if(!running)return;sync();if(running)main.postDelayed(this,if(AnywhereLink.pending)300 else 5000)}}
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action==HIDE){stopSelf();return START_NOT_STICKY}
        if(intent?.action!=SHOW){stopSelf();return START_NOT_STICKY}
        if(!canShow(this)){unavailable();return START_NOT_STICKY}
        if(!running){
            val note=note()
            try{startTypedForeground(NOTE,note,if(Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)}catch(_:RuntimeException){unavailable();return START_NOT_STICKY}
            running=true
            window=AnywhereWindow(this,::choose,::unavailable)
            AnywhereLink.heard+=heard;MeetingLink.heard+=heard;AnnotateLink.heard+=heard;AudioAttachmentLink.heard+=heard
            runCatching{val filter=IntentFilter().apply{addAction(Intent.ACTION_SCREEN_OFF);addAction(Intent.ACTION_SCREEN_ON);addAction(Intent.ACTION_USER_PRESENT)};if(Build.VERSION.SDK_INT>=33)registerReceiver(screens,filter,Context.RECEIVER_NOT_EXPORTED)else @Suppress("DEPRECATION") registerReceiver(screens,filter);listening=true}
            AnywhereLink.enabled(true);main.postDelayed(guard,300);updateTile()
        }else sync()
        return START_NOT_STICKY
    }
    private fun note():Notification {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,getString(R.string.anywhere_title),NotificationManager.IMPORTANCE_LOW))
        val hide=PendingIntent.getService(this,41,Intent(this,AnywhereService::class.java).setAction(HIDE),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_own_anywhere).setContentTitle(getString(R.string.anywhere_title))
            .setContentText(getString(R.string.anywhere_notification)).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .addAction(Notification.Action.Builder(null,getString(R.string.anywhere_hide),hide).build()).build()
    }
    private fun unavailable(){running=false;Toast.makeText(this,R.string.anywhere_window_failed,Toast.LENGTH_LONG).show();stopSelf()}
    private fun sync(){
        if(!running)return
        if(!canShow(this)){stopSelf();return}
        val locked=getSystemService(KeyguardManager::class.java)?.isKeyguardLocked==true
        if(locked||AnywhereLink.captureActive()||AnywhereLink.visiblePanel||AnywhereLink.pending)window?.hide()else {AnywhereLink.retireLaunch();window?.open()}
    }
    private fun choose(action:AnywhereAction){
        if(!running||AnywhereLink.captureActive()||AnywhereLink.pending)return
        // The global control stays visible until Android accepts the explicit activity launch. Direct editor
        // dictation retires it synchronously through the current owner. This is not a background bypass.
        if(action==AnywhereAction.Annotate&&AnnotateLink.live?.writing==true){Toast.makeText(this,R.string.anywhere_annotation_saving,Toast.LENGTH_SHORT).show();return}
        if(action==AnywhereAction.Dictate&&AnywhereLink.begin())return
        window?.open()
        val launch=when(action){
            AnywhereAction.Annotate->{AnywhereDock.mark(this,action);Intent(this,AnnotateActivity::class.java).setAction(AnnotateActivity.START)}
            AnywhereAction.Meeting->{AnywhereDock.mark(this,action);Intent(this,MeetingActivity::class.java).setAction(MeetingActivity.RECORD)}
            AnywhereAction.Audio->{AnywhereDock.mark(this,action);Intent(this,AudioAttachmentActivity::class.java).setAction(AudioAttachmentActivity.START_ANYWHERE)}
            AnywhereAction.Dictate,AnywhereAction.Keyboard->Intent(this,AnywhereScratchpadActivity::class.java).setAction(if(action==AnywhereAction.Dictate)AnywhereScratchpadActivity.DICTATE else AnywhereScratchpadActivity.WRITE)
        }.putExtra(FROM,true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching{startActivity(launch);AnywhereLink.pending(action);window?.hide()}.onFailure{AnywhereDock.clear(this);Toast.makeText(this,R.string.anywhere_launch_failed,Toast.LENGTH_LONG).show();sync()}
        main.removeCallbacks(guard);main.postDelayed(guard,300)
    }
    override fun onConfigurationChanged(next:Configuration){super.onConfigurationChanged(next);window?.reload()}
    override fun onDestroy(){
        running=false;main.removeCallbacksAndMessages(null);window?.hide();window=null
        AnywhereLink.heard-=heard;MeetingLink.heard-=heard;AnnotateLink.heard-=heard;AudioAttachmentLink.heard-=heard
        if(listening)runCatching{unregisterReceiver(screens)}
        AnywhereLink.enabled(false);stopForeground(STOP_FOREGROUND_REMOVE);updateTile();super.onDestroy()
    }
    private fun updateTile(){runCatching{TileService.requestListeningState(this,ComponentName(this,AnywhereTile::class.java))}}
    companion object {
        const val SHOW="ly.anoma.hex.anywhere.SHOW";const val HIDE="ly.anoma.hex.anywhere.HIDE";const val FROM="ly.anoma.hex.anywhere.FROM"
        private const val CHANNEL="anywhere";private const val NOTE=9821
        fun canShow(c:Context)=Settings.canDrawOverlays(c)&&c.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled()==true
        fun show(c:Context)=runCatching{c.startForegroundService(Intent(c,AnywhereService::class.java).setAction(SHOW))}.isSuccess
        fun hide(c:Context){c.stopService(Intent(c,AnywhereService::class.java))}
    }
}

/** Android's real Quick Settings control: opening is a user's explicit action; nothing is restored at boot. */
class AnywhereTile:TileService(){
    override fun onStartListening(){super.onStartListening();qsTile?.apply{state=if(AnywhereLink.enabled)Tile.STATE_ACTIVE else Tile.STATE_INACTIVE;label=getString(R.string.anywhere_title);icon=Icon.createWithResource(this@AnywhereTile,R.drawable.ic_own_anywhere);updateTile()}}
    override fun onClick(){super.onClick();if(isLocked)unlockAndRun(::toggle)else toggle()}
    private fun toggle(){
        if(AnywhereLink.enabled){AnywhereService.hide(this);return}
        val intent=Intent(this,AnywherePermissionActivity::class.java).setAction(AnywherePermissionActivity.SHOW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if(Build.VERSION.SDK_INT>=34)startActivityAndCollapse(PendingIntent.getActivity(this,42,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
