package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private fun round(f:(String)->Int,cases:List<String>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(String)->Int,b:(String)->Int,cases:List<String>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/op ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/op ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val old=VoicePartsPrevious(true);val next=VoiceParts(true);val oldSimple=VoicePartsPrevious(false);val nextSimple=VoiceParts(false)
    val chars=charArrayOf('a','1',' ', '\n','\t','\r','\u00A0','\u2003','.',',',';','!','?',')','…','—','–','é','\uD800','\uDC00')
    val rng=Random(170133);var comparisons=0;var ranges=0
    fun inspect(s:String){
        val a=old.parts(s);val b=next.parts(s);check(a==b&&oldSimple.parts(s)==nextSimple.parts(s));comparisons+=2
        val x=ReadPiecesPrevious.pieces(s);val y=ReadPieces.pieces(s);check(x==y);if(s.isNotEmpty()){check(y.first().first==0&&y.last().last==s.lastIndex&&y.zipWithNext().all{(l,r)->l.last+1==r.first})};ranges++
    }
    repeat(3500){i->inspect(String(CharArray(i%1000){if(i%3==0)rng.nextInt(0,65536).toChar()else chars[rng.nextInt(chars.size)]}))}
    for(n in listOf(0,1,25,26,27,79,80,81,82,159,160,161,399,400,401,402,800,4000,50000))for(pattern in listOf("a", " ","\u00A0", "… ","word. ","a\uD800\uDC00", "uno, dos; tres "))inspect(pattern.repeat(n/pattern.length+1).take(n))
    for(c in Char.MIN_VALUE.code..Char.MAX_VALUE.code step 17){inspect("a".repeat(78)+c.toChar()+" next text ")}
    println("$comparisons exact old/new voice-part output lists (one-go and stream), $ranges exact reading sentence range lists incl coverage/order and malformed/surrogate boundaries")
    val patterns=listOf("one two, three. ","uno\u00A0dos; tres. ","word ","a", "… ","A sentence. Next sentence! ")
    fun cases(length:Int,n:Int)=List(n){i->val p=patterns[i%patterns.size];p.repeat(length/p.length+1).take(length)}
    val a:(String)->Int={old.parts(it).sumOf(String::length)};val b:(String)->Int={next.parts(it).sumOf(String::length)}
    val x:(String)->Int={ReadPiecesPrevious.pieces(it).sumOf{r->r.last-r.first+1}};val y:(String)->Int={ReadPieces.pieces(it).sumOf{r->r.last-r.first+1}}
    for(length in listOf(400,4000)){
        val c=cases(length,120);measure("one-go voice parts $length chars",a,b,c,if(length==400)6000 else 600)
        measure("reading sentence ranges $length chars",x,y,c,if(length==400)3000 else 600)
    }
    println("sink=$sink")
}
