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

private fun oldFields(r:List<WordReplacementPrevious>)=r.map{it.heard to it.write}
private fun newFields(r:List<WordReplacement>)=r.map{it.heard to it.write}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var entries=0L
    fun inspect(s:String){
        val old=WordReplacementsPrevious.decode(s);val current=WordReplacements.decode(s)
        check(oldFields(old)==newFields(current))
        check(WordReplacementsPrevious.encode(old)==WordReplacements.encode(current))
        checks++;entries+=old.size
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar()
        inspect("a${ch}b\tMeant")
        inspect("heard\ta${ch}b")
        inspect("a\tfirst\nA${ch}\tsecond\nA\tthird")
    }
    val rng=Random(170151)
    val chars=charArrayOf('a','1',' ', '\n','\t','\r','\\','n','t','r','é','ñ','İ','\uD800','\uDC00','ς','\u200B','\u0301')
    repeat(22000){i->inspect(String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar() else chars[rng.nextInt(chars.size)]}))}
    for(a in listOf("","\n","bad","bad\n","a\tb\tc\n","heard\t\n"))for(b in listOf("","\n","A\tnew","\n\n","\na\tb","\na\tb\tmore"))inspect(a+"heard\tMeant"+b)
    repeat(6){i->
        inspect(WordReplacements.encode(List(1000+i*10){j->WordReplacement("word$j","Meant$j")})+"\nword0\tlater\nmalformed\nextra\tNew")
        inspect(WordReplacements.encode(List(1000+i*10){j->WordReplacement("word${j%700}",if(j%13==0)"" else "Meant$j")})+"\nword0\tlater\nextra\tNew")
    }
    println("$checks exact old/new decoded/re-encoded sets ($entries retained entries), all UTF16 fields, malformed delimiters, escaping, duplicate/first valid/caps")
    val a:(String)->Int={WordReplacementsPrevious.decode(it).sumOf{r->r.heard.length+r.write.length}}
    val b:(String)->Int={WordReplacements.decode(it).sumOf{r->r.heard.length+r.write.length}}
    for(n in listOf(10,100,1000))for(mode in listOf("literal","escaped","mixed")){
        val cases=List(if(n>=1000)12 else 50){i->
            List(n){j->
                if(mode=="mixed"&&j%3==0)listOf("bogus", "bad\t", "a\tb\tmore", "a\thidden\u200B")[j%4]
                else WordReplacements.encode(listOf(WordReplacement("word$j", "Meant${i}_$j"+if(mode=="escaped")"\t\r\\x"else"")))
            }.joinToString("\n")
        }
        measure("$n records decode $mode",a,b,cases,when(n){10->1000;100->200;else->36})
    }
    println("sink=$sink")
}
