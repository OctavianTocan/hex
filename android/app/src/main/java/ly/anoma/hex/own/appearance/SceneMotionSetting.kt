package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Visible surfaces re-evaluate system motion and power policy when it changes, instead of freezing until recreated. */
internal class SceneMotionSetting(context:Context,private val changed:()->Unit) {
    private val app=context.applicationContext
    private val observer=object:ContentObserver(Handler(Looper.getMainLooper())){override fun onChange(selfChange:Boolean)=changed()}
    private val receiver=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent)=changed()}
    private var observing=false
    fun start(){if(observing)return;observing=true
        runCatching{app.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),false,observer)}
        runCatching {
            val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("DEPRECATION") app.registerReceiver(receiver, filter)
        }
        changed()
    }
    fun stop(){if(!observing)return;observing=false;runCatching{app.contentResolver.unregisterContentObserver(observer)};runCatching{app.unregisterReceiver(receiver)}}
    companion object {
        fun enabled(context:Context)=ValueAnimator.areAnimatorsEnabled()&&context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true
        fun reason(context:Context)=when{!ValueAnimator.areAnimatorsEnabled()->ly.anoma.hex.R.string.scene_motion_system
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode==true->ly.anoma.hex.R.string.scene_motion_saver;else->0}
    }
}
