package ly.anoma.hex.speech

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private var sink=0.0
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun round(f:(ShortArray)->Double,cases:List<ShortArray>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val calls=(cases.size*repeat).toDouble()
    return time/calls to if(initial>=0&&end>=initial)(end-initial)/calls else -1.0
}
private fun compare(label:String,cases:List<ShortArray>){
    val old=VoiceTrackPrevious(false);val next=VoiceTrack(false)
    val a:(ShortArray)->Double={old.observe(it,0,it.size)};val b:(ShortArray)->Double={next.observe(it,0,it.size)}
    for(p in cases)check(a(p).toBits()==b(p).toBits()&&old.voiced==next.voiced&&old.edges.first==next.edges.first&&old.edges.last==next.edges.last)
    val repeat=(20000/cases.size).coerceIn(1,100)
    repeat(3){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size*repeat} calls/round, nine alternating rounds ns/frame ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/frame ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val random=java.util.Random(98213L);val cases=ArrayList<ShortArray>()
    for(n in listOf(1,159,160,639,640,641,8192,1_000_000,1_000_001))for(mode in 0..5){
        cases+=ShortArray(n){i->when(mode){0->0;1->Short.MIN_VALUE;2->Short.MAX_VALUE;3->(if(i%2==0)Short.MIN_VALUE else Short.MAX_VALUE);4->(if(i%97<40)80 else -80).toShort();else->random.nextInt().toShort()}}
    }
    repeat(2000){val n=160+random.nextInt(481);cases+=ShortArray(n){i->when(it%4){0->(random.nextInt(90)-45).toShort();1->((i%97)*5-240).toShort();else->random.nextInt().toShort()}}}
    var count=0
    for(quiet in listOf(false,true)){
        val old=VoiceTrackPrevious(quiet);val next=VoiceTrack(quiet)
        for(p in cases){val x=old.observe(p,0,p.size);val y=next.observe(p,0,p.size);check(x.toBits()==y.toBits()&&old.voiced==next.voiced&&old.edges.first==next.edges.first&&old.edges.last==next.edges.last);count++}
    }
    println("$count exact actual RMS bits, tone decision/voiced and stretch boundaries incl full scale signed samples, artificial frames, 1,000,001-sample fallback")
    val regular=List(250){ShortArray(640){random.nextInt().toShort()}}
    val quiet=List(250){ShortArray(640){(random.nextInt(80)-40).toShort()}}
    compare("Regular voiced-level artificial frame",regular)
    compare("Below-gate artificial frame",quiet)
    println("sink=$sink")
}
