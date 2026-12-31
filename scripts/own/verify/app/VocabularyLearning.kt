package ly.anoma.hex.verify

import java.io.File
import ly.anoma.hex.speech.VocabularyPacks
import ly.anoma.hex.typing.*
import ly.anoma.hex.own.Habits
import ly.anoma.hex.keyboard.CorrectionTrace
import org.json.JSONObject

/** Actual shipped model, terms and decoder. Legacy path reconstructed only from the shipped data and the former
 * pack->PersonalWords wiring, never user examples or text. The new pack index is never personal. */
internal object VocabularyLearning {
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args[0]);val out=File(args[1]).apply{mkdirs()}
        val packs=File(assets,"packs/packs.tsv").useLines{VocabularyPacks.parse(it)}
        var cases=0;var prevented=0;var priorMisses=0
        for(lang in listOf("en","es")){
            val model=TypingModel.file(File(assets,"typing/$lang.hextm"),lang)
            val selected=packs.filter{it.speaks(lang)}
            val baseline=SpatialDecoder(model)
            val oldBegan=System.nanoTime()
            val old=SpatialDecoder(model).also{decoder->
                val former=selected.flatMap{it.terms}.flatMap{it.split(' ','-')}.filter{w->w.length>=3&&w.all{it.isLetter()||it=='\''}}.distinct()
                decoder.personal=PersonalWords(model,PersonalWords.newTo(model,former),emptyMap())
            }
            val oldBuild=(System.nanoTime()-oldBegan)/1000000
            val newBegan=System.nanoTime()
            val corrected=SpatialDecoder(model).apply{packTerms=VocabularyPacks.TypingTerms(selected){model.index(it)>=0||model.known(it)}}
            val newBuild=(System.nanoTime()-newBegan)/1000000
            val subset=SpatialDecoder(model).apply{packTerms=VocabularyPacks.TypingTerms(selected.take(5)){model.index(it)>=0||model.known(it)}}
            val grid=Typing(assets).grid
            fun correction(decoder:SpatialDecoder,word:String,context:String):String?{
                val w=TypingWord(decoder,true);w.reset(context)
                for(c in word){val at=grid.centres[c];if(at==null)w.hardwareLetter(c.toString())else w.letter(c.toString(),at.x,at.y,grid)}
                return w.replacement()
            }
            val known=old.personal!!.words.map{it.lowercase()}.distinct().filter{it.length in 3..16&&it.all{c->c in grid.centres}}
            // Every old untrusted protected term is absent from the trusted lexicon now, then sample actual corrections.
            for(word in known){check(corrected.personal?.owns(word)!=true);check(subset.personal?.owns(word)!=true);prevented++}
            val examples=known.take(1800)+if(lang=="en")listOf("teh","adn","dont","doesnt","becuase","wierd","thier","recieve","goverment","tommorow")else listOf("holaa","porqe","gracais","aver","qe","tamben","entoncs")
            val begin=System.nanoTime();for(w in examples.distinct()){
                val context=if(lang=="en")"I think that " else "Creo que "
                val expected=correction(baseline,w,context)
                check(correction(corrected,w,context)==expected){"all packs changed built-in correction $lang/$w"}
                check(correction(subset,w,context)==expected){"subset packs changed built-in correction $lang/$w"}
                val previous=correction(old,w,context)
                if(expected!=null&&expected!=w&&previous!=expected)priorMisses++
                cases++
            }
            println("$lang packs=${selected.size}, old protected unknown tokens=${known.size}, new contextual single terms=${corrected.packTerms!!.size}, legacy/new cold index ${oldBuild}ms/${newBuild}ms (host, not device), all/subset/no actual correction parity; ${(System.nanoTime()-begin)/1000000}ms")
        }
        val a=VocabularyPacks.Pack("lab","en","test","fixture",setOf("matrix","engine"),listOf("Qubexor","red Xerop","Hyphen-Fragment"),emptyList())
        val ra=VocabularyPacks.Pack("ra","en","fixture","one",setOf("matrix","engine"),emptyList(),listOf(VocabularyPacks.Rule("labexample","LabExample",2)))
        val rb=VocabularyPacks.Pack("rb","en","fixture","two",setOf("ocean","reef"),emptyList(),listOf(VocabularyPacks.Rule("labexample","LabExample",2)))
        val joined=VocabularyPacks.Index(listOf(ra,rb))
        check(joined.apply("matrix ocean labexample","en")=="matrix ocean labexample")
        check(joined.apply("matrix engine labexample","en")=="matrix engine LabExample")
        check(joined.apply("ocean reef labexample","en")=="ocean reef LabExample")
        val terms=VocabularyPacks.TypingTerms(listOf(a))
        check(terms.completions("qube","matrix engine ")==listOf("Qubexor"))
        check(terms.completions("qube","ordinary text ").isEmpty());check(terms.completions("qubexo","")==listOf("Qubexor"))
        check(terms.completions("xero","matrix ").isEmpty());check(terms.completions("frag","matrix ").isEmpty())
        val model=TypingModel.file(File(assets,"typing/en.hextm"),"en")
        val esModel=TypingModel.file(File(assets,"typing/es.hextm"),"es")
        val esPack=VocabularyPacks.Pack("eslab","es","fixture","es",setOf("motor","matriz"),listOf("Zivqores"),emptyList())
        val grid=Typing(assets).grid
        fun strip(word:TypingWord,prefix:String,before:String):List<Suggestion>{word.reset(before);for(c in prefix){val at=grid.centres.getValue(c);word.letter(c.toString(),at.x,at.y,grid)};return word.strip(false,true)}
        fun newWord(m:TypingModel,items:List<VocabularyPacks.Pack>)=TypingWord(SpatialDecoder(m).apply{packTerms=VocabularyPacks.TypingTerms(items.filter{it.speaks(m.language)})},true)
        check(strip(newWord(model,listOf(a,esPack)),"qube","matrix engine ").any{it.text.equals("Qubexor",true)&&it.pack})
        check(strip(newWord(esModel,listOf(a,esPack)),"zivq","motor matriz ").any{it.text.equals("Zivqores",true)&&it.pack})
        check(strip(newWord(model,listOf(a,esPack)),"zivqor","motor matriz ").none{it.pack&&it.text.equals("Zivqores",true)})
        // Actual engine binds NO_PERSONALIZED_LEARNING to both learning and measurement gates, even when the user opted in.
        ly.anoma.hex.own.KeyboardStats.configure(true);CorrectionTrace.configure(true)
        var learned=0;var measured=0
        repeat(2){
            val way=Typing.Way("protected synthetic restart",true,false,33,"es",emptyList())
            val run=Typing(assets).Run(way,"",0,options=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
                learning={_,_->learned++},measured={measured++}){learnWords=true}
            check(!run.engine.learnsTyping&&!run.engine.measureField())
            run.take(Typing.Type("zivqorlex"));run.engine.pickSuggestion("zivqorlex");run.take(Typing.Space)
            check(learned==0&&measured==0)
        }
        ly.anoma.hex.own.KeyboardStats.configure(false);CorrectionTrace.configure(false)
        val habitFile=File(out,"habits-vocabulary-test.tsv");habitFile.delete()
        val ctor=Habits::class.java.getDeclaredConstructor(TypingModel::class.java,File::class.java).apply{isAccessible=true}
        fun new()=ctor.newInstance(model,habitFile)
        val h=new()
        for(i in 0 until 25)h.wrote(null,null,"zzsynthetic${('a'+i)}")
        // Threshold must schedule an actual write even for unknown-only runs, before explicit save or editor closure.
        repeat(50){if(!habitFile.exists())Thread.sleep(20)}
        check(habitFile.exists()&&habitFile.readText().lineSequence().count{it.startsWith("?\t")}==25)
        val again=new();Habits::class.java.getDeclaredMethod("load").apply{isAccessible=true}.invoke(again)
        check(again.counts().pending==25);check(!again.wrote(null,null,"zzsynthetica"));check(again.wrote(null,null,"zzsynthetica"));check(again.wrote(null,null,"zzsynthetica"))
        again.slipped("zzsynthetica","hello");again.wrote(null,null,"hello");again.save();Habits.saveNow()
        val final=new();Habits::class.java.getDeclaredMethod("load").apply{isAccessible=true}.invoke(final)
        check(final.meant("zzsynthetica")?.first=="hello");check(final.counts().words>=1);check(final.counts().fixes==1)
        // Invalid, alphabet, blocked, known and eligible remain separate without logging the word.
        for((typed,reason) in listOf("2" to LearnedWords.Reason.SHAPE,"ñana" to LearnedWords.Reason.ALPHABET,"nope" to LearnedWords.Reason.BLOCKED,"hello" to LearnedWords.Reason.KNOWN,"Qubexor" to LearnedWords.Reason.ELIGIBLE)){
            check(LearnedWords.inspect(typed,"", {model.code(it)!=0},{it.equals("hello",true)},{it=="nope"}).reason==reason)
        }
        // A report uses only emitted linked episode IDs; an old unlinked undo is not construed as an outcome.
        fun row(reason:CorrectionTrace.Reason,id:String="")=JSONObject().put("reason",reason.name).put("episode",id)
        val report=CorrectionTrace.report(listOf(row(CorrectionTrace.Reason.DECODER_OPPORTUNITY,"one"),row(CorrectionTrace.Reason.DECODER_CANDIDATE,"one"),row(CorrectionTrace.Reason.CORRECTION_ON_SPACE,"one"),row(CorrectionTrace.Reason.CORRECTION_UNDONE,"one"),row(CorrectionTrace.Reason.CORRECTION_UNDONE,"foreign")))
        check("linked immediate undos: 1" in report && "not ground-truth accuracy" in report)
        println("$prevented removed false trusted-word privileges; $cases all/subset/no correction comparisons, $priorMisses legacy differences; contextual suggestions, 25 unknown-only durable writes/reload, retry after threshold, manual fix reload, eligibility and anonymous outcome linkage: zero broken")
    }
}
