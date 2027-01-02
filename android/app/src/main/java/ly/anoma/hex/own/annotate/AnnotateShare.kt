package ly.anoma.hex.own

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.job.JobParameters
import android.content.ComponentName
import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import ly.anoma.hex.BuildConfig
import org.json.JSONObject

/** Exact owned endpoint is enabled only in an explicitly configured verified
 * own release. Default builds cannot send recordings anywhere. */
internal object AnnotateShare {
    private const val JOB=7108
    val available get()=BuildConfig.ANNOTATION_SHARE_ORIGIN.isNotEmpty()
    internal enum class Phase { Idle,Queued,Uploading,Ready,Failed }
    internal enum class Failure { Network,Busy,Space,Size,Package,Response,Paused,Credential,SessionExpired }
    internal data class State(val phase:Phase=Phase.Idle,val key:String="",val ttl:Int=86400,val explicit:Boolean=false,
                              val bytes:Long=0,val sha:String="",val progress:Int=0,val url:String="",val expiresAt:Long=0,
                              val failure:Failure?=null,val offset:Long=0,val chain:String=AnnotationChunkUpload.ZERO){
        val liveLink get()=url.takeIf{phase==Phase.Ready&&expiresAt>System.currentTimeMillis()&&it.isNotBlank()}
    }
    val states=MutableStateFlow<Map<String,State>>(emptyMap())
    private fun prefs(context:Context)=context.getSharedPreferences("annotations",Context.MODE_PRIVATE)
    fun auto(context:Context)=prefs(context).getBoolean("autoShare",true)
    fun setAuto(context:Context,value:Boolean){
        prefs(context).edit().putBoolean("autoShare",value).apply()
        if(value)resume(context)else Thread({
            // Existing explicit uploads remain explicit. An automatically
            // queued annotation waits for a new user Retry instead of silently
            // sending after the automatic-upload setting was disabled.
            for((id,state)in allStates(context))if(!state.explicit&&state.phase in setOf(Phase.Queued,Phase.Uploading))
                runCatching{pauseAutomatic(context,id,state.key)}
        },"h4x annotation upload pause").start()
    }
    private fun valid(id:String)=id.matches(Regex("[A-Za-z0-9._-]{1,128}"))&&!id.contains("..")
    private fun folder(context:Context,id:String)=File(File(context.filesDir,"annotations"),id+AnnotateStore.KIND)
    private fun stateFile(context:Context,id:String)=AtomicFile(File(folder(context,id),"share-link.json"))
    private fun read(context:Context,id:String):State=runCatching{
        if(!valid(id))return@runCatching State()
        val row=JSONObject(stateFile(context,id).readFully().decodeToString())
        State(Phase.valueOf(row.getString("phase")),row.optString("key"),86400,row.optBoolean("explicit"),
            row.optLong("bytes"),row.optString("sha"),row.optInt("progress"),row.optString("url"),row.optLong("expiresAt"),
            row.optString("failure").takeIf{it.isNotEmpty()}?.let{Failure.valueOf(it)},row.optLong("offset"),row.optString("chain",AnnotationChunkUpload.ZERO))
    }.getOrDefault(State())
    @Synchronized private fun publish(id:String,state:State){states.value=states.value+mapOf(id to state)}
    @Synchronized private fun save(context:Context,id:String,state:State){
        if(!valid(id)||!folder(context,id).isDirectory)return
        stateFile(context,id).put(JSONObject().put("phase",state.phase.name).put("key",state.key).put("ttl",state.ttl)
            .put("explicit",state.explicit).put("bytes",state.bytes).put("sha",state.sha).put("progress",state.progress)
            .put("offset",state.offset).put("chain",state.chain).put("url",state.url).put("expiresAt",state.expiresAt).put("failure",state.failure?.name?:"").toString())
        publish(id,state)
    }
    fun load(context:Context,id:String){publish(id,read(context,id))}
    @Synchronized fun clear(id:String){states.value=states.value-id}
    @Synchronized private fun pauseAutomatic(context:Context,id:String,key:String){
        val current=read(context,id)
        if(!auto(context)&&!current.explicit&&current.key==key&&current.phase in setOf(Phase.Queued,Phase.Uploading))
            save(context,id,current.copy(phase=Phase.Failed,failure=Failure.Paused))
    }
    @Synchronized private fun progress(id:String,state:State){
        val current=states.value[id]
        if(current!=null&&current.key==state.key&&current.phase==Phase.Uploading)publish(id,state.copy(explicit=current.explicit))
    }
    @Synchronized private fun saveIfWanted(context:Context,id:String,key:String,state:State,stopped:()->Boolean):Boolean {
        val current=read(context,id)
        if(stopped()||!folder(context,id).isDirectory||current.key!=key||
            current.phase !in setOf(Phase.Queued,Phase.Uploading)||(!current.explicit&&!auto(context)))return false
        save(context,id,state.copy(explicit=current.explicit||state.explicit));return true
    }

    /** One explicit request, or the user's visible automatic-upload setting
     * after the annotation was actually packed. Never starts capture or
     * initiates an external send to a recipient. */
    @Synchronized fun enqueue(context:Context,id:String,explicit:Boolean=false){
        if(!available||!valid(id)||(!explicit&&!auto(context)))return
        val app=context.applicationContext
        if(AnnotateStore(app).read(id)?.summary==null)return
        val old=read(app,id)
        if(old.liveLink!=null)return
        val retry=old.key.isNotBlank()&&old.phase in setOf(Phase.Queued,Phase.Uploading,Phase.Failed)
        val state=if(retry)old.copy(phase=Phase.Queued,explicit=old.explicit||explicit,progress=0,failure=null)
            else State(Phase.Queued,UUID.randomUUID().toString().replace("-",""),86400,explicit)
        if(!AnnotationCredential.enrolled(app)){
            save(app,id,state.copy(phase=Phase.Failed,failure=Failure.Credential));return
        }
        save(app,id,state)
        schedule(app)
    }
    private fun schedule(context:Context){
        if(!available||!AnnotationCredential.enrolled(context))return
        val jobs=context.getSystemService(JobScheduler::class.java)
        if(jobs.getPendingJob(JOB)!=null)return
        jobs.schedule(JobInfo.Builder(JOB,ComponentName(context,AnnotationUploadJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setBackoffCriteria(30_000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build())
    }
    private fun allStates(context:Context)=File(context.filesDir,"annotations").listFiles().orEmpty()
        .filter{it.isDirectory&&it.name.endsWith(AnnotateStore.KIND)}
        .map{it.name.removeSuffix(AnnotateStore.KIND)}.filter(::valid).map{it to read(context,it)}
    private fun queued(context:Context)=allStates(context)
        .filter{(_,s)->s.phase in setOf(Phase.Queued,Phase.Uploading)&&(s.explicit||auto(context))}
    fun resume(context:Context){
        if(!available)return
        val app=context.applicationContext
        Thread({if(AnnotationCredential.enrolled(app)&&queued(app).isNotEmpty())schedule(app)},"h4x annotation upload recovery").start()
    }
    internal fun run(context:Context,stopped:()->Boolean):Boolean {
        var pending=false
        for((id,initial)in queued(context)){
            if(stopped()){pending=true;break}
            val store=AnnotateStore(context)
            val one=store.read(id)?:continue
            val key=initial.key
            fun wanted():Boolean {
                val current=states.value[id]?:return false
                return !stopped()&&current.key==key&&current.phase in setOf(Phase.Queued,Phase.Uploading)&&(current.explicit||auto(context))
            }
            publish(id,initial)
            if(!wanted()){pending=true;continue}
            try{
                if(!saveIfWanted(context,id,key,initial.copy(phase=Phase.Uploading,progress=0,failure=null),stopped)){pending=true;continue}
                val bearer=AnnotationCredential.bearer(context)?:throw AnnotationChunkUpload.Fault(Failure.Credential)
                val archive=store.organized(one,::wanted)
                val state=read(context,id)
                // Never reuse a previous idempotency key for different bytes.
                if(state.sha.isNotEmpty()&&state.sha!=archive.sha)throw AnnotationChunkUpload.Fault(Failure.Package)
                val exact=state.copy(bytes=archive.bytes,sha=archive.sha)
                if(!saveIfWanted(context,id,key,exact,stopped)){pending=true;continue}
                val ready=AnnotationChunkUpload.upload(archive,exact,bearer,::wanted,
                    acknowledge={if(!saveIfWanted(context,id,key,it,stopped))throw AnnotationChunkUpload.Fault(Failure.Paused)},
                    visible={progress(id,it)})
                if(!saveIfWanted(context,id,key,ready,stopped))pending=true
            }catch(fault:AnnotationChunkUpload.Fault){
                val state=read(context,id).copy(phase=Phase.Failed,failure=fault.why)
                val retry=if(fault.why==Failure.SessionExpired)state.copy(key="",offset=0,chain=AnnotationChunkUpload.ZERO,progress=0)else state
                if(!saveIfWanted(context,id,key,retry,stopped))pending=true
            }catch(_:Exception){
                if(!saveIfWanted(context,id,key,read(context,id).copy(phase=Phase.Failed,failure=Failure.Package),stopped))pending=true
            }
        }
        return pending||queued(context).isNotEmpty()
    }
    fun readyLink(context:Context,id:String):String?=runCatching{
        if(!available)return@runCatching null
        val s=read(context,id);val link=s.liveLink?:return@runCatching null
        link.takeIf{s.bytes>0&&s.sha.matches(Regex("[a-f0-9]{64}"))&&AnnotationChunkUpload.validLink(it)}
    }.getOrNull()

}

/** User-visible completed ZIP delivery can retry after app/process restart.
 * This job does not request, hold or restart a recording permission. */
class AnnotationUploadJob:JobService(){
    @Volatile private var job:JobParameters?=null
    private var canceled=AtomicBoolean(false)
    override fun onStartJob(params:JobParameters):Boolean{
        job=params;canceled=AtomicBoolean(false);val token=canceled
        Thread({
            val retry=runCatching{AnnotateShare.run(this){token.get()}}.getOrDefault(true)
            android.os.Handler(mainLooper).post{if(job===params){job=null;jobFinished(params,retry)}}
        },"h4x annotation ZIP upload").start()
        return true
    }
    override fun onStopJob(params:JobParameters):Boolean{
        if(job===params){job=null;canceled.set(true)}
        return true
    }
}
