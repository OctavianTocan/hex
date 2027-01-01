package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private data class Probe(val prefix:String,val swears:Boolean,val previous:Int)
private var outputSink=0L
private val allocation=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val current=Thread.currentThread().threadId()
private fun allocated()=allocation?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(current)?:-1
private fun round(f:(Probe)->IntArray,probes:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime()
    repeat(repeat){for(p in probes){val a=f(p);outputSink+=a.size+(a.firstOrNull()?:0)}}
    val ns=System.nanoTime()-start;val end=allocated();val calls=(probes.size*repeat).toDouble()
    return ns/calls to if(initial>=0&&end>=initial)(end-initial)/calls else -1.0
}
private fun bench(label:String,old:(Probe)->IntArray,next:(Probe)->IntArray,probes:List<Probe>,target:Int){
    check(probes.all{old(it).contentEquals(next(it))})
    val repeats=(target/probes.size).coerceIn(1,100)
    repeat(3){round(old,probes,repeats);round(next,probes,repeats)}
    val a=ArrayList<Pair<Double,Double>>();val b=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){a+=round(old,probes,repeats);b+=round(next,probes,repeats)}else{b+=round(next,probes,repeats);a+=round(old,probes,repeats)}}
    fun median(list:List<Double>)=list.sorted()[list.size/2]
    val x=median(a.map{it.first});val y=median(b.map{it.first})
    println("$label ${probes.size} probes, ${probes.size*repeats} calls/round, nine alternating rounds ns/op ${x.roundToLong()}/${y.roundToLong()} (x${"%.2f".format(Locale.ROOT,x/y)}), allocated bytes/op ${median(a.map{it.second}).roundToLong()}/${median(b.map{it.second}).roundToLong()}")
    println("  old_ns="+a.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+b.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(allocation?.isThreadAllocatedMemorySupported==true&&!allocation.isThreadAllocatedMemoryEnabled)allocation.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val languages=listOf("en","es")
    for(lang in languages){
        val file=File(dir,"$lang.hextm");val old=TypingModelPrevious.file(file,lang);val next=TypingModel.file(file,lang)
        check(old.words==next.words&&old.alphabet==next.alphabet&&old.habits==null&&old.sentence==null&&next.habits==null&&next.sentence==null)
        val prefixes=LinkedHashSet<String>();prefixes+="";prefixes+="☃";prefixes+="zzqqw"
        for(i in 1..old.alphabet)prefixes+=old.character(i).toString()
        for(i in 0 until old.words step (old.words/3500).coerceAtLeast(1)){
            val text=old.text(i)
            for(n in 1..minOf(text.length,8))prefixes+=text.take(n)
        }
        val restricted=File(dir,"never-suggest.tsv").useLines{lines->lines.filter{!it.startsWith("#")&&it.isNotBlank()}.map{it.split('\t')}.filter{it.size==3&&(it[0]==lang||it[0]=="*")&&' ' in it[2]}.map{old.context(it[2].substringBefore(' '))}.distinct().toList()}
        var comparisons=0
        val priorContexts=listOf(-1,old.index(if(lang=="en")"the" else "el"))+restricted.take(8)
        val oldQuery:(Probe)->IntArray={old.completions(it.prefix,it.swears,it.previous,false)}
        val newQuery:(Probe)->IntArray={next.completions(it.prefix,it.swears,it.previous,false)}
        for(prefix in prefixes)for(swears in listOf(false,true)){
            val p=Probe(prefix,swears,-1);check(oldQuery(p).contentEquals(newQuery(p)));comparisons++
        }
        for(prefix in prefixes.filterIndexed{i,_->i%13==0})for(prior in priorContexts)for(swears in listOf(false,true)){
            val p=Probe(prefix,swears,prior);check(oldQuery(p).contentEquals(newQuery(p)));comparisons++
        }
        // Actual output exclusion mutation, with public model words rather
        // than user data; verify cache invalidation as well as uncached scan.
        val excluded=old.completions("",false,-1).map{old.text(it)}.toSet()
        old.leaveOut(excluded);next.leaveOut(excluded)
        for(prefix in prefixes.filterIndexed{i,_->i%11==0})for(swears in listOf(false,true)){
            val p=Probe(prefix,swears,-1)
            check(oldQuery(p).contentEquals(newQuery(p)))
            check(old.completions(prefix,swears,-1).contentEquals(next.completions(prefix,swears,-1)))
            check(newQuery(p).none{next.text(it) in excluded});comparisons+=2
        }
        old.leaveOut(emptySet());next.leaveOut(emptySet())
        println("$lang real asset ${old.words} words, ${prefixes.size} distinct public/synthetic prefixes, $comparisons exact comparisons incl swear policy, contextual restrictions, output exclusion and cache clearing")
        val broad=prefixes.filter{it.length<=1}.map{Probe(it,false,-1)}
        val mixed=prefixes.filter{it.length in 2..8}.filterIndexed{i,_->i%7==0}.take(2500).mapIndexed{i,p->Probe(p,i%2==0,priorContexts[i%priorContexts.size])}
        bench("$lang uncached broad",oldQuery,newQuery,broad,3000)
        bench("$lang uncached mixed",oldQuery,newQuery,mixed,30000)
    }
    println("sink=$outputSink")
}
