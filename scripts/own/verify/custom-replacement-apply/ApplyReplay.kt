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




private data class Probe(val records:List<WordReplacement>,val previous:List<WordReplacementPrevious>,val text:String)
private fun probe(records:List<WordReplacement>,text:String)=Probe(records,records.map{WordReplacementPrevious(it.heard,it.write)},text)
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/apply ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/apply ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170143)
    val terms=listOf("one","One","ONE","two","Two","too","three","tres","uno","dos","alpha","ALPHA","beta","cafe\u0301","café","don't","don’t","ñandú","İ","ß","Σ","ς","σ","\uD800a","\uDC00","-","","  ","a b c d e f g h i","a→b","C","C++","c#","next.js","Dr.","Dr","Word.","Word","Word..","x@y","a/b","$1","50%")
    val writes=listOf("One","two","TWO","new word","", "  ", "\n\t","x\r\nY","\u200B","ñandú","a")
    val gaps=listOf(" ","  ","\t"," \t ","","\n","\r\n","-","_","/",". ",".",", ","😀","\u00A0","\u0301","(",")","\"","“","”")
    var checks=0;var units=0L
    fun inspect(p:Probe){
        val old=WordReplacementsPrevious.apply(p.previous,p.text)
        val current=WordReplacements.apply(p.records,p.text)
        check(old==current);checks++;units+=current.length
    }
    val fixtures=listOf(
        listOf(WordReplacement("C","Letter"),WordReplacement("C++","C plus plus"),WordReplacement("C#","C sharp")),
        listOf(WordReplacement("Dr.","Doctor dotted"),WordReplacement("Dr","Doctor"),WordReplacement("Dr Smith","doctor smith")),
        listOf(WordReplacement("one","First"),WordReplacement("one two","pair"),WordReplacement("one two three","triple")),
        listOf(WordReplacement("cafe\u0301","coffee"),WordReplacement("don't","do not"),WordReplacement("ñandú","Ostrich")),
        listOf(WordReplacement("word.","Dotted"),WordReplacement("word","Plain"),WordReplacement("word.","Later")),
        listOf(WordReplacement("next.js","NextJS"),WordReplacement("e-mail","Email"),WordReplacement("x@y","Mail"))
    )
    for(r in fixtures)for(g in gaps)for(x in listOf("one|two|three","One|two|THREE|three","cafe\u0301|don’t|ñandú","C|C++|C#|C++.|C#.","Dr.|Dr|Dr Smith","Dr...|Dr. Smith|Dr Smith.","Word.|Word|word...|Word. more","next.js|e-mail|x@y",""))inspect(probe(r,x.replace("|",g)))
    repeat(16000){i->
        val r=List(i%18){j->WordReplacement(terms[rng.nextInt(terms.size)]+" "+if(j%3==0)terms[rng.nextInt(terms.size)]else "",writes[rng.nextInt(writes.size)])}
        val text=buildString{repeat(i%75){j->if(j>0)append(gaps[rng.nextInt(gaps.size)]);append(terms[rng.nextInt(terms.size)])}}
        inspect(probe(r,text))
    }
    println("$checks exact old/new custom replacement outputs ($units output code units); symbols, dotted precedence, longest window, case, Unicode/marks/malformed, punctuation and whitespace")
    val a:(Probe)->Int={WordReplacementsPrevious.apply(it.previous,it.text).hashCode()}
    val b:(Probe)->Int={WordReplacements.apply(it.records,it.text).hashCode()}
    for(n in listOf(10,40,100,400))for(hit in listOf(false,true)){
        val cases=List(if(n>=400)40 else 100){i->
            val r=ArrayList<WordReplacement>()
            for(j in 0 until 12){r+=WordReplacement("other$j","Alternative");r+=WordReplacement("one two absent$j","Replacement")}
            if(hit){r+=WordReplacement("one two","pair");r+=WordReplacement("three","Third");r+=WordReplacement("Dr.","Doctor dotted");r+=WordReplacement("C++","C plus plus")}
            val text=List(n+i%3){j->listOf("one","two","three","Dr.","café","C++","ñandú","DON’T","WORD","alpha")[j%10]}.joinToString(if(i%4==0)"\t" else " ")
            probe(r,text)
        }
        measure("$n words, hit=$hit",a,b,cases,when(n){10->3000;40->2000;100->1000;else->400})
    }
    println("sink=$sink")
}
