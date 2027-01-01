package ly.anoma.hex.speech

import java.io.File
import java.lang.management.ManagementFactory
import com.sun.management.ThreadMXBean
import java.util.Locale
import kotlin.math.roundToLong

/** Exact production class replay on generated public app assets; no editor,
 * real typing history, private content, microphone or network. */
private data class Sample(val prefix: String, val context: String)
private class PairOfReaders(
    val old: (String, String) -> List<String>,
    val new: (String, String) -> List<String>
)
private var sink = 0L
private val alloc = ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread = Thread.currentThread().threadId()
private fun allocated() = alloc?.takeIf { it.isThreadAllocatedMemorySupported && it.isThreadAllocatedMemoryEnabled }
    ?.getThreadAllocatedBytes(thread) ?: -1L
private fun timed(reader: (String,String) -> List<String>, cases: List<Sample>, repeat: Int): Pair<Double,Double> {
    val beforeBytes = allocated();val before = System.nanoTime()
    repeat(repeat) {
        for (one in cases) {
            val result = reader(one.prefix, one.context)
            sink += result.size + (result.firstOrNull()?.length ?: 0)
        }
    }
    val elapsed = System.nanoTime() - before
    val afterBytes = allocated()
    val count = (cases.size * repeat).toDouble()
    return elapsed / count to if (beforeBytes >= 0 && afterBytes >= beforeBytes) (afterBytes - beforeBytes) / count else -1.0
}
private fun benchmark(name:String, readers:PairOfReaders, cases:List<Sample>) {
    check(cases.isNotEmpty())
    for(case in cases) check(readers.old(case.prefix,case.context) == readers.new(case.prefix,case.context)) {
        "$name deterministic parity failed on public/synthetic prefix ${case.prefix}"
    }
    val repeat=(30_000 / cases.size).coerceIn(1,100)
    repeat(3) { timed(readers.old,cases,repeat);timed(readers.new,cases,repeat) }
    val old=ArrayList<Pair<Double,Double>>();val next=ArrayList<Pair<Double,Double>>()
    repeat(9) { round ->
        if(round%2==0){old+=timed(readers.old,cases,repeat);next+=timed(readers.new,cases,repeat)}
        else{next+=timed(readers.new,cases,repeat);old+=timed(readers.old,cases,repeat)}
    }
    fun median(list:List<Double>)=list.sorted()[list.size/2]
    val a=median(old.map { it.first });val b=median(next.map { it.first })
    val x=median(old.map { it.second });val y=median(next.map { it.second })
    println("$name cases=${cases.size} calls/round=${cases.size*repeat} ns/op median old/new ${a.roundToLong()}/${b.roundToLong()} (x${"%.2f".format(Locale.ROOT,a/b)}); allocated bytes/op ${x.roundToLong()}/${y.roundToLong()}; nine alternating timed rounds")
    println("  old_ns=" + old.map{it.first.roundToLong()}.joinToString(",") + " new_ns=" + next.map{it.first.roundToLong()}.joinToString(","))
}
fun main(args:Array<String>) {
    if (alloc?.isThreadAllocatedMemorySupported == true && !alloc.isThreadAllocatedMemoryEnabled)
        alloc.isThreadAllocatedMemoryEnabled = true
    val asset=File(args[0])
    val oldPacks=asset.useLines { VocabularyPacksPrevious.parse(it) }
    val packs=asset.useLines { VocabularyPacks.parse(it) }
    val generic="A synthetic ordinary message for a local benchmark. " + "The quick brown fox jumps over the lazy dog. ".repeat(6)
    val noMatch=(0 until 1200).map { Sample("zzqqw" + ('a'+it%26) + ('a'+(it/26)%26) + ('a'+(it/676)%26), generic) }
    val oldEmpty=VocabularyPacksPrevious.TypingTerms(emptyList());val newEmpty=VocabularyPacks.TypingTerms(emptyList())
    benchmark("No packs selected",PairOfReaders(oldEmpty::completions,newEmpty::completions),noMatch)
    for(lang in listOf("en","es")){
        val oldSelected=oldPacks.filter{it.speaks(lang)};val selected=packs.filter{it.speaks(lang)}
        val old=VocabularyPacksPrevious.TypingTerms(oldSelected)
        val new=VocabularyPacks.TypingTerms(selected)
        check(old.size==new.size)
        val matched=LinkedHashSet<Sample>()
        for(pack in selected) {
            val topical=pack.near.sorted().take(7).joinToString(" ")
            for(term in pack.terms){
                if(term.length !in 5..32 || !term.first().isLetter() || !term.last().isLetter() ||
                    term.any { !it.isLetter() && it!='\'' })continue
                val prefix=VocabularyPacks.key(term)
                for(n in 4..minOf(8,prefix.length)){
                    val p=prefix.take(n)
                    matched+=Sample(p,topical)
                    matched+=Sample(p,generic)
                    if(n==4)matched+=Sample(p,"Árbol, café. d’Artagnan; " + topical)
                }
            }
        }
        val both=PairOfReaders(old::completions,new::completions)
        check(noMatch.all{old.completions(it.prefix,it.context).isEmpty()})
        benchmark("$lang all packs, guaranteed misses",both,noMatch)
        // Every public prefix/topic combination has exact semantic parity.
        for(one in matched)check(old.completions(one.prefix,one.context)==new.completions(one.prefix,one.context)) {
            "$lang public prefix/context parity failed"
        }
        println("$lang public exact parity ${matched.size} prefix/context pairs, ${selected.size} packs, ${old.size} indexed terms")
        // A nonempty immutable known-word filter excludes the same public
        // terms before both indexes are built, just as the real model does.
        val known=selected.flatMap{it.terms}.map{VocabularyPacks.key(it)}.distinct().take(250).toSet()
        val withKnownOld=VocabularyPacksPrevious.TypingTerms(oldSelected){it in known}
        val withKnownNew=VocabularyPacks.TypingTerms(selected){it in known}
        check(withKnownOld.size==withKnownNew.size)
        matched.take(3000).forEach {
            check(withKnownOld.completions(it.prefix,it.context)==withKnownNew.completions(it.prefix,it.context))
        }
        // Deterministic stride samples every part of the full corpus without
        // letting a massive timing loop dominate the shared build machine.
        val stride=(matched.size/2500).coerceAtLeast(1)
        val sample=matched.filterIndexed { i,_ -> i%stride==0 }.take(2500)
        benchmark("$lang mixed real prefixes",both,sample)
    }
    val letters=(0 until 140).map { "Zzqv"+('a'+it/26)+('a'+it%26) }
    val oldA=VocabularyPacksPrevious.Pack("a","en","fixture","fixture",setOf("matrix","engine"),letters,emptyList())
    val oldB=VocabularyPacksPrevious.Pack("b","en","fixture","fixture",setOf("ocean","reef"),letters.map{it.lowercase(Locale.ROOT)},emptyList())
    val newA=VocabularyPacks.Pack("a","en","fixture","fixture",setOf("matrix","engine"),letters,emptyList())
    val newB=VocabularyPacks.Pack("b","en","fixture","fixture",setOf("ocean","reef"),letters.map{it.lowercase(Locale.ROOT)},emptyList())
    val oldRank=VocabularyPacksPrevious.TypingTerms(listOf(oldA,oldB))
    val newRank=VocabularyPacks.TypingTerms(listOf(newA,newB))
    for(p in listOf("zzqv","zzqva","zzqvab","zzqvzz","zzQV","zzqv-")){
        for(c in listOf("matrix engine","ocean reef","reef matrix","",generic)){
            check(oldRank.completions(p,c)==newRank.completions(p,c))
        }
    }
    println("Exact contextual scores, lexicographic ties, and 96-eligible cap adversarial synthetic fixture passed; sink=$sink")
}
