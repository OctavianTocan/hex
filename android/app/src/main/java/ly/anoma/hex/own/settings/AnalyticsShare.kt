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
            for (page in pages) appendLine("${page.kind.export}: ${page.count} events")
            appendLine()
            appendLine("corrections.jsonl: what autocorrect, picks and spacing did. \"slip\" is the kind of difference, never the letters.")
            appendLine("Times in it are rounded down to the minute.")
            appendLine("performance.jsonl: speed, source and outcome of predictions, dictation, grammar and rewriting, in milliseconds.")
            appendLine("\"settings\" lists fixed switches and keyboard language codes plus counts of enabled pack categories.")
            appendLine("Decoder opportunities and candidates describe eligible word boundaries, not measured accuracy. The episode value links related outcomes within a run using a random namespace, not a user or device ID.")
            appendLine("Learning records include bounded status categories and aggregate dictionary/habit counts, never entries. Dictionary timing and Java heap are recorded only with local analytics enabled.")
            appendLine("wordScoreBucket describes the decoder's literal-word cost (0 below 4, 1 below 7, 2 below 10, 3 higher, 4 unavailable). languageConfidence describes separation between two model costs (0 near tie, 1 weak, 2 moderate, 3 strong or one language). Neither is a calibrated probability.")
            appendLine("visibleOptions and visiblePackOptions count displayed strip slots, not the entire dictionary search. rank is one-based display order. Java heap MiB is not total device RAM.")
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
