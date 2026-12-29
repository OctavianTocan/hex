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
import kotlinx.coroutines.launch
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.CorrectionTrace
import ly.anoma.hex.own.LocalHistory.Kind

@Composable
internal fun AnalyticsPage() {
    HistoryCard(Kind.Spacing)
    HistoryCard(Kind.Performance)
    if (LocalHistory.error) Label(stringResource(R.string.storage_error_log), size = 14)
}

@Composable
private fun HistoryCard(kind: Kind) {
    val spacing = kind == Kind.Spacing
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<LocalHistory.Page?>(null) }
    var requested by remember { mutableStateOf<LocalHistory.Page?>(null) }
    var reviewing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableIntStateOf(0) }

    suspend fun refresh(previous: LocalHistory.Page? = null) {
        page = LocalHistory.page(kind, previous)
        enabled = if (spacing) CorrectionTrace.active else KeyboardStats.consent != null
        busy = false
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
            enabled = !busy || enabled) { on ->
            if (spacing) {
                if (on) CorrectionTrace.start() else CorrectionTrace.stop()
            } else KeyboardStats.configure(on)
            enabled = on
            status = 0
            if (!busy) {
                busy = true
                scope.launch { refresh() }
            }
        }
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
                        if (!spacing) Label(KeyboardStats.report(snapshot.rows), size = 14)
                        Label(snapshot.rows.joinToString("\n\n"), size = 12)
                    }
                }
            }
        }
    }
}
