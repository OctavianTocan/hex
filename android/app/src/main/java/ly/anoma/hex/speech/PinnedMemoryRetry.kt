package ly.anoma.hex.speech

import ly.anoma.hex.own.ModelMemory
import ly.anoma.hex.own.SpeechUnavailable

/** A lease blocks retirement, not a deliberate new model choice. A pressure/idle request made
 * during a capture remains owed to the model worker once the last capture ends. */
internal class SpeechRetirement {
    @Volatile var deferred=false;private set
    fun request(active:Boolean):Boolean {deferred=active;return !active}
    fun released(){deferred=false}
}

/** One failed preload and at most one final attempt on this same take and exact installed pin.
 * Nothing is written to storage; the recorder still owns its existing PCM window. */
internal class PinnedMemoryRetry {
    data class Failure(val model:String,val error:SpeechUnavailable,val available:Long) {
        fun needsImprovement(now:ModelMemory.Snapshot,required:Long)=
            error.allocation&&(!now.admits(required)||now.available<=available)
    }
    private enum class Phase { NotRequested,Pending,Claimed,Recovered,Closed }
    private var phase=Phase.NotRequested
    private var failure:Failure?=null
    val pending get()=synchronized(this){phase==Phase.Pending}
    val recovered get()=synchronized(this){phase==Phase.Recovered}
    @Synchronized fun defer(problem:Failure):Boolean{
        if(phase!=Phase.NotRequested||problem.model.isEmpty()||!problem.error.canRetryMemory)return false
        failure=problem;phase=Phase.Pending;return true
    }
    @Synchronized fun claim(model:String):Failure?{
        if(phase!=Phase.Pending||failure?.model!=model)return null
        phase=Phase.Claimed;return failure.also{failure=null}
    }
    @Synchronized fun loaded():Boolean{
        if(phase!=Phase.Claimed)return false
        phase=Phase.Recovered;return true
    }
    /** The serial transcriber owns the only call. A canceled or stale pin never runs [prepare]. */
    fun resume(model:String,current:()->Boolean,prepare:(Failure)->Unit):Boolean{
        if(!current())return false
        val problem=claim(model)?:return false
        if(!current())return false
        prepare(problem)
        return current()&&loaded()
    }
    @Synchronized fun close(){phase=Phase.Closed;failure=null}
}
