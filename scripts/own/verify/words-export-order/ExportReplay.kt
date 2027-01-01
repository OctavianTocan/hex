package ly.anoma.hex.words

import ly.anoma.hex.speech.WordReplacement

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L





private data class Probe(val version:String,val terms:List<String>,val replacements:List<WordReplacement>,val learned:List<LearnedFix>,val previous:List<LearnedFixPrevious>,val include:Boolean)
private fun probe(version:String,terms:List<String>,r:List<WordReplacement>,learned:List<LearnedFix>,include:Boolean)=Probe(version,terms,r,learned,learned.map{LearnedFixPrevious(it.heard,it.meant,it.inUse)},include)
private fun old(p:Probe)=WordsWriterPrevious.phone(p.version,p.terms,p.replacements,p.previous,p.include)
private fun current(p:Probe)=WordsWriter.phone(p.version,p.terms,p.replacements,p.learned,p.include)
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/export ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/export ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var bytes=0L;var skips=0L
    fun inspect(p:Probe){
        val a=old(p);val b=current(p)
        check(a.bytes.contentEquals(b.bytes))
        check(a.terms==b.terms&&a.replacements==b.replacements&&a.notExported==b.notExported)
        check(WordsReader.read(a.bytes)==WordsReader.read(b.bytes))
        checks++;bytes+=b.bytes.size;skips+=b.notExported.size
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar()
        inspect(probe("1.$ch",listOf("term${ch}a"),listOf(WordReplacement("heard${ch}b","Meant${ch}")),listOf(LearnedFix("Learned","Word${ch}",true)),true))
    }
    val rng=Random(170148)
    val terms=listOf("one","One","ONE","two","Two","too","three","tres","uno","dos","alpha","ALPHA","beta","cafe\u0301","café","don't","don’t","ñandú","İ","ß","Σ","ς","σ","\uD800a","\uDC00","-","","  ","a b c","a→b","C++","c#","next.js","word\u200B","word\u001F")
    val writes=listOf("One","two","TWO","new word","", "  ", "\n\t","x\r\nY","\u200B","\u001F","ñandú","\"quoted\"","a\\b","word\nmore")
    repeat(2200){i->
        val r=List(i%25){WordReplacement(terms[rng.nextInt(terms.size)],writes[rng.nextInt(writes.size)])}
        val l=List(i%17){j->LearnedFix(terms[rng.nextInt(terms.size)],writes[rng.nextInt(writes.size)],j%2==0)}
        inspect(probe(terms[i%terms.size],List(i%12){terms[rng.nextInt(terms.size)]},r,l,i%2==0))
    }
    repeat(6){i->inspect(probe("version$i",List(510){"term$it"},List(1000+i*5){WordReplacement("word$it","Meant$it")},List(20){LearnedFix("new$it","New$it",true)},true))}
    println("$checks byte-exact words exports ($bytes bytes,$skips omitted entries), exact count/reason and reader outcomes; Unicode, malformed, escaping, caps, duplicate/learned/include flags")
    val a:(Probe)->Int={old(it).bytes.size}
    val b:(Probe)->Int={current(it).bytes.size}
    for(n in listOf(10,100,1000))for(escaped in listOf(false,true)){
        val cases=List(if(n>=1000)12 else 50){i->
            probe("1.$i",List(minOf(n,100)){"term$it"},List(n){j->WordReplacement("word$j","Meant$j"+if(escaped)"\n\t\"\\more"else"")},List(minOf(n/2,50)){j->LearnedFix("extra$j","Extra$j",j%2==0)},true)
        }
        measure("$n records export escaped=$escaped",a,b,cases,when(n){10->1000;100->200;else->36})
    }
    println("sink=$sink")
}
