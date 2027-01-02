package ly.anoma.hex.own

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.atomic.AtomicBoolean
import ly.anoma.hex.R

/** Visible local feedback. Android owns the interruption channel's sound,
 * haptics, and Do Not Disturb behavior; never force sound when disallowed. */
internal object AnnotateAlerts {
    private const val CHANNEL="annotate-interruptions"
    const val STOP=43
    const val MIC=44
    const val VIDEO=45
    fun show(context:Context,id:String?,title:Int,reason:Int,number:Int){
        val app=context.applicationContext
        if(Looper.myLooper()!=Looper.getMainLooper()){
            Handler(Looper.getMainLooper()).post{show(app,id,title,reason,number)};return
        }
        val message=app.getString(reason)
        Toast.makeText(app,message,Toast.LENGTH_LONG).show()
        val manager=app.getSystemService(NotificationManager::class.java)
        runCatching{
            manager.createNotificationChannel(NotificationChannel(CHANNEL,app.getString(R.string.annotate_alerts),NotificationManager.IMPORTANCE_DEFAULT).apply{
                enableVibration(true)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            })
            if(!manager.areNotificationsEnabled()||manager.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)return@runCatching
            val review=Intent(app,AnnotateActivity::class.java).setAction(AnnotateActivity.LOOK).putExtra(AnnotateService.ID,id)
            manager.notify(number,Notification.Builder(app,CHANNEL).setSmallIcon(R.drawable.ic_own_annotate)
                .setContentTitle(app.getString(title)).setContentText(message).setStyle(Notification.BigTextStyle().bigText(message))
                .setContentIntent(PendingIntent.getActivity(app,number,review,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).build())
        }
    }
}

/** A hard OS kill cannot display feedback at the instant of death. On the
 * next process start, read only local annotation receipts and report the
 * interrupted draft. Never restart capture or request permissions. */
internal object AnnotateRecovery {
    private val started=AtomicBoolean(false)
    fun start(context:Context){
        if(!started.compareAndSet(false,true))return
        val app=context.applicationContext
        Thread({
            val store=AnnotateStore(app)
            val recovered=runCatching{store.recoverInterrupted()}.getOrDefault(emptyList())
            val latest=recovered.mapNotNull(store::read).maxByOrNull{it.at}?:return@Thread
            val reason=latest.capture?.reason?.label?:R.string.annotate_stop_process
            AnnotateAlerts.show(app,latest.id,R.string.annotate_recovered,reason,AnnotateAlerts.STOP)
        },"h4x annotation recovery").apply{priority=Thread.MIN_PRIORITY}.start()
    }
}
