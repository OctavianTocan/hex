package ly.anoma.hex.keyboard

import com.sun.management.ThreadMXBean
import org.json.JSONObject
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun synthetic(n:Int,seed:Long):List<JSONObject>{
    val random=java.util.Random(seed)
    val reasons=CorrectionTrace.Reason.entries.map{it.name}+listOf("old_imported_reason","",null)
    val languages=listOf("en","es","fr","",null)
    val slips=Slip.entries.map{it.name}+listOf("unknown","",null)
    val sources=listOf("Built-in","Personal","Vocabulary pack","",null)
    val settings=listOf("packs=0","typing packs=106 autocorrect=true","packs=8", "outpacks=44", "packs=0002", "",null)
    return List(n){
        JSONObject().apply{
            fun field(k:String,values:List<String?>){val value=values[random.nextInt(values.size)];if(value!=null)put(k,value)}
            field("reason",reasons);field("language",languages);field("slip",slips);field("source",sources);field("settings",settings)
            if(random.nextInt(5)!=0)put("episode",if(random.nextBoolean())"ep-${random.nextInt((n/5).coerceAtLeast(1))}" else "")
            if(random.nextInt(5)!=0){val time=86_400_000L*(20_000+random.nextInt(15)) + random.nextInt(20_000);put("time",if(random.nextInt(10)==0)-time else time)}
        }
    }
}
private fun round(f:(List<JSONObject>)->String,data:List<JSONObject>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){sink+=f(data).length}
    val time=System.nanoTime()-start;val end=allocated()
    return time/repeat.toDouble() to if(initial>=0&&end>=initial)(end-initial)/repeat.toDouble() else -1.0
}
private fun measure(label:String,data:List<JSONObject>,repeat:Int){
    val a=CorrectionTracePrevious::report;val b=CorrectionTrace::report;check(a(data)==b(data))
    repeat(3){round(a,data,repeat);round(b,data,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,data,repeat);y+=round(b,data,repeat)}else{y+=round(b,data,repeat);x+=round(a,data,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val before=med(x.map{it.first});val after=med(y.map{it.first})
    println("$label ${data.size} rows, $repeat calls/round, nine alternating rounds ns/report ${before.roundToLong()}/${after.roundToLong()} (x${"%.2f".format(Locale.ROOT,before/after)}), allocated bytes/report ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val a=CorrectionTracePrevious::report;val b=CorrectionTrace::report
    var compared=0;var rows=0
    for(seed in 0L..49L)for(n in listOf(0,1,2,7,30,128,500)){
        val data=synthetic(n,seed);check(a(data)==b(data));rows+=data.size;compared++
        val reverse=data.reversed();check(a(reverse)==b(reverse));rows+=reverse.size;compared++
    }
    fun row(reason:CorrectionTrace.Reason,id:String)=JSONObject().put("reason",reason.name).put("episode",id)
    val linked=listOf(row(CorrectionTrace.Reason.CORRECTION_UNDONE,"late"),row(CorrectionTrace.Reason.CORRECTION_ON_SPACE,"late"),row(CorrectionTrace.Reason.CORRECTION_ON_MARK,"late"),row(CorrectionTrace.Reason.DECODER_OPPORTUNITY,""),row(CorrectionTrace.Reason.PICK_ACCEPTED,"pick"),row(CorrectionTrace.Reason.FIXED_BY_HAND,"pick"),row(CorrectionTrace.Reason.PICK_OPPORTUNITY,"pick"),row(CorrectionTrace.Reason.CORRECTION_UNDONE,"foreign"))
    val report=b(linked);check(a(linked)==report&&"confirmed replacements: 1" in report&&"linked immediate undos: 1" in report&&"attempted: 1 · accepted: 1 · linked spelling fixes: 1" in report)
    println("$compared exact full report comparisons across $rows deterministic synthetic rows, reverse order, missing/unknown fields and repeated/out-of-order episode links")
    measure("Small synthetic report",synthetic(300,112L),40)
    measure("Large synthetic report",synthetic(10000,345L),8)
    println("sink=$sink")
}
