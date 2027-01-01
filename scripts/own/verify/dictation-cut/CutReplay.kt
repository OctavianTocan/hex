package ly.anoma.hex.speech

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private data class Probe(val pcm:ShortArray,val from:Int,val to:Int)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private var sink=0L
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun round(f:(ShortArray,Int,Int)->Int,probes:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in probes)sink+=f(p.pcm,p.from,p.to)}
    val time=System.nanoTime()-start;val end=allocated();val calls=(probes.size*repeat).toDouble()
    return time/calls to if(initial>=0&&end>=initial)(end-initial)/calls else -1.0
}
private fun measure(label:String,probes:List<Probe>){
    val a=::quietestPrevious;val b=::quietest;check(probes.all{a(it.pcm,it.from,it.to)==b(it.pcm,it.from,it.to)})
    val repeat=(200/probes.size).coerceIn(1,20)
    repeat(3){round(a,probes,repeat);round(b,probes,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,probes,repeat);y+=round(b,probes,repeat)}else{y+=round(b,probes,repeat);x+=round(a,probes,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val before=med(x.map{it.first});val after=med(y.map{it.first})
    println("$label ${probes.size*repeat} calls/round, nine alternating rounds ns/scan ${before.roundToLong()}/${after.roundToLong()} (x${"%.2f".format(Locale.ROOT,before/after)}), allocated bytes/scan ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val random=java.util.Random(63111L);var count=0
    fun inspect(p:Probe){check(quietestPrevious(p.pcm,p.from,p.to)==quietest(p.pcm,p.from,p.to));count++}
    for(size in listOf(0,1,QUIET-1,QUIET,QUIET+1,QUIET+QUIET/4-1,QUIET+QUIET/4,QUIET+QUIET/4+1,64000,160000))for(mode in 0..5){
        val pcm=ShortArray(size){i->when(mode){0->0;1->Short.MIN_VALUE;2->Short.MAX_VALUE;3->(if(i%2==0)Short.MIN_VALUE else Short.MAX_VALUE);4->(if(i in size/3 until size/2)0 else 32767).toShort();else->random.nextInt().toShort()}}
        for(from in listOf(0,size/2,size))for(to in listOf(from,maxOf(from,size-1),size))inspect(Probe(pcm,from,to))
    }
    repeat(1500){val size=random.nextInt(48000);val pcm=ShortArray(size){random.nextInt().toShort()};val from=random.nextInt(size+1);val to=from+random.nextInt(size-from+1);inspect(Probe(pcm,from,to))}
    check(quietest(ShortArray(64000),100,63000)==100+QUIET/2)
    println("$count exact actual dictation squared-energy cut windows incl offsets/no full window/partial step/silence/ties/signed extremes, no real audio")
    fun probes(size:Int)=List(24){i->Probe(ShortArray(size+17+i){j->if(j in size/3 until size/3+QUIET)j.toShort()else random.nextInt().toShort()},17+i,size+17+i)}
    measure("10s dictation cut scan",probes(160000))
    measure("4s dictation cut scan",probes(64000))
    println("sink=$sink")
}
