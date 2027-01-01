package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private data class Probe(val language:String?,val interval:Long,val letter:Boolean)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private class Fixture(private val actor:Any,private val token:Any,private val stale:Any){
    private val type=actor.javaClass
    private val pending=type.getDeclaredField("pending").apply{isAccessible=true}
    private val consent=type.getDeclaredField("consent").apply{isAccessible=true}
    private val scheduled=type.getDeclaredField("scheduled").apply{isAccessible=true}
    private val words=type.getDeclaredField("words").apply{isAccessible=true}
    private val cellType=type.declaredClasses.single{it.simpleName=="Cell"}
    private val cell=cellType.getDeclaredConstructor(Long::class.javaPrimitiveType,String::class.java,String::class.java).apply{isAccessible=true}
    private val kind=cellType.getDeclaredField("kind").apply{isAccessible=true}
    private val name=cellType.getDeclaredField("name").apply{isAccessible=true}
    private val day=cellType.getDeclaredField("day").apply{isAccessible=true}
    fun reset(){
        // Synthetic fixture only: never attach Context or open any database.
        // Hold the worker's scheduled sentinel, as in a pending 12s batch.
        // The actual production tally runs; no worker I/O can be initiated.
        synchronized(actor){pending.set(null,HashMap<Any,Long>());consent.set(null,token);scheduled.setBoolean(null,true);words.setBoolean(null,false)}
    }
    fun retired(){consent.set(null,stale)}
    fun disable(){consent.set(null,null)}
    @Suppress("UNCHECKED_CAST") private fun rows()=pending.get(null) as MutableMap<Any,Long>
    fun values()=rows().entries.associate{(k,v)->Triple(day.getLong(k),kind.get(k) as String,name.get(k) as String) to v}
    fun fillSyntheticWords(){
        val d=java.time.LocalDate.now().toEpochDay()
        for(i in 0 until 4096)rows()[cell.newInstance(d,"word","zzsynthetic$i")]=1L
    }
}
private fun run(f:(Probe)->Unit,probes:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in probes)f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*probes.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val oldToken=TypingStatsPrevious.Consent();val nextToken=TypingStats.Consent()
    val old=Fixture(TypingStatsPrevious,oldToken,TypingStatsPrevious.Consent());val next=Fixture(TypingStats,nextToken,TypingStats.Consent())
    val a:(Probe)->Unit={TypingStatsPrevious.key(oldToken,it.language,it.interval);if(it.letter)TypingStatsPrevious.letter(oldToken)}
    val b:(Probe)->Unit={TypingStats.key(nextToken,it.language,it.interval,it.letter)}
    val probes=listOf(null,"", "en","es","fr","@bad","   ","en-US").flatMap{lang->listOf(-1L,0L,1L,15L,100L,2000L,2001L,Long.MAX_VALUE).flatMap{duration->listOf(true,false).map{letter->Probe(lang,duration,letter)}}}
    old.reset();next.reset();for(p in probes){a(p);b(p)}
    val former=old.values();val after=next.values();check(former==after){"pending counter mismatch"}
    check(after.entries.sumOf{if(it.key.second=="key")it.value else 0}==probes.size.toLong())
    check(after.entries.sumOf{if(it.key.second=="committed_letter")it.value else 0}==probes.count{it.letter}.toLong())
    check(after.keys.none{it.second in listOf("word","changed_spelling")})
    old.retired();next.retired();for(p in probes){a(p);b(p)};check(old.values()==former&&next.values()==after)
    old.disable();next.disable();for(p in probes){a(p);b(p)};check(old.values()==former&&next.values()==after)
    old.reset();next.reset();old.fillSyntheticWords();next.fillSyntheticWords();for(p in probes){a(p);b(p)}
    val o=old.values();val n=next.values();check(o.size==4096&&n.size==4096)
    check(o.filterKeys{it.second!="word"}==n.filterKeys{it.second!="word"})
    println("${probes.size} synthetic key cases exact daily/hour/language/duration/letter tallies; retired and disabled tokens no change; 4096 bucket cap retains the same numerical counters")
    old.reset();next.reset()
    val repeat=(30000/probes.size).coerceIn(1,250)
    repeat(3){run(a,probes,repeat);run(b,probes,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=run(a,probes,repeat);y+=run(b,probes,repeat)}else{y+=run(b,probes,repeat);x+=run(a,probes,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("Actual synthetic key tally, ${probes.size*repeat} calls/round, nine alternating rounds ns/op ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/op ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
