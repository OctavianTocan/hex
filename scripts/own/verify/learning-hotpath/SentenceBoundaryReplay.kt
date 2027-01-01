package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private fun round(f:(String)->Boolean,cases:List<String>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)if(f(p))sink++}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(String)->Boolean,b:(String)->Boolean,cases:List<String>){
    val repeat=(30000/cases.size).coerceIn(1,400)
    repeat(15){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/boundary ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/boundary ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val old:(String)->Boolean=TypingWordPrevious::startsSentence;val next:(String)->Boolean=TypingWord::startsSentence
    val chars=charArrayOf('a',' ','\n','\t','\u00A0','.', '!', '?', '\'', '"', ')', ']', '\u201D','\u2019','\u2026')
    var comparisons=0
    fun inspect(s:String){check(old(s)==next(s));comparisons++}
    fun generate(prefix:String,depth:Int){inspect(prefix);inspect("prefix"+prefix);if(depth==0)return;for(c in chars)generate(prefix+c,depth-1)}
    generate("",4)
    val rng=Random(170125);repeat(15000){i->val prefix=if(i%2==0)"x".repeat(i%1024)else "";val tail=CharArray(i%32){if(i%3==0)rng.nextInt(0,65536).toChar()else chars[rng.nextInt(chars.size)]};inspect(prefix+String(tail))}
    for(c in Char.MIN_VALUE.code..Char.MAX_VALUE.code){inspect("x"+c.toChar()+" ");inspect(c.toChar().toString())}
    println("$comparisons exact sentence suffix results, exhaustive categories/UTF16 units and synthetic long/random contexts")
    val suffix=listOf("x ","x. ","x!\u201D ","x?)] ","x", "\n  ","  ","x\t", "… ","x?\u00A0")
    for(length in listOf(64,512,2048)){
        val cases=List(250){i->"a".repeat(length+i%32)+suffix[i%suffix.size]}
        measure("synthetic $length-char editor window",old,next,cases)
    }
    measure("short/unfinished words",old,next,List(250){i->if(i%2==0)"word"+('a'+i%26)else suffix[i%suffix.size]})
    println("sink=$sink")
}
