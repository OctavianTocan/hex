package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import ly.anoma.hex.own.Habits
import ly.anoma.hex.own.Sentence

private data class RankProbe(val ids:List<Int>,val previous:Int,val most:Int)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private var sink=0L
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun round(f:(RankProbe)->List<Int>,cases:List<RankProbe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases){val result=f(p);sink+=result.size+(result.firstOrNull()?:0)}}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(RankProbe)->List<Int>,b:(RankProbe)->List<Int>,cases:List<RankProbe>,target:Int){
    check(cases.all{a(it)==b(it)});val repeat=(target/cases.size).coerceIn(1,100)
    repeat(3){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/rank ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/rank ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val random=java.util.Random(10829L)
    for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val old=TypingModelPrevious.file(file,lang);val next=TypingModel.file(file,lang)
        val contexts=listOf(-1,-2,old.index(if(lang=="en")"the" else "el"))+ (0 until old.words step (old.words/12).coerceAtLeast(1)).toList()
        fun candidates(n:Int)=List(n){i->if(i%5==1)0 else random.nextInt(old.words)}
        val cases=(0 until 2000).map{i->RankProbe(candidates(i%250),contexts[i%contexts.size],i%10)}
        val a:(RankProbe)->List<Int> = {old.likeliest(it.ids,it.previous,it.most)};val b:(RankProbe)->List<Int> = {next.likeliest(it.ids,it.previous,it.most)}
        check(cases.all{a(it)==b(it)})
        val invalid=RankProbe(listOf(0,1),-1,-1);check(runCatching{a(invalid)}.exceptionOrNull()!!.javaClass==runCatching{b(invalid)}.exceptionOrNull()!!.javaClass)
        var oldOrder=0L;var newOrder=0L;var oldCalls=0L;var newCalls=0L
        fun score(id:Int,cost:Double)=when(id%11){0->Double.NaN;1->Double.NEGATIVE_INFINITY;2->-0.0;3->0.0;4->Double.POSITIVE_INFINITY;5->1.0;else->cost}
        old.sentence=Sentence{_,id,cost->oldCalls++;oldOrder=oldOrder*31+id;score(id,cost)}
        next.sentence=Sentence{_,id,cost->newCalls++;newOrder=newOrder*31+id;score(id,cost)}
        old.habits=Habits{_,id,cost->oldCalls++;oldOrder=oldOrder*17+id;cost}
        next.habits=Habits{_,id,cost->newCalls++;newOrder=newOrder*17+id;cost}
        check(cases.all{a(it)==b(it)}&&oldCalls==newCalls&&oldOrder==newOrder)
        old.sentence=null;old.habits=null;next.sentence=null;next.habits=null
        println("$lang 2,000 real asset candidate-list comparisons plus 2,000 synthetic adjusted-cost twins incl NaN/signed zero/ties/infinities/duplicates, exact stable order and callback sequence ($oldCalls calls), invalid most exception same")
        val small=(0 until 500).map{i->RankProbe(candidates(3+i%10),contexts[i%contexts.size],2+i%2)}
        val medium=(0 until 240).map{i->RankProbe(candidates(32+i%200),contexts[i%contexts.size],2+i%2)}
        measure("$lang short suggestion lists",a,b,small,30000)
        measure("$lang larger learned candidate lists",a,b,medium,12000)
    }
    println("sink=$sink")
}
