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
private data class Back(val text:String,val anchor:String?,val word:String,val letter:Boolean)
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170161);val words=listOf("hello","HELLO","Hello","can't","CAN’T","can’t","café","İ","i\u0307","ß","Σ","ς","漢","😀","", "spaces ")
    var back=0;var orders=0;var entries=0L
    fun inspect(p:Back){check(SwipeTextPrevious.takesBack(p.text,p.anchor,p.word,p.letter)==SwipeText.takesBack(p.text,p.anchor,p.word,p.letter));back++}
    for(c in 0..65535){val ch=c.toChar();val before="a".repeat(64)+ch;inspect(Back(before,"x"+before,ch.toString(),false));inspect(Back(before,"b".repeat(64)+ch,ch.toString(),false));inspect(Back(before,before,ch.toString(),true));inspect(Back(before,null,ch.toString(),false))}
    val a=SwipeRetriesPrevious();val b=SwipeRetries();val places=listOf(null,"", "place", "place ","place  ","another", " ", "one\n")
    repeat(20000){i->val at=places[rng.nextInt(places.size)];val w=words[rng.nextInt(words.size)];val readings=List(i%30){words[rng.nextInt(words.size)]};when(i%7){0->{a.forget();b.forget()};1,2->{a.tookBack(w,at);b.tookBack(w,at)};3,4->{check(a.typing(readings,at)==b.typing(readings,at));orders++;entries+=readings.size};else->{check(a.reordered(readings,at)==b.reordered(readings,at));orders++;entries+=readings.size}};inspect(Back(("prefix ".repeat(i%140)+w),at,w,i%3==0))}
    for(n in listOf(0,1,7,32,200)){val readings=List(n){words[it%words.size]};a.forget();b.forget();for(w in words){a.tookBack(w,"one");b.tookBack(w,"one")};check(a.reordered(readings,"one ")==b.reordered(readings,"one "));orders++;entries+=readings.size}
    println("PASS $back exact swipe undo decisions, $orders actual stateful ordering queries, $entries candidate entries")
    for(n in listOf(16,64,96,256,1000)){
        val cases=List(200){i->val word=words[i%words.size];val before=("prefix ".repeat(n/7)+word).takeLast(n);Back(before,if(i%3==0)"different"+before else before,word,i%7==0)}
        measure("swipe undo $n",{x:Back->if(SwipeTextPrevious.takesBack(x.text,x.anchor,x.word,x.letter))1 else 0},{x:Back->if(SwipeText.takesBack(x.text,x.anchor,x.word,x.letter))1 else 0},cases)
    }
    for(n in listOf(3,8,24,64)){
        a.forget();b.forget();for(w in listOf("hello","CAN’T","İ","漢")){a.tookBack(w,"one");b.tookBack(w,"one")};val cases=List(100){i->List(n){words[(it+i)%words.size]}}
        measure("retry order $n",{x:List<String>->a.reordered(x,"one ").hashCode()},{x:List<String>->b.reordered(x,"one ").hashCode()},cases)
    }
    println("sink=$sink")
}
