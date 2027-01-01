package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val activeThread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(activeThread)?:-1L
private fun round(f:(String)->Boolean,cases:List<String>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(word in cases)if(f(word))sink++}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(String)->Boolean,b:(String)->Boolean,cases:List<String>){
    check(cases.isNotEmpty()&&cases.all{a(it)==b(it)});val repeat=(30000/cases.size).coerceIn(1,100)
    repeat(3){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/lookup ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/lookup ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val old=TypingModelPrevious.file(file,lang);val next=TypingModel.file(file,lang)
        val valid=File(dir,"$lang.valid").useLines{lines->lines.map{it.substringBefore('\t')}.toList()}
        var comparisons=0
        fun inspect(word:String){check(old.validLiteral(word)==next.validLiteral(word)&&old.validCost(word)==next.validCost(word));comparisons++}
        for(word in valid)inspect(word)
        val unicode=listOf("", "é", "e\u0301", "ÑOÑO", "n\u0303on\u0303o", "İ ı I i", "ẞ ß SS", "Σ σ ς", "أَبْجَدِيَّة", "東京 １２３", "𐐀𐐨", "漢字ー", "👋 café", "a\u200Db", "a\u00A0b", "a\n\tb", "ABC_123", "can’t", "can’t’s", "A𐐀B", "\uD800a", "a\uDC00", "\u0000", "\t", "\n")
        for(a in unicode)for(b in unicode){inspect(a+b);inspect("$a $b");inspect("$a\t$b")}
        val misses=(0 until 5000).map{i->"zzqqv"+('a'+i%26)+('a'+(i/26)%26)+('a'+(i/676)%26)}
        for(word in misses)inspect(word)
        val extra=valid.filterIndexed{i,_->i%13==0}.take(5000)+misses+unicode
        check(extra.all{old.known(it)==next.known(it)})
        println("$lang actual public validation file ${valid.size} spellings, $comparisons exact validity/cost pairs plus ${extra.size} exact known-word queries including Unicode and synthetic misses")
        fun sample(words:List<String>):List<String>{val stride=(words.size/2500).coerceAtLeast(1);return words.filterIndexed{i,_->i%stride==0}.take(2500)}
        measure("$lang ASCII public hits",old::validLiteral,next::validLiteral,sample(valid.filter{it.all{c->c.code<128}}))
        val high=valid.filter{it.any{c->c.code>=128}}
        if(high.isNotEmpty())measure("$lang UTF-8 public hits",old::validLiteral,next::validLiteral,sample(high))
        measure("$lang synthetic ASCII misses",old::validLiteral,next::validLiteral,misses.take(2500))
    }
    println("sink=$sink")
}
