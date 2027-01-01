package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun round(f:(ShortArray)->Int,inputs:List<ShortArray>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(pcm in inputs)sink+=f(pcm)}
    val elapsed=System.nanoTime()-start;val end=allocated();val n=(repeat*inputs.size).toDouble()
    return elapsed/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,inputs:List<ShortArray>){
    val a=::quietestPrevious;val b=MeetingRules::quietest;check(inputs.all{a(it)==b(it)})
    val repeat=(200/inputs.size).coerceIn(1,20)
    repeat(3){round(a,inputs,repeat);round(b,inputs,repeat)}
    val old=ArrayList<Pair<Double,Double>>();val next=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){old+=round(a,inputs,repeat);next+=round(b,inputs,repeat)}else{next+=round(b,inputs,repeat);old+=round(a,inputs,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val x=med(old.map{it.first});val y=med(next.map{it.first})
    println("$label ${inputs.size} PCM arrays, ${inputs.size*repeat} calls/round, nine alternating rounds ns/scan ${x.roundToLong()}/${y.roundToLong()} (x${"%.2f".format(Locale.ROOT,x/y)}), allocated bytes/scan ${med(old.map{it.second}).roundToLong()}/${med(next.map{it.second}).roundToLong()}")
    println("  old_ns="+old.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+next.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val random=java.util.Random(99931L);val wide=MeetingRules.RATE/5;val step=MeetingRules.RATE/50
    var count=0
    for(size in listOf(0,1,wide-1,wide,wide+1,wide+step-1,wide+step,wide+step+1,48000,64000,160000)){
        for(pattern in 0..5){val pcm=ShortArray(size){i->when(pattern){0->0;1->Short.MIN_VALUE;2->Short.MAX_VALUE;3->(if(i%2==0)Short.MIN_VALUE else Short.MAX_VALUE);4->(if(i in size/3 until size/2)0 else 32767).toShort();else->random.nextInt().toShort()}}
            check(quietestPrevious(pcm)==MeetingRules.quietest(pcm));count++}
    }
    repeat(1500){val size=random.nextInt(24000);val pcm=ShortArray(size){random.nextInt().toShort()};check(quietestPrevious(pcm)==MeetingRules.quietest(pcm));count++}
    check(MeetingRules.quietest(ShortArray(160000))==wide/2)
    println("$count exact quietest-window synthetic PCM arrays incl short, exact/partial step, silence/ties, min/max signed samples, random; no real recording or playback")
    fun fixture(size:Int)=List(24){i->ShortArray(size){j->if(j in size/3 until size/3+wide) (j+i).toShort() else random.nextInt().toShort()}}
    measure("10s last-third cut scan",fixture(MeetingRules.RATE*10))
    measure("4s live last-third cut scan",fixture(MeetingRules.RATE*4))
    println("sink=$sink")
}
