package ly.anoma.hex.own

import android.content.Context
import android.util.AtomicFile
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import ly.anoma.hex.Entry
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.Toggle
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingWord
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.exp
import kotlin.math.ln

/** How somebody writes in one language: how often they use each of the model's words, and each after which. It makes those
 * words likelier wherever the model is asked, so for corrections, completions, next words and swipes alike. It stays in one
 * file on the phone, which no backup copies. */
internal class Habits private constructor(private val model: TypingModel, private val file: File) {
    private val words = ConcurrentHashMap<Int, Float>()
    private val pairs = ConcurrentHashMap<Long, Float>()
    /** For each word, what was written after it. */
    private val after = ConcurrentHashMap<Int, ConcurrentHashMap<Int, Float>>()
    private val firsts = ConcurrentHashMap<Int, Float>()
    /** After which two words each word was written, by the pair of them. */
    private val thrice = ConcurrentHashMap<Long, ConcurrentHashMap<Int, Float>>()
    /** Spellings the model lacks, counted until they are worth keeping. */
    private val strange = ConcurrentHashMap<String, Int>()
    /** What a spelling no dictionary has was changed into by hand, and how often. */
    private val slips = ConcurrentHashMap<String, ConcurrentHashMap<String, Float>>()
    /** The last words written: whoever used a word a moment ago is likelier to use it again. */
    private val lately = ArrayDeque<Int>()
    private val fresh = ConcurrentHashMap<Int, Int>()
    /** The two words before the cursor and what was written after both, looked up once and not for every word asked about. */
    private class Place(val previous: Int, val seen: Map<Int, Float>, val all: Float)
    @Volatile private var place: Place? = null
    @Volatile private var total = 0f
    /** One bit for each word of the model that was ever used, as this is asked thousands of times for one tap. */
    private val used = LongArray((model.words + 63) / 64)
    private var unsaved = 0
    // Durable per-language revision. The header has no tabs, so earlier
    // readers ignore it; every existing habit row remains the same format.
    private var revision=0L
    private var persistedRevision=0L
    private var mutationSession:KeyboardStats.Session?=null
    private var mutationStats:TypingStats.Consent?=null
    private val mutations=LinkedHashMap<String,Long>()
    private fun resetMeasurement(){
        val performance=KeyboardStats.consent;val stats=TypingStats.consent
        if(performance!==mutationSession||stats!==mutationStats){mutations.clear();mutationSession=performance;mutationStats=stats}
    }
    private fun mutation(kind:String,count:Long=1){
        resetMeasurement();if(mutationSession!=null||mutationStats!=null)mutations[kind]=(mutations[kind]?:0)+count
    }
    private var scheduled=false
    @Volatile private var retired=false
    /** All mutations, including unknown words, undo and manual fixes, participate in the save threshold. */
    private fun dirty(){
        if(retired)return
        if(revision<Long.MAX_VALUE)revision++
        unsaved=(unsaved+1).coerceAtMost(SAVE_EVERY)
        if(unsaved>=SAVE_EVERY&&!scheduled){scheduled=true;writer.execute(this::save)}
    }
    @Synchronized private fun retire(){retired=true;unsaved=0}
    data class Counts(val words:Int,val pairs:Int,val pending:Int,val fixes:Int)
    @Synchronized fun counts()=Counts(words.size,pairs.size,strange.size,slips.size)
    data class StoreState(val counts:Counts,val revision:Long,val persisted:Long,val dirty:Long)
    @Synchronized fun state()=StoreState(counts(),revision,persistedRevision,(revision-persistedRevision).coerceAtLeast(0L))

    /** What [word] costs after [previous] when the model alone says [cost], in nats. Never more. */
    fun cost(previous: Int, word: Int, cost: Double): Double {
        if (word < 0 || word >= model.words) return cost
        if (used[word shr 6] ushr (word and 63) and 1L == 0L) return cost
        val seen = total
        val trust = ALONE * seen / (seen + ALONE_AFTER)
        var share = (1 - trust) * exp(-cost) + trust * (words[word] ?: 0f) / seen.coerceAtLeast(1f)
        val before = if (previous >= 0) firsts[previous] ?: 0f else 0f
        if (before > 0f) {
            val sure = PAIRED * before / (before + PAIRED_AFTER)
            share = (1 - sure) * share + sure * (pairs[key(previous, word)] ?: 0f) / before
        }
        val here = place
        if (here != null && previous >= 0 && here.previous == previous) {
            val sure = THRICE * here.all / (here.all + THRICE_AFTER)
            share = (1 - sure) * share + sure * (here.seen[word] ?: 0f) / here.all
        }
        fresh[word]?.let { share += FRESH * it / LATELY }
        return minOf(cost, -ln(share.coerceAtLeast(1e-12)))
    }

    /** [text] now stands before the cursor. */
    fun stand(text: String) {
        val last = TypingWord.previousWord(text)
        val rest = text.trimEnd().dropLast(last.length)
        val one = if (last.isEmpty() || rest.length == text.trimEnd().length) -1 else model.index(last)
        val two = if (one < 0) -1 else TypingWord.previousWord(rest).let { if (it.isEmpty()) -1 else model.index(it) }
        val seen = if (two < 0) null else thrice[key(two, one)]
        place = seen?.values?.sum()?.takeIf { it > 0f }?.let { Place(one, seen, it) }
    }

    /** Require repeated, consistent evidence for each step of a personal continuation.
     * Look up the two-word context directly so generated words never change [place]. */
    fun usualNext(earlier: Int, previous: Int, strict: Boolean): Int? {
        if (earlier < 0 || previous < 0) return null
        val counts = thrice[key(earlier, previous)] ?: return null
        val likely = counts.maxByOrNull { it.value } ?: return null
        val minimum = if (strict) 3f else TWICE
        return likely.key.takeIf { likely.value >= minimum && likely.value >= counts.values.sum() * .75f }
    }

    /** What was written after [previous] more than once, the commonest first; what came after the last two words before that. */
    fun next(previous: Int, most: Int = 6): List<Int> {
        val both = place?.takeIf { it.previous == previous }?.seen?.entries?.sortedByDescending { it.value }?.take(2)?.map { it.key }.orEmpty()
        return (both + after[previous]?.entries?.filter { it.value >= TWICE }?.sortedByDescending { it.value }?.take(most)?.map { it.key }.orEmpty()).distinct().take(most)
    }

    /** The words used more than once that go on from [prefix], the likeliest after [previous] first. */
    fun completions(prefix: String, previous: Int, most: Int = 2): List<Int> = if (prefix.isEmpty()) emptyList() else
        words.entries.asSequence().filter { it.value >= TWICE && model.begins(it.key, prefix) }
            .map { it.key }.toList().let { model.likeliest(it, previous, most) }

    /** [word] was written after [previous], and that after [earlier], all lowercase. True when it is a spelling the model lacks that has now been
     * written often enough to be a word of its own. */
    @Synchronized fun wrote(earlier: String?, previous: String?, word: String): Boolean {
        val id = model.index(word)
        if (id < 0) {
            if (strange.size > MOST_STRANGE) strange.clear()
            val seen=strange.merge(word,1){a,b->(a+b).coerceAtMost(OFTEN)}?:0
            mutation("pendingUnknownAttempt");if(seen>=OFTEN)mutation("thresholdEligible")
            dirty()
            // Retry an eligible unknown word if Android denied or failed its previous dictionary write.
            return seen>=OFTEN
        }
        val before = previous?.let(model::index) ?: -1
        val first = if (before >= 0) earlier?.let(model::index) ?: -1 else -1
        put(before, id, 1f)
        if (first >= 0) third(first, before, id, 1f)
        lately.addLast(id); fresh.merge(id, 1, Int::plus)
        if (lately.size > LATELY) lessRecent(lately.removeFirst())
        if (total > MOST) fade()
        mutation("knownWordRecorded")
        dirty()
        return false
    }

    private fun lessRecent(id: Int) {
        fresh.computeIfPresent(id) { _, times -> (times - 1).takeIf { it > 0 } }
    }

    /** A word that was counted was deleted or changed after all. */
    @Synchronized fun unwrote(earlier: String?, previous: String?, word: String) {
        val id = model.index(word)
        mutation("retractionAttempt")
        if(if(id<0)strange.containsKey(word) else words.containsKey(id))mutation("retractionFound")
        dirty()
        if (id < 0) { strange.computeIfPresent(word) { _, times -> (times - 1).takeIf { it > 0 } }; return }
        fun less(now: Float) = (now - 1f).takeIf { it >= FAINT }
        val recent = lately.lastIndexOf(id)
        if (recent >= 0) lessRecent(lately.removeAt(recent))
        if (words[id] == null) return
        words.computeIfPresent(id) { _, times -> less(times) }
        total = (total - 1f).coerceAtLeast(0f)
        val before = previous?.let(model::index) ?: -1
        if (before < 0 || pairs[key(before, id)] == null) return
        pairs.computeIfPresent(key(before, id)) { _, times -> less(times) }
        firsts.computeIfPresent(before) { _, times -> less(times) }
        after[before]?.computeIfPresent(id) { _, times -> less(times) }
        val first = earlier?.let(model::index) ?: -1
        if (first >= 0) thrice[key(first, before)]?.computeIfPresent(id) { _, times -> less(times) }
    }

    /** How often a spelling no dictionary has was written. */
    fun strangers(word: String) = strange[word] ?: 0

    /** [typed], which no dictionary has, was changed into [meant] by hand. */
    @Synchronized fun slipped(typed: String, meant: String) {
        // What the person asked for stays.
        if (slips.size > MOST_STRANGE) slips.entries.removeIf { slip -> slip.value.values.none { it >= ALWAYS } }
        slips.getOrPut(typed) { ConcurrentHashMap() }.merge(meant, 1f, Float::plus)
        strange.remove(typed)
        mutation("manualFixRecorded");dirty()
    }
    /** [typed] was what was meant after all. */
    @Synchronized fun unslipped(typed: String, meant: String) {
        if (slips[typed]?.remove(meant) != null) {mutation("manualFixRemoved");dirty()}
    }
    /** From now on [typed] becomes [meant] by itself: the person said so. */
    @Synchronized fun always(typed: String, meant: String) {
        slips[typed] = ConcurrentHashMap<String, Float>().also { it[meant] = ALWAYS }
        strange.remove(typed)
        mutation("explicitAlwaysRecorded");dirty()
    }
    private fun settled() = slips.mapNotNull { (typed, all) ->
        all.entries.firstOrNull { it.value >= ALWAYS }?.let { typed to it.key }
    }
    /** What [typed] was changed into before, and whether that happened often enough to do it unasked. */
    fun meant(typed: String): Pair<String, Boolean>? {
        val known = slips[typed]?.entries?.sortedByDescending { it.value } ?: return null
        val best = known.firstOrNull() ?: return null
        return best.key to (best.value >= SURE && best.value > known.drop(1).sumOf { it.value.toDouble() } * 2)
    }

    private fun put(previous: Int, id: Int, times: Float) {
        words.merge(id, times, Float::plus); total += times
        used[id shr 6] = used[id shr 6] or (1L shl (id and 63))
        if (previous >= 0) pair(previous, id, times)
    }
    private fun pair(previous: Int, id: Int, times: Float) {
        val now = pairs.merge(key(previous, id), times, Float::plus) ?: times
        firsts.merge(previous, times, Float::plus)
        after.getOrPut(previous) { ConcurrentHashMap() }[id] = now
    }
    private fun third(earlier: Int, previous: Int, id: Int, times: Float) {
        thrice.getOrPut(key(earlier, previous)) { ConcurrentHashMap() }.merge(id, times, Float::plus)
    }

    /** What was written long ago counts for less, and what was written once goes. */
    private fun fade() {
        val oldWords = words.toMap(); val oldPairs = pairs.toMap(); val oldThirds = thrice.toMap()
        words.clear(); pairs.clear(); after.clear(); firsts.clear(); thrice.clear(); total = 0f; used.fill(0); place = null
        for ((id, times) in oldWords) if (times / 2 >= FAINT) put(-1, id, times / 2)
        for ((both, times) in oldPairs) if (times / 2 >= FAINT) pair((both ushr 32).toInt(), both.toInt(), times / 2)
        for ((both, seen) in oldThirds) for ((id, times) in seen) if (times / 2 >= FAINT) third((both ushr 32).toInt(), both.toInt(), id, times / 2)
        mutation("fadedWords",(oldWords.size-words.size).toLong());mutation("fadedPairs",(oldPairs.size-pairs.size).toLong())
    }

    /** AtomicFile can log, rather than throw, on rename failure. Verify the
     * actual complete bytes on the existing writer before claiming persistence.
     * No text or digest ever leaves this private comparison. */
    private fun writeVerified(text:String):LongArray {
        val bytes=text.toByteArray();val store=AtomicFile(file);val started=KeyboardStats.now()
        val out=store.startWrite()
        try{out.write(bytes);store.finishWrite(out)}catch(error:Exception){store.failWrite(out);throw error}
        val verifying=KeyboardStats.now();var at=0
        store.openRead().use{input->
            val buffer=ByteArray(8192)
            while(at<bytes.size){val n=input.read(buffer,0,minOf(buffer.size,bytes.size-at));check(n>0)
                for(i in 0 until n)check(buffer[i]==bytes[at+i]);at+=n}
            check(input.read()==-1)
        }
        return longArrayOf(verifying-started,KeyboardStats.now()-verifying)
    }

    @Synchronized fun save() {
        scheduled=false
        if (retired||unsaved == 0) return
        val changes=unsaved;val snapshotRevision=revision;val lastPersisted=persistedRevision
        unsaved = 0
        val text = buildString {
            append(REVISION_HEADER).append(snapshotRevision).append('\n')
            for ((id, times) in words) append(model.text(id)).append('\t').append(times).append('\n')
            for ((both, times) in pairs) append(model.text((both ushr 32).toInt())).append('\t').append(model.text(both.toInt()))
                .append('\t').append(times).append('\n')
            for ((both, seen) in thrice) for ((id, times) in seen) append(model.text((both ushr 32).toInt())).append('\t').append(model.text(both.toInt()))
                .append('\t').append(model.text(id)).append('\t').append(times).append('\n')
            for ((word, times) in strange) append("?\t").append(word).append('\t').append(times).append('\n')
            for ((typed, all) in slips) for ((meant, times) in all) append("!\t").append(typed).append('\t').append(meant).append('\t').append(times).append('\n')
        }
        val count=counts()
        val measurement=KeyboardStats.consent
        val stats=TypingStats.consent
        resetMeasurement();val recorded=mutations.toMap()
        writer.execute {
            if(retired)return@execute
            val began=KeyboardStats.now()
            val actual=runCatching { writeVerified(text) }.getOrNull()
            val written=actual!=null
            val durable=synchronized(this){
                if(written){if(!retired)persistedRevision=maxOf(persistedRevision,snapshotRevision)}
                else {
                    // The next event or field close retries. A failed disk write must not become a clean state.
                    if(!retired)unsaved=(unsaved+changes).coerceAtMost(SAVE_EVERY)
                }
                persistedRevision
            }
            KeyboardStats.event(measurement,"Typing habits","local store",if(written)"persisted" else "write_failed",KeyboardStats.now()-began,model.language,
                details=mapOf("words" to count.words.toLong(),"pairs" to count.pairs.toLong(),"pending" to count.pending.toLong(),"fixes" to count.fixes.toLong(),
                    "revision" to snapshotRevision,"persistedRevision" to durable,"dirtyRevisionDelta" to (snapshotRevision-lastPersisted).coerceAtLeast(0),"dirtyBatch" to changes.toLong(),"writeVerified" to if(written)1L else 0L)+
                    (actual?.let{mapOf("writeMs" to it[0],"verifyMs" to it[1])}?:emptyMap())+recorded.mapKeys{"mutation_${it.key}"},statsToken=stats)
        }
    }

    @Synchronized private fun load() {
        val measurement=KeyboardStats.consent;val stats=TypingStats.consent;val began=KeyboardStats.now()
        if(!file.exists()){
            KeyboardStats.event(measurement,"Typing habits","local store","new_store",0,model.language,details=mapOf("words" to 0L,"pairs" to 0L,"pending" to 0L,"fixes" to 0L,"revision" to 0L,"persistedRevision" to 0L),statsToken=stats)
            return
        }
        var savedRevision=0L;var rows=0L;var accepted=0L;var rejected=0L;var legacy=true
        val loaded=runCatching {
            AtomicFile(file).openRead().bufferedReader().useLines { lines ->
                for (line in lines) {
                    if(rows==0L&&line.startsWith(REVISION_HEADER)){
                        val number=line.removePrefix(REVISION_HEADER).toLongOrNull()?.takeIf{it>=0}
                        if(number==null)rejected++ else {savedRevision=number;legacy=false}
                        rows++;continue
                    }
                    rows++
                    val parts=line.split('\t')
                    val times=parts.last().toFloatOrNull()?.takeIf{it.isFinite()&&it>0f}
                    if(parts.size<2||times==null){rejected++;continue}
                    if(parts[0]=="?"){strange.merge(parts[1],times.toInt()){a,b->(a+b).coerceAtMost(OFTEN)};accepted++;continue}
                    if(parts[0]=="!"&&parts.size==4){slips.getOrPut(parts[1]){ConcurrentHashMap()}.merge(parts[2],times,Float::plus);accepted++;continue}
                    val id=model.index(parts[parts.size-2]);if(id<0){rejected++;continue}
                    when(parts.size){
                        2->{put(-1,id,times);accepted++}
                        3->{val before=model.index(parts[0]);if(before>=0){pair(before,id,times);accepted++}else rejected++}
                        4->{val one=model.index(parts[0]);val two=model.index(parts[1]);if(one>=0&&two>=0){third(one,two,id,times);accepted++}else rejected++}
                        else->rejected++
                    }
                }
            }
        }.isSuccess
        if(loaded){
            // A word may have reached this newly attached model before its
            // asynchronous load. Keep that in-memory mutation revision too.
            val already=(revision-persistedRevision).coerceAtLeast(0L)
            persistedRevision=savedRevision
            revision=savedRevision+already.coerceAtMost(Long.MAX_VALUE-savedRevision)
        }
        val count=counts()
        KeyboardStats.event(measurement,"Typing habits","local store",if(loaded)"reloaded" else "read_failed",KeyboardStats.now()-began,model.language,
            details=mapOf("words" to count.words.toLong(),"pairs" to count.pairs.toLong(),"pending" to count.pending.toLong(),"fixes" to count.fixes.toLong(),
                "revision" to revision,"persistedRevision" to persistedRevision,"parseRows" to rows,"headerRows" to if(legacy)0L else 1L,"parseAccepted" to accepted,"parseRejected" to rejected,"legacyStore" to if(legacy)1L else 0L),statsToken=stats)
    }

    companion object {
        /** How far a word's own count, and its count after the word before, may outweigh the model, and after how much writing
         * half of that is reached. */
        private const val ALONE = 0.25
        private const val ALONE_AFTER = 300f
        private const val PAIRED = 0.6
        private const val PAIRED_AFTER = 3f
        private const val THRICE = 0.7
        private const val THRICE_AFTER = 2f
        /** How much likelier the last words are, and how many of them count. */
        private const val FRESH = 0.08
        private const val LATELY = 40
        /** So often a spelling has to be changed into the same word before that happens by itself. */
        private const val SURE = 2f
        /** Far more often than anything is changed by hand: how a fix the person asked for is told apart. */
        private const val ALWAYS = 1_000f
        private const val TWICE = 1.5f
        private const val FAINT = 0.6f
        private const val MOST = 30_000f
        private const val MOST_STRANGE = 2_000
        private const val OFTEN = 3
        private const val SAVE_EVERY = 25
        private const val REVISION_HEADER="# h4x-habits-v1 revision="
        private const val PREFERENCES = "own.typing"
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "Hex habits").apply { isDaemon = true } }
        private val models = ConcurrentHashMap<String, TypingModel>()

        private fun key(previous: Int, word: Int) = (previous.toLong() shl 32) or word.toLong()
        private fun file(context: Context, language: String) = File(context.noBackupFilesDir, "habits-$language.tsv")
        private fun saved(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        fun wanted(context: Context) = saved(context).getBoolean("habits", true)
        fun languageStates():Map<String,StoreState> = models.entries.mapNotNull{(language,model)->model.habits?.state()?.let{language to it}}.toMap()
        fun counts():Counts = models.values.mapNotNull{it.habits?.counts()}.fold(Counts(0,0,0,0)){a,b->
            Counts(a.words+b.words,a.pairs+b.pairs,a.pending+b.pending,a.fixes+b.fixes)
        }
        /** Only counts from saved, unloaded language files. Do not present an unloaded language as zero learning.
         * Reads structural row shapes off the main thread; never returns any spelling. */
        fun savedUnloaded(context:Context):Counts {
            var result=Counts(0,0,0,0)
            for(language in Spelling.JUDGED){
                if(models[language]?.habits!=null)continue
                val saved=file(context,language);if(!saved.exists())continue
                val count=runCatching {
                    var words=0;var pairs=0;var pending=0;var fixes=0
                    AtomicFile(saved).openRead().bufferedReader().useLines{lines->lines.forEach{line->
                        when{line.startsWith("?\t")->pending++;line.startsWith("!\t")->fixes++;
                            line.count{it=='\t'}==1->words++;line.count{it=='\t'}==2->pairs++}
                    }}
                    Counts(words,pairs,pending,fixes)
                }.getOrNull()?:continue
                result=Counts(result.words+count.words,result.pairs+count.pairs,result.pending+count.pending,result.fixes+count.fixes)
            }
            return result
        }

        /** [model] from now on knows the habits in its language, if they are wanted. */
        @Synchronized fun join(context: Context, model: TypingModel): TypingModel {
            models[model.language] = model
            if (model.habits == null && wanted(context)) model.habits = Habits(model, file(context, model.language)).also { writer.execute(it::load) }
            return model
        }

        fun saveAll() { for (model in models.values) model.habits?.let { writer.execute(it::save) } }

        /** The same, done when this returns. */
        fun saveNow() {
            saveAll()
            // Saving puts the writing itself after what waits already, so one turn more.
            repeat(2) { writer.submit {}.get() }
        }

        fun want(context: Context, on: Boolean) {
            saved(context).edit { putBoolean("habits", on) }
            refresh(context)
        }

        /** Turning learning off pauses it. Only the separate Forget action erases the files. */
        @Synchronized fun refresh(context: Context) {
            if (wanted(context)) for (model in models.values) join(context, model)
            else for (model in models.values) {
                model.habits?.save()
                model.habits = null
            }
        }

        /** The fixes the person asked for, read once what was saved is loaded. Not on the main thread. */
        fun always(context: Context): List<Pair<String, String>> {
            for (language in Spelling.JUDGED) LeanTyping.available(context,language)?.let{join(context,it)}
            return writer.submit(java.util.concurrent.Callable {
                models.values.flatMap { it.habits?.settled().orEmpty() }.distinct().sortedBy { it.first }
            }).get()
        }
        /** The fix isn't made by itself any more. Not on the main thread. */
        fun dropAlways(context: Context, typed: String, meant: String) {
            always(context)
            for (model in models.values) model.habits?.let { it.unslipped(typed, meant); it.save() }
            PersonalFixes.settled(context, typed, meant)
        }

        /** What was learned becomes what the [files] of a backup hold. */
        @Synchronized fun replace(context: Context, files: Map<String, String>) {
            for (model in models.values){model.habits?.retire();model.habits=null}
            // On the writer's thread, so that nothing still being saved lands on top.
            writer.submit { for ((name, text) in files) AtomicFile(File(context.noBackupFilesDir, name)).put(text) }.get()
            if (wanted(context)) for (model in models.values) join(context, model)
        }

        /** Everything that was learned goes, from memory and from the phone. */
        @Synchronized fun forget(context: Context) {
            PersonalFixes.forget(context)
            for (model in models.values){model.habits?.retire();model.habits=null}
            val measurement=KeyboardStats.consent;val stats=TypingStats.consent
            val languages=if(stats!=null)models.values.map{it.language}.distinct()else emptyList()
            writer.execute {
                val files=context.noBackupFilesDir.listFiles { one -> one.name.startsWith("habits-") }.orEmpty()
                val clean=files.map{it.delete()||!it.exists()}.all{it}
                KeyboardStats.event(measurement,"Typing habits","local store",if(clean)"forgotten" else "forget_failed",statsToken=stats)
                if(clean)for(language in languages)TypingStats.diagnostic("Typing habits","local store","forgotten_counts",
                    mapOf("words" to 0L,"pairs" to 0L,"pending" to 0L,"fixes" to 0L,"revision" to 0L,"persistedRevision" to 0L),language=language,token=stats)
            }
            if (wanted(context)) for (model in models.values) model.habits = Habits(model, file(context, model.language))
        }
    }
}

/** Follows the text as it is written and tells [Habits] about each word one word late, once it has stayed as it is: a
 * correction that was taken back, or a word deleted at once, teaches nothing. */
internal class HabitWatch {
    /** The ends of the texts the last words were learned in, so that none counts twice. */
    private val told = ArrayDeque<String>()

    /** A word ended, and [text] is what stands before the cursor. [all] when nothing more follows, so the last one counts too.
     * [habits] are those of a word's own language.
     * [learned] hears of a spelling that has become a word of its own, and the text before it. */
    fun ended(text: String, habits: (String) -> Habits?, all: Boolean, learned: (String, String) -> Unit) {
        val whole = text.trimEnd(); val line = whole.substringAfterLast('\n')
        val cut = text.length >= REACH && line.length == whole.length
        val found = WORD.findAll(line).toList()
        val last = found.lastIndex - if (all) 0 else 1
        for (at in maxOf(0, if (all) last - 1 else last)..last) {
            val one = found[at]
            // The first of a cut line may be half a word.
            if (one.range.first == 0 && cut) continue
            val end = line.substring(0, one.range.last + 1).takeLast(MARK)
            if (end in told) continue
            // Part of an address, a number or a name of a file.
            val around = listOf(line.getOrNull(one.range.first - 1), line.getOrNull(one.range.last + 1))
            if (around.any { it != null && (it.isDigit() || it in "@/_#\\-") } || line.getOrNull(one.range.last + 2)?.isLetter() == true &&
                around[1] == '.') continue
            val counts = habits(one.value) ?: continue
            told.addLast(end); if (told.size > 8) told.removeFirst()
            val (earlier, before) = beside(line, found, at)
            if (counts.wrote(earlier, before, plain(one))) learned(one.value, line.substring(0, one.range.first))
        }
        if (all) told.clear()
    }

    fun forget() = told.clear()

    /** [text] ends in a word that is being deleted or changed: if it already counted, it doesn't any more. */
    fun dropped(text: String, habits: (String) -> Habits?) {
        val line = text.trimEnd().substringAfterLast('\n')
        if (!told.remove(line.takeLast(MARK))) return
        val found = WORD.findAll(line).toList()
        val one = found.lastOrNull() ?: return
        val (earlier, before) = beside(line, found, found.lastIndex)
        habits(one.value)?.unwrote(earlier, before, plain(one))
    }

    /** The two words before the one [at], unless a mark stands between them. */
    private fun beside(line: String, found: List<MatchResult>, at: Int): Pair<String?, String?> {
        fun before(place: Int) = found.getOrNull(place - 1)?.takeIf { line.substring(it.range.last + 1, found[place].range.first).isBlank() }
        val one = before(at)
        return one?.let { before(at - 1) }?.let(::plain) to one?.let(::plain)
    }

    private fun plain(word: MatchResult) = word.value.replace('’', '\'').lowercase()

    private companion object {
        val WORD = Regex("\\p{L}[\\p{L}'’]*")
        /** As much of the text as the keyboard reads. */
        const val REACH = 96
        const val MARK = 40
    }
}

/** The switch for [Habits], and the way to have it all forgotten. */
@Composable
internal fun HabitRow() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(Habits.wanted(context)) }
    var counts by remember { mutableStateOf(Habits.counts()) }
    var stored by remember { mutableStateOf(Habits.Counts(0,0,0,0)) }
    var languages by remember { mutableStateOf(Habits.languageStates()) }
    LaunchedEffect(on){if(on){stored=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){Habits.savedUnloaded(context)};while(true){counts=Habits.counts();languages=Habits.languageStates();kotlinx.coroutines.delay(2000)}}}
    Toggle(stringResource(R.string.own_habits), stringResource(R.string.own_habits_detail), on, default = true, noteLines = Int.MAX_VALUE) { on = it; Habits.want(context, it) }
    if(on){
        Entry(stringResource(R.string.typing_habits_counts),stringResource(R.string.typing_habits_counts_detail,counts.words,counts.pairs,counts.pending,counts.fixes),value="",titleLines=2)
        for((language,state)in languages.toSortedMap()){
            val name=java.util.Locale.forLanguageTag(language).getDisplayLanguage(java.util.Locale.getDefault()).ifEmpty{language};val one=state.counts
            Entry(name,stringResource(R.string.typing_habits_counts_detail,one.words,one.pairs,one.pending,one.fixes),value="",titleLines=2)
        }
        if(stored!=Habits.Counts(0,0,0,0))Entry(stringResource(R.string.typing_habits_saved),stringResource(R.string.typing_habits_counts_detail,stored.words,stored.pairs,stored.pending,stored.fixes),value="",titleLines=2)
    }
}

@Composable
internal fun HabitForget() {
    val context = LocalContext.current
    var forgotten by remember { mutableStateOf(false) }
    if (forgotten) Entry(stringResource(R.string.own_habits_forgotten)) else ConfirmAction(stringResource(R.string.own_habits_forget), onConfirm = { Habits.forget(context); forgotten = true })
}

/** Which other language the same keys type. */
@Composable
internal fun SecondLanguageRow(revision: Int) {
    val context = LocalContext.current
    val main = ly.anoma.hex.speech.typingLayout(ly.anoma.hex.typing.TypingPreferences(context).pinnedLayout,
        ly.anoma.hex.speech.SpeechPreferences(context).spoken)?.layoutCode
    val choice = remember(revision) { TwoLanguages.choice(context) }
    val every = listOf("", "none") + (TwoLanguages.all - listOfNotNull(main).toSet())
    fun name(language: String) = java.util.Locale.forLanguageTag(language).getDisplayLanguage(java.util.Locale.forLanguageTag(language))
        .replaceFirstChar { it.uppercase() }
    val automatic = stringResource(R.string.settings_automatic)
    val selected = choice.takeIf { it in every }.orEmpty()
    val label = when (selected) {
        "" -> automatic
        "none" -> stringResource(R.string.own_second_none)
        else -> name(choice)
    }
    fun set(value: String) { TwoLanguages.choose(context, value) }
    var open by remember { mutableStateOf(false) }
    val effective = TwoLanguages.second(context, main)?.let(::name) ?: stringResource(R.string.own_second_none)
    val detail = if (choice.isNotEmpty() && choice == main)
        "Saved · ${name(choice)}. This is your main language, so Automatic applies."
        else stringResource(R.string.own_second_detail)
    ResetEntry(R.string.own_second, detail,
        if (selected.isEmpty()) "$automatic · $effective" else label, choice, "",
        { open = true }, if (selected.isEmpty()) "$automatic · $effective" else automatic, dropdown = true, change = ::set)
    if (open) Dialog(onDismissRequest = { open = false }) {
        ly.anoma.hex.Card {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ly.anoma.hex.Label(stringResource(R.string.own_second), size = 18, mod = Modifier.padding(16.dp))
                Column(Modifier.selectableGroup()) {
                    every.forEach { code ->
                        Rule()
                        val title = when (code) {
                            "" -> automatic
                            "none" -> stringResource(R.string.own_second_none)
                            else -> name(code)
                        }
                        val detail = when (code) {
                            "" -> stringResource(R.string.second_auto_detail) + if (selected.isEmpty()) " · $effective" else ""
                            "none" -> stringResource(R.string.second_off_detail)
                            else -> null
                        }
                        ly.anoma.hex.ChoiceRow(title, detail, selected == code, code.isEmpty()) {
                            set(code)
                            open = false
                        }
                    }
                }
                Rule()
                ly.anoma.hex.Entry(stringResource(R.string.home_cancel), value = "", action = { open = false })
            }
        }
    }
}
