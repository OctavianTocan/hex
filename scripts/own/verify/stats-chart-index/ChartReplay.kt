package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L






private data class Probe(val previous:TypingStatsPrevious.Snapshot,val current:TypingStatsCurrent.Snapshot)
private fun probe(from:Long,through:Long,rows:List<TypingStatsCurrent.Tally>)=Probe(TypingStatsPrevious.Snapshot(from,through,rows.map{TypingStatsPrevious.Tally(it.day,it.kind,it.name,it.count)}),TypingStatsCurrent.Snapshot(from,through,rows))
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/chart ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/chart ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170153)
    val names=listOf("0","1","2","23","24","01","+1","-1","١","٢","0 ","","fixed")
    val kinds=listOf("key","hour_key","active_ms","word","changed_spelling","other")
    var checks=0;var buckets=0L
    fun inspect(p:Probe){
        check(oldDays(p.previous)==p.current.activeDays())
        for(period in TypingStatsCurrent.Period.entries){
            val a=oldPoints(p.previous,TypingStatsPrevious.Period.valueOf(period.name))
            val b=p.current.activityPoints(period)
            check(a==b);checks++;buckets+=a.size
        }
    }
    repeat(2200){i->
        val from=when(i%11){0->Long.MAX_VALUE-4;1->Long.MIN_VALUE+4;2->-1000;else->100}
        val rows=List(i%76){j->TypingStatsCurrent.Tally(from+(j%400-20).toLong(),kinds[rng.nextInt(kinds.size)],names[rng.nextInt(names.size)],when(j%9){0->Long.MAX_VALUE;1->Long.MIN_VALUE;2->-1;else->(j%5).toLong()})}
        inspect(probe(from,from+364,rows))
    }
    inspect(probe(100,464,emptyList()))
    val edges=listOf(-1L,0L,1L,6L,7L,28L,29L,30L,31L,32L,364L,365L,371L,372L)
    inspect(probe(100,464,edges.map{TypingStatsCurrent.Tally(100+it,"key","fixed",it+1)}+names.map{TypingStatsCurrent.Tally(100,"hour_key",it,1)}))
    var hourCases=0
    for(c in 0..Char.MAX_VALUE.code)for(label in listOf(c.toChar().toString(),"1"+c.toChar(),"2"+c.toChar(),"0"+c.toChar(),c.toChar()+"1")){
        val p=probe(100,100,listOf(TypingStatsCurrent.Tally(100,"hour_key",label,3)))
        check(oldPoints(p.previous,TypingStatsPrevious.Period.Day)==p.current.activityPoints(TypingStatsCurrent.Period.Day));hourCases++
    }
    println("$hourCases exact Day-chart hour labels including every UTF16 unit in all canonical positions")
    println("$checks exact old/new chart bucket lists ($buckets bucket values) and ${checks/4} active-day counts, all periods, invalid hour names, boundary/overflow and negative/tie cases")
    for(n in listOf(100,5000,30000)){
        val cases=List(if(n>=30000)6 else if(n>=5000)12 else 50){i->
            val rows=List(n){j->val kind=kinds[j%kinds.size];val name=if(kind=="hour_key")(j%24).toString()else"fixed";TypingStatsCurrent.Tally(100+(j%365).toLong(),kind,name,(j+i+1).toLong())}
            probe(100,464,rows)
        }
        val target=when(n){100->1000;5000->60;else->6}
        for(period in listOf(TypingStatsCurrent.Period.Day)){
            val previous=TypingStatsPrevious.Period.valueOf(period.name)
            measure("$n rows ${period.name} chart",{oldPoints(it.previous,previous).sum().hashCode()},{it.current.activityPoints(period).sum().hashCode()},cases,target)
        }
        measure("$n rows cold active days",{oldDays(TypingStatsPrevious.Snapshot(it.previous.from,it.previous.through,it.previous.rows))},{TypingStatsCurrent.Snapshot(it.current.from,it.current.through,it.current.rows).activeDays()},cases,target)
        measure("$n rows warm active days",{oldDays(it.previous)},{it.current.activeDays()},cases,target)
    }
    println("sink=$sink")
}
