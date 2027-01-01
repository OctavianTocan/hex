package ly.anoma.hex.speech

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong

private data class Probe(val text:String,val protected:Set<String> = emptySet())
private var outputSink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private fun round(f:(Probe)->String,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime()
    repeat(repeat){for(p in cases)outputSink+=f(p).length}
    val elapsed=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return elapsed/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->String,b:(Probe)->String,cases:List<Probe>){
    check(cases.isNotEmpty()&&cases.all{a(it)==b(it)})
    val repeat=(4000/cases.size).coerceIn(1,20)
    repeat(3){round(a,cases,repeat);round(b,cases,repeat)}
    val old=ArrayList<Pair<Double,Double>>();val next=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){old+=round(a,cases,repeat);next+=round(b,cases,repeat)}else{next+=round(b,cases,repeat);old+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val x=med(old.map{it.first});val y=med(next.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/op ${x.roundToLong()}/${y.roundToLong()} (x${"%.2f".format(Locale.ROOT,x/y)}), allocated bytes/op ${med(old.map{it.second}).roundToLong()}/${med(next.map{it.second}).roundToLong()}")
    println("  old_ns="+old.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+next.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val file=File(args[0]);val prior=file.useLines{VocabularyPacksPrevious.parse(it)};val packs=file.useLines{VocabularyPacks.parse(it)}
    for(lang in listOf("en","es")){
        val old=VocabularyPacksPrevious.Index(prior.filter{it.speaks(lang)})
        val next=VocabularyPacks.Index(packs.filter{it.speaks(lang)})
        val a:(Probe)->String={old.apply(it.text,lang,it.protected)};val b:(Probe)->String={next.apply(it.text,lang,it.protected)}
        val common=if(lang=="en")"Hello, I hope that you are having a good day. We can meet at the other place and then go back. This is just an artificial example of an ordinary sentence with a few everyday words. " else "Hola, espero que tengas un buen día. Podemos encontrarnos en el otro lugar y luego regresar. Este es solo un ejemplo artificial de una frase común con unas palabras cotidianas. "
        val ordinary=(0 until 500).map{i->Probe((common.repeat(3)+" $i. ").takeLast(250+i%230),if(i%3==0)setOf("artificial example","ejemplo artificial","common phrase")else emptySet())}
        val rich=ArrayList<Probe>()
        for(pack in packs.filter{it.speaks(lang)})for(rule in pack.rules){
            val topic=pack.near.sorted().take(7).joinToString(" ")
            val phrase=rule.key
            rich+=Probe("$topic $phrase. $common")
            rich+=Probe("$topic ${phrase.uppercase(Locale.ROOT)}’s, $phrase!",setOf(VocabularyPacksPrevious.key(rule.written)))
            rich+=Probe("$topic https://example.test/$phrase $phrase",setOf(VocabularyPacksPrevious.key(phrase)))
            if(' ' in phrase)rich+=Probe(topic+" "+phrase.replace(' ','.')+" "+phrase.replace(' ','-'))
        }
        check(rich.all{a(it)==b(it)})
        println("$lang actual public rule/topic/possessive/own/address/gap rewrite parity: ${rich.size} probes")
        val stride=(rich.size/500).coerceAtLeast(1)
        measure("$lang ordinary synthetic transcript",a,b,ordinary)
        measure("$lang rule-rich transcript",a,b,rich.filterIndexed{i,_->i%stride==0}.take(500))
    }
    // Synthetic intentionally adversarial phrase protection: an owned
    // longer phrase must consume its second token, despite no rule on its
    // first token, and possessive stems must still find their single rule.
    val rules=listOf(Triple("marker","Ribbon",0),Triple("leaf","Leafy",0),Triple("next leaf","NextLeaf",0),Triple("ribbon next","Joined",0))
    val older=VocabularyPacksPrevious.Pack("fixture","en","fixture","fixture",emptySet(),emptyList(),rules.map{VocabularyPacksPrevious.Rule(it.first,it.second,it.third)})
    val newer=VocabularyPacks.Pack("fixture","en","fixture","fixture",emptySet(),emptyList(),rules.map{VocabularyPacks.Rule(it.first,it.second,it.third)})
    val a=VocabularyPacksPrevious.Index(listOf(older));val b=VocabularyPacks.Index(listOf(newer))
    check(a.apply("unknown leaf","en",setOf("unknown leaf"))=="unknown leaf")
    check(b.apply("unknown leaf","en",setOf("unknown leaf"))=="unknown leaf")
    for(text in listOf("unknown leaf","marker's next","marker’s next leaf","leaf","x leaf","unknown next leaf","next.leaf","next-leaf","next  leaf","next\nleaf","next,leaf","a@b.test leaf","https://site.test/leaf")){
        for(own in listOf(emptySet(),setOf("unknown leaf"),setOf("unknown next leaf"),setOf("marker"),setOf("leafy"))){
            check(a.apply(text,"en",own)==b.apply(text,"en",own))
        }
    }
    val gaps=listOf("", " ", "  ", "\t", " \t ", "-", " - \t", ".", " . ", "\n", "\r", ",", "://", "@", "\u00a0", "–", "--", "\u200d")
    for(gap in gaps)for(tail in gaps){
        val text="marker${gap}next${tail}leaf; https://example.test/leaf  next${gap}leaf"
        for(own in listOf(emptySet(),setOf("marker next"),setOf("unknown leaf"),setOf("leafy"))){
            check(a.apply(text,"en",own)==b.apply(text,"en",own))
        }
    }
    println("Adversarial own phrase, possessive, chain, address and punctuation fixtures passed, ${gaps.size*gaps.size*4} additional gap pairs; sink=$outputSink")
}
