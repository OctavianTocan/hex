package ly.anoma.hex.verify

import ly.anoma.hex.own.ModelMemory
import ly.anoma.hex.own.ModelWork
import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Replays the actual production admission policy with fixed synthetic Android memory reports,
 * and exercises its real ownership gate on queued and running worker tasks. No device or model allocation claim. */
object ModelMemoryReplay {
    @JvmStatic fun main(args:Array<String>){
        val mib=1_048_576L
        fun sample(free:Long,pressure:Boolean=false,total:Long=8192)=ModelMemory.Snapshot(free*mib,total*mib,pressure)
        val need=1800*mib
        var checks=0
        fun require(ok:Boolean){check(ok);checks++}
        class Replay(var report:(Long)->ModelMemory.Snapshot) {
            var clock=0L
            var asked=0
            var current=true
            val result=CompletableFuture<Boolean>()
            fun run(force:Boolean=false,request:()->List<CompletableFuture<Boolean>> = {listOf(result)},
                    after:(Long)->Unit={})=ModelMemory.recover(need,force,{current},{report(clock/1_000_000L)},
                {asked++;request()},{clock},{ms->clock+=ms*1_000_000;after(clock/1_000_000)})
        }
        val roomy=Replay({sample(2300)})
        roomy.run().also{require(it.allowed&&roomy.asked==0&&it.elapsedMs==0L)}
        val before=Replay({sample(1200)})
        before.run(request={emptyList()}).also{require(!it.allowed&&it.released==0&&before.asked==1)}
        val recover=Replay({if(it>=150)sample(2300)else sample(1200)})
        recover.run(after={if(it>=100)recover.result.complete(true)}).also{
            require(it.allowed&&it.requested==1&&it.released==1&&it.before.available==1200*mib&&it.after.available==2300*mib&&it.elapsedMs==150L)
        }
        val heldPressure=Replay({if(it>=100)sample(3000,true)else sample(1200,true)})
        heldPressure.run(after={if(it>=100)heldPressure.result.complete(true)}).also{
            require(!it.allowed&&it.released==1&&it.after.pressure&&it.elapsedMs==750L)
        }
        val insuf=Replay({if(it>=100)sample(1800)else sample(1200)})
        insuf.run(after={if(it>=100)insuf.result.complete(true)}).also{require(!it.allowed&&it.elapsedMs==750L)}
        val stuck=Replay({sample(1200)})
        stuck.run().also{require(!it.allowed&&it.elapsedMs==750L&&!stuck.result.isDone)}
        val noChange=Replay({sample(2300)})
        noChange.run(force=true,request={emptyList()}).also{require(!it.allowed&&it.elapsedMs==0L)}
        val actual=Replay({sample(2300)})
        actual.result.complete(true)
        actual.run(force=true).also{require(it.allowed&&it.released==1)}
        val impossible=Replay({sample(1000,total=1500)})
        impossible.run().also{require(!it.allowed&&impossible.asked==0)}
        val cancelled=Replay({sample(1200)})
        cancelled.run(after={if(it>=100)cancelled.current=false}).also{require(!it.allowed&&it.canceled&&it.elapsedMs==100L)}
        val noRequest=Replay({sample(1200)});noRequest.current=false
        noRequest.run().also{require(it.canceled&&noRequest.asked==0)}
        val gate=ModelWork()
        val queue=ArrayDeque<Runnable>()
        val serial=Executor{queue.addLast(it)}
        var clock=0L
        var wanted=true
        var released=0
        fun offer()=gate.request(serial,100L,{clock},{wanted}){released++;true}
        val active=gate.enter();val queued=gate.enter()
        require(offer()==null&&gate.hasUsers())
        active.close();active.close();require(offer()==null)
        queued.close();require(!gate.hasUsers())
        val deferred=checkNotNull(offer())
        val newWork=gate.enter();queue.removeFirst().run()
        require(!deferred.getNow(true)&&released==0)
        newWork.close()
        val expired=checkNotNull(offer());clock=100;queue.removeFirst().run()
        require(!expired.getNow(true)&&released==0)
        clock=0
        val stale=checkNotNull(offer());wanted=false;queue.removeFirst().run()
        require(!stale.getNow(true)&&released==0)
        wanted=true
        val idle=checkNotNull(offer());queue.removeFirst().run()
        require(idle.getNow(false)&&released==1&&!gate.busy())
        // Actual executor ownership, not a modeled claim about scheduler order.
        val worker=Executors.newSingleThreadExecutor()
        try{
            val running=gate.enter()
            val began=java.util.concurrent.CountDownLatch(1)
            val exit=java.util.concurrent.CountDownLatch(1)
            val completion=worker.submit{began.countDown();try{exit.await(2,TimeUnit.SECONDS)}finally{running.close()}}
            require(began.await(2,TimeUnit.SECONDS))
            require(gate.request(worker,System.nanoTime()+1_000_000_000L){released++;true}==null)
            exit.countDown();completion.get(2,TimeUnit.SECONDS)
            val handed=checkNotNull(gate.request(worker,System.nanoTime()+1_000_000_000L){released++;true})
            require(handed.get(2,TimeUnit.SECONDS)&&released==2)
        }finally{worker.shutdownNow()}
        println("Model memory actual production policy: $checks matched admission/retry/lease/cancel/expiry/worker witnesses passed. Synthetic 1200→2300MiB after recorded idle release admits 1800MiB model at 150ms; unchanged/missing real pressure denies at bounded 750ms; no assertion of physical freed RAM/native model success.")
    }
}
