package ly.anoma.hex.speech

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.lang.reflect.Method
import java.util.Locale
import kotlin.math.roundToLong

private data class Probe(val samples:ShortArray,val at:Int,val n:Int)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private var sink=0L
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun method(obj:Any):Method=obj.javaClass.getDeclaredMethod("period",ShortArray::class.java,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType).apply{isAccessible=true}
private fun invoke(obj:Any,m:Method,p:Probe)=m.invoke(obj,p.samples,p.at,p.n) as Int
private fun round(obj:Any,m:Method,probes:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in probes)sink+=invoke(obj,m,p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*probes.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val old=VoiceTrackPrevious(true);val next=VoiceTrack(true);val a=method(old);val b=method(next)
    val scratch=next.javaClass.getDeclaredField("pitchBuffer").apply{isAccessible=true}
    val rng=java.util.Random(721939L);val probes=ArrayList<Probe>()
    for(n in listOf(640,641,799,800,1024,1600))for(mode in 0..5){
        val at=3;val samples=ShortArray(at+n+7){i->when(mode){0->0;1->Short.MIN_VALUE;2->Short.MAX_VALUE;3->(if(i%2==0)32767 else -32768).toShort();4->((i%97)*5-240).toShort();else->rng.nextInt().toShort()}};probes+=Probe(samples,at,n)
    }
    repeat(1000){val n=640+rng.nextInt(385);val at=rng.nextInt(9);val samples=ShortArray(at+n+3){i->if(it%3==0)(rng.nextInt(80)-40).toShort()else((i%(60+it%70))*3-200+rng.nextInt(20)).toShort()};probes+=Probe(samples,at,n)}
    for(p in probes){check(invoke(old,a,p)==invoke(next,b,p));check((scratch.get(next) as DoubleArray).all{it==0.0})}
    var observed=0
    for(quiet in listOf(false,true))repeat(40){scenario->
        val former=VoiceTrackPrevious(quiet);val current=VoiceTrack(quiet)
        val pcm=ShortArray(640*200){i->val frame=i/640;val amplitude=if(scenario%3==0)18+frame%40 else if(scenario%3==1)150 else 350;((i%(40+frame%110))*amplitude/70-amplitude/2+rng.nextInt(11)-5).toShort()}
        for(at in pcm.indices step 640){val x=former.observe(pcm,at,640);val y=current.observe(pcm,at,640)
            check(x.toBits()==y.toBits()&&former.voiced==current.voiced&&former.edges.first==current.edges.first&&former.edges.last==current.edges.last)
            check((scratch.get(current) as DoubleArray).all{it==0.0});observed++}
    }
    println("${probes.size} actual private pitch-period comparisons, scratch zero after every call, $observed exact observed RMS-bit/voiced/stretch boundary comparisons on artificial samples")
    val sample=probes.filter{it.n in 640..700}.take(240);val repeat=(12000/sample.size).coerceIn(1,100)
    repeat(3){round(old,a,sample,repeat);round(next,b,sample,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(old,a,sample,repeat);y+=round(next,b,sample,repeat)}else{y+=round(next,b,sample,repeat);x+=round(old,a,sample,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("Actual synthetic period, ${sample.size*repeat} calls/round, nine alternating rounds ns/frame ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/frame ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
    println("sink=$sink")
}
