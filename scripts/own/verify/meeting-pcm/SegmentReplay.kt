package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import ly.anoma.hex.speech.speechSpan
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private data class Probe(val pcm:ShortArray,val from:Int,val to:Int)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private var sink=0L
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun old(p:Probe)=p.pcm.copyOfRange(p.from,p.to).let{if(it.size<MeetingRules.RATE)it.copyOf(MeetingRules.RATE)else it}
private fun next(p:Probe)=MeetingRules.speechSamples(p.pcm,p.from,p.to)
private fun round(f:(Probe)->ShortArray,probes:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in probes){val x=f(p);sink+=x.size+(x.firstOrNull()?.toLong()?:0)}}
    val time=System.nanoTime()-start;val end=allocated();val calls=(repeat*probes.size).toDouble()
    return time/calls to if(initial>=0&&end>=initial)(end-initial)/calls else -1.0
}
private fun measure(label:String,probes:List<Probe>,repeat:Int){
    repeat(3){round(::old,probes,repeat);round(::next,probes,repeat)}
    val a=ArrayList<Pair<Double,Double>>();val b=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){a+=round(::old,probes,repeat);b+=round(::next,probes,repeat)}else{b+=round(::next,probes,repeat);a+=round(::old,probes,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val x=med(a.map{it.first});val y=med(b.map{it.first})
    println("$label ${probes.size} slices, ${probes.size*repeat} calls/round, nine alternating rounds ns/slice ${x.roundToLong()}/${y.roundToLong()} (x${"%.2f".format(Locale.ROOT,x/y)}), allocated bytes/slice ${med(a.map{it.second}).roundToLong()}/${med(b.map{it.second}).roundToLong()}")
    println("  old_ns="+a.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+b.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val random=java.util.Random(98922L);var count=0
    fun inspect(p:Probe){val a=old(p);val b=next(p);check(a.contentEquals(b));check(b.size==maxOf(p.to-p.from,MeetingRules.RATE))
        check((p.to-p.from until b.size).all{b[it]==0.toShort()});check((b===p.pcm)==(p.from==0&&p.to==p.pcm.size&&p.pcm.size>=MeetingRules.RATE));count++}
    for(size in listOf(0,1,160,15999,16000,16001,480000)){
        val pcm=ShortArray(size){random.nextInt().toShort()}
        for(from in listOf(0,size/2,size))for(to in listOf(from,maxOf(from,size-1),size))inspect(Probe(pcm,from,to))
        for(first in listOf(-1,0,size/2))for(last in listOf(maxOf(0,first),size)){
            val span=speechSpan(first,last,size);inspect(Probe(pcm,span.first,span.last+1))
        }
    }
    repeat(1000){val size=random.nextInt(48000);val pcm=ShortArray(size){random.nextInt().toShort()};val from=random.nextInt(size+1);val to=from+random.nextInt(size-from+1);inspect(Probe(pcm,from,to))}
    println("$count exact valid range/padding/actual speechSpan probes, reuse only complete locally-owned segment; no real audio")
    val long=List(16){ShortArray(MeetingRules.PIECE){random.nextInt().toShort()}}
    measure("Full 30s selected segment",long.map{Probe(it,0,it.size)},6)
    measure("Trimmed 10s of 30s",long.map{Probe(it,3200,3200+160000)},6)
    val short=List(24){ShortArray(16000){random.nextInt().toShort()}}
    measure("Short padded speech",short.mapIndexed{i,p->Probe(p,i,8000+i)},20)
    println("sink=$sink")
}
