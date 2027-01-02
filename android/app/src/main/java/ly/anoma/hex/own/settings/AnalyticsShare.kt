package ly.anoma.hex.own

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.*
import ly.anoma.hex.R

/** The one zip offered to other apps: made when somebody shares, in a folder of its own in the cache. */
internal object AnalyticsCopy {
    private const val KEEP_MS = 60 * 60_000L
    private fun folder(context: Context) = File(context.cacheDir, "analytics-out")

    /** Removes copies older than an hour, or [all]. Younger ones may still be read by the app they were shared with. */
    fun clean(context: Context, all: Boolean = false) {
        folder(context).listFiles().orEmpty().filter { all || System.currentTimeMillis() - it.lastModified() > KEEP_MS }.forEach {
            // Only our private export staging directories can hold unfinished section files.
            if(it.isDirectory&&it.name.startsWith("review-"))it.deleteRecursively()else it.delete()
        }
    }

    fun about(context: Context, pages: List<LocalHistory.Page>,stats:TypingStats.ShareSnapshot): String {
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        return buildString {
            appendLine("h4x local analytics, shared by hand. One JSON object per line, oldest first.")
            appendLine("App $version, Android ${Build.VERSION.RELEASE}")
            val heap=context.getSystemService(android.app.ActivityManager::class.java)?.memoryClass?:0
            val heapBucket=when{heap<=0->"unknown";heap<=128->"≤128 MiB";heap<=256->"129–256 MiB";heap<=512->"257–512 MiB";else->">512 MiB"}
            val cores=Runtime.getRuntime().availableProcessors()
            appendLine("Latest analytics row schema: 3; app heap class $heapBucket; available processor bucket ${if(cores<=4)"≤4" else if(cores<=8)"5–8" else ">8"}.")
            for (page in pages) {
                appendLine("${page.kind.export}: ${page.count} events")
                val (dropped,failed)=LocalHistory.writeCoverage(page.kind)
                appendLine("${page.kind.export}: $dropped refused at bounded queue, $failed write errors in current app process (not the selected export interval).")
            }
            appendLine()
            appendLine("corrections.jsonl: what autocorrect, picks and spacing did. \"slip\" is the kind of difference, never the letters.")
            appendLine("Times in it are rounded down to the minute.")
            appendLine("performance.jsonl: speed, source and outcome of predictions, dictation, grammar and rewriting, in milliseconds.")
            appendLine("\"settings\" lists fixed switches and keyboard language codes plus counts of enabled pack categories.")
            appendLine("Decoder opportunities and candidates describe eligible word boundaries, not measured accuracy. CORRECTION_ON_SPACE/MARK reports a successful replacement dispatch; DECODER_EDITOR_OBSERVED is an actual existing bounded editor read. DECODER_TERMINAL distinguishes no candidate, failed dispatch, observed retention across a subsequent edit, undo dispatch, changed or relocated context, and unknown outcomes. The episode value links related outcomes within a run using a random namespace, not a user or device ID.")
            appendLine("Learning records include bounded status categories and aggregate dictionary/habit counts, never entries. Habit revisions and persisted revisions are per language. New snapshots carry a backward-compatible private revision header and verify exact saved bytes locally before reporting persistence. Parse rows, accepted/rejected counts and numeric mutation gauges distinguish local recording, threshold eligibility, retractions and actual save/reload; mutation counts are cumulative for the current process consent, not sums across repeated snapshots. Dictionary timing and Java heap are recorded only with local analytics enabled. New dictionary records preserve the existing submission-to-heap-sample total and partition it into worker queue, personal/import/name read and lexicon construction, pack-index resolution, and final bookkeeping through the heap sample. Reader presence distinguishes an unavailable optional reader; packCacheHit is the actual existing language/selection cache lookup, omitted without a pack reader. These are local timings, not CPU time, whole-device RAM or spelling accuracy.")
            appendLine("wordScoreBucket describes the decoder's literal-word cost (0 below 4, 1 below 7, 2 below 10, 3 higher, 4 unavailable or nonfinite). languageConfidence describes separation between two model costs (0 near tie, 1 weak, 2 moderate, 3 strong or missing/nonfinite). Neither is a calibrated probability.")
            appendLine("Legacy visibleOptions and visiblePackOptions count the proposed strip snapshot, not an actual rendered impression. rank is one-based slot order; slotBound identifies a real bound action. actualDraw and actualDrawnOptions, when present, are renderer acknowledgements. Java heap MiB is not total device RAM.")
            appendLine("Vocabulary prefix and Vocabulary strip events (same random episode) distinguish indexed compatible packs, exact prefix scans, context qualification, offered/pool/rank drops, actual draw and confirmed pick. An offerEpisode in corrections links a prior strip or pick, not an assertion that the pack caused a correction. Queries may have early/settled passes in two languages; membership counts overlap and attributions are capped. Settings snapshots can be reused for at most one second; settingsSampleAgeMs reports their age on the terminal. The strip terminal is observed activity, never correctness. FIXED_BY_HAND is a successful near-spelling pick, not a bad pick.")
            appendLine("Next-word events with the same episode link editor-context acquisition, local/download queue and compute phases, the fixed 90 ms ranking budget, published versus actually drawn suggestions and observed strip terminals. Superseded, disabled and score-only results do not replace previously delivered slots. A retained or chosen word is not independently verified correctness.")
            appendLine("Next-key windows count one terminal per eligible cue, fixed abstention/supersession/hidden-or-not-drawn reasons, confidence buckets and the actual first-frame strength/edge alpha/reveal categories. Compared-key lead time is observed drawing time before the next comparable key, not all typing accuracy; no letter or keycode is exported.")
            appendLine("Inline phrase lineage distinguishes request, eligibility, model response, actual draw and terminal including never-shown candidates. Local context metrics count observed rows/recall/alternatives, actual gate rejection and rank-floor rejection, not text or model correctness. Superseded context work stops at candidate boundaries.")
            appendLine("Grammar lineage links an eligible live or manual check to worker phases, model termination/cancellation, proposal and actual underline/card draw events. Applies/undos require the existing editor readback; ignores are explicit choices. Repeated suggestion refreshes coalesced for the same ongoing edit are counted separately. Stopped generations are not crashes; offers/draws are not distinct mistakes or accuracy.")
            appendLine("Dictation lineage joins an originally eligible explicit take to microphone/prepare, actual decode terminal, stop cause, exact preview and tail/full work, verified editor readback or dispatch-only/recovery/review. No speech text, audio samples, editor ID or content is exported; decoded is not transcription accuracy or successful insertion. Canceled and interrupted captures are distinct.")
            appendLine("Dictation outcome separates original recognition, immediate formatting, verified editor commits, and observed net word alignment over a bounded 20-second same-editor window. Removed/replaced words are observed changes, not recognition mistakes. Added words in an anchored span can be ordinary continued typing. Unknown, dispatch-only, early/partial and recovery outcomes are separate. Annotate/Meeting count only actually persisted transcript segments and capture/export stages; there is no editor-edit observation on their read-only transcripts. Share chooser means opened, not delivered. Missing terminal or coverage is unknown. All outcome records are content-free. Meeting captureProcessHeapMiB is the recorder process sample; javaHeapMiB is the main receiving process. Segment audioMs is the file range, not speech-only duration.")
            appendLine()
            appendLine("Additional local typing history; switch states when this copy was prepared:")
            appendLine("Collect local stats: ${if(stats.choice.stats)"on" else "off"}; local word counts: ${if(stats.choice.words)"on" else "off"}; exact correction history: ${if(stats.choice.details)"on" else "off"}.")
            for(section in stats.sections)when(section.kind){
                TypingStats.ShareKind.Stats->appendLine("typing-stats.json: ${section.rows} numerical/fixed-category tally rows, up to 365 days; same format as the individual aggregate export.")
                TypingStats.ShareKind.Words->appendLine("typing-word-counts.json: ${section.rows} retained normalized word/spelling-change count entries, up to 365 days under the existing daily retention limits.")
                TypingStats.ShareKind.Exact->appendLine("correction-details.json: ${section.rows} bounded correction/learning events and ${section.exactWords} exact-case word count entries. Up to 30 days, 8,000 events and the existing 1,200 most frequent exact word counts; same format as the individual exact export.")
            }
            appendLine("Actual word strings included in this ZIP: ${if(stats.containsWords)"YES — anyone with the copy can read them." else "NO."}")
            appendLine("The ordinary performance and correction JSONL and aggregate stats remain text-free. Only explicitly opted-in local word/correction sections can contain word strings; protected, private and no-personalized-learning fields remain excluded.")
            appendLine("Not included: full field text, spoken audio, tap positions, app names or profile names. Crash reports are separate.")
        }
    }

    /** Counts and choices belong to exactly this completed private ZIP. The same bytes are used for Save and Share. */
    data class Review(val file:File,val pages:List<LocalHistory.Page>,val stats:TypingStats.ShareSnapshot)
    sealed interface Preparation {
        data class Ready(val review:Review):Preparation
        data object Empty:Preparation
        data object Failed:Preparation
        data object Changed:Preparation
    }
    fun manifest(pages:List<LocalHistory.Page>,stats:TypingStats.ShareSnapshot)=JSONObject()
        .put("format",2).put("includesActualWords",stats.containsWords)
        .put("typingStatsOptIn",stats.choice.stats).put("wordCountsOptIn",stats.choice.words)
        .put("exactCorrectionHistoryOptIn",stats.choice.details)
        .put("files",JSONArray().apply{
            pages.forEach{put(JSONObject().put("name",it.kind.export).put("events",it.count).put("containsWords",false))}
            stats.sections.forEach{section->put(JSONObject().put("name",section.kind.filename)
                .put(if(section.kind==TypingStats.ShareKind.Exact)"events" else "rows",section.rows)
                .put("containsWords",section.containsWords).apply{
                    if(section.kind==TypingStats.ShareKind.Exact)put("exactWordCounts",section.exactWords)
                })}
        }).toString(2)

    suspend fun valid(review:Review):Boolean=review.file.isFile&&LocalHistory.matchesReview(review.pages)&&
        TypingStats.matchesShare(review.stats.choice)&&review.file.isFile

    /** Build the whole ZIP in app-private cache before the contents preview. A
     * source read/serialization failure never opens a chooser or destination. */
    suspend fun prepare(context:Context):Preparation=withContext(Dispatchers.IO) {
        var stage:File?=null
        var output:File?=null
        var keep=false
        try {
            val root=folder(context).apply{mkdirs()}
            val work=Files.createTempDirectory(root.toPath(),"review-").toFile();stage=work
            val pages=LocalHistory.Kind.entries.map{LocalHistory.page(it)?:return@withContext Preparation.Failed}.filter{it.count>0}
            val selection=TypingStats.shareChoice()
            val stats=TypingStats.shareSnapshot(work)?:return@withContext if(TypingStats.matchesShare(selection))Preparation.Failed else Preparation.Changed
            if(!TypingStats.matchesShare(stats.choice)||!LocalHistory.matchesReview(pages))return@withContext Preparation.Changed
            if(pages.isEmpty()&&!stats.hasData)return@withContext Preparation.Empty
            val details=File(work,"manifest.json").apply{writeText(manifest(pages,stats),Charsets.UTF_8)}
            val extra=listOf(details)+stats.sections.map{File(work,it.kind.filename)}
            val file=File.createTempFile("h4x-analytics-", ".zip",root);output=file
            if(!LocalHistory.bundle(pages,about(context,pages,stats),extra){file.outputStream()})return@withContext Preparation.Failed
            // The archive must have its complete central directory and every selected file.
            val expected=listOf("README.txt")+pages.map{it.kind.export}+extra.map{it.name}
            ZipFile(file).use{zip->check(zip.entries().asSequence().map{it.name}.toList()==expected)}
            val review=Review(file,pages,stats)
            if(!valid(review))return@withContext Preparation.Changed
            keep=true
            Preparation.Ready(review)
        }catch(cancel:CancellationException){throw cancel}
        catch(_:Exception){Preparation.Failed}
        finally{stage?.deleteRecursively();if(!keep)output?.delete()}
    }

    /** ACTION_CREATE_DOCUMENT creates a new file, not an overwrite. Remove only
     * that newly created incomplete output if the provider permits it. */
    private fun clearIncomplete(context:Context,uri:Uri):Boolean=runCatching{
        DocumentsContract.isDocumentUri(context,uri)&&DocumentsContract.deleteDocument(context.contentResolver,uri)
    }.getOrDefault(false)

    suspend fun save(context:Context,review:Review,uri:Uri):Int=withContext(Dispatchers.IO){
        val current=valid(review)
        try {
            if(!current)return@withContext if(clearIncomplete(context,uri))R.string.review_again else R.string.share_incomplete
            val written=runCatching{
                val expected=review.file.length()
                requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use{out->
                    review.file.inputStream().buffered().use{input->check(input.copyTo(out)==expected)}
                }
            }.isSuccess
            if(written)R.string.trace_saved else if(clearIncomplete(context,uri))R.string.share_failed else R.string.share_incomplete
        }finally{review.file.delete()}
    }

    suspend fun discardDestination(context:Context,uri:Uri):Int=withContext(Dispatchers.IO){
        if(clearIncomplete(context,uri))R.string.review_again else R.string.share_incomplete
    }

    fun offer(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".words", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }
}

/** Says exactly what the frozen private ZIP holds before offering it to another app or a chosen document provider. */
@Composable
internal fun ShareCard(changed: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var review by remember { mutableStateOf<AnalyticsCopy.Review?>(null) }
    var saving by remember { mutableStateOf<AnalyticsCopy.Review?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember(changed) { mutableIntStateOf(0) }
    fun closeReview(){review?.file?.delete();review=null}
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val chosen = saving
        saving = null
        if(uri==null)chosen?.file?.delete()
        else {
            busy=true
            scope.launch{
                status=if(chosen==null)AnalyticsCopy.discardDestination(context,uri)else AnalyticsCopy.save(context,chosen,uri)
                busy=false
            }
        }
    }
    Card {
        Entry(stringResource(R.string.share_analytics), stringResource(R.string.share_analytics_note), action = {
            if (!busy&&saving==null&&review==null) {
                busy = true;status=0
                scope.launch {
                    when(val result=AnalyticsCopy.prepare(context)){
                        is AnalyticsCopy.Preparation.Ready->review=result.review
                        AnalyticsCopy.Preparation.Empty->status=R.string.share_nothing
                        AnalyticsCopy.Preparation.Failed->status=R.string.share_failed
                        AnalyticsCopy.Preparation.Changed->status=R.string.review_again
                    }
                    busy = false
                }
            }
        })
        if(busy)Label(stringResource(R.string.share_preparing),size=14,muted=true,mod=Modifier.padding(horizontal=16.dp,vertical=8.dp))
        if (status != 0) Label(stringResource(status), size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
    review?.let { shown ->
        Dialog(onDismissRequest = ::closeReview) {
            Card {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                    Label(stringResource(R.string.share_analytics), size = 18)
                    for (page in shown.pages) Label(stringResource(R.string.share_file, page.kind.export, page.count), size = 14, lines = Int.MAX_VALUE)
                    val stats=shown.stats
                    @Composable fun state(on:Boolean)=stringResource(if(on)R.string.choice_on else R.string.choice_off)
                    Label(stringResource(R.string.share_stats_choices,state(stats.choice.stats),state(stats.choice.words),state(stats.choice.details)),size=14,lines=Int.MAX_VALUE)
                    for(section in stats.sections)Label(when(section.kind){
                        TypingStats.ShareKind.Stats->stringResource(R.string.share_stats_file,section.kind.filename,section.rows)
                        TypingStats.ShareKind.Words->stringResource(R.string.share_words_file,section.kind.filename,section.rows)
                        TypingStats.ShareKind.Exact->stringResource(R.string.share_exact_file,section.kind.filename,section.rows,section.exactWords)
                    },size=14,lines=Int.MAX_VALUE)
                    Label(stringResource(if(stats.containsWords)R.string.share_word_warning else R.string.share_no_words),size=15,weight=androidx.compose.ui.text.font.FontWeight.Medium,lines=Int.MAX_VALUE)
                    Label(stringResource(R.string.share_contents), size = 14, lines = Int.MAX_VALUE)
                    Action(stringResource(R.string.share_choose)) {
                        if (!busy) {
                            busy = true;review=null
                            scope.launch {
                                status=if(!AnalyticsCopy.valid(shown)){shown.file.delete();R.string.review_again}
                                else if(runCatching{AnalyticsCopy.offer(context,shown.file)}.isSuccess)0
                                else {shown.file.delete();R.string.share_failed}
                                busy=false
                            }
                        }
                    }
                    Action(stringResource(R.string.share_save)) {
                        saving = shown
                        review = null
                        if (runCatching { save.launch("h4x-analytics.zip") }.isFailure) {
                            saving = null;shown.file.delete();status=R.string.share_failed
                        }
                    }
                    Action(stringResource(R.string.home_cancel)) { closeReview() }
                }
            }
        }
    }
    DisposableEffect(Unit){onDispose{review?.file?.delete();saving?.file?.delete()}}
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { AnalyticsCopy.clean(context) } }
}
