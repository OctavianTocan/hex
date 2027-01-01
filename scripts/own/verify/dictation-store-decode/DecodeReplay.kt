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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/decode ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/decode ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}

private fun oldFields(r:List<DictationFixPrevious>)=r.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}
private fun newFields(r:List<DictationFix>)=r.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var recordsCount=0L
    fun inspect(s:String){
        val old=DictationFixesPrevious.decode(s)
        val current=DictationFixes.decode(s)
        check(oldFields(old)==newFields(current))
        check(DictationFixesPrevious.encode(old)==DictationFixes.encode(current))
        checks++;recordsCount+=old.size
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar()
        inspect("a${ch}b\tMeant\t1\t0\t-1")
        inspect("heard\ta${ch}b\t1\t0\t-1")
        inspect("a\tb\t${ch}\t0\t1")
        inspect("a\tb\t1\t${ch}\t1")
        inspect("a\tb\t1\t0\t${ch}")
    }
    val rng=Random(170141)
    val chars=charArrayOf('a','1',' ', '\n','\t','\r','\\','n','t','r','é','ñ','İ','\uD800','\uDC00','+','-','9','0')
    repeat(20000){i->inspect(String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar() else chars[rng.nextInt(chars.size)]}))}
    val numbers=listOf("","0","1","+1","-1","١","٢","2147483647","2147483648","-2147483648","9223372036854775807","-9223372036854775808","--1"," 1")
    for(a in numbers)for(b in numbers)for(c in numbers)inspect("bad\\q\tvalid\\n\t$a\t$b\t$c")
    for(prefix in listOf("","\n","bad\n","bad\tbad\n\n"))for(suffix in listOf("","\n","\n\n","\na\tb\t1\t0\t1","\na\tb\t1\t0\t\t1"))inspect(prefix+"a\tb\t1\t0\t1"+suffix)
    repeat(20){i->inspect(DictationFixes.encode(List(990+i){j->DictationFix("heard$j","Meant$j\\\t",1+j%4,j%3,j.toLong())}))}
    println("$checks exact old/new decoded and re-encoded record sets ($recordsCount accepted records), including all UTF16 units in all fields, malformed delimiters, escaping, numbers, empty/trailing lines")
    val a:(String)->Int={DictationFixesPrevious.decode(it).sumOf{r->r.heard.length+r.meant.length+r.count}}
    val b:(String)->Int={DictationFixes.decode(it).sumOf{r->r.heard.length+r.meant.length+r.count}}
    for(n in listOf(10,100,1000))for(mode in listOf("literal","escaped","mixed")){
        val cases=List(if(n>=1000)12 else 50){i->
            val row=List(n){j->
                if(mode=="mixed"&&j%3==0)listOf("bogus", "bad\t\t1\t0\t1", "a\tb\t999999999999\t0\t1", "a\tb\t1\t0\t1\tmore")[j%4]
                else DictationFixes.encode(listOf(DictationFix("word$j"+if(mode=="escaped")"\\t\n" else "","Meant${i}_$j"+if(mode=="escaped")"\t\r\\x" else "",1+j%4,j%3,j.toLong())))
            }.joinToString("\n")
            row
        }
        measure("$n records decode $mode",a,b,cases,when(n){10->2000;100->400;else->36})
    }
    println("sink=$sink")
}
