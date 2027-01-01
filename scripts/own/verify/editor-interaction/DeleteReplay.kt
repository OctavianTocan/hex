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
    val rng=Random(170159);val atoms=listOf("a","Ä","İ","Σ","\u0301"," ","\r\n","\t","\u00a0",".","'","’","”","“","\"","1","_","/","@","-",":","漢","あ","😀","👩‍💻","🇪🇸","👨‍👩‍👧‍👦","\uD800","\uDC00")
    var words=0;var full=0;var tracks=0
    fun inspect(s:String,track:Boolean=false){val old=DeleteSlidePrevious.wordLengths(s);val now=DeleteSlide.wordLengths(s);check(old.contentEquals(now));full++;check((old.firstOrNull()?:0)==DeleteSlide.lastWordLength(s));words++;if(track){for(cut in listOf(false,true)){check(DeleteSlidePrevious.trackLengths(s,cut).contentEquals(DeleteSlide.trackLengths(s,cut)));check(DeleteSlidePrevious.wordTrack(s,cut).contentEquals(DeleteSlide.wordTrack(s,cut)));tracks+=2}}}
    for(c in 0..65535){val ch=c.toChar();inspect(ch.toString());inspect("hello world"+ch+" ");inspect("prefix "+ch+"word");inspect("abc "+ch+"😀")}
    repeat(20000){i->val s=buildString{repeat(i%80){append(atoms[rng.nextInt(atoms.size)])}};inspect(s,i%100==0);inspect("prefix ".repeat(i%100)+s,i%100==0)}
    for(n in listOf(0,1,7,8,31,32,33,47,48,49,95,96,97,128,1999,2000)){inspect("a".repeat(n),true);inspect(" ".repeat(n),true);inspect("😀".repeat(n/2),true)}
    println("PASS $words exact nearest lengths, $full full cumulative arrays, $tracks track/word-snap arrays")
    for(n in listOf(8,32,96,512,2000)){
        val cases=List(200){i->val prefix="hello world with accents café ".repeat(n/26);(prefix+listOf("hello","café ","😀 ","word! ","hello-world","   ","漢字", "can't")[i%8]).takeLast(n)}
        measure("held delete $n",{x:String->DeleteSlidePrevious.wordLengths(x).firstOrNull()?:0},{x:String->DeleteSlide.lastWordLength(x)},cases)
    }
    println("sink=$sink")
}
