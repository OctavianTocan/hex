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





private val totals=listOf("key","active_ms","committed_letter","word_ended","dictation","correction_opportunity","correction_applied","correction_undo","correction_manual","correction_candidate","correction_kept","pick_accepted","pack_accepted","dictation_audio_ms","cue_compared","cue_matched","missing")
private val ranks=listOf("correction_applied_source","language_key","correction_opportunity_setup","correction_applied_setup","correction_undo_setup","dictation_model","dictation_decoded","dictation_model_decode_ms","dictation_language","learning_signal","model_signal","word","changed_spelling","missing")
private val kinds=totals.dropLast(1)+ranks.dropLast(1)
private data class Probe(val oldRows:List<TypingStatsPrevious.Tally>,val rows:List<TypingStatsCurrent.Tally>,val previous:TypingStatsPrevious.Snapshot,val current:TypingStatsCurrent.Snapshot)
private fun probe(rows:List<TypingStatsCurrent.Tally>):Probe{
    val previous=rows.map{TypingStatsPrevious.Tally(it.day,it.kind,it.name,it.count)}
    return Probe(previous,rows,TypingStatsPrevious.Snapshot(100,464,previous),TypingStatsCurrent.Snapshot(100,464,rows))
}
private fun oldTotal(s:TypingStatsPrevious.Snapshot)=totals.fold(0L){n,k->n+s.total(k)}.hashCode()
private fun newTotal(s:TypingStatsCurrent.Snapshot)=totals.fold(0L){n,k->n+s.total(k)}.hashCode()
private fun <T> round(f:(T)->Int,cases:List<T>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun <T> measure(label:String,a:(T)->Int,b:(T)->Int,cases:List<T>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/recap ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/recap ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170152)
    var checks=0;var queries=0L
    fun inspect(p:Probe){
        for(k in totals+ranks){check(p.previous.total(k)==p.current.total(k));queries++}
        for(k in ranks){check(p.previous.ranks(k).map{it.key to it.value}==p.current.ranks(k).map{it.key to it.value});queries++}
        val a=p.previous.export();val b=p.current.export();check(a==b)
        check(!b.contains("PRIVATE_SYNTHETIC_"))
        checks++
    }
    repeat(2200){i->
        val r=List(i%76){j->val kind=kinds[rng.nextInt(kinds.size)];val name=if(kind=="word"||kind=="changed_spelling")"PRIVATE_SYNTHETIC_${j%6}"else"category${j%7}";TypingStatsCurrent.Tally(100+(j%365).toLong(),kind,name,when(j%9){0->Long.MAX_VALUE;1->Long.MIN_VALUE;2->-1;else->(j%5).toLong()})}
        inspect(probe(r))
    }
    inspect(probe(emptyList()))
    val p=probe(listOf(TypingStatsCurrent.Tally(100,"word","PRIVATE_SYNTHETIC_A",2),TypingStatsCurrent.Tally(100,"changed_spelling","PRIVATE_SYNTHETIC_B",2),TypingStatsCurrent.Tally(100,"key","fixed",10)))
    inspect(p)
    println("$checks exact old/new recap/export sets, $queries exact numeric total and stable ranked queries, malformed/overflow/ties and explicit word export exclusion")
    for(n in listOf(100,5000,30000)){
        val cases=List(if(n>=30000)6 else if(n>=5000)12 else 50){i->
            val r=List(n){j->val kind=kinds[j%kinds.size];val name=if(kind=="word"||kind=="changed_spelling")"PRIVATE_SYNTHETIC_${j%40}"else"category${j%8}";TypingStatsCurrent.Tally(100+(j%365).toLong(),kind,name,(j+i+1).toLong())}
            probe(r)
        }
        val target=when(n){100->1000;5000->60;else->6}
        measure("$n rows cold totals",{oldTotal(TypingStatsPrevious.Snapshot(100,464,it.oldRows))},{newTotal(TypingStatsCurrent.Snapshot(100,464,it.rows))},cases,target)
        measure("$n rows warm totals",{oldTotal(it.previous)},{newTotal(it.current)},cases,target)
    }
    println("sink=$sink")
}
