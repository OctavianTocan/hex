package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private data class ContextProbe(val prefix:String,val previous:Int)
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private var sink=0.0
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
// The exact former production TypingWord.nextKey worker's mass loop;
// actual previous TypingModel compiled alongside new production method.
private fun oldMass(model:TypingModelPrevious,prefix:String,context:Int,cancelled:()->Boolean):DoubleArray?{
    val mass=DoubleArray(model.alphabet+1)
    var visited=0
    for(id in model.prefixIds(prefix)){
        if((visited++ and 63)==0&&cancelled())return null
        val code=model.byte(id,prefix.length)
        mass[if(code<0)0 else model.bases[code]]+=kotlin.math.exp(-model.languageCost(context,id))
    }
    return mass
}
private fun same(a:DoubleArray?,b:DoubleArray?)=if(a==null)b==null else b!=null&&a.contentEquals(b)
private fun round(f:(ContextProbe)->DoubleArray?,probes:List<ContextProbe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in probes)sink+=f(p)?.sum()?:0.0}
    val time=System.nanoTime()-start;val end=allocated();val calls=(repeat*probes.size).toDouble()
    return time/calls to if(initial>=0&&end>=initial)(end-initial)/calls else -1.0
}
private fun measure(label:String,a:(ContextProbe)->DoubleArray?,b:(ContextProbe)->DoubleArray?,probes:List<ContextProbe>,target:Int){
    check(probes.all{same(a(it),b(it))});val repeat=(target/probes.size).coerceIn(1,100)
    repeat(3){round(a,probes,repeat);round(b,probes,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,probes,repeat);y+=round(b,probes,repeat)}else{y+=round(b,probes,repeat);x+=round(a,probes,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${probes.size} probes, ${probes.size*repeat} calls/round, nine alternating rounds ns/mass ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/mass ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val old=TypingModelPrevious.file(file,lang);val next=TypingModel.file(file,lang)
        check(old.words==next.words&&old.habits==null&&old.sentence==null&&next.habits==null&&next.sentence==null)
        val prefixes=LinkedHashSet<String>();prefixes+="";prefixes+="☃";prefixes+="zzqqw"
        for(i in 1..old.alphabet)prefixes+=old.character(i).toString()
        for(i in 0 until old.words step (old.words/1200).coerceAtLeast(1)){
            val word=old.text(i)
            for(n in 1..minOf(word.length,8))prefixes+=word.take(n)
        }
        val common=if(lang=="en")listOf("the","i","a","is","you","there")else listOf("el","la","de","que","yo","y")
        val contexts=listOf(-1,-2)+common.map{old.index(it)}+(0 until old.words step (old.words/12).coerceAtLeast(1)).toList()
        val a:(ContextProbe)->DoubleArray?={oldMass(old,it.prefix,it.previous){false}}
        val b:(ContextProbe)->DoubleArray?={next.nextKeyMass(it.prefix,it.previous){false}}
        var compared=0
        for(prefix in prefixes){for(prior in listOf(-1,contexts[2],contexts[(compared+3)%contexts.size])){val p=ContextProbe(prefix,prior);check(same(a(p),b(p)));compared++}}
        var aborted=0
        for(prefix in prefixes.filterIndexed{i,_->i%31==0}.take(500))for(threshold in listOf(0,1,2,5,10000)){
            var x=0;var y=0;val prior=contexts[(aborted+4)%contexts.size]
            val m=oldMass(old,prefix,prior){x++>=threshold};val n=next.nextKeyMass(prefix,prior){y++>=threshold}
            check(same(m,n)&&x==y);aborted++
        }
        println("$lang actual ${old.words} words, ${prefixes.size} public/synthetic prefixes, $compared bit-exact contextual mass comparisons and $aborted exact cancellation/result/callback comparisons")
        val broad=prefixes.filter{it.length==1}.flatMap{p->contexts.take(8).map{ContextProbe(p,it)}}
        val mixed=prefixes.filter{it.length in 2..8}.filterIndexed{i,_->i%3==0}.take(2500).mapIndexed{i,p->ContextProbe(p,contexts[i%contexts.size])}
        measure("$lang broad next-key contextual mass",a,b,broad,2000)
        measure("$lang mixed next-key contextual mass",a,b,mixed,20000)
    }
    println("sink=$sink")
}
