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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.CorrectionTrace

@Composable
internal fun CorrectionTraceCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableIntStateOf(0) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = preview
        if (uri != null && text != null && CorrectionTrace.active) scope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) }
                }.isSuccess
            }
            status = if (written) R.string.trace_saved else R.string.storage_error_log
            preview = null
        }
    }
    LaunchedEffect(CorrectionTrace.active) { if (!CorrectionTrace.active) preview = null }
    Card {
        Toggle(stringResource(R.string.trace_name), stringResource(R.string.trace_help), CorrectionTrace.active) {
            preview = null
            status = 0
            if (it) CorrectionTrace.start() else CorrectionTrace.stop()
        }
        if (CorrectionTrace.active) {
            Rule()
            Entry(stringResource(R.string.trace_preview), value = CorrectionTrace.count.toString(), action = {
                preview = CorrectionTrace.preview()
            })
            Action(stringResource(R.string.trace_clear)) { CorrectionTrace.stop() }
        }
        if (status != 0) Label(stringResource(status), size = 14)
    }
    if (CorrectionTrace.active) preview?.let { text ->
        Dialog(onDismissRequest = { preview = null }) {
            Card {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                    Label(stringResource(R.string.trace_legend), size = 14)
                    Label(text, size = 12)
                    Action(stringResource(R.string.trace_export)) { save.launch("h4x-spacing.txt") }
                    Action(stringResource(R.string.home_cancel)) { preview = null }
                }
            }
        }
    }
}
