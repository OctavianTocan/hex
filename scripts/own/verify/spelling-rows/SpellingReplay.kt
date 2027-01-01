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
private data class Probe(val word:String,val previous:Int,val swears:Boolean)
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>){
    val repeat=(32/cases.size).coerceIn(1,8)
    repeat(18){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/search ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/search ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val rng=Random(170129)
    for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val oldModel=TypingModel.file(file,lang);val newModel=TypingModel.file(file,lang)
        val candidates=(0 until oldModel.words step 397).map(oldModel::text).filter{it.length in 3..24&&it.all(Char::isLetter)}.take(180)
        val inputs=ArrayList<Probe>()
        for((i,w) in candidates.withIndex()){
            val k=1+rng.nextInt(w.length-1);val text=when(i%4){0->w.replaceRange(k,k+1,"z");1->w.removeRange(k,k+1);2->w.substring(0,k)+w[k]+w.substring(k);else->w.substring(0,k-1)+w[k]+w[k-1]+w.substring(k+1)}
            inputs+=Probe(text,if(i%2==0)-1 else oldModel.index(candidates[(i+7)%candidates.size]),i%3==0)
        }
        val edge=listOf("", "ab", "abcdefghijklmnopqrstuvwxy", "zqv", "zzqqv", "mañannaa", "mañana", "Éláñ", "aáa", "foo_bar", "ééé", "a’b", "İsim", "𐐀𐐨abc", "ab😀c", "a".repeat(24), "qwertyuiopasdfghjklzxcvbn")
        inputs+=edge.mapIndexed{i,w->Probe(w,-1,i%2==0)}
        fun old(p:Probe,current:()->Boolean)=SpellingChoicesPrevious.find(oldModel,p.word,p.previous,p.swears,current)
        fun next(p:Probe,current:()->Boolean)=SpellingChoices.find(newModel,p.word,p.previous,p.swears,current)
        fun equal(a:List<SpellingChoicesPrevious.Choice>,b:List<SpellingChoices.Choice>)=a.size==b.size&&a.zip(b).all{(l,r)->l.text==r.text&&l.cost.toBits()==r.cost.toBits()}
        var outputs=0;var calls=0L
        for(p in inputs){var x=0;var y=0;val a=old(p){x++;true};val b=next(p){y++;true};check(equal(a,b)&&x==y);outputs+=a.size;calls+=x}
        var cancellations=0
        for(p in inputs.filterIndexed{i,_->i%13==0})for(limit in listOf(0,1,3,10,40,120,500)){
            var x=0;var y=0;val a=old(p){++x<=limit};val b=next(p){++y<=limit};check(equal(a,b)&&x==y);cancellations++
        }
        println("$lang ${inputs.size} exact real spelling searches with $outputs bit-exact results and $calls callback count; $cancellations exact cancellation search/callback pairs")
        val a:(Probe)->Int={old(it){true}.sumOf{c->c.text.length}};val b:(Probe)->Int={next(it){true}.sumOf{c->c.text.length}}
        val short=inputs.filter{it.word.length in 3..7&&it.word.all(Char::isLetter)}.take(16)
        val long=inputs.filter{it.word.length in 8..24&&it.word.all(Char::isLetter)}.take(16)
        measure("$lang short spelling",a,b,short);measure("$lang long spelling incl rare suffix",a,b,long)
    }
    println("sink=$sink")
}
