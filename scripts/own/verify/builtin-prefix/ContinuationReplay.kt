package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private var continuationSink=0.0
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun same(a:DoubleArray?,b:DoubleArray?)=if(a==null)b==null else b!=null&&a.contentEquals(b)
private fun run(f:(String)->DoubleArray?,cases:List<String>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime()
    repeat(repeat){for(p in cases){val result=f(p);continuationSink+=result?.sum()?:0.0}}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun compare(label:String,old:(String)->DoubleArray?,next:(String)->DoubleArray?,cases:List<String>,target:Int){
    check(cases.size>1&&cases.first()!=cases.last()&&cases.none{it.isEmpty()})
    check(cases.zipWithNext().none{it.first==it.second})
    check(cases.all{same(old(it),next(it))})
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(3){run(old,cases,repeat);run(next,cases,repeat)}
    val a=ArrayList<Pair<Double,Double>>();val b=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){a+=run(old,cases,repeat);b+=run(next,cases,repeat)}else{b+=run(next,cases,repeat);a+=run(old,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val x=med(a.map{it.first});val y=med(b.map{it.first})
    println("$label ${cases.size} unique alternating prefixes, ${repeat*cases.size} calls/round, nine alternating rounds ns/op ${x.roundToLong()}/${y.roundToLong()} (x${"%.2f".format(Locale.ROOT,x/y)}), allocated bytes/op ${med(a.map{it.second}).roundToLong()}/${med(b.map{it.second}).roundToLong()}")
    println("  old_ns="+a.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+b.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val old=TypingModelPrevious.file(file,lang);val next=TypingModel.file(file,lang)
        val prefixes=LinkedHashSet<String>();prefixes+="";prefixes+="☃";prefixes+="zzqqw"
        for(i in 1..old.alphabet)prefixes+=old.character(i).toString()
        for(i in 0 until old.words step (old.words/3500).coerceAtLeast(1)){
            val text=old.text(i)
            for(n in 1..minOf(text.length,8))prefixes+=text.take(n)
        }
        // Both actual models share the same prefix cache behavior; check
        // repeated reads and the exact binary DoubleArray, not a tolerance.
        for(prefix in prefixes){val a=old.continuations(prefix);val b=next.continuations(prefix)
            check(same(a,b));check(same(old.continuations(prefix),next.continuations(prefix)))}
        println("$lang actual next-letter frequency mass on ${old.words} words, ${prefixes.size*2} exact binary array/null comparisons including cache reads")
        compare("$lang broad next-letter mass",old::continuations,next::continuations,prefixes.filter{it.length==1},3000)
        compare("$lang mixed next-letter mass",old::continuations,next::continuations,prefixes.filter{it.length in 2..8}.filterIndexed{i,_->i%7==0}.take(2500),30000)
    }
    println("sink=$continuationSink")
}
