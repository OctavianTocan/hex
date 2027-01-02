package ly.anoma.hex.own

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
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
        folder(context).listFiles().orEmpty().filter { all || System.currentTimeMillis() - it.lastModified() > KEEP_MS }.forEach { it.delete() }
    }

    fun about(context: Context, pages: List<LocalHistory.Page>): String {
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
            appendLine("Not included: typed or spoken words, audio, tap positions, app names, profile names.")
        }
    }

    /** Null when the copy could not be written whole. */
    suspend fun make(context: Context, pages: List<LocalHistory.Page>): File? {
        // A name of its own, so an app still reading an earlier copy never sees it change.
        val file = File(folder(context).apply { mkdirs() }, "h4x-analytics-${System.currentTimeMillis()}.zip")
        if (LocalHistory.bundle(pages, about(context, pages)) { file.outputStream() }) return file
        file.delete()
        return null
    }

    fun offer(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".words", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }
}

/** Says exactly what a shared copy holds, then hands it to Android's share sheet or saves it where the person chooses. */
@Composable
internal fun ShareCard(changed: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf<List<LocalHistory.Page>?>(null) }
    var saving by remember { mutableStateOf<List<LocalHistory.Page>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember(changed) { mutableIntStateOf(0) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val chosen = saving
        saving = null
        // Recreated while the picker was open: never save something that was not shown.
        if (uri != null && chosen == null) status = R.string.review_again
        if (uri != null && chosen != null) {
            busy = true
            scope.launch {
                val written = LocalHistory.bundle(chosen, AnalyticsCopy.about(context, chosen)) { context.contentResolver.openOutputStream(uri, "wt") }
                status = if (written) R.string.trace_saved else R.string.share_failed
                busy = false
            }
        }
    }
    Card {
        Entry(stringResource(R.string.share_analytics), stringResource(R.string.share_analytics_note), action = {
            if (!busy) {
                busy = true
                scope.launch {
                    val found = LocalHistory.Kind.entries.mapNotNull { LocalHistory.page(it) }
                    if (found.any { it.count > 0 }) pages = found.filter { it.count > 0 } else status = R.string.share_nothing
                    busy = false
                }
            }
        })
        if (status != 0) Label(stringResource(status), size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
    pages?.let { shown ->
        Dialog(onDismissRequest = { pages = null }) {
            Card {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                    Label(stringResource(R.string.share_analytics), size = 18)
                    for (page in shown) Label(stringResource(R.string.share_file, page.kind.export, page.count), size = 14, lines = Int.MAX_VALUE)
                    Label(stringResource(R.string.share_contents), size = 14, lines = Int.MAX_VALUE)
                    Action(stringResource(R.string.share_choose)) {
                        if (!busy) {
                            busy = true
                            pages = null
                            scope.launch {
                                val file = AnalyticsCopy.make(context, shown)
                                status = if (file != null && runCatching { AnalyticsCopy.offer(context, file) }.isSuccess) 0 else R.string.share_failed
                                busy = false
                            }
                        }
                    }
                    Action(stringResource(R.string.share_save)) {
                        saving = shown
                        pages = null
                        if (runCatching { save.launch("h4x-analytics.zip") }.isFailure) { saving = null; status = R.string.share_failed }
                    }
                    Action(stringResource(R.string.home_cancel)) { pages = null }
                }
            }
        }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { AnalyticsCopy.clean(context) } }
}
