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
private fun <T> round(f:(T)->Int,cases:List<T>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun <T> measure(label:String,a:(T)->Int,b:(T)->Int,cases:List<T>){
    val repeat=(30000/cases.size).coerceIn(1,400)
    repeat(12){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/op ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/op ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val chars=charArrayOf('a','Ä','İ','Σ','\u0301',' ','\n','\t','\u00A0','.', '\'', '\u2019','1','_')
    var words=0;var matches=0
    fun inspect(s:String){check(TypingWordPrevious.previousWord(s)==TypingWord.previousWord(s));words++}
    fun pair(a:String,b:String){check(TypingWordPrevious.sameText(a,b)==TypingWord.sameText(a,b));matches++}
    fun generate(prefix:String,depth:Int){inspect(prefix);inspect("prefix "+prefix);if(depth==0)return;for(c in chars)generate(prefix+c,depth-1)}
    generate("",4)
    val rng=Random(170126)
    for(c in Char.MIN_VALUE.code..Char.MAX_VALUE.code){inspect("x"+c.toChar()+" ");inspect(c.toChar().toString());pair("x".repeat(64)+c.toChar(),"z".repeat(65)+c.toChar());pair("x".repeat(64)+c.toChar(),"x".repeat(64)+((c+1) and 65535).toChar())}
    repeat(20000){i->
        val tail=String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar()else chars[rng.nextInt(chars.size)]});val lead="x".repeat(i%1024)
        inspect(lead+" "+tail);pair(lead+tail,"other"+lead+tail);pair(tail,tail.dropLast(1)+"x");pair(tail,tail)
    }
    println("$words exact previous-word strings; $matches exact old/new 64-unit anchor matches including malformed Unicode, short windows and different prefixes")
    val endings=listOf("word ","Élan\u00A0", "Don't  ","l’ ","Σigma", "İsim ","'abc'\n", "word.", "abc", " \t ")
    val a:(String)->Int={TypingWordPrevious.previousWord(it).length};val b:(String)->Int={TypingWord.previousWord(it).length}
    val l:(Pair<String,String>)->Int={if(TypingWordPrevious.sameText(it.first,it.second))1 else 0};val r:(Pair<String,String>)->Int={if(TypingWord.sameText(it.first,it.second))1 else 0}
    for(length in listOf(64,512,2048)){
        val contexts=List(250){i->"a".repeat(length+i%32)+" "+endings[i%endings.size]}
        measure("$length-char previous word",a,b,contexts)
        val pairs=List(250){i->val x=contexts[i];x to when(i%4){0->"other"+x;1->x.dropLast(1)+"z";2->x;else->x.takeLast(63)}}
        measure("$length-char anchor comparison",l,r,pairs)
    }
    println("sink=$sink")
}
