package ly.anoma.hex.verify

import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.io.File
import java.util.concurrent.Executor
import ly.anoma.hex.keyboard.InputConnectionTarget
import ly.anoma.hex.keyboard.KeyboardEngine
import ly.anoma.hex.own.DictionaryLoadPhase
import ly.anoma.hex.own.DictionaryLoadTiming
import ly.anoma.hex.own.TypingStats
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.VocabularyPacks
import ly.anoma.hex.typing.PersonalWords
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences

/** Actual compiled engine, immutable pack index and in-memory daily counters.
 * The fixture uses synthetic readers/preferences, no Android provider, editor
 * private text, performance file, or DB write. Suppress only the asynchronous
 * flush in this new host process; real production code is unchanged. */
internal object DictionaryLoadCheck {
    private val cls=TypingStats::class.java
    private fun field(name:String)=cls.getDeclaredField(name).apply{isAccessible=true}
    @Suppress("UNCHECKED_CAST")
    private fun pending()=field("pending").get(TypingStats) as MutableMap<Any,Long>
    private fun rows():Map<Pair<String,String>,Long> = pending().entries.associate{(cell,count)->
        fun prop(name:String)=cell.javaClass.getDeclaredField(name).apply{isAccessible=true}.get(cell) as String
        (prop("kind") to prop("name")) to count
    }
    private fun consent(token:TypingStats.Consent?){field("consent").set(TypingStats,token)}
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args[0]);val model=TypingModel.file(File(assets,"typing/en.hextm"),"en")
        var timingCases=0
        for(base in listOf(-100L,0L,1000L))for(q in 0L..4L)for(personal in 0L..4L)for(pack in 0L..4L)for(post in 0L..4L)for(cache in listOf(null,false,true)){
            val t=DictionaryLoadTiming(base,base+q,base+q+personal,base+q+personal+pack,base+q+personal+pack+post)
            val actual=t.details(true,cache)
            check(DictionaryLoadPhase.entries.map{it.value(actual)}==listOf(q,personal,pack,post))
            check(DictionaryLoadPhase.entries.sumOf{it.value(actual)!!}==t.total&&t.total==q+personal+pack+post)
            check(actual["packCacheHit"]==cache?.let{if(it)1L else 0L}&&actual["personalReaderPresent"]==1L&&actual["packReaderPresent"]==if(cache==null)0L else 1L)
            check(t.details(false,cache)["personalReaderPresent"]==0L);timingCases++
        }
        check(DictionaryLoadPhase.entries.all{it.value(emptyMap())==null&&it.value(mapOf(it.field to -1L))==null})

        val cache=VocabularyPacks.TypingIndexCache();var creates=0
        val pack=VocabularyPacks.Pack("lab","*","Science","Fixture",setOf("matrix"),listOf("Zyvqore"),emptyList())
        fun lookup(ids:Set<String>,lang:String)=cache.lookup(ids,lang){creates++;VocabularyPacks.TypingTerms(listOf(pack).filter{it.id in ids})}
        val noPacks=lookup(emptySet(),"en");check(!noPacks.cacheHit&&noPacks.terms.size==0)
        val repeated=lookup(emptySet(),"en");check(repeated.cacheHit&&repeated.terms===noPacks.terms)
        val one=lookup(setOf("lab"),"en");check(!one.cacheHit&&one.terms.size==1)
        val other=lookup(setOf("lab"),"es");check(!other.cacheHit&&other.terms!==one.terms)
        val hit=lookup(setOf("lab"),"en");check(hit.cacheHit&&hit.terms===one.terms&&creates==3)
        val changed=lookup(emptySet(),"en");check(!changed.cacheHit&&changed.terms!==noPacks.terms&&creates==4)

        field("scheduled").setBoolean(TypingStats,true)
        check(pending().isEmpty())
        val token=TypingStats.Consent()
        val keyboardField=Field("",0);val ime=Ime(keyboardField);val later=Later()
        val prefs=TypingPreferences(Memory()).also{it.learnWords=true;it.autoCapitalize=false}
        val jobs=ArrayDeque<Runnable>();val indexCache=VocabularyPacks.TypingIndexCache()
        var ids=emptySet<String>();var readCount=0;var packCount=0
        val decoder=SpatialDecoder(model)
        val engine=KeyboardEngine(InputConnectionTarget(ime),prefs,{Spoken.English},{"en"},{decoder},
            readPersonal={m->readCount++;Thread.sleep(4);PersonalWords(m,listOf("Zyvqore"),emptyMap(),1)},
            background=Executor{jobs.add(it)},clock={later.now},main=later,
            predictionSettings={error("The diagnostic fixture must not measure prediction settings")},
            readPacks={m->packCount++;Thread.sleep(3);indexCache.lookup(ids,m.language){VocabularyPacks.TypingTerms(listOf(pack).filter{it.id in ids})}})
        fun drain(){while(jobs.isNotEmpty())jobs.removeFirst().run()}
        fun start(options:Int=0){
            engine.startInput(EditorInfo().apply{inputType=InputType.TYPE_CLASS_TEXT;imeOptions=options;initialSelStart=0;initialSelEnd=0})
            engine.configureTyping();drain()
        }
        start();check(engine.measureField())
        check(readCount>0&&packCount==readCount&&pending().isEmpty())
        consent(token);ids=setOf("lab")
        repeat(2){engine.personalWordsChanged();check(jobs.isNotEmpty());Thread.sleep(5);drain()}
        val observed=rows();check(observed["learning_signal" to "Typing dictionary · loaded"]==2L)
        check(observed["diagnostic_latency_count" to "Typing dictionary · lexicon"]==2L)
        val entire=observed.getValue("diagnostic_latency_ms" to "Typing dictionary · lexicon")
        val partitions=DictionaryLoadPhase.entries.sumOf{phase->
            check(observed[phase.metric+"_count" to "en"]==2L)
            observed[phase.metric+"_ms" to "en"]?:0L
        }
        check(partitions==entire)
        check((observed["dictionary_queue_ms" to "en"]?:0)>=6&&(observed["dictionary_personal_ms" to "en"]?:0)>=4&&(observed["dictionary_pack_ms" to "en"]?:0)>=4)
        check(observed["dictionary_pack_lookup_count" to "en"]==2L&&observed["dictionary_pack_cache_hits" to "en"]==1L)
        check(observed["gauge_providerEntries" to "en"]==1L&&observed["gauge_packCandidates" to "en"]==1L)

        // Legacy total remains in the historical denominator, but no invented
        // zero stage/cache samples are added to the new breakdown.
        TypingStats.diagnostic("Typing dictionary","lexicon","loaded",mapOf("providerEntries" to 1L),80L,"en",token)
        val legacy=rows();check(legacy["diagnostic_latency_count" to "Typing dictionary · lexicon"]==3L&&legacy["diagnostic_latency_ms" to "Typing dictionary · lexicon"]==entire+80)
        check(DictionaryLoadPhase.entries.all{legacy[it.metric+"_count" to "en"]==2L}&&legacy["dictionary_pack_lookup_count" to "en"]==2L)
        engine.personalWordsChanged();consent(null);drain();check(rows()==legacy)
        // No flush or persistent database in the host fixture.
        pending().clear()
        consent(token);start(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);check(!engine.measureField())
        engine.personalWordsChanged();drain();check(pending().isEmpty())
        consent(null);check(pending().isEmpty())
        println("$timingCases exact monotonic phase/cache cases; actual cache selection/language miss/hit/invalidation identity PASS")
        println("Actual synthetic editor two dictionary reloads: one miss/one hit, two unchanged historical event samples, queue/read/resolution/post partition equals total ${entire}ms; legacy denominator preserved; revoked and no-personalized-learning excluded. Synthetic delays, no Android provider/DB or real device.")
    }
}
