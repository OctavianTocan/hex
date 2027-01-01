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
        /** Only the exact canonical ASCII labels 0 through 23 are chart hours. */
        private fun hourIndex(name:String):Int {
            if(name.length==1) {
                val digit=name[0]-'0'
                return if(digit in 0..9)digit else -1
            }
            if(name.length!=2)return -1
            val tens=name[0]-'0';val ones=name[1]-'0'
            return if(ones in 0..9&&(tens==1||tens==2&&ones<=3))tens*10+ones else -1
        }
        /** The Activity chart's existing bucket boundaries, calculated in one pass. */
        fun activityPoints(period:Period):List<Long> {
            if(period==Period.Day) {
                val hours=LongArray(24)
                for(row in rows)if(row.kind=="hour_key") {
                    val hour=hourIndex(row.name)
                    if(hour>=0)hours[hour]+=row.count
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
    @Volatile var consent:Consent?=null;private set
    @Volatile var words=false;private set
    @Volatile var failed=false;private set
    val enabled get()=consent!=null
    private const val DAYS=365L
    private const val LIMIT=4096
    private const val WORD_LIMIT=650
    private const val SPELL_LIMIT=350
    private val safeCategory=Regex("[\\p{L}\\p{N} ._+:/·-]{1,100}")
    private val safeWord=Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*")
    private fun day()=LocalDate.now().toEpochDay()
    private fun wordKind(kind:String)=kind=="word"||kind=="changed_spelling"
    fun attach(context:Context) {
        preferences=context.getSharedPreferences("own.stats",0)
        file=File(context.noBackupFilesDir,"typing-stats.db")
        if(preferences.getBoolean("enabled",false))consent=Consent()
        words=preferences.getBoolean("words",false)&&enabled
    }
    @Synchronized fun configure(on:Boolean):Boolean {
        if(!::preferences.isInitialized)return false
        if(!preferences.edit().putBoolean("enabled",on).apply { if(!on)putBoolean("words",false) }.commit())return false
        consent=if(on)Consent()else null
        if(!on)words=false
        return true
    }
    @Synchronized fun configureWords(on:Boolean):Boolean {
        if(!::preferences.isInitialized||on&&!enabled)return false
        if(!preferences.edit().putBoolean("words",on).commit())return false
        words=on
        return true
    }
    private fun database():SQLiteDatabase {
        db?.let{return it}
        val opened=SQLiteDatabase.openOrCreateDatabase(file,null)
        opened.execSQL("CREATE TABLE IF NOT EXISTS daily(day INTEGER NOT NULL,kind TEXT NOT NULL,name TEXT NOT NULL,total INTEGER NOT NULL,PRIMARY KEY(day,kind,name))")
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
        if(!scheduled){scheduled=true;worker.schedule({flush()},12,TimeUnit.SECONDS)}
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
    fun word(token:Consent?,value:String) {
        if(value.isBlank())return
        add("word_ended",token=token)
        if(words)normalize(value)?.let{add("word",it,token=token)}
    }
    private fun normalize(value:String):String? = value.lowercase(java.util.Locale.ROOT).replace('’','\'')
        .takeIf{it.length in 1..40&&safeWord.matches(it)}
    /** No text enters the aggregate unless the person turned on the distinct local word-history switch. */
    fun correction(reason:Reason,language:String?,source:String?,packs:Int,typed:String?,meant:String?) {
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
    fun dictation(token:Consent?,model:String,language:String,recorded:Long,decoded:Long,success:Boolean) {
        if(token==null||token!==consent)return
        val modelTag=category(model)
        add("dictation",token=token);add("dictation_audio_ms",count=recorded.coerceAtMost(600_000L),token=token)
        add("dictation_model",modelTag,token=token)
        add("dictation_model_decode_ms",modelTag,decoded.coerceAtMost(600_000L),token)
        add(if(success)"dictation_decoded" else "dictation_incomplete",modelTag,token=token)
        add("dictation_language",category(language),token=token)
    }
    /** Existing consent-gated diagnostic outcomes, summarized only while the separate Stats switch is on. */
    fun diagnostic(type:String,model:String,result:String,details:Map<String,Long>) {
        val token=consent?:return
        when(type){
            "Typing habits","Typing dictionary","Typing learning eligibility","typing-learning" -> add("learning_signal",category("$type · $result"),token=token)
            "Prediction","Choice","Refusal" -> add("model_signal",category("$model · $result"),token=token)
            "Next key cue" -> for(key in listOf("requests","candidates","drawn","compared","matched","abstained","superseded"))
                add("cue_"+key,count=details[key]?:0,token=token)
        }
    }
    @Synchronized fun flushSoon() { if(pending.isNotEmpty())worker.execute{flush()} }
    private fun flush() {
        val batch=synchronized(this){scheduled=false;pending.also{pending=HashMap()}}
        if(batch.isEmpty())return
        try {
            val store=database();store.beginTransaction()
            try {
                for((cell,count)in batch) {
                    store.execSQL("INSERT OR IGNORE INTO daily(day,kind,name,total) VALUES(?,?,?,0)",arrayOf(cell.day,cell.kind,cell.name))
                    store.execSQL("UPDATE daily SET total=total+? WHERE day=? AND kind=? AND name=?",arrayOf(count,cell.day,cell.kind,cell.name))
                }
                store.execSQL("DELETE FROM daily WHERE day<?",arrayOf(day()-DAYS+1))
                for(d in batch.keys.filter{wordKind(it.kind)}.map{it.day}.distinct())for((kind,limit) in listOf("word" to WORD_LIMIT,"changed_spelling" to SPELL_LIMIT)) {
                    store.execSQL("DELETE FROM daily WHERE day=? AND kind=? AND name NOT IN (SELECT name FROM daily WHERE day=? AND kind=? ORDER BY total DESC,name LIMIT ?)",arrayOf(d,kind,d,kind,limit))
                }
                store.setTransactionSuccessful()
            }finally{store.endTransaction()}
            failed=false
        }catch(_:Exception){failed=true}
    }
    suspend fun snapshot(period:Period):Snapshot=withContext(io) {
        flush();val through=day();val from=through-period.days+1
        val values=if(!::file.isInitialized||!file.exists())emptyList()else try {
            val list=ArrayList<Tally>()
            val store=database();store.execSQL("DELETE FROM daily WHERE day<?",arrayOf(through-DAYS+1))
            store.rawQuery("SELECT day,kind,name,total FROM daily WHERE day BETWEEN ? AND ? AND kind NOT IN ('word','changed_spelling') ORDER BY day",arrayOf(from.toString(),through.toString())).use{c->
                while(c.moveToNext())list+=Tally(c.getLong(0),c.getString(1),c.getString(2),c.getLong(3))
            }
            for(kind in listOf("word","changed_spelling"))store.rawQuery("SELECT name,SUM(total) AS n FROM daily WHERE day BETWEEN ? AND ? AND kind=? GROUP BY name ORDER BY n DESC,name LIMIT 40",arrayOf(from.toString(),through.toString(),kind)).use{c->
                while(c.moveToNext())list+=Tally(from,kind,c.getString(0),c.getLong(1))
            };list
        }catch(_:Exception){failed=true;emptyList()}
        Snapshot(from,through,values)
    }
    /** Reset retires asynchronous capture/typing tokens; old work cannot recreate cleared counters. */
    suspend fun clear(onlyWords:Boolean):Boolean=withContext(io) {
        synchronized(this) {
            if(onlyWords)pending.keys.removeAll{wordKind(it.kind)}else {pending.clear();consent=if(enabled)Consent()else null}
        }
        try {
            if(::file.isInitialized&&file.exists())database().execSQL(if(onlyWords)"DELETE FROM daily WHERE kind IN ('word','changed_spelling')" else "DELETE FROM daily")
            failed=false;true
        }catch(_:Exception){failed=true;false}
    }
}
