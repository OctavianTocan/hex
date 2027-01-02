package ly.anoma.hex.typing

import java.io.File
import java.util.Locale
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.speech.VocabularyPacks
import org.junit.Assert.*
import org.junit.Test

class PackRankingEvidenceTest {
    private fun model(lang:String)=TypingModel.file(File("src/main/assets/typing/$lang.hextm"),lang)
    private fun grid(lang:String):KeyGrid {
        val rows=KeyboardLetters.rows(lang);val columns=rows.maxOf{it.length}
        return KeyGrid(buildMap{for((row,letters)in rows.withIndex())for((i,c)in letters.withIndex())if(c.isLetter())
            put(c,KeyPoint(((columns-letters.length)/2.0+i+.5)*40.0,(row+.5)*56.0))},40.0,56.0,KeyRect(64.0,212.0,304.0,257.0))
    }
    private fun typed(decoder:SpatialDecoder,grid:KeyGrid,prefix:String,before:String):TypingWord =TypingWord(decoder,true).apply{
        reset(before);for(c in prefix){val p=grid.centres.getValue(c);letter(c.toString(),p.x,p.y,grid)}
    }
    @Test fun exactPrefixQualificationAndEvidenceNeverContainTheWord(){
        val a=VocabularyPacks.Pack("lab","en","Science","fixture",setOf("matrix","engine"),listOf("Qubexor","red Xerop","Hyphen-Fragment"),emptyList())
        val b=VocabularyPacks.Pack("ocean","en","Science","fixture",setOf("reef"),listOf("Qubexora"),emptyList())
        val terms=VocabularyPacks.TypingTerms(listOf(a,b))
        var trace:Map<String,Long> = emptyMap()
        val visible=terms.offers("qube","matrix engine "){trace=it.counts}
        assertEquals(listOf("Qubexor"),visible.map{it.text});assertEquals(2,visible.single().contextHits)
        assertEquals(2L,trace["prefixMatches"]);assertEquals(1L,trace["contextRejected"]);assertEquals(1L,trace["qualified"])
        assertEquals(1L,trace["pack_lab_qualified"]);assertEquals(1L,trace["pack_ocean_matched"])
        assertTrue(trace.keys.none{it.contains("qube",true)||it.contains("matrix",true)||it.contains("engine",true)})
        assertTrue(visible.single().priority(false)>0.0);assertEquals(0.0,visible.single().priority(true),0.0)
        assertTrue(terms.offers("qube","ordinary text ").isEmpty());assertEquals(0.0,terms.offers("qubexo","").first().priority(false),0.0)
        assertEquals(terms.completions("qube","matrix engine "),visible.map{it.text})
    }
    @Test fun actualEnglishAndSpanishPacksAreOptionalSuggestionsNotAutomaticReplacements(){
        val all=File("src/main/assets/packs/packs.tsv").useLines{VocabularyPacks.parse(it)}
        for(lang in listOf("en","es")){
            val m=model(lang);val keys=grid(lang);val selected=all.filter{it.speaks(lang)}
            fun dictionary(packs:List<VocabularyPacks.Pack>)=VocabularyPacks.TypingTerms(packs){m.index(it)>=0||m.known(it)}
            val complete=dictionary(selected);val none=SpatialDecoder(m);val packed=SpatialDecoder(m).apply{packTerms=complete}
            var opportunities=0;var shownAll=0;var shownSubset=0
            loop@for(pack in selected){
                if(pack.near.isEmpty())continue
                val before=pack.near.sorted().take(3).joinToString(" ",postfix=" ")
                val subset=SpatialDecoder(m).apply{packTerms=dictionary(listOf(pack))}
                for(term in pack.terms){
                    val word=term.lowercase(Locale.ROOT)
                    if(word.length !in 6..18||word.any{!it.isLetter()})continue
                    val prefix=word.take(4)
                    if(prefix.any{it !in keys.centres}||complete.offers(prefix,before).none{it.text.equals(term,true)})continue
                    val baseline=typed(none,keys,prefix,before).replacement()
                    val one=typed(subset,keys,prefix,before);val many=typed(packed,keys,prefix,before)
                    assertEquals("$lang subset correction",baseline,one.replacement());assertEquals("$lang all correction",baseline,many.replacement())
                    val limited=one.strip(false,true);val full=many.strip(false,true)
                    assertFalse(full.any{it.pack&&it.kind!=Suggestion.Kind.Word});assertFalse(limited.any{it.pack&&it.kind!=Suggestion.Kind.Word})
                    if(full.any{it.pack})shownAll++;if(limited.any{it.pack})shownSubset++
                    if(++opportunities>=48)break@loop
                }
            }
            println("actual shipped $lang pack prefixes=$opportunities; all pack strips=$shownAll; one-pack strips=$shownSubset; correction parity")
            assertTrue("actual matched $lang fixtures",opportunities>=8);assertTrue("all packs visible $lang",shownAll>0);assertTrue("subset visible $lang",shownSubset>0)
        }
        val en=model("en");val enGrid=grid("en");val personal=SpatialDecoder(en).apply{
            this.personal=PersonalWords(en,listOf("Qubexal"),emptyMap())
            packTerms=VocabularyPacks.TypingTerms(listOf(VocabularyPacks.Pack("lab","en","test","fixture",setOf("matrix","engine"),listOf("Qubexor"),emptyList())))
        }
        val strip=typed(personal,enGrid,"qube","matrix engine ").strip(false,true)
        assertTrue(strip.any{it.text.equals("Qubexal",true)&&!it.pack})
    }
}
