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
private data class Probe(val typed:Suggestion?,val entries:List<TypingWord.Ranked>)
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>){
    val repeat=(20000/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/merge ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/merge ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170128);val kinds=Suggestion.Kind.entries
    val keys=listOf("a","A","ab","Abc","aBc","don't","DON’T","don’t","é","É","İ","i\u0307","ß","SS","ss","👋","a'b","a’b","x","xy","Xy","ς","Σ","σ","")
    val typed=listOf(null,Suggestion("a",Suggestion.Kind.Typed),Suggestion("don",Suggestion.Kind.Typed),Suggestion("x",Suggestion.Kind.Typed),Suggestion("",Suggestion.Kind.Typed))
    val costs=listOf(Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,-0.0,0.0,1.0,2.0,-1.0)
    var comparisons=0;var fixedCases=0
    fun inspect(p:Probe){val a=JointStripPrevious.merge(p.typed,p.entries);val b=JointStrip.merge(p.typed,p.entries);check(a==b){"differing synthetic merge at case $comparisons"};comparisons++;if(p.entries.any{it.slot.kind==Suggestion.Kind.Fix})fixedCases++}
    val alphabet=List(12){i->TypingWord.Ranked(Suggestion(listOf("a","A","b","ab")[i%4],if(i%3==0)Suggestion.Kind.Fix else Suggestion.Kind.Word,i%2==0),(i/4).toDouble(),i%2!=0)}
    fun generate(entries:List<TypingWord.Ranked>,depth:Int){for(t in typed.take(2))inspect(Probe(t,entries));if(depth==0)return;for(e in alphabet)generate(entries+e,depth-1)}
    generate(emptyList(),4)
    fun randomProbe(n:Int):Probe{
        val entries=List(n){i->val key=if(i%11==0)"synthetic${i/11}" else keys[rng.nextInt(keys.size)];val k=kinds[rng.nextInt(kinds.size)];val c=when(i%5){0->costs[rng.nextInt(costs.size)];1->rng.nextInt(-8,9).toDouble();else->rng.nextDouble(-100.0,100.0)};TypingWord.Ranked(Suggestion(key,k,i%2==0),c,i%3==0)}
        return Probe(typed[rng.nextInt(typed.size)],entries)
    }
    repeat(30000){i->inspect(randomProbe(i%32))}
    val normal=List(1500){randomProbe(3+it%18)};val broad=List(300){randomProbe(32+it%100)}
    (normal+broad).forEach(::inspect)
    println("$comparisons exact old/new final strip lists; $fixedCases included explicit fix choices; duplicate/case/apostrophe/Unicode, pack flags, all kinds, ties, NaN and signed zero")
    val a:(Probe)->Int={JointStripPrevious.merge(it.typed,it.entries).sumOf{s->s.kind.ordinal+s.text.length+(if(s.pack)1 else 0)}}
    val b:(Probe)->Int={JointStrip.merge(it.typed,it.entries).sumOf{s->s.kind.ordinal+s.text.length+(if(s.pack)1 else 0)}}
    measure("mixed small strips",a,b,normal);measure("larger candidate strips",a,b,broad)
    println("sink=$sink")
}
