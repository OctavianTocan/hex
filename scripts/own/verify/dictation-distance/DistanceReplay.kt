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
private data class Probe(val a:String,val b:String)
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/distance ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/distance ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
private fun oldEdit(e:DictationEditPrevious?)=e?.let { listOf(it.outcome.name,it.wordCount,it.changedWords,it.pairs.map{p->listOf(p.heard,p.inserted,p.meant)},it.keptHeard) }
private fun newEdit(e:DictationEdit?)=e?.let { listOf(it.outcome.name,it.wordCount,it.changedWords,it.pairs.map{p->listOf(p.heard,p.inserted,p.meant)},it.keptHeard) }
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170135);val chars=charArrayOf('a','1',' ', '\n','\t','\u0301','é','ñ','\uD800','\uDC00');var comparisons=0
    fun inspect(a:String,b:String){check(DictationTextPrevious.distance(a,b)==DictationText.distance(a,b));comparisons++}
    val edges=listOf("", "a", "ab", "abc", "😀", "café", "cafe\u0301", "\uD800a", "a\uDC00", "a".repeat(128), "b".repeat(512))
    for(a in edges)for(b in edges)inspect(a,b)
    repeat(12000){i->val a=String(CharArray(i%48){if(i%3==0)rng.nextInt(0,65536).toChar()else chars[rng.nextInt(chars.size)]});val b=String(CharArray((i*7)%64){chars[rng.nextInt(chars.size)]});inspect(a,b)}
    val vocabulary=listOf("one","two","three","uno","dos","tres","alpha","beta","cafe\u0301","café","don't","can’t","ñandú","word","42")
    repeat(600){i->val base=List(1+i%24){vocabulary[rng.nextInt(vocabulary.size)]}.joinToString(" ");val replacement=when(i%5){0->base;1->base+" new";2->base.replace(vocabulary[i%vocabulary.size],"synthetic");3->"";else->base.uppercase()};val heard=if(i%2==0)base else null
        check(oldEdit(DictationEditsPrevious.classify(heard,base,replacement,i%7==0))==newEdit(DictationEdits.classify(heard,base,replacement,i%7==0)))
        check(oldEdit(DictationEditsPrevious.redictation(heard,base,replacement))==newEdit(DictationEdits.redictation(heard,base,replacement)))
    }
    println("$comparisons exact old/new edit distances (UTF16, unequal/empty and random), 600 exact classifier +600 redictation output/pair/kept-run comparisons")
    val a:(Probe)->Int={DictationTextPrevious.distance(it.a,it.b)};val b:(Probe)->Int={DictationText.distance(it.a,it.b)}
    for(n in listOf(6,32,128,512)){
        val cases=List(if(n>=512)40 else 200){i->val x=String(CharArray(n+i%3){chars[rng.nextInt(chars.size)]});val y=String(CharArray(n+i%5){chars[rng.nextInt(chars.size)]});Probe(x,y)}
        measure("$n-code-unit edit distance",a,b,cases,when(n){6->20000;32->6000;128->1000;else->80})
    }
    println("sink=$sink")
}
