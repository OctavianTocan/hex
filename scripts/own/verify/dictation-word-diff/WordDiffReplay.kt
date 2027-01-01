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
private data class Probe(val a:List<String>,val b:List<String>)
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/alignment ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/alignment ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
private fun oldEdit(e:DictationEditPrevious?)=e?.let { listOf(it.outcome.name,it.wordCount,it.changedWords,it.pairs.map{p->listOf(p.heard,p.inserted,p.meant)},it.keptHeard) }
private fun newEdit(e:DictationEdit?)=e?.let { listOf(it.outcome.name,it.wordCount,it.changedWords,it.pairs.map{p->listOf(p.heard,p.inserted,p.meant)},it.keptHeard) }

fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170136)
    val vocabulary=listOf("one","two","three","uno","dos","tres","alpha","beta","cafe\u0301","café","don't","can’t","ñandú","word","42","")
    var comparisons=0;var ranges=0
    fun inspect(a:List<String>,b:List<String>){
        val x=DictationWordDiffPrevious.hunks(a,b).map{it.old to it.new}
        val y=DictationWordDiff.hunks(a,b).map{it.old to it.new}
        check(x==y);comparisons++;ranges+=x.size
    }
    val edges=listOf(emptyList(),listOf("a"),listOf("b","a"),listOf("a","b"),List(500){"a"},List(500){"b"},List(499){"a"}+listOf("x"),List(501){"c"})
    for(a in edges)for(b in edges)inspect(a,b)
    for((n,m)in listOf(1 to 250000,250000 to 1,1 to 250001,250001 to 1,500 to 500,501 to 500,250 to 1000,1000 to 250)){
        inspect(List(n){if(it%3==0)"a" else "b"},List(m){if(it%5==0)"c" else "a"})
    }
    // A real retained tie-heavy edit and shared prefix/suffix must yield exact range endpoints.
    repeat(16000){i->
        val prefix=List(i%5){vocabulary[rng.nextInt(vocabulary.size)]}
        val suffix=List((i/5)%5){vocabulary[rng.nextInt(vocabulary.size)]}
        val a=List(i%32){vocabulary[rng.nextInt(vocabulary.size)]}
        val b=List((i*7)%41){vocabulary[rng.nextInt(vocabulary.size)]}
        inspect(prefix+a+suffix,prefix+b+suffix)
    }
    repeat(600){i->val base=List(1+i%24){vocabulary[rng.nextInt(vocabulary.size)]}.joinToString(" ");val replacement=when(i%5){0->base;1->base+" new";2->base.replace(vocabulary[i%vocabulary.size],"synthetic");3->"";else->base.uppercase()};val heard=if(i%2==0)base else null
        check(oldEdit(DictationEditsPrevious.classify(heard,base,replacement,i%7==0))==newEdit(DictationEdits.classify(heard,base,replacement,i%7==0)))
        check(oldEdit(DictationEditsPrevious.redictation(heard,base,replacement))==newEdit(DictationEdits.redictation(heard,base,replacement)))
    }
    println("$comparisons exact old/new hunk lists ($ranges ranges), 600 exact classifier +600 redictation output/pair/kept-run comparisons")
    val a:(Probe)->Int={DictationWordDiffPrevious.hunks(it.a,it.b).size}
    val b:(Probe)->Int={DictationWordDiff.hunks(it.a,it.b).size}
    for(n in listOf(10,40,100,400)){
        val cases=List(if(n>=400)40 else 150){i->
            val old=List(n+i%3){vocabulary[rng.nextInt(vocabulary.size)]}
            val next=old.mapIndexed{j,t->if(j%7==i%7)vocabulary[rng.nextInt(vocabulary.size)]else t}
            Probe(old,next)
        }
        measure("$n-word alignment",a,b,cases,when(n){10->10000;40->4000;100->2000;else->80})
    }
    println("sink=$sink")
}
