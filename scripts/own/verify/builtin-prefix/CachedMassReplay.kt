package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import ly.anoma.hex.own.Habits
import ly.anoma.hex.own.Sentence

private data class CachedProbe(val prefix:String,val previous:Int)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private var sink=0.0
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun same(a:DoubleArray?,b:DoubleArray?)=if(a==null)b==null else b!=null&&a.contentEquals(b)
private fun round(f:(CachedProbe)->DoubleArray?,cases:List<CachedProbe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)?.sum()?:0.0}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(CachedProbe)->DoubleArray?,b:(CachedProbe)->DoubleArray?,cases:List<CachedProbe>,target:Int){
    check(cases.all{same(a(it),b(it))});val repeat=(target/cases.size).coerceIn(1,100)
    repeat(3){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} probes, ${cases.size*repeat} calls/round, nine alternating rounds ns/mass ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/mass ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val old=TypingModelPrevious.file(file,lang);val next=TypingModel.file(file,lang)
        check(old.words==next.words&&old.sentence==null&&old.habits==null&&next.sentence==null&&next.habits==null)
        val prefixes=LinkedHashSet<String>();prefixes+="";prefixes+="☃";prefixes+="zzqqw"
        for(i in 1..old.alphabet)prefixes+=old.character(i).toString()
        for(i in 0 until old.words step (old.words/1200).coerceAtLeast(1)){
            val word=old.text(i);for(n in 1..minOf(word.length,8))prefixes+=word.take(n)
        }
        val common=if(lang=="en")listOf("the","i","a","is","you","there")else listOf("el","la","de","que","yo","y")
        val contexts=listOf(-1,-2)+common.map{old.index(it)}+(0 until old.words step (old.words/12).coerceAtLeast(1)).toList()
        val a:(CachedProbe)->DoubleArray?={old.nextKeyMass(it.prefix,it.previous){false}}
        val b:(CachedProbe)->DoubleArray?={next.nextKeyMass(it.prefix,it.previous){false}}
        var comparisons=0
        for(prefix in prefixes)for(previous in listOf(-1,contexts[2],contexts[(comparisons+3)%contexts.size])){val p=CachedProbe(prefix,previous);check(same(a(p),b(p)));comparisons++}
        var cancelled=0
        for(prefix in prefixes.filterIndexed{i,_->i%29==0}.take(500))for(threshold in listOf(0,1,2,5,10000)){
            var x=0;var y=0;val prior=contexts[(cancelled+4)%contexts.size]
            check(same(old.nextKeyMass(prefix,prior){x++>=threshold},next.nextKeyMass(prefix,prior){y++>=threshold})&&x==y);cancelled++
        }
        println("$lang actual immutable lexicon $comparisons exact binary masses, $cancelled exact cancellation results/callback counts")
        val broad=prefixes.filter{it.length==1}.flatMap{p->contexts.take(8).map{CachedProbe(p,it)}}
        val mixed=prefixes.filter{it.length in 2..8}.filterIndexed{i,_->i%3==0}.take(2500).mapIndexed{i,p->CachedProbe(p,contexts[i%contexts.size])}
        measure("$lang fixed-cost broad",a,b,broad,2000)
        measure("$lang fixed-cost mixed",a,b,mixed,20000)
        // Synthetic deterministic scores exercise actual told() branches;
        // no real habit file, model download, or personal data. Every third
        // word changes cost in the sentence layer; every fourth in habits.
        var priorCalls=0L;var nextCalls=0L
        old.sentence=Sentence{prev,id,cost->priorCalls++;if((id+prev)%3==0)cost+.25 else cost}
        old.habits=Habits{prev,id,cost->priorCalls++;if((id-prev)%4==0)cost-.125 else cost}
        next.sentence=Sentence{prev,id,cost->nextCalls++;if((id+prev)%3==0)cost+.25 else cost}
        next.habits=Habits{prev,id,cost->nextCalls++;if((id-prev)%4==0)cost-.125 else cost}
        for(prefix in prefixes.filterIndexed{i,_->i%3==0}){val p=CachedProbe(prefix,contexts[(priorCalls%contexts.size).toInt()]);check(same(a(p),b(p))&&priorCalls==nextCalls)}
        println("$lang synthetic adjusted-cost callbacks preserve exact output and invocation counts ($priorCalls calls)")
        measure("$lang adjusted-cost broad synthetic callbacks",a,b,broad,1000)
        check(priorCalls==nextCalls)
    }
    println("sink=$sink")
}
