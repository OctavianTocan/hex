package ly.anoma.hex.own

import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ly.anoma.hex.keyboard.CorrectionTrace.Reason

/** Opt-in local daily counters, never a sequence of typed characters or a history of editor contents.
 * The keyboard only updates a bounded memory bucket; the single disk actor batches writes off the input thread. */
internal object TypingStats {
    enum class Period(val days:Int) { Day(1),Week(7),Month(30),Year(365) }
    class Consent internal constructor()
    class DetailConsent internal constructor()
    data class Offered(val slot:Int,val kind:String,val pack:Boolean,val word:String,val proposalOrder:Int?,val packIds:List<String>)
    data class LearnOrigin(val stats:Consent?,val detail:DetailConsent?,val episode:Long,val packs:Int)
    data class Detail(val day:Long,val reason:String,val payload:String)
    private data class Cell(val day:Long,val kind:String,val name:String="")
    data class Tally(val day:Long,val kind:String,val name:String,val count:Long)
    data class Snapshot(val from:Long,val through:Long,val rows:List<Tally>) {
        // The snapshot is immutable to callers. Cache only metric totals, never
        // word names or a second copy of the word history. Export still uses rows.
        private class Count(var value:Long=0L)
        private val totals by lazy {
            val result=HashMap<String,Count>(64)
            for(row in rows)result.getOrPut(row.kind){Count()}.value+=row.count
            result
        }
        fun total(kind:String)=totals[kind]?.value?:0L
        fun ranks(kind:String)=rows.filter{it.kind==kind}.groupingBy{it.name}.fold(0L){n,row->n+row.count}.entries.sortedByDescending{it.value}
        fun latest(kind:String)=rows.filter{it.kind=="gauge_$kind"}.groupBy{it.name}.mapNotNull{(_,values)->values.maxByOrNull{it.day}}.sortedBy{it.name}
        private val activeDayCount by lazy { countActiveDays() }
        fun activeDays():Int=activeDayCount
        private fun countActiveDays():Int {
            // The real snapshot covers no more than 365 days. Out-of-range
            // malformed rows and synthetic snapshots keep exact set semantics.
            val width=if(through<from||from>Long.MAX_VALUE-364||through>from+364)0 else (through-from).toInt()+1
            if(width==0||rows.size<width) {
                val days=HashSet<Long>()
                for(row in rows)if(row.kind=="key"&&row.count>0)days+=row.day
                return days.size
            }
            val days=BooleanArray(width)
            var seen=0
            var outside:HashSet<Long>?=null
            for(row in rows)if(row.kind=="key"&&row.count>0) {
                if(row.day>=from&&row.day<=through) {
                    val at=(row.day-from).toInt()
                    if(!days[at]){days[at]=true;seen++}
                } else {
                    val extra=outside?:HashSet<Long>().also{outside=it}
                    extra+=row.day
                }
            }
            return seen+(outside?.size?:0)
        }
        /** The Activity chart's existing bucket boundaries, calculated in one pass. */
        fun activityPoints(period:Period):List<Long> {
            if(period==Period.Day) {
                val hours=LongArray(24)
                for(row in rows)if(row.kind=="hour_key") {
                    val hour=row.name.toIntOrNull()?:continue
                    if(hour in hours.indices&&row.name==hour.toString())hours[hour]+=row.count
                }
                return hours.toList()
            }
            val step=if(period==Period.Year)31 else 1
            val points=LongArray((period.days+step-1)/step)
            val width=points.size.toLong()*step
            // LocalDate epoch days cannot overflow this range. Preserve the
            // original bucket comparisons for a malformed/synthetic snapshot.
            if(from>Long.MAX_VALUE-width)return (0 until period.days step step).map{i->
                rows.filter{it.kind=="key"&&it.day>=from+i&&it.day<from+i+step}.sumOf{it.count}
            }
            val end=from+width
            for(row in rows)if(row.kind=="key"&&row.day>=from&&row.day<end) {
                points[((row.day-from)/step).toInt()]+=row.count
            }
            return points.toList()
        }
        /** Only numerical/fixed-category counters are in an export. Opted-in local word strings are never included. */
        fun export()=JSONObject().put("format",1).put("fromDay",from).put("throughDay",through).put("rows",JSONArray().apply {
            rows.filterNot{wordKind(it.kind)}.forEach{put(JSONObject().put("day",it.day).put("metric",it.kind).put("category",it.name).put("count",it.count))}
        }).put("note","Observed local activity, not independently measured spelling accuracy. No words or editor identities.").toString(2)
    }
    private val worker=Executors.newSingleThreadScheduledExecutor{Thread(it,"h4x daily stats")}
    private val io=worker.asCoroutineDispatcher()
    private lateinit var preferences:SharedPreferences
    private lateinit var file:File
    private var db:SQLiteDatabase?=null
    private var pending=HashMap<Cell,Long>()
    private var scheduled=false
    private var detailPending=ArrayList<Detail>()
    @Volatile var detailConsent:DetailConsent?=null;private set
    val detailsEnabled get()=detailConsent!=null
    @Volatile var consent:Consent?=null;private set
    @Volatile var words=false;private set
    @Volatile var failed=false;private set
    private var shareRevision=0L
    val enabled get()=consent!=null
    private const val DAYS=365L
    private const val LIMIT=4096
    private const val WORD_LIMIT=650
    private const val SPELL_LIMIT=350
    private const val DETAIL_DAYS=30L
    private const val DETAIL_LIMIT=8000
    private const val DETAIL_PENDING=256
    private const val DETAIL_BYTES=2048
    private val safeCategory=Regex("[\\p{L}\\p{N} ._+:/·-]{1,100}")
    private val VOCAB_STAGE=Regex("(pack|group)_([a-z0-9_]{1,48})_(matched|qualified|offered|pooled|pool_rejected|local_ranked|rank_dropped|offered_slot|drawn_slot|accepted_slot)")
    private val safeWord=Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")
    private fun day()=LocalDate.now().toEpochDay()
    private fun wordKind(kind:String)=kind=="word"||kind=="changed_spelling"||kind=="exact_word"
    fun attach(context:Context) {
        preferences=context.getSharedPreferences("own.stats",0)
        file=File(context.noBackupFilesDir,"typing-stats.db")
        if(preferences.getBoolean("enabled",false))consent=Consent()
        words=preferences.getBoolean("words",false)&&enabled
        detailConsent=if(words&&preferences.getBoolean("correctionDetails",false))DetailConsent()else null
    }
    @Synchronized fun configure(on:Boolean):Boolean {
        if(!::preferences.isInitialized)return false
        if(!preferences.edit().putBoolean("enabled",on).apply { if(!on){putBoolean("words",false);putBoolean("correctionDetails",false)} }.commit())return false
        consent=if(on)Consent()else null
        if(!on){words=false;detailConsent=null}
        shareRevision++
        return true
    }
    @Synchronized fun configureWords(on:Boolean):Boolean {
        if(!::preferences.isInitialized||on&&!enabled)return false
        if(!preferences.edit().putBoolean("words",on).apply{if(!on)putBoolean("correctionDetails",false)}.commit())return false
        words=on
        if(!on)detailConsent=null
        shareRevision++
        return true
    }
    @Synchronized fun configureDetails(on:Boolean):Boolean {
        if(!::preferences.isInitialized||on&&(!enabled||!words))return false
        if(!preferences.edit().putBoolean("correctionDetails",on).commit())return false
        detailConsent=if(on)DetailConsent()else null
        shareRevision++
        return true
    }
    private fun database():SQLiteDatabase {
        db?.let{return it}
        val opened=SQLiteDatabase.openOrCreateDatabase(file,null)
        opened.execSQL("CREATE TABLE IF NOT EXISTS daily(day INTEGER NOT NULL,kind TEXT NOT NULL,name TEXT NOT NULL,total INTEGER NOT NULL,PRIMARY KEY(day,kind,name))")
        opened.execSQL("CREATE TABLE IF NOT EXISTS correction_detail(seq INTEGER PRIMARY KEY,day INTEGER NOT NULL,reason TEXT NOT NULL,payload TEXT NOT NULL)")
        opened.rawQuery("PRAGMA secure_delete=ON",null).use{check(it.moveToFirst()&&it.getInt(0)==1)}
        db=opened
        return opened
    }
    /** Fixed values only. Validated categories are keyboard language codes, names of shipped local models, and fixed decoder routes. */
    private fun category(value:String)=value.takeIf{safeCategory.matches(it)}?.take(100)?:"Other"
    @Synchronized private fun add(kind:String,name:String="",count:Long=1,token:Consent?=consent) {
        if(token==null||token!==consent||count<=0||wordKind(kind)&&!words)return
        tally(day(),kind,name,count)
    }
    /** Caller holds the same stats lock and has validated the consent token. */
    private fun tally(day:Long,kind:String,name:String="",count:Long=1) {
        val cell=Cell(day,kind,name)
        if(pending.size>=LIMIT&&cell !in pending) {
            // Preserve aggregate counters if the optional local word bucket is full.
            if(wordKind(kind))return
            pending.keys.firstOrNull{wordKind(it.kind)}?.let {pending.remove(it)} ?: return
        }
        pending[cell]=(pending[cell]?:0L)+count
        scheduleFlush()
    }
    private fun scheduleFlush() {
        if(!scheduled){scheduled=true;worker.schedule({flush()},12,TimeUnit.SECONDS)}
    }
    /** A correction span can join two words. No surrounding context, codes, URLs, sentences or
     * custom shortcut expansion is ever stored. Preserve exact case, accents and apostrophes. */
    private fun exactSpan(value:String?):String?=value?.takeIf{it.length in 1..96&&it.split(' ').let{pieces->pieces.size in 1..3&&pieces.all(safeWord::matches)}}
    @Synchronized fun detail(token:DetailConsent?,reason:String,language:String?,source:String?,packs:Int,episode:String?,
        typed:String?=null,meant:String?=null,offered:List<Offered> = emptyList(),numbers:Map<String,Int> = emptyMap()) {
        if(token==null||token!==detailConsent||!words||!enabled)return
        if(detailPending.size>=DETAIL_PENDING){tally(day(),"detail_dropped");return}
        val row=JSONObject().put("language",category(language.orEmpty())).put("source",category(source.orEmpty())).put("packCount",packs.coerceIn(0,1000))
        episode?.takeIf{it.length<=64&&it.all{ch->ch in 'a'..'f'||ch.isDigit()||ch=='-'||ch==':'}}?.let{row.put("episode",it)}
        // Nearby names and expanded shortcuts can come from an existing editor rather than the typed word.
        // Keep their source/outcome, but never serialize the expansion itself.
        if(source !in setOf("shortcut","nearby")){
            exactSpan(typed)?.let{row.put("typed",it)};exactSpan(meant)?.let{row.put("candidate",it)}
            val slots=JSONArray()
            for(item in offered.take(3))exactSpan(item.word)?.let{word->
                slots.put(JSONObject().put("slot",item.slot).put("kind",category(item.kind)).put("pack",item.pack).put("word",word).apply{
                    item.proposalOrder?.let{put("proposalOrder",it)}
                    if(item.packIds.isNotEmpty())put("packSources",JSONArray(item.packIds.take(12).map(::category)))
                })
            }
            if(slots.length()>0)row.put("shown",slots)
        }
        val values=JSONObject()
        for((key,value)in numbers.entries.take(24))if(value>=0)values.put(category(if(key=="rank")"displaySlot" else key),value)
        if(values.length()>0)row.put("numbers",values)
        val json=row.toString()
        if(json.toByteArray(Charsets.UTF_8).size>DETAIL_BYTES){tally(day(),"detail_dropped");return}
        detailPending+=Detail(day(),category(reason),json)
        scheduleFlush()
    }
    @Synchronized fun key(token:Consent?,language:String?,intervalMs:Long,letter:Boolean=false) {
        if(token==null||token!==consent)return
        // The entire successful keystroke uses one local time and consent
        // snapshot. Avoid repeated clock/time-zone lookup and lock entry;
        // never split one key over midnight or an analytics reset.
        val now=java.time.LocalDateTime.now()
        val date=now.toLocalDate().toEpochDay()
        tally(date,"key")
        tally(date,"hour_key",now.hour.toString())
        if(intervalMs in 1..2000)tally(date,"active_ms",count=intervalMs)
        if(!language.isNullOrBlank())tally(date,"language_key",category(language))
        if(letter)tally(date,"committed_letter")
    }
    @Synchronized fun word(token:Consent?,value:String) {
        if(value.isBlank())return
        add("word_ended",token=token)
        if(words)normalize(value)?.let{add("word",it,token=token)}
        if(token!=null&&token===consent&&detailConsent!=null&&words&&value.length in 1..40&&safeWord.matches(value))tally(day(),"exact_word",value)
    }
    private fun normalize(value:String):String? = value.lowercase(java.util.Locale.ROOT).replace('’','\'')
        .takeIf{it.length in 1..40&&safeWord.matches(it)}
    /** No text enters the aggregate unless the person turned on the distinct local word-history switch. */
    fun correction(reason:Reason,language:String?,source:String?,packs:Int,typed:String?,meant:String?,numbers:Map<String,Int> = emptyMap()) {
        val token=consent?:return
        val metric=when(reason){
            Reason.DECODER_OPPORTUNITY->"correction_opportunity"
            Reason.DECODER_CANDIDATE->"correction_candidate"
            Reason.CORRECTION_ON_SPACE,Reason.CORRECTION_ON_MARK->"correction_applied"
            Reason.CORRECTION_UNDONE->"correction_undo"
            Reason.FIXED_BY_HAND->"correction_manual"
            Reason.TYPED_KEPT->"correction_kept"
            Reason.PICK_OPPORTUNITY->"pick_attempt"
            Reason.PICK_ACCEPTED->"pick_accepted"
            Reason.PACK_PICK->"pack_accepted"
            Reason.SENTENCE_CORRECTED->"sentence_applied"
            Reason.SENTENCE_UNDONE->"sentence_undo"
            Reason.SWIPE_TAKEN_BACK->"swipe_undo"
            else->return
        }
        add(metric,token=token)
        if(metric in setOf("pick_attempt","pick_accepted","pack_accepted"))numbers["rank"]?.takeIf{it in 1..3}?.let{add("${metric}_slot",it.toString(),token=token)}
        if(metric=="correction_opportunity")numbers["languageConfidence"]?.takeIf{it in 0..3}?.let{add("language_confidence_bucket",it.toString(),token=token)}
        if(metric=="correction_applied"&&source in setOf("learned_fix","personal_word"))add("learning_used",category(source.orEmpty()),token=token)
        if(metric in setOf("correction_opportunity","correction_applied","correction_undo","correction_manual","pack_accepted")) {
            val setup="${category(language.orEmpty())} · ${packs.coerceIn(0,1000)} packs"
            add("${metric}_setup",setup,token=token)
            if(!source.isNullOrBlank())add("${metric}_source",category(source),token=token)
        }
        if(words&&metric in setOf("correction_applied","correction_manual")&&typed!=null&&meant!=null){
            val a=normalize(typed);val b=normalize(meant)
            if(a!=null&&b!=null&&a!=b)add("changed_spelling","$a → $b",token=token)
        }
    }
    fun boundaryOutcome(token:Consent?,language:String,stage:String,result:String){
        if(token==null||token!==consent)return
        add("decoder_$stage",category(result),token=token)
        add("decoder_${stage}_language",category("$language · $result"),token=token)
    }
    fun packSelection(ids:List<String>,token:Consent?) {
        for(id in ids.distinct().take(12))add("pack_source_accepted",category(id),token=token)
    }
    fun dictation(token:Consent?,model:String,language:String,recorded:Long,decoded:Long,success:Boolean) {
        if(token==null||token!==consent)return
        val modelTag=category(model)
        add("dictation",token=token);add("dictation_audio_ms",count=recorded.coerceAtMost(600_000L),token=token)
        add("dictation_model",modelTag,token=token)
        add("dictation_model_decode_ms",modelTag,decoded.coerceAtMost(600_000L),token)
        add(if(success)"dictation_decoded" else "dictation_incomplete",modelTag,token=token)
        add("dictation_language",category(language),token=token)
    }
    /** Diagnostic results remain numerical and fixed categories. A gauge is the last observed
     * value for a language on that day, not the sum of repeated dictionary/store loads. */
    @Synchronized fun diagnostic(type:String,model:String,result:String,details:Map<String,Long>,ms:Long=-1,
        language:String="",token:Consent?=consent) {
        if(token==null||token!==consent)return
        if(type=="Dictation outcome"){
            val route=details.keys.firstOrNull{it.startsWith("route_")}?.removePrefix("route_")?:return
            val tag=category("$route · $model")
            add("dictation_outcome_event",category("$route · $result"),token=token)
            val fields=setOf("recognizedWords","formattedWords","committedWords","verifiedCommit","recordedMs","keptMs",
                "decodeMs","reviewWords","copiedWords","afterRemovedWords","afterReplacedWords","afterAddedWords","afterRetainedWords",
                "afterTextChanged","formatRemovedWords","formatReplacedWords","formatAddedWords","immediateRemovedWords",
                "immediateReplacedWords","immediateAddedWords","reviewRemovedWords","reviewReplacedWords","reviewAddedWords",
                "readbackChecks","unavailableChecks","coverageMs","maxObservedChangedWords","audioMs","videoMs","segments","stills","segmentFailed",
                "fullWindow","verifiedUndo","changeBefore2s","change2to5s","change5to10s","change10to20s","videoRequested","videoSaved",
                "videoHasAudio","shareWords","shareAudio","shareZip","shareStills","detachedResultWords","captureMs","signaturePresent",
                "gapCount","micInterrupted","privateDeliveryUnobserved","stopGuard","stopLimit","stopFailure","stopTimeout","stopDiscard")
            val stage=result.substringAfter(' ')
            for((key,value)in details)if((key in fields||key.startsWith("stop_"))&&value>0)add("dictation_outcome_${stage}_$key",tag,value,token)
            if(ms>=0){add("dictation_outcome_${stage}_elapsed_ms",tag,ms,token);add("dictation_outcome_${stage}_elapsed_samples",tag,token=token)}
            (details["captureProcessHeapMiB"]?:details["javaHeapMiB"])?.let{heap->
                val bucket=when{heap<=64->"64";heap<=128->"128";heap<=256->"256";else->"above256"}
                add("dictation_outcome_${stage}_heap_$bucket",tag,token=token)
            }
        }
        val learning=type in setOf("Typing habits","Typing dictionary","Typing learning eligibility","typing-learning")
        val prediction=type in setOf("Prediction","Choice","Refusal","Next-word strip","Next word","Time to preview","Correction")
        if(learning)add("learning_signal",category("$type · $result"),token=token)
        if(prediction)add("model_signal",category("$model · $result"),token=token)
        if((learning||prediction)&&ms>=0) {
            val key=category("$type · $model")
            add("diagnostic_latency_ms",key,ms.coerceAtMost(600_000L),token)
            add("diagnostic_latency_count",key,token=token)
        }
        if(learning)for(key in listOf("providerEntries","packCandidates","javaHeapMiB","words","pairs","pending","fixes","revision","persistedRevision","dirtyRevisionDelta","dirtyBatch","parseRejected","parseAccepted","writeVerified")+
            details.keys.filter{it in setOf("mutation_knownWordRecorded","mutation_pendingUnknownAttempt","mutation_thresholdEligible","mutation_retractionAttempt","mutation_retractionFound","mutation_manualFixRecorded","mutation_manualFixRemoved","mutation_explicitAlwaysRecorded","mutation_fadedWords","mutation_fadedPairs")}){
            val value=details[key]?.takeIf{it>=0}?:continue
            val cell=Cell(day(),"gauge_$key",category(language))
            if(pending.size<LIMIT||cell in pending){pending[cell]=value;scheduleFlush()}
        }
        if(prediction)for(key in listOf("queueMs","visibleMs","totalMs","computeUs","requestMs","readyMs","projectionMs","inferenceMs","projectionApplyMs"))details[key]?.takeIf{it>=0}?.let{value->
            add("diagnostic_$key",category(model),value.coerceAtMost(600_000_000L),token)
            add("diagnostic_${key}_count",category(model),token=token)
        }
        if(type=="Next word"&&model=="request"&&result=="superseded")add("next_request_superseded",token=token)
        if(type=="Next word"&&model=="local"&&result=="request")add("next_request",token=token)
        if(type=="Next-word strip"&&result=="first actual draw")add("next_drawn_publication",category(model),token=token)
        if(type=="Next-word strip"&&result.startsWith("terminal "))add("next_terminal",category(result),token=token)
        if(type=="Typing dictionary"){
            // Aggregate samples, not a last-value gauge: historical records
            // without a phase remain absent rather than counting a zero.
            for(phase in DictionaryLoadPhase.entries)phase.value(details)?.let{value->
                add(phase.metric+"_ms",category(language),value.coerceAtMost(600_000L),token)
                add(phase.metric+"_count",category(language),token=token)
            }
            details["packCacheHit"]?.takeIf{it in 0L..1L}?.let{hit->
                add("dictionary_pack_lookup_count",category(language),token=token)
                if(hit==1L)add("dictionary_pack_cache_hits",category(language),token=token)
            }
        }
        if(type=="Typing dictionary")for((key,value)in details)if(key.startsWith("pack_")&&key.endsWith("_indexed")&&value>=0){
            val id=key.removePrefix("pack_").removeSuffix("_indexed")
            val cell=Cell(day(),"gauge_pack_indexed",category("$language · $id"))
            if(pending.size<LIMIT||cell in pending){pending[cell]=value;scheduleFlush()}
        }
        if(type=="Vocabulary prefix"||type=="Vocabulary strip") {
            // Fixed numeric counters only; a pack may contribute memberships
            // to several categories but the overall funnel uses distinct terms/slots.
            val setup=category(language.ifEmpty{"all active languages"})
            val fields=if(type=="Vocabulary prefix")listOf("queryEligible","prefixMatches","contextRejected","qualified","contextSupported","offered","poolAccepted","poolRejected","localRankedPack","rankDroppedPack","scanCapped")
                else listOf("publications","offeredSlots","offeredPackSlots","drawnSlots","drawnPackSlots","pickedSlots","acceptedSlots","acceptedPackSlots","unconfirmedSlots")
            for(key in fields)details[key]?.takeIf{it>0}?.let{add("vocab_$key",setup,it,token)}
            if(type=="Vocabulary prefix")add("vocab_query_pass",category("$setup · $result"),token=token)
            else add("vocab_terminal",category(result),token=token)
            for((key,value)in details)if(value>0){
                val match=VOCAB_STAGE.matchEntire(key)?:continue
                val (scope,id,stage)=match.destructured
                add("vocab_${scope}_$stage",category(id),value,token)
            }
        }
        if(type=="Background scene")for(key in listOf("recordedFrames","reusedFrames","softwareFrames","drawUs","windowMs"))
            add("scene_$key",category(model),details[key]?:0,token)
        if(type=="Next key cue")for((key,value)in details)if(key in setOf("requests","candidates","drawn","compared","matched","abstained","superseded","notDrawn","notCompared","leadNone","leadUnder17ms","lead17to32ms","leadOver32ms","visibleLeadMs","comparedIntervalMs")||key.startsWith("decision_")||key.startsWith("terminal")||key.startsWith("strength")||key.startsWith("edgeAlpha")||key.startsWith("firstReveal")||key.startsWith("confidence"))
            add("cue_"+key,count=value,token=token)
    }
    @Synchronized fun flushSoon() { if(pending.isNotEmpty()||detailPending.isNotEmpty())worker.execute{flush()} }
    private fun flush() {
        val (batch,exact)=synchronized(this){scheduled=false;val old=pending;val oldDetails=detailPending;pending=HashMap();detailPending=ArrayList();old to oldDetails}
        if(batch.isEmpty()&&exact.isEmpty())return
        try {
            val store=database();store.beginTransaction()
            try {
                for((cell,count)in batch) {
                    store.execSQL("INSERT OR IGNORE INTO daily(day,kind,name,total) VALUES(?,?,?,0)",arrayOf(cell.day,cell.kind,cell.name))
                    store.execSQL(if(cell.kind.startsWith("gauge_"))"UPDATE daily SET total=? WHERE day=? AND kind=? AND name=?" else "UPDATE daily SET total=total+? WHERE day=? AND kind=? AND name=?",arrayOf(count,cell.day,cell.kind,cell.name))
                }
                for(event in exact)store.execSQL("INSERT INTO correction_detail(day,reason,payload) VALUES(?,?,?)",arrayOf(event.day,event.reason,event.payload))
                pruneDetails(store)
                store.execSQL("DELETE FROM daily WHERE day<?",arrayOf(day()-DAYS+1))
                for(d in batch.keys.filter{wordKind(it.kind)}.map{it.day}.distinct())for((kind,limit) in listOf("word" to WORD_LIMIT,"changed_spelling" to SPELL_LIMIT,"exact_word" to WORD_LIMIT)) {
                    store.execSQL("DELETE FROM daily WHERE day=? AND kind=? AND name NOT IN (SELECT name FROM daily WHERE day=? AND kind=? ORDER BY total DESC,name LIMIT ?)",arrayOf(d,kind,d,kind,limit))
                }
                store.setTransactionSuccessful()
            }finally{store.endTransaction()}
            failed=false
        }catch(_:Exception){failed=true}
    }
    private fun pruneDetails(store:SQLiteDatabase) {
        store.execSQL("DELETE FROM correction_detail WHERE day<?",arrayOf(day()-DETAIL_DAYS+1))
        store.execSQL("DELETE FROM daily WHERE kind='exact_word' AND day<?",arrayOf(day()-DETAIL_DAYS+1))
        store.execSQL("DELETE FROM correction_detail WHERE seq < COALESCE((SELECT seq FROM correction_detail ORDER BY seq DESC LIMIT 1 OFFSET ?),0)",arrayOf(DETAIL_LIMIT-1))
    }
    /** The individual exact export and opt-in Share All read the same bounded retained rows. */
    private fun readDetails(store:SQLiteDatabase,from:Long,through:Long,limit:Int):List<Detail> {
        val result=ArrayList<Detail>()
        store.rawQuery("SELECT day,reason,payload FROM correction_detail WHERE day BETWEEN ? AND ? ORDER BY seq DESC LIMIT ?",arrayOf(from.toString(),through.toString(),limit.coerceIn(1,DETAIL_LIMIT).toString())).use{c->
            while(c.moveToNext())result+=Detail(c.getLong(0),c.getString(1),c.getString(2))
        };return result
    }
    suspend fun detailSnapshot(period:Period,previewLimit:Int=DETAIL_LIMIT):List<Detail> = withContext(io) {
        flush();val through=day();val from=through-minOf(period.days.toLong(),DETAIL_DAYS)+1
        if(!::file.isInitialized||!file.exists())emptyList()else try {
            val store=database();pruneDetails(store);readDetails(store,from,through,previewLimit)
        }catch(_:Exception){failed=true;emptyList()}
    }
    data class ExactSnapshot(val events:List<Detail>,val words:List<Pair<String,Long>>)
    private fun readExactWords(store:SQLiteDatabase,from:Long,through:Long):List<Pair<String,Long>> {
        val result=ArrayList<Pair<String,Long>>()
        store.rawQuery("SELECT name,SUM(total) AS n FROM daily WHERE day BETWEEN ? AND ? AND kind='exact_word' GROUP BY name ORDER BY n DESC,name LIMIT 1200",arrayOf(from.toString(),through.toString())).use{c->
            while(c.moveToNext())result+=c.getString(0) to c.getLong(1)
        };return result
    }
    suspend fun exactExportSnapshot(period:Period):ExactSnapshot=withContext(io) {
        flush();val through=day();val from=through-minOf(period.days.toLong(),DETAIL_DAYS)+1
        val events=detailSnapshot(period)
        if(failed||!::file.isInitialized||!file.exists())ExactSnapshot(events,emptyList())else try {
            ExactSnapshot(events,readExactWords(database(),from,through))
        }catch(_:Exception){failed=true;ExactSnapshot(events,emptyList())}
    }
    fun exportDetails(snapshot:ExactSnapshot):String=JSONObject().put("format",1).put("includesExactWords",true).put("events",JSONArray().apply{
        snapshot.events.asReversed().forEach{put(JSONObject(it.payload).put("day",it.day).put("reason",it.reason))}
    }).put("exactWordCounts",JSONArray().apply{snapshot.words.forEach{(word,count)->put(JSONObject().put("word",word).put("count",count))}}).put("note","Observed correction decisions, not measured truth; no full field text or editor identities.").toString(2)
    /** Deliberately separate from the stats page's own historical viewing/export policy. The three
     * independent choices and generation belong to this explicit combined export only. */
    data class ShareChoice(val stats:Boolean,val words:Boolean,val details:Boolean,val revision:Long)
    @Synchronized fun shareChoice()=ShareChoice(enabled,enabled&&words,enabled&&words&&detailsEnabled,shareRevision)
    @Synchronized fun matchesShare(choice:ShareChoice)=choice==shareChoice()
    enum class ShareKind(val filename:String){ Stats("typing-stats.json"),Words("typing-word-counts.json"),Exact("correction-details.json") }
    data class ShareSection(val kind:ShareKind,val rows:Long,val exactWords:Long=0,val containsWords:Boolean=false) {
        val hasData get()=rows>0||exactWords>0
    }
    data class ShareSnapshot(val choice:ShareChoice,val sections:List<ShareSection>){
        val containsWords get()=sections.any{it.containsWords}
        val hasData get()=sections.any{it.hasData}
    }
    private fun aggregateRows(store:SQLiteDatabase,from:Long,through:Long)=ArrayList<Tally>().apply {
        store.rawQuery("SELECT day,kind,name,total FROM daily WHERE day BETWEEN ? AND ? AND kind NOT IN ('word','changed_spelling','exact_word') ORDER BY day",arrayOf(from.toString(),through.toString())).use{c->
            while(c.moveToNext())add(Tally(c.getLong(0),c.getString(1),c.getString(2),c.getLong(3)))
        }
    }
    /** Stream all retained normalized words and spelling changes rather than the UI's top 40.
     * Their existing per-day retention bounds and explicit opt-in still apply. */
    fun exportWordCounts(destination:File,from:Long,through:Long,read:((String,String,Long)->Unit)->Unit):Long {
        var count=0L
        destination.bufferedWriter(Charsets.UTF_8).use{out->
            out.write("{\"format\":1,\"fromDay\":$from,\"throughDay\":$through,\"rows\":[")
            read{kind,text,total->
                if(count++>0)out.write(",")
                out.write(JSONObject().put("metric",kind).put("text",text).put("count",total).toString())
            }
            out.write("],\"includesWords\":${count>0},\"note\":\"Retained normalized word counts and observed spelling changes, not a complete field history or measured spelling accuracy.\"}")
        }
        return count
    }
    private fun writeWordCounts(store:SQLiteDatabase?,from:Long,through:Long,destination:File)=
        exportWordCounts(destination,from,through){put->
            store?.rawQuery("SELECT kind,name,SUM(total) AS n FROM daily WHERE day BETWEEN ? AND ? AND kind IN ('word','changed_spelling') GROUP BY kind,name ORDER BY kind,n DESC,name",arrayOf(from.toString(),through.toString()))?.use{c->
                while(c.moveToNext())put(c.getString(0),c.getString(1),c.getLong(2))
            }
        }
    /** Called only by the explicit Share All review. Freeze one local snapshot
     * onto private staging files; no word queries at all if their choice is off.
     * The caller deletes these files once the single ZIP has been completed. */
    suspend fun shareSnapshot(directory:File):ShareSnapshot?=withContext(io) {
        val choice=shareChoice()
        if(!choice.stats)return@withContext ShareSnapshot(choice,emptyList())
        try {
            flush();check(!failed&&matchesShare(choice))
            val through=day();val from=through-DAYS+1
            val store=if(::file.isInitialized&&file.exists())database()else null
            store?.let{pruneDetails(it);it.execSQL("DELETE FROM daily WHERE day<?",arrayOf(from))}
            val sections=ArrayList<ShareSection>(3)
            val snapshot=Snapshot(from,through,store?.let{aggregateRows(it,from,through)}?:emptyList())
            File(directory,ShareKind.Stats.filename).writeText(snapshot.export(),Charsets.UTF_8)
            sections+=ShareSection(ShareKind.Stats,snapshot.rows.size.toLong())
            if(choice.words){
                val rows=writeWordCounts(store,from,through,File(directory,ShareKind.Words.filename))
                sections+=ShareSection(ShareKind.Words,rows,containsWords=rows>0)
            }
            if(choice.details){
                val exactFrom=through-DETAIL_DAYS+1
                val exact=if(store==null)ExactSnapshot(emptyList(),emptyList())else
                    ExactSnapshot(readDetails(store,exactFrom,through,DETAIL_LIMIT),readExactWords(store,exactFrom,through))
                val hasWords=exact.words.isNotEmpty()||exact.events.any{event->
                    val row=JSONObject(event.payload)
                    row.has("typed")||row.has("candidate")||(row.optJSONArray("shown")?.length()?:0)>0
                }
                File(directory,ShareKind.Exact.filename).writeText(exportDetails(exact),Charsets.UTF_8)
                sections+=ShareSection(ShareKind.Exact,exact.events.size.toLong(),exact.words.size.toLong(),hasWords)
            }
            ShareSnapshot(choice,sections).takeIf{matchesShare(choice)}
        }catch(_:Exception){null}
    }
    suspend fun snapshot(period:Period):Snapshot=withContext(io) {
        flush();val through=day();val from=through-period.days+1
        val values=if(!::file.isInitialized||!file.exists())emptyList()else try {
            val store=database();pruneDetails(store);store.execSQL("DELETE FROM daily WHERE day<?",arrayOf(through-DAYS+1))
            val list=aggregateRows(store,from,through)
            for(kind in listOf("word","changed_spelling","exact_word"))store.rawQuery("SELECT name,SUM(total) AS n FROM daily WHERE day BETWEEN ? AND ? AND kind=? GROUP BY name ORDER BY n DESC,name LIMIT 40",arrayOf(from.toString(),through.toString(),kind)).use{c->
                while(c.moveToNext())list+=Tally(from,kind,c.getString(0),c.getLong(1))
            };list
        }catch(_:Exception){failed=true;emptyList()}
        Snapshot(from,through,values)
    }
    /** Delete exact history independently of the older normalized word totals. */
    suspend fun clearDetails():Boolean=withContext(io) {
        synchronized(this){detailPending.clear();pending.keys.removeAll{it.kind=="exact_word"};detailConsent=if(detailsEnabled)DetailConsent()else null;shareRevision++}
        try {
            if(::file.isInitialized&&file.exists()){
                val store=database();store.beginTransaction()
                try{store.execSQL("DELETE FROM correction_detail");store.execSQL("DELETE FROM daily WHERE kind='exact_word'");store.setTransactionSuccessful()}finally{store.endTransaction()}
            }
            failed=false;true
        }catch(_:Exception){failed=true;false}
    }
    /** Reset retires asynchronous capture/typing tokens; old work cannot recreate cleared counters. */
    suspend fun clear(onlyWords:Boolean):Boolean=withContext(io) {
        synchronized(this) {
            detailPending.clear();detailConsent=if(detailsEnabled)DetailConsent()else null;shareRevision++
            if(onlyWords)pending.keys.removeAll{wordKind(it.kind)}else {pending.clear();consent=if(enabled)Consent()else null}
        }
        try {
            if(::file.isInitialized&&file.exists()){
                val store=database();store.beginTransaction()
                try{store.execSQL(if(onlyWords)"DELETE FROM daily WHERE kind IN ('word','changed_spelling','exact_word')" else "DELETE FROM daily")
                    store.execSQL("DELETE FROM correction_detail");store.setTransactionSuccessful()}finally{store.endTransaction()}
            }
            failed=false;true
        }catch(_:Exception){failed=true;false}
    }
}
