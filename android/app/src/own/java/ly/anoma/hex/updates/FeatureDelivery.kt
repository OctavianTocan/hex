package ly.anoma.hex.updates

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import ly.anoma.hex.own.NativeFeature
import ly.anoma.hex.own.NativeFeatures
import ly.anoma.hex.own.LeanBootstrap
import ly.anoma.hex.R

/** User-mediated platform installation: no downloaded executable loader.
 * Addition inherits existing base/splits at the same installed version;
 * replacement contains the new base and every currently installed feature.
 * The ordinary monolithic updater is not routed here. */
internal object FeatureDelivery {
    enum class Phase { Idle, Checking, Preserving, Downloading, Installing, Confirm, Failed }
    data class Status(val phase:Phase=Phase.Idle,val percent:Int=0,val error:String="")
    val state=MutableStateFlow(Status())
    val manifest=MutableStateFlow<FeatureSet?>(null)
    private val worker=Executors.newSingleThreadExecutor{Thread(it,"h4x components")}
    @Volatile private var confirmation:Intent?=null
    @Volatile var visible=false
    @Volatile private var generation=0L
    @Volatile private var updatingWork=0L
    private sealed interface PermissionChoice{
        data class Addition(val requested:Set<NativeFeature>):PermissionChoice
        data class Migration(val release:Release):PermissionChoice
    }
    // In-memory only: asking for Android’s normal installation permission
    // is part of the one explicit action, never an automatic future install.
    private var permissionChoice:PermissionChoice?=null
    private fun kept(context:Context)=context.getSharedPreferences("own-component-install",Context.MODE_PRIVATE)
    private fun installed(context:Context)=context.packageManager.getPackageInfo(context.packageName,0).longVersionCode
    private fun busy()=state.value.phase in setOf(Phase.Checking,Phase.Preserving,Phase.Downloading,Phase.Installing)
    fun active(context:Context)=busy()||kept(context).getInt("session",0)!=0
    @Synchronized fun check(context:Context){
        if(!NativeFeatures.starter||active(context))return
        val app=context.applicationContext;val token=++generation;manifest.value=null;state.value=Status(Phase.Checking)
        worker.execute{try{val got=FeatureTransport(app).manifest(installed(app));if(generation==token){manifest.value=got;state.value=Status()}}catch(e:Exception){if(generation==token)state.value=Status(Phase.Failed,error=e.message.orEmpty())}}
    }
    @Synchronized fun requestAddition(context:Context,requested:Set<NativeFeature>){
        if(!NativeFeatures.starter||requested.isEmpty()||active(context)||!Updates.componentActionAllowed(context))return
        if(context.packageManager.canRequestPackageInstalls())add(context,requested)
        else requestPermission(context,PermissionChoice.Addition(requested.toSet()))
    }
    @Synchronized fun requestMigration(context:Context,release:Release){
        if(NativeFeatures.starter||release.starter==null||active(context)||!Updates.componentActionAllowed(context))return
        if(context.packageManager.canRequestPackageInstalls())migrate(context,release)
        else requestPermission(context,PermissionChoice.Migration(release))
    }
    private fun requestPermission(context:Context,choice:PermissionChoice){
        permissionChoice=choice
        try{context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.fromParts("package",context.packageName,null)))}
        catch(_:android.content.ActivityNotFoundException){permissionChoice=null;state.value=Status(Phase.Failed,error=context.getString(R.string.own_update_allow))}
    }
    @Synchronized fun resumePermission(context:Context){
        val choice=permissionChoice?:return
        permissionChoice=null
        if(!context.packageManager.canRequestPackageInstalls())return
        if(!Updates.componentActionAllowed(context)||active(context))return
        when(choice){
            is PermissionChoice.Addition->add(context,choice.requested)
            is PermissionChoice.Migration->{
                val current=Updates.compactOffer.value
                if(current!=null&&current.key==choice.release.key&&current.starter==choice.release.starter)migrate(context,choice.release)
            }
        }
    }
    /** Only explicit UI calls addition. If Android still needs installer
     * permission, the visible UI asks rather than secretly opening Settings. */
    @Synchronized fun add(context:Context,requested:Set<NativeFeature>){
        if(!NativeFeatures.starter||requested.isEmpty()||active(context)||!Updates.componentActionAllowed(context))return
        val app=context.applicationContext;val token=++generation;state.value=Status(Phase.Checking)
        worker.execute{
            try{
                val code=installed(app);val transport=FeatureTransport(app)
                val set=manifest.value?.takeIf{it.code==code}?:transport.manifest(code).also{manifest.value=it}
                val plan=set.additionPlan(app,requested)
                if(plan.isEmpty()){state.value=Status();return@execute}
                stage(app,set,plan,false,transport,token){set.additionPlan(app,requested)==plan}
            }catch(e:Exception){if(generation==token)state.value=Status(Phase.Failed,error=e.message.orEmpty())}
        }
    }
    /** Called by starter-only manual update path; every installed split is
     * replaced alongside the new base in one exact version session. */
    @Synchronized fun update(context:Context,release:Release){
        if(!NativeFeatures.starter||active(context)){Updates.featureFinished(false,"Component installation already active");return}
        val app=context.applicationContext;val token=++generation;updatingWork=token;state.value=Status(Phase.Checking)
        worker.execute{
            try{
                val transport=FeatureTransport(app);val set=transport.manifest(release.code,release.starter)
                require(set.name==release.name&&set.minSdk==release.minSdk)
                val plan=set.updatePlan(app)
                stage(app,set,plan,true,transport,token){set.updatePlan(app)==plan}
            }catch(e:Exception){if(generation==token){state.value=Status(Phase.Failed,error=e.message.orEmpty());Updates.featureFinished(false,e.message)}}finally{if(updatingWork==token)updatingWork=0L}
        }
    }
    /** One explicit full bridge action. Preserve actual existing data before
     * downloading a new APK, then replace base and ALL six formerly bundled
     * native groups together. No preference edit, remote model download or
     * silent/background installer. The legacy full feed remains independent. */
    @Synchronized fun migrate(context:Context,release:Release){
        val publication=release.starter?:return
        if(NativeFeatures.starter||active(context)||!Updates.componentActionAllowed(context)||!context.packageManager.canRequestPackageInstalls())return
        val app=context.applicationContext;val token=++generation;updatingWork=token;state.value=Status(Phase.Checking)
        worker.execute{
            try{
                fun wanted()=generation==token&&Updates.compactOffer.value?.let{it.key==release.key&&it.starter==publication}==true&&
                    Updates.featureUpdateAllowed(app)&&app.packageManager.canRequestPackageInstalls()
                if(!wanted())throw IOException(app.getString(R.string.feature_migration_cancelled))
                val transport=FeatureTransport(app);val set=transport.manifest(release.code,publication)
                require(set.name==release.name&&set.minSdk==release.minSdk)
                val plan=set.migrationPlan(app)
                if(!wanted())throw IOException(app.getString(R.string.feature_migration_cancelled))
                synchronized(this){if(!wanted())throw IOException(app.getString(R.string.feature_migration_cancelled));state.value=Status(Phase.Preserving)}
                val kept=LeanBootstrap.prepareAvailableOffline(app,plan.sumOf{it.bytes}+transport.missingBytes(plan),::wanted){percent->
                    synchronized(this){if(generation==token)state.value=Status(Phase.Preserving,percent)}
                }
                stage(app,set,plan,true,transport,token,migration=true,
                    beforeCommit={LeanBootstrap.preserved(app,kept,::wanted)}){wanted()&&set.migrationPlan(app)==plan}
            }catch(e:Exception){if(generation==token){state.value=Status(Phase.Failed,error=e.message.orEmpty());Updates.featureFinished(false,e.message)}}
            finally{if(updatingWork==token)updatingWork=0L}
        }
    }
    private fun stage(context:Context,set:FeatureSet,plan:List<FeaturePart>,updating:Boolean,transport:FeatureTransport,token:Long,
                      migration:Boolean=false,beforeCommit:()->Boolean={true},current:()->Boolean){
        if(!context.packageManager.canRequestPackageInstalls())throw IOException("Android installer permission required")
        val old=kept(context).getInt("session",0)
        if(old!=0)throw IOException("Finish or cancel the previous component installation first")
        val total=plan.sumOf{it.bytes};var before=0L
        fun active(){if(generation!=token)throw IOException("Component installation canceled")}
        fun proceed(){active();if(!current()||!context.packageManager.canRequestPackageInstalls()||!Updates.featureUpdateAllowed(context))throw IOException("Package choice changed or recording is active; retry")}
        val files=plan.map{part->
            proceed()
            val file=transport.download(part,{n->synchronized(this){active();val percent=((before+n)*100/total).toInt().coerceIn(0,100);state.value=Status(Phase.Downloading,percent);if(updating)Updates.featureProgress(percent)}},::active)
            before+=part.bytes;part to file
        }
        proceed()
        if(files.any{(part,file)->!transport.verified(part,file)})throw IOException("Component package checksum mismatch before installation")
        val installer=context.packageManager.packageInstaller
        var session=0
        try{
            val id=installer.createSession(PackageInstaller.SessionParams(if(updating)PackageInstaller.SessionParams.MODE_FULL_INSTALL else PackageInstaller.SessionParams.MODE_INHERIT_EXISTING).apply{
                setAppPackageName(context.packageName);setSize(total);setInstallReason(PackageManager.INSTALL_REASON_USER)
                if(Build.VERSION.SDK_INT>=31)setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            });session=id
            installer.openSession(id).use{target->
                for((part,file)in files){
                    proceed();target.openWrite(part.file,0,file.length()).use{output->file.inputStream().use{it.copyTo(output)};target.fsync(output)}
                }
                // Cancellation and the last plan/ownership guard are linearized
                // with saving this exact session and handing it to Android.
                // A cancellation before this boundary cannot commit a set;
                // after it, cancel can abandon the saved owned OS session.
                // Recheck local retained bytes after writing all APKs, right
                // before the actual platform commit. If canceled, full APK
                // still installed and the exact cached transfer can be reused.
                if(!beforeCommit())throw IOException(context.getString(R.string.feature_migration_preserve_failed))
                synchronized(this){
                    proceed()
                    val expected=if(updating)plan.map{it.split}.filter{it!="base"}.toSet() else NativeFeatures.installed(context).map{it.split}.toSet()+plan.map{it.split}
                    // Record only this owned platform session. No broad abandon
                    // of other installs; callback intent is explicit and not exported.
                    if(!kept(context).edit().putInt("session",id).putLong("version",set.code).putStringSet("features",expected).putBoolean("update",updating).putBoolean("migration",migration)
                        .putStringSet("cacheFiles",files.map{transport.cacheKey(it.first)}.toSet()).commit())throw IOException("Cannot save package install state")
                    state.value=Status(Phase.Installing,100)
                    if(updating)Updates.featureInstalling()
                    target.commit(PendingIntent.getBroadcast(context,id,Intent(context,FeaturesInstalled::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender)
                    session=0
                }
            }
            // Android may still refuse or the user may cancel. Keep verified
            // exact transport files for retry, and retire only this session's
            // own copies after installed package/split identity is confirmed.
        }catch(e:Exception){
            if(session!=0){runCatching{installer.abandonSession(session)};if(kept(context).getInt("session",0)==session)kept(context).edit().clear().apply()}
            throw e
        }
    }
    private fun success(context:Context):Boolean{
        val saved=kept(context);val expected=saved.getStringSet("features",emptySet()).orEmpty()
        return installed(context)==saved.getLong("version",-1)&&context.packageManager.getPackageInfo(context.packageName,0).splitNames.orEmpty().toSet()==expected
    }
    /** Restore actual OS result after process replacement. Do not retry or
     * launch any installer consent automatically from a background worker. */
    private fun complete(context:Context,saved:android.content.SharedPreferences){
        val update=saved.getBoolean("update",false)
        FeatureTransport(context).releaseOwned(saved.getStringSet("cacheFiles",emptySet()).orEmpty())
        saved.edit().clear().apply();confirmation=null;state.value=Status();manifest.value=null
        if(update)Updates.featureFinished(true,null)
    }
    @Synchronized fun reconcile(context:Context){
        val saved=kept(context)
        if(!NativeFeatures.starter&&!saved.getBoolean("migration",false))return
        val id=saved.getInt("session",0)
        if(id==0)return
        if(runCatching{success(context)}.getOrDefault(false))complete(context,saved)
        else if(!busy()&&confirmation==null)state.value=Status(Phase.Confirm)
    }
    @Synchronized fun continueConfirmation(context:Context){
        val question=confirmation?:run{state.value=Status(Phase.Failed,error="The installer confirmation expired. Cancel and try again.");return}
        confirmation=null;context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    @Synchronized fun cancel(context:Context){
        permissionChoice=null
        val saved=kept(context);val id=saved.getInt("session",0)
        val wasUpdating=updatingWork==generation&&updatingWork!=0L
        generation++
        if(id==0){if(wasUpdating){updatingWork=0L;Updates.featureFinished(false,null)};state.value=Status();return}
        // If Android already completed an explicitly accepted install, it
        // cannot be rolled back by pressing Cancel at the same moment.
        if(runCatching{success(context)}.getOrDefault(false)){reconcile(context);return}
        runCatching{val installer=context.packageManager.packageInstaller;if(installer.getSessionInfo(id)!=null)installer.abandonSession(id)}.onFailure{state.value=Status(Phase.Failed,error=it.message.orEmpty());return}
        val update=saved.getBoolean("update",false);saved.edit().clear().apply();confirmation=null;state.value=Status();if(update)Updates.featureFinished(false,null)
    }
    @Synchronized fun answered(context:Context,intent:Intent){
        val prefs=kept(context);val id=prefs.getInt("session",0)
        if(id==0||intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,0)!=id)return
        val updating=prefs.getBoolean("update",false)
        when(intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE)){
            PackageInstaller.STATUS_PENDING_USER_ACTION->{
                @Suppress("DEPRECATION") val question=intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirmation=question;state.value=Status(Phase.Confirm)
                if(updating)Updates.featureInstalling()
                if(question!=null&&(visible||updating&&Updates.featurePromptOpen()))continueConfirmation(context)
            }
            PackageInstaller.STATUS_SUCCESS->{
                if(runCatching{success(context)}.getOrDefault(false))complete(context,prefs)
                else state.value=Status(Phase.Confirm)
            }
            else->{val error=intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty();prefs.edit().clear().apply();confirmation=null;state.value=Status(Phase.Failed,error=error);if(updating)Updates.featureFinished(false,error)}
        }
    }
}
class FeaturesInstalled:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent)=FeatureDelivery.answered(context,intent)}
