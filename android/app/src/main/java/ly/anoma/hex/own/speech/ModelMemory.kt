package ly.anoma.hex.own

import android.app.ActivityManager
import android.content.Context
import android.os.Looper
import ly.anoma.hex.speech.SpeechModel
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/** Work ownership is set before enqueue, not when a worker eventually starts. A claimed eviction
 * executes on the model's existing serial worker, before any work subsequently enqueued there. */
internal class ModelWork {
    private var users=0
    private var reclaiming=false
    @Synchronized fun busy()=users>0||reclaiming
    @Synchronized fun hasUsers()=users>0
    fun enter():AutoCloseable {
        synchronized(this){users++}
        val ended=AtomicBoolean(false)
        return AutoCloseable{if(ended.compareAndSet(false,true))synchronized(this){users--}}
    }
    @Synchronized private fun claim():Boolean {
        if(users!=0||reclaiming)return false
        reclaiming=true;return true
    }
    @Synchronized private fun releaseClaim(){reclaiming=false}
    fun request(worker:Executor,deadline:Long,now:()->Long=System::nanoTime,wanted:()->Boolean={true},release:()->Boolean):CompletableFuture<Boolean>?{
        if(busy()||now()>=deadline||!wanted())return null
        val answer=CompletableFuture<Boolean>()
        try{worker.execute{
            if(now()>=deadline||!wanted()||!claim()){answer.complete(false);return@execute}
            try{answer.complete(if(now()<deadline&&wanted()&&!hasUsers())release()else false)}
            catch(_:Exception){answer.complete(false)}
            catch(_:LinkageError){answer.complete(false)}
            finally{releaseClaim()}
        }}catch(_:java.util.concurrent.RejectedExecutionException){answer.complete(false)}
        return answer
    }
}

/** Uses only Android's reported *current* headroom. It cannot promise that another app will not
 * allocate it, nor that an allocator will find a contiguous block. No package/process eviction. */
internal object ModelMemory {
    enum class Kind { Speech, Writer, Prediction, Voice, Speaker }
    data class Snapshot(val available:Long,val total:Long,val pressure:Boolean) {
        fun admits(required:Long)=required>0&&!pressure&&available>required
    }
    data class Outcome(val allowed:Boolean,val before:Snapshot,val after:Snapshot,val requested:Int,
                       val released:Int,val elapsedMs:Long,val canceled:Boolean)
    private const val WAIT_NS=750_000_000L
    private const val STEP_MS=50L
    private const val PREDICTION_COOLDOWN_NS=10_000_000_000L
    private var lastPrediction=Long.MIN_VALUE
    @Synchronized private fun predictionSlot(now:Long):Boolean{
        if(lastPrediction!=Long.MIN_VALUE&&now-lastPrediction<PREDICTION_COOLDOWN_NS)return false
        lastPrediction=now;return true
    }
    fun snapshot(context:Context):Snapshot{
        val manager=context.getSystemService(ActivityManager::class.java)?:return Snapshot(0,0,true)
        val info=ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return Snapshot(info.availMem,info.totalMem,info.lowMemory)
    }
    /**
     * Exactly one bounded reclamation round. The callback may acknowledge only an actual idle
     * handle release; never use an estimate of bytes supposedly freed as admission.
     * A native allocation failure is eligible to retry even with reported headroom, but only
     * after an actual release or a positive measured change. Unknown load failures and broken
     * subprocesses are not classified as allocation failures.
     */
    fun recover(required:Long,force:Boolean,current:()->Boolean,measure:()->Snapshot,
                request:(Long)->List<CompletableFuture<Boolean>>,
                now:()->Long=System::nanoTime,pause:(Long)->Unit={Thread.sleep(it)},settleOwn:Boolean=false):Outcome{
        val start=now();val before=measure();var after=before
        fun outcome(ok:Boolean,requested:Int=0,released:Int=0,canceled:Boolean=false)=
            Outcome(ok,before,after,requested,released,((now()-start)/1_000_000L).coerceAtLeast(0),canceled)
        if(!current())return outcome(false,canceled=true)
        if(!force&&before.admits(required))return outcome(true)
        if(required<=0||before.total<=required)return outcome(false)
        val deadline=start+WAIT_NS
        val pending=request(deadline)
        fun completed()=pending.count{it.isDone&&runCatching{it.getNow(false)}.getOrDefault(false)}
        while(true){
            if(!current())return outcome(false,pending.size,completed(),true)
            after=measure()
            val freed=completed()
            if(after.admits(required)&&(!force||freed>0||after.available>before.available))
                return outcome(true,pending.size,freed)
            // Native release and Android accounting need not settle on the same thread.
            // Wait even with no sibling requests only after an actual own release or failed allocation.
            if(now()>=deadline||!settleOwn&&pending.all{it.isDone}&&freed==0)return outcome(false,pending.size,freed)
            try{pause(STEP_MS)}catch(_:InterruptedException){Thread.currentThread().interrupt();return outcome(false,pending.size,freed,true)}
        }
    }

    /** Called only by already-running model workers, never wait on the input/UI thread.
     * [kind] excludes its own native session. No disk, file, preference, microphone or other app changes. */
    fun room(context:Context,kind:Kind,required:Long,force:Boolean=false,current:()->Boolean={true},
             consent:KeyboardStats.Session?=null,settleOwn:Boolean=false):Boolean{
        val first=snapshot(context)
        if(!current())return false
        if(!force&&first.admits(required))return true
        if(Looper.myLooper()==Looper.getMainLooper())return false
        if(kind==Kind.Prediction&&!predictionSlot(System.nanoTime()))return false
        val result=recover(required,force,current,{snapshot(context)},{deadline->
            buildList{
                if(kind!=Kind.Speech)SpeechModel.requestIdleReclaim(deadline,current)?.let(::add)
                if(kind!=Kind.Voice)Voices.requestIdleReclaim(deadline,current)?.let(::add)
                // A request running on a Language worker holds its work lease. The other
                // idle writers (or next-word model) can release without waiting on this one.
                addAll(Language.requestIdleReclaims(deadline,current))
            }
        },settleOwn=settleOwn)
        if(consent!=null&&!PrivateTyping.on(context))KeyboardStats.event(consent,"Model memory",kind.name,
            when{result.canceled->"Canceled";result.allowed->"Retry admitted";else->"Still insufficient"},
            result.elapsedMs,details=mapOf("requiredMiB" to required/1_048_576,
                "beforeMiB" to result.before.available/1_048_576,"afterMiB" to result.after.available/1_048_576,
                "pressureBefore" to if(result.before.pressure)1L else 0L,
                "pressureAfter" to if(result.after.pressure)1L else 0L,
                "afterLoadFailure" to if(force)1L else 0L,
                "idleRequests" to result.requested.toLong(),"idleReleased" to result.released.toLong()))
        return result.allowed
    }
}
