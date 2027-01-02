package ly.anoma.hex.verify

import ly.anoma.hex.own.*
import ly.anoma.hex.speech.*
import java.io.File
import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Actual compiled admission/state/decoder paths; synthetic OS reports and tagged sample windows,
 * no host microphone, native Cohere allocation or Android platform claim. */
object PinnedMemoryReplay {
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args.single())
        val row=assets.resolve("models/own.txt").readLines().single{it.startsWith("CohereTranscribe2\t")}.split('\t')
        val model=Model(row[0],row[1],row[2].toLong(),row[3],"https://huggingface.co/"+row[4],row[5].split(' '),null,true)
        val need=OwnSpeech.needs(model)
        val mib=1_048_576L
        check(model.engine==ly.anoma.hex.own.Engine.Transcribe&&model.bytes==2_352_361_856L&&need==2_837_598_041L&&need/mib+1==2707L)
        var checks=1
        fun witness(value:Boolean){check(value);checks++}
        fun memory(n:Long,pressure:Boolean=false,total:Long=8192)=ModelMemory.Snapshot(n*mib,total*mib,pressure)
        fun run(settle:Boolean,force:Boolean=false,report:(Long)->ModelMemory.Snapshot,cancelAt:Long=Long.MAX_VALUE):ModelMemory.Outcome{
            var ms=0L
            return ModelMemory.recover(need,force,{ms<cancelAt},{report(ms)},{emptyList()},
                {ms*1_000_000},{ms+=it},settleOwn=settle)
        }
        val delayed:(Long)->ModelMemory.Snapshot={if(it>=150)memory(2900)else memory(2300)}
        run(false,report=delayed).also{witness(!it.allowed&&it.elapsedMs==0L&&it.requested==0)}
        run(true,report=delayed).also{witness(it.allowed&&it.elapsedMs==150L&&it.released==0)}
        run(true,report={memory(2706)}).also{witness(!it.allowed&&it.elapsedMs==750L)}
        run(true,report={memory(3000,pressure=true)}).also{witness(!it.allowed&&it.after.pressure)}
        run(true,report={memory(2000,total=2600)}).also{witness(!it.allowed&&it.elapsedMs==0L)}
        run(true,report=delayed,cancelAt=100).also{witness(it.canceled&&!it.allowed&&it.elapsedMs==100L)}
        run(true,force=true,report={memory(3000)}).also{witness(!it.allowed&&it.elapsedMs==750L)}
        run(true,force=true,report={if(it<150)memory(3000)else memory(3100)}).also{witness(it.allowed&&it.elapsedMs==150L)}
        var ms=0L;val sibling=CompletableFuture<Boolean>()
        val actual=ModelMemory.recover(need,true,{true},{memory(2900)},{listOf(sibling)},{ms*1_000_000},{ms+=it;if(ms==100L)sibling.complete(true)})
        witness(actual.allowed&&actual.released==1&&actual.elapsedMs==100L)
        // Queued and recording tickets both hold the real existing model gate.
        val work=ModelWork();val retire=SpeechRetirement();val active=work.enter();val queued=work.enter()
        witness(!retire.request(work.hasUsers())&&retire.deferred)
        active.close();active.close();witness(work.hasUsers()&&!retire.request(work.hasUsers()))
        queued.close();witness(!work.hasUsers()&&retire.deferred&&retire.request(work.hasUsers()))
        retire.released();witness(!retire.deferred)
        val annotation=true;witness(!retire.request(annotation||work.hasUsers()))
        witness(retire.request(work.hasUsers())&&!retire.deferred)
        // Real SpeechModel serial timer and capture leases with no native handle loaded.
        // Reflection only observes the existing worker/state; it does not replace them.
        val timer=SpeechModel::class.java.getDeclaredField("timer").apply{isAccessible=true}.get(null) as java.util.concurrent.ScheduledExecutorService
        val realRetire=SpeechModel::class.java.getDeclaredField("retirement").apply{isAccessible=true}.get(null) as SpeechRetirement
        fun drained(){timer.submit{}.get(2,java.util.concurrent.TimeUnit.SECONDS)}
        val one=SpeechModel.protectCapture();val two=SpeechModel.protectCapture()
        SpeechModel.releaseSoon();drained();witness(realRetire.deferred)
        SpeechModel.releaseNow();witness(realRetire.deferred)
        witness(SpeechModel.requestIdleReclaim(System.nanoTime()+1_000_000_000L){true}==null)
        one.close();one.close();drained();witness(realRetire.deferred)
        two.close();drained();witness(!realRetire.deferred)
        val pressure=SpeechUnavailable("synthetic memory refusal",pressure=true)
        val allocation=SpeechUnavailable("synthetic allocator refusal",allocation=true)
        val pin="CohereTranscribe2"
        val f=PinnedMemoryRetry.Failure(pin,pressure,2300*mib)
        val alloc=PinnedMemoryRetry.Failure(pin,allocation,2900*mib)
        witness(!f.needsImprovement(memory(2900),need))
        witness(alloc.needsImprovement(memory(2900),need))
        witness(!alloc.needsImprovement(memory(3000),need))
        witness(alloc.needsImprovement(memory(3000,true),need))
        val attempt=PinnedMemoryRetry();var loads=0
        witness(!attempt.defer(PinnedMemoryRetry.Failure(pin,SpeechUnavailable("invalid"),2300*mib)))
        witness(!attempt.defer(PinnedMemoryRetry.Failure(pin,SpeechUnavailable("impossible",pressure=true,canRetryMemory=false),2300*mib)))
        witness(!attempt.defer(f.copy(model="")))
        witness(attempt.defer(f)&&attempt.pending&&!attempt.defer(f))
        witness(!attempt.resume("wrong-pin",{true}){loads++}&&loads==0&&attempt.pending)
        witness(attempt.resume(pin,{true}){witness(it===f);loads++}&&loads==1&&attempt.recovered)
        witness(!attempt.resume(pin,{true}){loads++}&&loads==1)
        attempt.close();witness(!attempt.recovered&&!attempt.pending)
        val stopped=PinnedMemoryRetry();witness(stopped.defer(f));stopped.close()
        witness(!stopped.resume(pin,{true}){loads++}&&loads==1)
        val inFlight=PinnedMemoryRetry();witness(inFlight.defer(f));var current=true
        witness(!inFlight.resume(pin,{current}){loads++;current=false;inFlight.close()}&&loads==2&&!inFlight.recovered)
        val refused=PinnedMemoryRetry();witness(refused.defer(f))
        witness(runCatching{refused.resume(pin,{true}){loads++;throw allocation}}.exceptionOrNull()===allocation)
        witness(!refused.resume(pin,{true}){loads++}&&loads==3)
        // The real CaptureDecoder consumes the original window once. The recognizer below
        // only witnesses the exact handed-off samples/pin; it does not pretend to be ASR.
        val options=SpeechOptions(Style.Verbatim,DictationLanguage.English,false,false,modelId=pin)
        val audio=ShortArray(48_000){(it*31%2000-1000).toShort()}
        val window=FinishWindow(2300,42_999)
        val expected=window.audio(audio);var decodes=0
        val recognizer=object:Recognizer{override fun decode(pcm:ShortArray,count:Int,options:SpeechOptions,job:Long):ly.anoma.hex.speech.Heard{
            witness(options.modelId==pin&&count==expected.size&&pcm.contentEquals(expected));decodes++
            return ly.anoma.hex.speech.Heard("first second third")
        }}
        val ticket=CaptureTicket(options,7,null,null,true,null)
        val leases=ModelWork();ticket.memoryLease=leases.enter()
        witness(ticket.memoryRetry.defer(f));ticket.unavailable=pressure.reason
        val jobs=ArrayDeque<Runnable>();val main=Later()
        val decoder=CaptureDecoder(Phone(assets),recognizer,Executor{jobs+=it},main,{true},{true},{_,_->error("unexpected preview")})
        decoder.considerPreview(ticket,audio,audio.size,SpeechEdges(),10000,16000)
        witness(jobs.isEmpty()&&!ticket.looking&&decodes==0&&leases.hasUsers())
        ticket.signal.stop();ticket.finalWindow=window
        witness(ticket.memoryRetry.resume(pin,{!ticket.cancelled}){witness(it===f)})
        ticket.unavailable=null
        val result=checkNotNull(decoder.finalResult(ticket,audio,window));witness(result.text=="first second third"&&decodes==1)
        ticket.memoryRetry.close();ticket.releaseMemoryLease();witness(!leases.hasUsers())
        val aborted=CaptureTicket(options,8,null,null,false,null);aborted.memoryLease=leases.enter();witness(aborted.memoryRetry.defer(f))
        aborted.cancelled=true;witness(!leases.hasUsers()&&aborted.finish&&!aborted.memoryRetry.resume(pin,{!aborted.cancelled}){error("canceled load")})
        println("Pinned memory actual compiled admission/ownership/retry/decoder replay: $checks witnesses. Required $need bytes (2707 MiB), no sibling delay150ms only after own release; unchanged/pressure/equality/total/expiry deny, exact pin single final attempt, full original ${expected.size} samples once, no preview/duplicate/canceled load. Synthetic memory/PCM, not Android or Cohere allocation.")
    }
}
