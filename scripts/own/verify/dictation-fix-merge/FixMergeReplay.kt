package ly.anoma.hex.speech

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L

private data class Probe(val records:List<DictationFix>,val previous:List<DictationFixPrevious>,val edit:DictationEdit,val disabled:Set<String>,val at:Long)
private fun old(p:Probe)=DictationFixesPrevious.merge(p.previous,p.edit,p.at,p.disabled)
private fun current(p:Probe)=DictationFixes.merge(p.records,p.edit,p.at,p.disabled)
private fun oldFields(r:List<DictationFixPrevious>)=r.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}
private fun newFields(r:List<DictationFix>)=r.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/merge ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/merge ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170137)
    val words=listOf("one","won","One","ONE","two","Two","too","too long","three","tres","uno","dos","alpha","ALPHA","beta","cafe\u0301","café","don't","don’t","ñandú","İ","ß","\uD800a","\uDC00","-","","  ","a b c d","three four","x y z","sent. ending","a→b")
    var comparisons=0;var entries=0L
    fun probe(records:List<DictationFix>,pairs:List<DictationEditPair>,kept:List<List<String>>,disabled:Set<String>,at:Long)=Probe(records,records.map{DictationFixPrevious(it.heard,it.meant,it.count,it.contradictions,it.lastAt)},DictationEdit(DictationOutcome.Edited,pairs,20,5,kept),disabled,at)
    fun inspect(p:Probe){
        val a=old(p);val b=current(p);check(oldFields(a)==newFields(b));entries+=a.size;comparisons++
        val al=DictationFixesPrevious.learned(a);val bl=DictationFixes.learned(b);check(oldFields(al)==newFields(bl))
        check(DictationFixesPrevious.apply(al,words.joinToString(" "))==DictationFixes.apply(bl,words.joinToString(" ")))
        check(DictationFixesPrevious.encode(a)==DictationFixes.encode(b))
    }
    fun randomWord()=words[rng.nextInt(words.size)]
    fun randomRecord(i:Int)=DictationFix(randomWord(),randomWord(),1+i%4,i%3,i.toLong())
    repeat(2200){i->
        val r=List(i%25){randomRecord(it)}
        val pairs=List(i%9){DictationEditPair(randomWord(),randomWord(),randomWord())}
        val kept=List(i%5){List(i%13){DictationText.key(randomWord())}}
        inspect(probe(r,pairs,kept,r.filterIndexed{j,_->j%3==0&&i%2==0}.map{it.id}.toSet(),i.toLong()))
    }
    val records=listOf(DictationFix("won","One",2,0),DictationFix("won","one",4,1),DictationFix("two","too",2,0),DictationFix("a b","a b c",2,0))
    val scenarios=listOf(
        listOf(DictationEditPair("won","One","ONE"),DictationEditPair("won","ONE","One")),
        listOf(DictationEditPair("won","One","One more")),
        listOf(DictationEditPair("won","One","wonder")),
        listOf(DictationEditPair("One","One","won")),
        listOf(DictationEditPair("two","too","two")),
        listOf(DictationEditPair("a b","a b c","something")),
        listOf(DictationEditPair("new heard","new heard","New meant"),DictationEditPair("new heard","New meant","New meant")),
        emptyList()
    )
    for(pairs in scenarios)for(kept in listOf(emptyList(),listOf(listOf("won","two","a","b"))))for(disabled in listOf(emptySet(),setOf(records[0].id),records.map{it.id}.toSet()))inspect(probe(records,pairs,kept,disabled,42))
    repeat(30){i->
        val r=List(990+i){j->DictationFix("word$j","Word${(j+4)%1040}",1+j%4,j%3,j.toLong())}
        val pairs=List(12){j->DictationEditPair("new${i}_$j","new${i}_$j","New${i}${j}")}
        inspect(probe(r,pairs,listOf(listOf("word1","word2")),r.take(3).map{it.id}.toSet(),88))
    }
    println("$comparisons exact old/new merge, learned, applied and encoded comparison sets ($entries output records), incl duplicate/order/disabled, keep/reverse/extension, Unicode and bounded eviction")
    val a:(Probe)->Int={old(it).sumOf{r->r.count+r.contradictions}}
    val b:(Probe)->Int={current(it).sumOf{r->r.count+r.contradictions}}
    for(n in listOf(10,100,1000))for(pairCount in listOf(0,1,6)){
        val cases=List(if(n>=1000)12 else 50){i->
            val r=List(n){j->DictationFix("word$j","Word${(j+4)%1040}",1+j%4,j%3,j.toLong())}
            val p=List(pairCount){j->val ix=(j+i)%n;DictationEditPair("word$ix","Word${(ix+4)%1040}","Word${(ix+4)%1040} extra")}
            probe(r,p,listOf(listOf("word2","word3")),r.take(2).map{it.id}.toSet(),99)
        }
        measure("$n records,$pairCount pairs",a,b,cases,when(n){10->1000;100->200;else->24})
    }
    println("sink=$sink")
}
