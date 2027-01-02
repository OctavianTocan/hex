package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import ly.anoma.hex.keyboard.DictationOutcomeTracker
import ly.anoma.hex.keyboard.InputConnectionTarget
import ly.anoma.hex.keyboard.KeyboardEngine
import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.own.TypingStats
import ly.anoma.hex.speech.OutcomeWords
import ly.anoma.hex.speech.SpeechMeasurement
import ly.anoma.hex.speech.SpeechOutcomeMetrics
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import java.io.File

/**
 * Exercises the exact compiled app classes, actual InputConnectionTarget/readWindow and the existing
 * synthetic Field, with an in-memory stats-only opt-in. The Android service/audio/OS IPC and SQLite
 * persistence are not simulated as production facts. Inspect the actual aggregate tally before IO.
 */
object DictationOutcomeReplay {
    private val consent=TypingStats::class.java.getDeclaredField("consent").apply{isAccessible=true}
    private val pendingField=TypingStats::class.java.getDeclaredField("pending").apply{isAccessible=true}
    @Suppress("UNCHECKED_CAST") private fun pending()=pendingField.get(TypingStats) as MutableMap<Any,Long>
    private fun reset(on:Boolean=true){synchronized(TypingStats){pending().clear();consent.set(TypingStats,if(on)TypingStats.Consent() else null)}}
    private fun rows():List<TypingStats.Tally> = synchronized(TypingStats){pending().map{(cell,count)->
        fun member(k:String)=cell.javaClass.getDeclaredField(k).apply{isAccessible=true}.get(cell)
        TypingStats.Tally(member("day") as Long,member("kind") as String,member("name") as String,count)
    }}
    private fun count(metric:String)=rows().filter{it.kind=="dictation_outcome_$metric"}.sumOf{it.count}
    private fun events(ending:String)=rows().filter{it.kind=="dictation_outcome_event"&&it.name.endsWith(ending)}.sumOf{it.count}
    private fun newOutcome(route:SpeechOutcomeMetrics.Route=SpeechOutcomeMetrics.Route.Keyboard)=
        checkNotNull(SpeechOutcomeMetrics.start(route)).also{it.model("Synthetic-model","es")}
    private val phrase="uno dos tres"
    private val left="Antes: "
    private val right=" Después."
    private class Draft(val prefix:String=left,val suffix:String=right){
        val field=Field(prefix+phrase+suffix,prefix.length+phrase.length)
        val ime=Ime(field)
        val target=InputConnectionTarget(ime)
        var at=0L
        var eligible=true
        val tracker=DictationOutcomeTracker(target,{at},{eligible})
        fun start():SpeechOutcomeMetrics=newOutcome().also{tracker.inserted(it,phrase,phrase,field.from,target.connectionToken,false)}
        fun change(value:String,time:Long){at=time;field.rewrite(prefix+value+suffix,prefix.length+value.length);tracker.observe(field.from,field.to)}
        fun end(time:Long=20_000){at=time;tracker.observe(field.from,field.to)}
    }
    private fun trackedCases(sdk:Int):Int{
        Build.VERSION.SDK_INT=sdk
        var cases=0
        reset();Draft().run{
            start();change("uno cuatro",1000);end()
            check(events("terminal Observed")==1L){"SDK $sdk numeric trace: ${rows()}"}
            check(count("Commit_committedWords")==3L&&count("Observed_afterRemovedWords")==1L&&count("Observed_afterReplacedWords")==1L&&count("Observed_afterRetainedWords")==1L)
            check(count("Observed_fullWindow")==1L)
        };cases++
        reset();Draft("", "").run{
            start();change("uno dos tres continuing",1000);end()
            check(count("Observed_afterAddedWords")==1L&&count("Observed_afterRetainedWords")==3L)
            check(count("Observed_afterRemovedWords")==0L&&count("Observed_afterReplacedWords")==0L)
        };cases++
        reset();Draft("", "").run{
            start();change("",1000)
            check(events("terminal Partial")==1L&&count("Partial_afterRemovedWords")==0L&&!tracker.watching)
        };cases++
        reset();Draft("", "").run{
            start();change("unrelated field",1000)
            check(events("terminal Partial")==1L&&count("Partial_afterReplacedWords")==0L&&!tracker.watching)
        };cases++
        reset();Draft("", "").run{
            start();at=500;tracker.deleteRequested();change("",1000)
            check(events("terminal Observed")==1L&&count("Observed_afterRemovedWords")==3L&&count("Observed_fullWindow")==0L)
        };cases++
        reset();Draft().run{
            start();at=500;tracker.undone();tracker.undone()
            check(events("terminal Observed")==1L&&count("Observed_afterRemovedWords")==3L&&count("Observed_verifiedUndo")==1L)
        };cases++
        reset();Draft().run{
            start();at=21_000;val reads=field.snapshotsRead;field.rewrite("new document");tracker.observe(field.from,field.to)
            check(field.snapshotsRead==reads&&!tracker.watching&&events("terminal Partial")==1L&&count("Partial_afterRemovedWords")==0L)
        };cases++
        reset();Draft().run{
            start();at=500;ime.field=Field("Other field");val reads=ime.field!!.snapshotsRead
            tracker.observe(0,0)
            check(ime.field!!.snapshotsRead==reads&&events("terminal Partial")==1L&&!tracker.watching)
        };cases++
        reset();Draft().run{
            start();at=1000;eligible=false;val reads=field.snapshotsRead
            tracker.observe(field.from,field.to)
            check(field.snapshotsRead==reads&&!tracker.watching&&events("terminal Observed")==0L&&events("terminal Partial")==0L)
        };cases++
        reset();Draft().run{
            start();at=1000;consent.set(TypingStats,null);val reads=field.snapshotsRead
            tracker.observe(field.from,field.to)
            check(field.snapshotsRead==reads&&!tracker.watching&&events("terminal Observed")==0L)
        };cases++
        reset(false);check(SpeechOutcomeMetrics.start(SpeechOutcomeMetrics.Route.Keyboard)==null&&rows().isEmpty());cases++
        reset();Draft().run{
            start();at=1000;SpeechOutcomeMetrics.privacyChanged()
            val reads=field.snapshotsRead;tracker.observe(field.from,field.to)
            check(field.snapshotsRead==reads&&!tracker.watching&&events("terminal Observed")==0L)
        };cases++
        reset();val event=newOutcome();event.stage(SpeechOutcomeMetrics.Stage.Decoded,mapOf("recognizedWords" to 3L, "formattedWords" to 3L))
        event.finish(SpeechOutcomeMetrics.End.DispatchOnly);event.finish(SpeechOutcomeMetrics.End.RecoveryRequested)
        check(events("terminal DispatchOnly")==1L&&events("terminal RecoveryRequested")==0L&&count("Commit_verifiedCommit")==0L);cases++
        return cases
    }
    private fun engineCases(assets:File):Int{
        val decoder=SpatialDecoder(TypingModel.file(File(assets,"typing/es.hextm"),"es"));var cases=0
        for(sdk in listOf(29,36))for(protected in listOf(false,true)){
            Build.VERSION.SDK_INT=sdk;reset(false)
            val field=Field("",0);val ime=Ime(field);val time=Later()
            val engine=KeyboardEngine(InputConnectionTarget(ime),TypingPreferences(Memory()).also{it.autocorrect=false;it.autoCapitalize=false},
                {Spoken.Spanish},{"es"},{decoder},clock={time.now},main=time,
                predictionSettings={error("The fixture does not request prediction settings.")})
            engine.startInput(EditorInfo().apply{inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                imeOptions=if(protected)EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0
                initialSelStart=0;initialSelEnd=0;packageName="synthetic.editor";fieldId=1})
            reset()
            val outcome=newOutcome()
            check(engine.measureField()!=protected)
            val measured=SpeechMeasurement(null,outcome.id,outcome)
            // Actual insert and actual editor exchange, not a call to the tracker pretending to be verified.
            check(engine.insertDictation(phrase,"es",heard=phrase,measurement=measured))
            check(field.text.contains(phrase,ignoreCase=true))
            if(protected){
                check(count("Commit_verifiedCommit")==0L)
            }else{
                check(count("Commit_verifiedCommit")==1L&&count("Commit_committedWords")==3L)
                engine.undoDictation()
                check(field.text.isEmpty()&&count("Observed_afterRemovedWords")==3L&&count("Observed_verifiedUndo")==1L)
            }
            cases++
        }
        return cases
    }
    @JvmStatic fun main(args:Array<String>){
        val original=Build.VERSION.SDK_INT
        try{
            check(OutcomeWords.compare("uno dos tres","uno cuatro")==OutcomeWords.Change(1,1,0,1,1))
            check(OutcomeWords.compare("hola","hola!") == OutcomeWords.Change(0,0,0,1,1))
            check(OutcomeWords.compare("word ".repeat(401),"word")==null)
            val tests=listOf(29,36).sumOf(::trackedCases)
            val engine=engineCases(File(args[0]))
            reset();val note=newOutcome(SpeechOutcomeMetrics.Route.Annotate)
            note.stage(SpeechOutcomeMetrics.Stage.SegmentSaved,mapOf("recognizedWords" to 8L,"formattedWords" to 7L,"segments" to 1L))
            note.finish(SpeechOutcomeMetrics.End.RecordingSaved,mapOf("audioMs" to 1250L))
            check(count("SegmentSaved_recognizedWords")==8L&&count("SegmentSaved_formattedWords")==7L&&count("RecordingSaved_afterRemovedWords")==0L)
            val data=rows();val day=data.first().day
            val exported=TypingStats.Snapshot(day,day,data).export()
            for(text in listOf(phrase,"Antes","Después","unrelated field","Other field","synthetic.editor"))check(!exported.contains(text))
            println("Production compiled InputConnectionTarget + outcome tracker: $tests actual readback/ambiguity/timeout/consent cases, API29 and API36 host adapters")
            println("Production KeyboardEngine + editor exchange: $engine eligible/protected actual insert and verified undo cases, existing ES model; auto-capitalization disabled only in host fixture")
            println("Actual stats-only aggregate stage/terminal fields, fixed numeric export, no duplicated terminal, no editor or word content. Recording-segment event serializer only; Android services/IPC/audio/SQLite not executed.")
        }catch(failure:Throwable){failure.printStackTrace();kotlin.system.exitProcess(1)}finally{Build.VERSION.SDK_INT=original}
        kotlin.system.exitProcess(0)
    }
}
