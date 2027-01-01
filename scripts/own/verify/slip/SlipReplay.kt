package ly.anoma.hex.keyboard

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private data class Probe(val typed:String,val meant:String)
private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun warmed(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val ns=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return ns/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>){
    check(cases.isNotEmpty()&&cases.all{a(it)==b(it)})
    val repeat=(30000/cases.size).coerceIn(1,100)
    repeat(3){warmed(a,cases,repeat);warmed(b,cases,repeat)}
    val old=ArrayList<Pair<Double,Double>>();val next=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){old+=warmed(a,cases,repeat);next+=warmed(b,cases,repeat)}else{next+=warmed(b,cases,repeat);old+=warmed(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val x=med(old.map{it.first});val y=med(next.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/op ${x.roundToLong()}/${y.roundToLong()} (x${"%.2f".format(Locale.ROOT,x/y)}), allocated bytes/op ${med(old.map{it.second}).roundToLong()}/${med(next.map{it.second}).roundToLong()}")
    println("  old_ns="+old.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+next.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val a:(Probe)->Int={SlipPrevious.of(it.typed,it.meant).ordinal};val b:(Probe)->Int={Slip.of(it.typed,it.meant).ordinal}
    check(Slip.entries.map{it.name}==SlipPrevious.entries.map{it.name})
    val alphabet=listOf("a","b","'"," ","é")
    var current=listOf("");val shorter=ArrayList<String>().apply{add("")}
    repeat(4){current=current.flatMap{prefix->alphabet.map{prefix+it}};shorter+=current}
    var count=0
    for(x in shorter)for(y in shorter){val p=Probe(x,y);check(a(p)==b(p));count++}
    println("$count exhaustive synthetic strings over five symbols, lengths0..4, exact slip categories")
    val unicode=listOf("", "é", "e\u0301", "ÑOÑO", "n\u0303on\u0303o", "İ ı I i", "ẞ ß SS", "Σ σ ς", "ΟΣ Σ", "أَبْجَدِيَّة", "東京 １２３", "𐐀𐐨", "漢字ー", "👋 café", "a\u200Db", "a\u00A0b", "a\n\tb", "ABC_123", "can’t", "can’t’s", "A𐐀B", "\uD800a", "a\uDC00")
    for(x in unicode)for(y in unicode)check(a(Probe(x,y))==b(Probe(x,y)))
    val random=java.util.Random(11442L)
    val synthetic=(0 until 5000).map{
        val n=4+random.nextInt(29);buildString{repeat(n){append('a'+random.nextInt(26))}}
    }
    val single=ArrayList<Probe>();val mixed=ArrayList<Probe>()
    for(w in synthetic){
        val i=random.nextInt(w.length);val short=w.removeRange(i,i+1)
        single+=Probe(short,w);single+=Probe(w,short)
        val at=random.nextInt(w.length-1)
        val swap=buildString{append(w,0,at);append(w[at+1]);append(w[at]);append(w,at+2,w.length)}
        mixed+=Probe(w,swap);mixed+=Probe(w,w.replaceRange(i,i+1,"z"));mixed+=Probe(w,w.uppercase(Locale.ROOT))
        mixed+=Probe(w,w.replaceRange(i,i+1,"qz"));mixed+=Probe(w,w.reversed());mixed+=Probe(w,"$w' ")
    }
    check(single.all{a(it)==b(it)}&&mixed.all{a(it)==b(it)})
    println("${unicode.size*unicode.size} Unicode boundary +${single.size+mixed.size} deterministic synthetic edit comparisons exact")
    measure("Single extra/missing letter",a,b,single.take(2500))
    measure("Mixed synthetic correction categories",a,b,mixed.take(2500))
    println("sink=$sink")
}
