package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random
import ly.anoma.hex.own.Habits
import ly.anoma.hex.own.Sentence

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private data class Probe(val word:String,val previous:String?,val next:String?,val start:Boolean)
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/choice ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/choice ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
private data class Call(val provider:Int,val previous:Int,val word:Int,val cost:Long)
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val rng=Random(170127)
    @Suppress("UNCHECKED_CAST") val groups=ContextWords::class.java.getDeclaredField("groups").apply{isAccessible=true}.get(ContextWords) as Map<String,List<List<String>>>
    val oc=ContextWordsPrevious::class.java.getDeclaredMethod("cost",TypingModel::class.java,String::class.java,String::class.java,String::class.java,Boolean::class.javaPrimitiveType).apply{isAccessible=true}
    val nc=ContextWords::class.java.getDeclaredMethod("cost",TypingModel::class.java,String::class.java,Int::class.javaPrimitiveType,Int::class.javaObjectType,Boolean::class.javaPrimitiveType).apply{isAccessible=true}
    for(lang in listOf("en","fr","it","pt")){
        val file=File(dir,"$lang.hextm");val oldModel=TypingModel.file(file,lang);val newModel=TypingModel.file(file,lang)
        val terms=groups.getValue(lang).flatten().distinct()
        val public=List(12){oldModel.text(rng.nextInt(oldModel.words))}
        val contexts=listOf(null,"the","it","would","had","will","us","is","you","que","ele","não","a","e","zzqvunknown", "", "👋")+public
        val probes=ArrayList<Probe>()
        for((i,term) in terms.withIndex())for(word in listOf(term,term.uppercase(),term.replaceFirstChar{it.uppercase()}).distinct())for(j in contexts.indices){
            probes+=Probe(word,contexts[j],contexts[(i+j*3)%contexts.size],j%2==0)
        }
        val old:(Probe)->String?={ContextWordsPrevious.choice(oldModel,it.word,it.previous,it.next,it.start)}
        val next:(Probe)->String?={ContextWords.choice(newModel,it.word,it.previous,it.next,it.start)}
        fun oldCost(p:Probe)=(oc.invoke(ContextWordsPrevious,oldModel,p.word,p.previous,p.next,p.start) as Double).toBits()
        fun newCost(p:Probe)=(nc.invoke(ContextWords,newModel,p.word.lowercase(),p.previous?.let(newModel::index)?:-1,p.next?.let(newModel::index),p.start) as Double).toBits()
        for(p in probes)check(old(p)==next(p)&&oldCost(p)==newCost(p))
        println("$lang ${probes.size} exact public-model contextual choices and bit-exact word costs across ${terms.size} built-in group spellings")
        val a:(Probe)->Int={old(it)?.length?:0};val b:(Probe)->Int={next(it)?.length?:0}
        val timing=probes.filterIndexed{i,_->i%3==0}.take(1800);measure("$lang contextual group",a,b,timing)
        val left=ArrayList<Call>();val right=ArrayList<Call>()
        fun adjust(provider:Int,previous:Int,word:Int,cost:Double,calls:MutableList<Call>):Double{
            calls+=Call(provider,previous,word,cost.toBits())
            return when {word%31==0->Double.NaN;word%13==0->cost+0.125;else->cost}
        }
        oldModel.sentence=Sentence{p,w,c->adjust(1,p,w,c,left)};oldModel.habits=Habits{p,w,c->adjust(2,p,w,c,left)}
        newModel.sentence=Sentence{p,w,c->adjust(1,p,w,c,right)};newModel.habits=Habits{p,w,c->adjust(2,p,w,c,right)}
        var adjusted=0;var calls=0
        for(p in probes.filterIndexed{i,_->i%5==0}){left.clear();right.clear();check(old(p)==next(p)&&oldCost(p)==newCost(p)&&left==right);adjusted++;calls+=left.size}
        println("$lang $adjusted synthetic adjusted-cost choices/costs, $calls exact callback sequence/value comparisons (no actual personalization)")
    }
    println("sink=$sink")
}
