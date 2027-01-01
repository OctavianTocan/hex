package ly.anoma.hex.speech

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

/** Focused Unicode normalization replay: real pack asset, public rule words,
 * artificial contexts, and no editor, personal entries or retained history. */
private var keySink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val currentThread=Thread.currentThread().threadId()
private fun bytes()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}
    ?.getThreadAllocatedBytes(currentThread)?:-1L
private fun round(f:(String)->String,inputs:List<String>,repeat:Int):Pair<Double,Double>{
    val initial=bytes();val started=System.nanoTime()
    repeat(repeat){for(input in inputs)keySink+=f(input).length}
    val ns=System.nanoTime()-started;val end=bytes();val n=(inputs.size*repeat).toDouble()
    return ns/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,inputs:List<String>){
    val old=VocabularyPacksPrevious::key;val next=VocabularyPacks::key
    check(inputs.all{old(it)==next(it)})
    val repeat=(30_000/inputs.size).coerceIn(1,100)
    repeat(3){round(old,inputs,repeat);round(next,inputs,repeat)}
    val a=ArrayList<Pair<Double,Double>>();val b=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){a+=round(old,inputs,repeat);b+=round(next,inputs,repeat)}
        else{b+=round(next,inputs,repeat);a+=round(old,inputs,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val x=med(a.map{it.first});val y=med(b.map{it.first})
    println("$label ${inputs.size} cases, ${inputs.size*repeat} calls/round, nine alternating rounds ns/op ${x.roundToLong()}/${y.roundToLong()} (x${"%.2f".format(Locale.ROOT,x/y)}), allocated bytes/op ${med(a.map{it.second}).roundToLong()}/${med(b.map{it.second}).roundToLong()}")
    println("  old_ns="+a.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+b.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val file=File(args[0]);val previous=file.useLines{VocabularyPacksPrevious.parse(it)};val packs=file.useLines{VocabularyPacks.parse(it)}
    val keys=LinkedHashSet<String>()
    for(pack in packs){keys+=pack.name;keys+=pack.near;keys+=pack.terms
        for(rule in pack.rules){keys+=rule.key;keys+=rule.written}}
    val boundary=listOf("", " ", "...", "'", "’", "a''b", "A’B", "A'B", "abc123", "\u0301\u0308", "é", "e\u0301", "ña", "n\u0303a", "İ ı I i", "ẞ ß SS", "Σ σ ς", "ΟΣ Σ", "أَبْجَدِيَّة", "東京 １２３", "𐐀𐐨", "漢字ー", "👋 café", "a\u200Db", "a\u00A0b", "a\n\tb", "ABC_123", "www.example.test", "can’t", "can’t’s", "A𐐀B", "\uD800a", "a\uDC00")
    for(a in boundary)for(b in boundary){keys+=a;keys+="$a-$b";keys+="$a $b";keys+="$a$b"}
    check(keys.all{VocabularyPacksPrevious.key(it)==VocabularyPacks.key(it)})
    println("Exact normalization parity on ${keys.size} public asset and synthetic Unicode/boundary strings")
    val prefix=keys.filter{it.length in 4..20}.filterIndexed{i,_->i%5==0}.take(2500)
    measure("Public/synthetic keys",prefix)
    val contexts=(0 until 1500).map{i->(boundary[i%boundary.size]+" "+"Public artificial context, ordinary sentence with another word. ".repeat(4)+boundary[(i/11)%boundary.size]).takeLast(250)}
    measure("Synthetic 250-char context",contexts)
    for(lang in listOf("en","es")){
        val old=VocabularyPacksPrevious.Index(previous.filter{it.speaks(lang)})
        val next=VocabularyPacks.Index(packs.filter{it.speaks(lang)})
        val probes=ArrayList<Pair<String,Set<String>>>()
        for(pack in packs.filter{it.speaks(lang)})for(rule in pack.rules.take(3)){
            val topic=pack.near.sorted().take(6).joinToString(" ")
            val phrase=rule.key
            probes+= "$topic $phrase." to emptySet()
            probes+= "$topic ${phrase.uppercase(Locale.ROOT)}’s" to emptySet()
            probes+= "$topic $phrase https://example.test/$phrase" to setOf(VocabularyPacksPrevious.key(rule.written))
        }
        for((input,own) in probes)check(old.apply(input,lang,own)==next.apply(input,lang,own))
        println("$lang actual dictation pack rewrite parity ${probes.size} public/synthetic probes (topic, punctuation, possessive, protection)")
    }
    println("sink=$keySink")
}
