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



private data class Probe(val records:List<WordReplacement>,val previous:List<WordReplacementPrevious>)
private fun probe(records:List<WordReplacement>)=Probe(records,records.map{WordReplacementPrevious(it.heard,it.write)})
private fun oldFields(r:List<WordReplacementPrevious>)=r.map{it.heard to it.write}
private fun newFields(r:List<WordReplacement>)=r.map{it.heard to it.write}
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/validation ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/validation ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170142)
    val terms=listOf("one","One","ONE","two","Two","too","three","tres","uno","dos","alpha","ALPHA","beta","cafe\u0301","café","don't","don’t","ñandú","İ","ß","Σ","ς","σ","\uD800a","\uDC00","-","","  ","a b c d e f g h i","a→b","C++","c#","next.js","word\u200B","word\u001F")
    val writes=listOf("One","two","TWO","new word","", "  ", "\n\t","x\r\nY","\u200B","\u001F","ñandú","a".repeat(1001))
    var checks=0;var recordsCount=0L;var problems=0
    fun inspect(p:Probe){
        val old=WordReplacementsPrevious.valid(p.previous)
        val current=WordReplacements.valid(p.records)
        check(oldFields(old)==newFields(current))
        val encoded=WordReplacements.encode(p.records)
        check(WordReplacementsPrevious.encode(p.previous)==encoded)
        check(oldFields(WordReplacementsPrevious.decode(encoded))==newFields(WordReplacements.decode(encoded)))
        checks++;recordsCount+=current.size
        for(i in p.records.indices.take(4)){
            val entry=p.records[i];val previous=p.previous[i]
            val x=WordReplacements.cleaned(entry.heard,entry.write)
            val y=WordReplacementsPrevious.cleaned(previous.heard,previous.write)
            val replacements=listOf(-1,i,p.records.size)
            for(ix in replacements){
                check(WordReplacements.problem(x,p.records,ix)?.name==WordReplacementsPrevious.problem(y,p.previous,ix)?.name)
                problems++
            }
        }
    }
    repeat(2200){i->inspect(probe(List(i%34){j->WordReplacement(terms[rng.nextInt(terms.size)],writes[rng.nextInt(writes.size)])}))}
    for(term in terms)inspect(probe(listOf(WordReplacement(term,""),WordReplacement(term,"First valid"),WordReplacement(term.uppercase(),"Later valid"),WordReplacement(term.lowercase(),"Later2"))))
    repeat(6){i->
        inspect(probe(List(1000+i*10){j->WordReplacement("word$j","Meant$j")}+listOf(WordReplacement("word0","later"),WordReplacement("overflow","No"))))
        inspect(probe(List(1000+i*10){j->WordReplacement("word${j%700}",if(j%13==0)"" else "Meant$j")}+listOf(WordReplacement("word0","later"),WordReplacement("new","Yes"))))
    }
    println("$checks exact old/new validated/encoded/decoded sets ($recordsCount retained entries) and $problems exact individual diagnostic decisions, including cap, first valid wins, Unicode normalization and invalid records")
    val a:(Probe)->Int={WordReplacementsPrevious.valid(it.previous).sumOf{r->r.heard.length+r.write.length}}
    val b:(Probe)->Int={WordReplacements.valid(it.records).sumOf{r->r.heard.length+r.write.length}}
    for(n in listOf(10,100,1000))for(mixed in listOf(false,true)){
        val cases=List(if(n>=1000)6 else if(n>=100)20 else 50){i->
            probe(List(n){j->WordReplacement(if(mixed)"Word${(j+i)%((n+1)/2)}" else "word${j+i}",if(mixed&&j%11==0)"" else "Replacement$j")})
        }
        measure("$n records validate mixed=$mixed",a,b,cases,when(n){10->1000;100->60;else->6})
    }
    println("sink=$sink")
}
