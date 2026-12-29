package ly.anoma.hex.own

import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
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
import ly.anoma.hex.keyboard.hexClip

@Composable
internal fun AnalyticsPage() {
    CorrectionTraceCard()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(false) }
    var examples by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<KeyboardStats.Snapshot?>(null) }
    var stopping by remember { mutableStateOf(false) }
    var status by remember { mutableIntStateOf(0) }
    suspend fun refresh() {
        snapshot = KeyboardStats.read()
        val current = KeyboardStats.consent
        enabled = current != null
        examples = current?.examples == true
        status = if (KeyboardStats.error) R.string.storage_error_log else 0
    }
    LaunchedEffect(Unit) { refresh() }
    fun set(on: Boolean, text: Boolean = false, erase: Boolean = false) {
        KeyboardStats.configure(on, text, erase)
        stopping = false
        snapshot = null
        scope.launch { refresh() }
    }
    Card {
        Toggle(stringResource(R.string.log_speed), stringResource(R.string.stats_help), enabled,
            enabled = snapshot != null) { if (it) set(true) else stopping = true }
        Rule()
        ly.anoma.hex.Needs(enabled, R.string.log_speed) {
            Toggle(stringResource(R.string.log_examples), stringResource(R.string.examples_help), examples,
                enabled = snapshot != null) { set(true, it) }
        }
    }
    if (stopping) Dialog(onDismissRequest = { stopping = false }) {
        Card {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                Label(stringResource(R.string.stop_logging), size = 17)
                Entry(stringResource(R.string.keep_log), value = "", action = { set(false) })
                Rule()
                Entry(stringResource(R.string.erase_log), value = "", action = { set(false, erase = true) })
                Rule()
                Action(stringResource(R.string.home_cancel)) { stopping = false }
            }
        }
    }
    snapshot?.let { data ->
        Card {
            Entry(stringResource(R.string.log_size, data.count), stringResource(R.string.stats_window),
                value = stringResource(R.string.refresh_log), action = { scope.launch { refresh() } })
            if (data.count > 0) {
                Rule()
                Entry(stringResource(R.string.copy_log), stringResource(
                    if (data.containsText) R.string.copy_private else R.string.copy_numbers), value = "↗", action = {
                    status = try {
                        val clip = hexClip("h4x", data.log)
                        clip.description.extras = PersistableBundle(clip.description.extras ?: PersistableBundle()).apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                        R.string.log_copied
                    } catch (_: RuntimeException) { R.string.copy_error_log }
                })
                Rule()
                ConfirmAction(stringResource(R.string.erase_log)) { set(enabled, examples, erase = true) }
            }
        }
        if (status != 0) Label(stringResource(status), size = 14)
        if (data.count > 0) {
            Label(stringResource(R.string.stats_legend), size = 13, muted = true)
            Card { Label(data.report, size = 14, mod = Modifier.padding(16.dp)) }
        }
    }
}
