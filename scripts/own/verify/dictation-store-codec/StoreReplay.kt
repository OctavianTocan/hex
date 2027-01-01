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


private data class Probe(val records:List<DictationFix>,val previous:List<DictationFixPrevious>)
private fun probe(records:List<DictationFix>)=Probe(records,records.map{DictationFixPrevious(it.heard,it.meant,it.count,it.contradictions,it.lastAt)})
private fun oldFields(r:List<DictationFixPrevious>)=r.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}
private fun newFields(r:List<DictationFix>)=r.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/codec ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/codec ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var units=0L
    fun inspect(s:String){
        val escaped=DictationFixesPrevious.escape(s)
        val unescaped=DictationFixesPrevious.unescape(s)
        check(escaped==DictationFixes.escape(s))
        check(unescaped==DictationFixes.unescape(s))
        check(DictationFixes.unescape(escaped)==s)
        checks++;units+=escaped.length
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar();inspect(ch.toString());inspect("a\\${ch}b");inspect("${ch}\\")
    }
    val rng=Random(170140)
    val chars=charArrayOf('a','1',' ', '\n','\t','\r','\\','n','t','r','é','ñ','İ','\uD800','\uDC00')
    repeat(22000){i->inspect(String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar() else chars[rng.nextInt(chars.size)]}))}
    for(n in listOf(0,1,16,128,4000,50000))for(p in listOf("Word ", "cafe\u0301 \\n ", "\t\r\n\\ ", "İΣ σς ", "😀 "))inspect(p.repeat(n/p.length+1).take(n))
    println("$checks exact old/new escape and unescape pairs, round-trip ($units encoded code units), all UTF16, invalid escape and trailing slash")
    var batches=0;var recordsCount=0L
    fun checkBatch(r:List<DictationFix>){
        val p=probe(r);val old=DictationFixesPrevious.encode(p.previous);val next=DictationFixes.encode(r)
        check(old==next)
        check(oldFields(DictationFixesPrevious.decode(old))==newFields(DictationFixes.decode(next)))
        batches++;recordsCount+=r.size
    }
    repeat(1800){i->
        checkBatch(List(i%40){j->DictationFix(String(CharArray(i%17){chars[rng.nextInt(chars.size)]}),String(CharArray(j%23){chars[rng.nextInt(chars.size)]}),if(i%3==0)Int.MIN_VALUE else j+1,if(j%2==0)Int.MAX_VALUE else -2,if(j%3==0)Long.MIN_VALUE else Long.MAX_VALUE)})
    }
    repeat(20){i->checkBatch(List(990+i){j->DictationFix("heard$j","Meant$j\\\t",1+j%4,j%3,j.toLong())})}
    println("$batches exact encoded/decode batches ($recordsCount input records), empty/invalid/numeric limits and escaped fields")
    for(length in listOf(8,24,128,1024))for(escaped in listOf(false,true)){
        val cases=List(200){i->val p=if(escaped)listOf("a\\b","one\t two\n","\\q\r")[i%3]else listOf("Word ","ñandú", "normal")[i%3];p.repeat(length/p.length+1).take(length)}
        val target=if(length>128)1000 else 6000
        measure("$length units unescape special=$escaped",{DictationFixesPrevious.unescape(it).hashCode()},{DictationFixes.unescape(it).hashCode()},cases,target)
    }
    for(n in listOf(10,100,1000))for(escaped in listOf(false,true)){
        val cases=List(if(n>=1000)12 else 50){i->probe(List(n){j->DictationFix("word$j"+if(escaped)"\\t\n" else "","Meant${i}_$j"+if(escaped)"\t\r\\x" else "",1+j%4,j%3,j.toLong())})}
        measure("$n records encode special=$escaped",{DictationFixesPrevious.encode(it.previous).hashCode()},{DictationFixes.encode(it.records).hashCode()},cases,when(n){10->2000;100->400;else->36})
    }
    println("sink=$sink")
}
