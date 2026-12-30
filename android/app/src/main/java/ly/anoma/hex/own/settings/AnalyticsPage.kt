package ly.anoma.hex.own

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
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.CorrectionTrace
import ly.anoma.hex.own.LocalHistory.Kind

/** How many of the newest correction events the summary counts. */
private const val SUMMARY = 2_000

@Composable
internal fun AnalyticsPage() {
    val context = LocalContext.current
    var changed by remember { mutableIntStateOf(0) }
    val size by produceState(0L, changed) { value = withContext(Dispatchers.IO) { LocalHistory.size() } }
    Label(stringResource(R.string.analytics_intro), size = 14, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
    if (LocalHistory.since.isNotEmpty() && PrivateTyping.on(context))
        Label(stringResource(R.string.analytics_private), size = 14, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
    HistoryCard(Kind.Spacing) { changed++ }
    HistoryCard(Kind.Performance) { changed++ }
    ShareCard(changed)
    Label(stringResource(R.string.analytics_storage, android.text.format.Formatter.formatShortFileSize(context, size)), size = 13,
        muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
    if (LocalHistory.error) Label(stringResource(R.string.storage_error_log), size = 14)
}

private fun moment(time: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

/** On since when, what is kept and for how long: said on the page, not left to be guessed from a switch. */
@Composable
private fun state(kind: Kind, page: LocalHistory.Page?): String {
    val since = LocalHistory.since[kind]
    val lines = mutableListOf(if (since != null) stringResource(R.string.recording_since, moment(since)) else stringResource(R.string.recording_off))
    if (LocalHistory.unsaved[kind] == true) lines += stringResource(R.string.recording_unsaved)
    if (page != null && page.count > 0) {
        val newest = page.newest
        lines += if (newest != null) stringResource(R.string.kept_latest, page.count, moment(newest)) else stringResource(R.string.kept_events, page.count)
        page.oldest?.let { lines += stringResource(R.string.kept_first, moment(it)) }
    }
    return lines.joinToString("\n")
}

@Composable
private fun HistoryCard(kind: Kind, changed: () -> Unit) {
    val spacing = kind == Kind.Spacing
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The recorder's own state: it must never look off while the saved events are still being counted.
    val enabled = kind in LocalHistory.since
    var summary by remember { mutableStateOf("") }
    var page by remember { mutableStateOf<LocalHistory.Page?>(null) }
    var requested by remember { mutableStateOf<LocalHistory.Page?>(null) }
    var reviewing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableIntStateOf(0) }

    suspend fun refresh(previous: LocalHistory.Page? = null) {
        page = LocalHistory.page(kind, previous)
        if (spacing) summary = page?.takeIf { it.count > 0 }?.let { CorrectionTrace.report(LocalHistory.recent(it, SUMMARY)) }.orEmpty()
        busy = false
        changed()
    }
    LaunchedEffect(Unit) { refresh() }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        // Recreation while the picker is open must never substitute a newer, unreviewed page.
        val snapshot = requested
        requested = null
        if (uri != null && snapshot == null) status = R.string.review_again
        if (uri != null && snapshot != null) {
            busy = true
            reviewing = false
            scope.launch {
                val written = LocalHistory.export(snapshot) { context.contentResolver.openOutputStream(uri, "wt") }
                status = if (written) R.string.trace_saved else R.string.storage_error_log
                busy = false
            }
        }
    }

    Card {
        Toggle(stringResource(if (spacing) R.string.trace_name else R.string.log_speed),
            stringResource(if (spacing) R.string.trace_help else R.string.stats_help), enabled,
            enabled = !busy || enabled, default = false) { on ->
            LocalHistory.configure(kind, on)
            status = 0
            if (!busy) {
                busy = true
                scope.launch { refresh() }
            }
        }
        Label(state(kind, page), size = 13, muted = true, lines = Int.MAX_VALUE,
            mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
        Rule()
        Entry(stringResource(R.string.refresh_log), value = page?.let { stringResource(R.string.log_size, it.count) }.orEmpty(),
            action = {
                if (!busy) {
                    busy = true
                    scope.launch { refresh() }
                }
            })
        if (!busy && (page?.count ?: 0L) > 0) {
            Rule()
            Entry(stringResource(if (spacing) R.string.trace_preview else R.string.copy_log),
                stringResource(R.string.stats_window), action = { reviewing = true })
        }
        if (status != 0) Label(stringResource(status), size = 14)
        if (!busy && page?.count != 0L) {
            Rule()
            ConfirmAction(stringResource(if (spacing) R.string.trace_clear else R.string.erase_log)) {
                if (!spacing) KeyboardStats.retireOffers()
                busy = true
                page = null
                scope.launch {
                    status = if (LocalHistory.delete(kind)) R.string.history_deleted else R.string.storage_error_log
                    withContext(Dispatchers.IO) { AnalyticsCopy.clean(context, all = true) }
                    refresh()
                }
            }
        }
    }

    if (reviewing) page?.let { snapshot ->
        Dialog(onDismissRequest = { reviewing = false }) {
            Card {
                key(snapshot) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                        Label(stringResource(if (spacing) R.string.trace_legend else R.string.stats_legend), size = 13)
                        Action(stringResource(R.string.trace_export, snapshot.count)) {
                            if (!busy && requested == null) {
                                requested = snapshot
                                try {
                                    save.launch(if (spacing) "h4x-spacing.jsonl" else "h4x-performance.jsonl")
                                } catch (_: RuntimeException) {
                                    requested = null
                                    reviewing = false
                                    status = R.string.storage_error_log
                                }
                            }
                        }
                        Action(stringResource(R.string.home_cancel)) { reviewing = false }
                        if (snapshot.more) Action(stringResource(R.string.history_older)) {
                            if (!busy) {
                                busy = true
                                scope.launch { refresh(snapshot) }
                            }
                        }
                        if (!spacing) Label(KeyboardStats.report(snapshot.rows), size = 14, lines = Int.MAX_VALUE)
                        else if (summary.isNotEmpty()) Label(stringResource(R.string.trace_summary, SUMMARY) + "\n" + summary, size = 14, lines = Int.MAX_VALUE)
                        Label(snapshot.rows.joinToString("\n\n"), size = 12)
                    }
                }
            }
        }
    }
}
