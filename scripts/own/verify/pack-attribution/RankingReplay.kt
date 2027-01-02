package ly.anoma.hex.keyboard

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale
import ly.anoma.hex.speech.VocabularyPacks
import ly.anoma.hex.typing.*

/** Run against each actual ordinary compiled Kotlin app jar, using the shipped
 * models and public pack index with the real known-word filter and actual
 * rankedStrip diagnostics enabled. Compare digests of every exact ranked slot,
 * cost bits, correction, and ordered event map (not just summary counts). */
private data class Case(val pack:VocabularyPacks.Pack,val prefix:String,val before:String)
private fun grid(lang:String):KeyGrid {
    val rows=KeyboardLetters.rows(lang);val max=rows.maxOf{it.length}
    val keys=HashMap<Char,KeyPoint>()
    for((y,row)in rows.withIndex())for((x,c)in row.withIndex())if(c.isLetter())keys[c]=KeyPoint(((max-row.length)/2.0+x+.5)*40,(y+.5)*56)
    return KeyGrid(keys,40.0,56.0,KeyRect(64.0,212.0,304.0,257.0))
}
private fun index(model:TypingModel,packs:List<VocabularyPacks.Pack>)=VocabularyPacks.TypingTerms(packs){model.index(it)>=0||model.known(it)}
private fun typed(decoder:SpatialDecoder,grid:KeyGrid,c:Case):TypingWord {
    val w=TypingWord(decoder,true);w.reset(c.before)
    for(ch in c.prefix){val key=grid.centres.getValue(ch);w.letter(ch.toString(),key.x,key.y,grid)}
    return w
}
private val bean=ManagementFactory.getThreadMXBean() as ThreadMXBean
fun main(args:Array<String>){
    bean.isThreadAllocatedMemoryEnabled=true;val thread=Thread.currentThread().threadId()
    val asset=File(args[0]);val all=File(asset,"packs/packs.tsv").useLines{VocabularyPacks.parse(it)}
    for(lang in listOf("en","es")){
        val model=TypingModel.file(File(asset,"typing/$lang.hextm"),lang);val grid=grid(lang)
        val selected=all.filter{it.speaks(lang)};val idx=index(model,selected)
        val full=SpatialDecoder(model).also{it.packTerms=idx};val none=SpatialDecoder(model)
        val cases=ArrayList<Case>();val seen=HashSet<Triple<String,String,String>>()
        outer@for(pack in selected){
            if(pack.near.isEmpty())continue
            val before=pack.near.sorted().take(3).joinToString(" ")+" "
            for(term in pack.terms){
                val word=term.lowercase(Locale.ROOT)
                if(word.length !in 6..18||!word.all(Char::isLetter))continue
                val prefix=word.take(4)
                if(prefix.any{it !in grid.centres}||idx.completions(prefix,before).none{it.equals(term,true)}||!seen.add(Triple(pack.id,prefix,before)))continue
                cases.add(Case(pack,prefix,before));if(cases.size>=144)break@outer
            }
        }
        check(cases.size==144)
        val subs=cases.map{it.pack}.distinctBy{it.id}.associate{it.id to SpatialDecoder(model).also{d->d.packTerms=index(model,listOf(it))}}
        val digest=MessageDigest.getInstance("SHA-256");val timings=ArrayList<Long>();val bytes=ArrayList<Long>()
        var actualSlots=0;var actualEvents=0;var allVisible=0;var subsetVisible=0;var noneVisible=0
        fun add(value:Any?){digest.update(value.toString().toByteArray(Charsets.UTF_8));digest.update(0)}
        for(round in -4..6)for(c in cases){
            val w=listOf(typed(none,grid,c),typed(full,grid,c),typed(subs.getValue(c.pack.id),grid,c))
            val corrections=w.map{it.replacement()};check(corrections.distinct().size==1)
            for(i in w.indices){
                var trace=emptyMap<String,Long>()
                val a=bean.getThreadAllocatedBytes(thread);val t=System.nanoTime()
                val ranked=w[i].rankedStrip(false,true,null,{trace=it.toMap()}){true}
                val elapsed=System.nanoTime()-t;val allocated=bean.getThreadAllocatedBytes(thread)-a
                if(round>=0&&i==1){timings.add(elapsed);bytes.add(allocated)}
                val vis=ranked.any{it.slot.pack}
                if(round==0){
                    when(i){0->if(vis)noneVisible++;1->if(vis)allVisible++;2->if(vis)subsetVisible++}
                    add(c.pack.id);add(c.prefix);add(c.before);add(i);add(corrections[i])
                    for(r in ranked){add(r.slot.text);add(r.slot.kind);add(r.slot.pack);add(r.cost.toRawBits());add(r.alternative);actualSlots++}
                    for((k,v)in trace){add(k);add(v);actualEvents++}
                    add("case complete")
                }
            }
        }
        fun pct(values:List<Long>,p:Int)=values.sorted()[(values.size*p-1)/100]
        println("$lang exact_digest=${HexFormat.of().formatHex(digest.digest())} cases=${cases.size} ranked_slots=$actualSlots diagnostic_fields=$actualEvents all_visible=$allVisible subset_visible=$subsetVisible none_visible=$noneVisible samples=${timings.size}")
        println("$lang diagnostics-enabled all-pack host ns p50/p95/p99 ${pct(timings,50)}/${pct(timings,95)}/${pct(timings,99)}; allocated B p50/p95 ${pct(bytes,50)}/${pct(bytes,95)}")
    }
}
