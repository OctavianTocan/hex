package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private fun round(f:()->Int,n:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();sink+=f()
    val time=System.nanoTime()-start;val end=allocated()
    return time/n.toDouble() to if(initial>=0&&end>=initial)(end-initial)/n.toDouble() else -1.0
}
private fun measure(label:String,count:Int,a:()->Int,b:()->Int){
    check(a()==b());repeat(3){round(a,count);round(b,count)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,count);y+=round(b,count)}else{y+=round(b,count);x+=round(a,count)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label $count calls/round, nine alternating rounds ns/op ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/op ${"%.2f".format(Locale.ROOT,med(x.map{it.second}))}/${"%.2f".format(Locale.ROOT,med(y.map{it.second}))}")
    println("  old_ns="+x.joinToString(","){"%.2f".format(Locale.ROOT,it.first)}+" new_ns="+y.joinToString(","){"%.2f".format(Locale.ROOT,it.first)})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val rng=Random(1701)
    for(lang in listOf("en","es","de","fr","it","nb","pt")){
        val file=File(dir,"$lang.hextm");val oldModel=TypingModelPrevious.file(file,lang);val newModel=TypingModel.file(file,lang)
        check(oldModel.alphabet==newModel.alphabet&&oldModel.bases.contentEquals(newModel.bases))
        for(i in Char.MIN_VALUE.code..Char.MAX_VALUE.code)check(oldModel.code(i.toChar())==newModel.code(i.toChar()))
        for(i in 0..oldModel.alphabet)check(oldModel.character(i)==newModel.character(i))
        val terms=(0 until oldModel.words step (oldModel.words/2200).coerceAtLeast(1)).map(oldModel::text)
        for(text in terms)check(oldModel.index(text)==newModel.index(text))
        println("$lang 65536 exact code queries (every UTF16 unit), ${oldModel.alphabet+1} alphabet entries and ${terms.size} exact public word indices")
        if(lang !in listOf("en","es"))continue
        val ascii=CharArray(100000){val term=terms[it%terms.size];term[(it/terms.size)%term.length]}
        val mixed=CharArray(100000){(if(it%3==0)rng.nextInt(0,65536)else ascii[it].code).toChar()}
        // No per-query lambdas inside loops; use concrete model receivers.
        for((label,chars) in listOf("public character mix" to ascii,"Unicode mix" to mixed)) {
            measure("$lang $label",chars.size*10,{var sum=0;repeat(10){for(c in chars)sum+=oldModel.code(c)};sum},{var sum=0;repeat(10){for(c in chars)sum+=newModel.code(c)};sum})
        }
        measure("$lang actual word indices",terms.size*15,{var sum=0;repeat(15){for(t in terms)sum+=oldModel.index(t)};sum},{var sum=0;repeat(15){for(t in terms)sum+=newModel.index(t)};sum})
    }
    println("sink=$sink")
}
