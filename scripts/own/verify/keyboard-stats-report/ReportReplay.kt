package ly.anoma.hex.own

import org.json.JSONObject
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L





private fun <T> round(f:(T)->Int,cases:List<T>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun <T> measure(label:String,a:(T)->Int,b:(T)->Int,cases:List<T>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(20){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/report ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/report ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}

private val tasks=listOf("Next key cue","Typing habits","Typing dictionary","Typing learning eligibility","typing-learning","Correction","word completion","dictation","unknown","Setup 1 · next")
private val results=listOf("hit","miss","candidate","superseded","", "decoded")
private val hintFields=listOf("compared","matched","candidates","drawn","drawWithin32ms","drawWithin100ms","drawOver100ms","requests","abstained","superseded")
private val learningFields=listOf("words","pairs","pending","fixes","providerEntries","packCandidates","javaHeapMiB")
private fun row(i:Int,mixed:Boolean):JSONObject{
    val r=JSONObject()
    if(!mixed||i%11!=0)r.put("task",tasks[i%tasks.size])
    if(!mixed||i%17!=0)r.put("model","model${i%7}")
    if(i%3!=0)r.put("settings","setup${i%13} · fixed")
    if(i%5!=0)r.put("result",results[i%results.size])
    if(i%4!=0)r.put("ms",if(mixed&&i%19==0)"bad" else if(mixed&&i%23==0)Long.MAX_VALUE else (i%37).toLong())
    if(i%10==0)for((j,k)in hintFields.withIndex())if(i%13!=0||j%2==0)r.put(k,if(mixed&&j%3==0)Long.MIN_VALUE else ((i+j)%11).toLong())
    if(i%2==0)r.put("language",listOf("en","es","", "en:es")[i%4])
    if(i%6!=0)for((j,k)in learningFields.withIndex())if((i+j)%3!=0)r.put(k,(i+j).toLong())
    return r
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var units=0L
    fun inspect(rows:List<JSONObject>){
        val a=KeyboardStatsPrevious.report(rows);val b=KeyboardStatsCurrent.report(rows);check(a==b);checks++;units+=a.length
    }
    val rng=Random(170155)
    inspect(emptyList());inspect(listOf(JSONObject()))
    repeat(2200){i->
        val r=List(i%83){row(rng.nextInt(0,2000),true)}
        inspect(r)
    }
    inspect(listOf(JSONObject().put("settings","a").put("task","Typing habits").put("language","en").put("words",9),
        JSONObject().put("task","Typing habits").put("language","en"),JSONObject().put("task","Next key cue").put("drawn",0)))
    inspect(listOf(JSONObject().put("task","Next key cue").put("compared",Long.MAX_VALUE).put("matched",Long.MIN_VALUE),JSONObject().put("task","Next key cue").put("compared",1).put("drawn",1)))
    println("$checks exact old/new full report strings ($units output code units); setup order, groups, median/p95, hint sums, latest-learning suppressed rows, malformed types and overflow")
    val a:(List<JSONObject>)->Int={KeyboardStatsPrevious.report(it).hashCode()}
    val b:(List<JSONObject>)->Int={KeyboardStatsCurrent.report(it).hashCode()}
    for(n in listOf(100,5000,10000)){
        val cases=List(if(n>=10000)4 else if(n>=5000)6 else 40){i->List(n){j->row(i+j,false)}}
        measure("$n records performance report",a,b,cases,when(n){100->400;5000->36;else->40})
    }
    println("sink=$sink")
}
