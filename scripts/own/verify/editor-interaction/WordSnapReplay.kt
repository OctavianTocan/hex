package ly.anoma.hex.keyboard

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
    val repeat=(2000/cases.size).coerceIn(1,400)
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
    val rng=Random(170160);val atoms=listOf("a","Ä","İ","Σ","\u0301"," ","\r\n","\t","\u00a0",".","'","’","”","“","\"","1","_","/","@","-",":","漢","あ","😀","👩‍💻","🇪🇸","👨‍👩‍👧‍👦","\uD800","\uDC00")
    var words=0;var tracks=0;var cursors=0;var values=0L
    fun inspect(s:String){for(cut in listOf(false,true)){val a=DeleteSlidePrevious.wordTrack(s,cut);val b=DeleteSlide.wordTrack(s,cut);check(a.contentEquals(b)){"word snap mismatch length=${s.length}, cut=$cut"};tracks++;values+=b.size}}
    for(c in 0..65535){val ch=c.toChar();inspect(ch.toString());inspect("a"+ch+" z😀")}
    repeat(4000){i->val s=buildString{repeat(i%80){append(atoms[rng.nextInt(atoms.size)])}};inspect(s);if(i%50==0)inspect("hello world ".repeat(i%100)+s)}
    for(n in listOf(0,1,7,8,15,16,17,31,32,33,47,48,49,95,96,97,128,255,256,257,511,512,513,1999,2000)){inspect("a".repeat(n));inspect(" ".repeat(n));inspect("😀".repeat(n/2));inspect("a\u0301".repeat(n/2));inspect("a ".repeat(n/2))}
    println("PASS $tracks exact word-snap arrays, $values exact boundary values")
    for(n in listOf(8,32,96,512,2000)){
        val cases=List(100){i->val pattern=listOf("hello world café ","abc😀xy ","   ","👩‍💻合字", "a\u0301b ","word ","a", "x’y z")[i%8];(pattern.repeat((n/pattern.length)+1)).takeLast(n)}
        measure("snap $n",{x:String->DeleteSlidePrevious.wordTrack(x,false).contentHashCode()},{x:String->DeleteSlide.wordTrack(x,false).contentHashCode()},cases)

    }
    println("sink=$sink")
}
