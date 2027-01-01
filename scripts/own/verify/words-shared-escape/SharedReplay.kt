package ly.anoma.hex.words

import ly.anoma.hex.speech.*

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
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/encode ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/encode ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}


private data class Probe(val records:List<WordReplacement>,val fixes:List<DictationFix>,val previous:List<DictationFixPrevious>,val undo:WordsUndo,val oldUndo:WordsUndoPrevious)
private fun probe(r:List<WordReplacement>,terms:List<String>,on:Boolean):Probe{
    val fix=r.mapIndexed{i,e->DictationFix(e.heard,e.write,1+i%4,i%3,i.toLong())}
    val lists=WordsLists(terms,r)
    return Probe(r,fix,fix.map{DictationFixPrevious(it.heard,it.meant,it.count,it.contradictions,it.lastAt)},WordsUndo(lists,on),WordsUndoPrevious(lists,on))
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var units=0L
    fun inspect(p:Probe,decode:Boolean){
        val a=WordReplacementsPrevious.encode(p.records);val b=WordReplacements.encode(p.records)
        val c=p.oldUndo.encode();val d=p.undo.encode()
        val e=DictationFixesPrevious.encode(p.previous);val f=DictationFixes.encode(p.fixes)
        check(a==b&&c==d&&e==f);checks++;units+=b.length+d.length+f.length
        if(decode){
            check(WordReplacementsPrevious.decode(a)==WordReplacements.decode(b))
            check(WordsUndoPrevious.decode(c)?.lists==WordsUndo.decode(d)?.lists)
            check(WordsUndoPrevious.decode(c)?.customVocabulary==WordsUndo.decode(d)?.customVocabulary)
            check(DictationFixesPrevious.decode(e).map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}==DictationFixes.decode(f).map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)})
        }
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar()
        inspect(probe(listOf(WordReplacement("a${ch}b","Meant${ch}")),listOf("term${ch}"),c%2==0),c%17==0)
    }
    val rng=Random(170150)
    val chars=charArrayOf('a','1',' ', '\n','\t','\r','\\','n','t','r','é','ñ','İ','\uD800','\uDC00')
    repeat(2200){i->inspect(probe(List(i%20){j->WordReplacement(String(CharArray(j%23){chars[rng.nextInt(chars.size)]}),String(CharArray(i%23){chars[rng.nextInt(chars.size)]}))},List(i%8){String(CharArray(i%45){chars[rng.nextInt(chars.size)]})},i%2==0),true)}
    repeat(8){i->inspect(probe(List(1000+i){j->WordReplacement("word$j\\\t","Meant$j\r\n")},List(100){"term$it"},true),true)}
    println("$checks byte-exact three-codec output sets ($units UTF16 units), exact decode for subset including all malformed and capped batches")
    for(n in listOf(10,100,1000))for(escaped in listOf(false,true)){
        val cases=List(if(n>=1000)12 else 50){i->
            probe(List(n){j->WordReplacement("word$j"+if(escaped)"\\t\n"else"","Meant${i}_$j"+if(escaped)"\t\r\\x"else"")},List(minOf(n,100)){j->"term$j"+if(escaped)"\\t\n"else""},i%2==0)
        }
        val target=when(n){10->2000;100->400;else->36}
        measure("$n records replacements escaped=$escaped",{WordReplacementsPrevious.encode(it.records).hashCode()},{WordReplacements.encode(it.records).hashCode()},cases,target)
        measure("$n records Undo escaped=$escaped",{it.oldUndo.encode().hashCode()},{it.undo.encode().hashCode()},cases,target)
        measure("$n records fixes escaped=$escaped",{DictationFixesPrevious.encode(it.previous).hashCode()},{DictationFixes.encode(it.fixes).hashCode()},cases,target)
    }
    println("sink=$sink")
}
