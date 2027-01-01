package ly.anoma.hex.own

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.HexTheme
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule

/** A settings file on its way in: what it would change, and nothing done until somebody says so. */
internal class SettingsImport(private val context: Context, private val scope: CoroutineScope) {
    sealed interface State {
        data object Idle : State
        data object Busy : State
        /** It couldn't be read at all: [why] is a string of the app. */
        class Failed(val why: Int) : State
        class Checked(val plan: SettingsFile.Plan) : State
        class Done(val changed: Int, val undo: SettingsFile.Undo) : State
        data object Undone : State
    }
    var state by mutableStateOf<State>(State.Idle)
        private set

    fun open(uri: Uri?) = start { uri?.let { SettingsFile.text(context, it) } }
    fun check(text: String) = start { text }
    fun fail(why: Int) { state = State.Failed(why) }
    fun forget() { state = State.Idle }

    private fun start(read: () -> String?) {
        if (state == State.Busy) return
        state = State.Busy
        scope.launch {
            state = withContext(Dispatchers.IO) {
                val text = runCatching(read).getOrNull() ?: return@withContext State.Failed(R.string.settings_file_unreadable)
                State.Checked(SettingsFile.plan(context, text))
            }
        }
    }
    fun apply(ready: SettingsFile.Plan.Ready) {
        if (state == State.Busy) return
        state = State.Busy
        // Once begun it is finished, also when the page is left.
        scope.launch(NonCancellable) {
            val undo = withContext(Dispatchers.IO) { runCatching { SettingsFile.apply(context, ready) }.getOrNull() }
            SettingsFile.refresh(context)
            state = if (undo == null) State.Failed(R.string.settings_file_unsaved) else State.Done(ready.changes.size, undo)
        }
    }
    fun undo(done: State.Done) {
        if (state == State.Busy) return
        state = State.Busy
        scope.launch(NonCancellable) {
            val back = withContext(Dispatchers.IO) { runCatching { SettingsFile.undo(context, done.undo) }.getOrDefault(false) }
            SettingsFile.refresh(context)
            state = if (back) State.Undone else State.Failed(R.string.settings_file_unsaved)
        }
    }
}

/** Kept while the screen turns, so that a file is read once and what was done can still be undone. */
internal class HeldImport : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var incoming: SettingsImport? = null
    /** The one there is, or a new one that [first] gets. */
    fun of(context: Context, first: (SettingsImport) -> Unit = {}) =
        incoming ?: SettingsImport(context.applicationContext, scope).also { incoming = it; first(it) }
    override fun onCleared() = scope.cancel()
}

/** Settings › Settings file. */
@Composable
internal fun SettingsFilePage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = context as ComponentActivity
    val incoming = remember { ViewModelProvider(activity)[HeldImport::class.java].of(context) }
    // Another page ends it. A turned screen doesn't.
    DisposableEffect(incoming) { onDispose { if (!activity.isChangingConfigurations) incoming.forget() } }
    var failed by remember { mutableIntStateOf(0) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) incoming.open(it) }
    Label(stringResource(R.string.settings_file_intro), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
    Card {
        Entry(stringResource(R.string.settings_file_open), stringResource(R.string.settings_file_open_note), action = {
            failed = 0
            // Few apps know TOML, so every file can be picked, and the check says if it is another.
            if (runCatching { pick.launch(arrayOf("*/*")) }.isFailure) incoming.fail(R.string.settings_file_unreadable)
        })
        Rule()
        Entry(stringResource(R.string.settings_file_paste), stringResource(R.string.settings_file_paste_note), action = {
            failed = 0
            val copied = context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            if (copied.isNullOrBlank()) incoming.fail(R.string.settings_file_no_text) else incoming.check(copied)
        })
    }
    SettingsReview(incoming)
    Card {
        Entry(stringResource(R.string.settings_file_guide), stringResource(R.string.settings_file_guide_note), action = {
            scope.launch { failed = if (runCatching { shareGuide(context) }.isSuccess) 0 else R.string.share_failed }
        })
    }
    if (failed != 0) Label(stringResource(failed), size = 14, mod = Modifier.padding(horizontal = 16.dp))
}

private suspend fun shareGuide(context: Context) {
    val file = withContext(Dispatchers.IO) {
        File(File(context.cacheDir, "settings-out").apply { mkdirs() }, "h4x-settings-guide.toml").apply { writeText(SettingsFile.guide(context)) }
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".words", file)
    // As plain text, which a chat takes where it would refuse a type it doesn't know.
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, null))
}

/** What was found in the file, and the one button that does it. */
@Composable
internal fun SettingsReview(incoming: SettingsImport, close: (() -> Unit)? = null) {
    @Composable fun says(text: String, strong: Boolean = false) = Label(text, size = 15, weight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
        mod = Modifier.padding(horizontal = 16.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
    val state = incoming.state
    if (state == SettingsImport.State.Idle) return
    Card {
        when (state) {
            SettingsImport.State.Idle -> Unit
            SettingsImport.State.Busy -> says(stringResource(R.string.settings_file_checking))
            is SettingsImport.State.Failed -> says(stringResource(state.why))
            SettingsImport.State.Undone -> says(stringResource(R.string.settings_file_undone))
            is SettingsImport.State.Done -> {
                says(pluralStringResource(R.plurals.settings_file_done, state.changed, state.changed), strong = true)
                Rule(); Entry(stringResource(R.string.settings_file_undo), value = "", action = { incoming.undo(state) })
            }
            is SettingsImport.State.Checked -> when (val plan = state.plan) {
                is SettingsFile.Plan.Refused -> {
                    says(stringResource(R.string.settings_file_refused), strong = true)
                    for (problem in plan.problems.take(MOST)) {
                        Rule(); Entry(problem.text, problem.line?.let { stringResource(R.string.settings_file_line, it) })
                    }
                    if (plan.problems.size > MOST) { Rule(); says(stringResource(R.string.settings_file_more, plan.problems.size - MOST)) }
                }
                is SettingsFile.Plan.Ready -> {
                    says(if (plan.changes.isEmpty()) stringResource(R.string.settings_file_nothing)
                        else pluralStringResource(R.plurals.settings_file_changes, plan.changes.size, plan.changes.size), strong = true)
                    for (change in plan.changes) { Rule(); Entry(change.setting.path, change.from + "  →  " + change.to) }
                    if (plan.same > 0 && plan.changes.isNotEmpty()) { Rule(); says(pluralStringResource(R.plurals.settings_file_same, plan.same, plan.same)) }
                    if (plan.changes.isNotEmpty()) {
                        Rule(); Entry(stringResource(R.string.settings_file_apply), value = "", action = { incoming.apply(plan) })
                    }
                }
            }
        }
        if (state != SettingsImport.State.Busy) {
            Rule()
            val waits = state is SettingsImport.State.Checked && (state.plan as? SettingsFile.Plan.Ready)?.changes?.isNotEmpty() == true
            Entry(stringResource(if (waits) R.string.home_cancel else R.string.settings_file_close), value = "", action = { incoming.forget(); close?.invoke() })
        }
    }
}
/** So many mistakes are shown at once. */
private const val MOST = 20

/** Where a settings file comes from another app: opened there, or shared as a file or as text. It shows what would change and
 * changes nothing by itself. Only a content address is read, never a path, which could name one of the app's own files. */
class SettingsFileActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val incoming = ViewModelProvider(this)[HeldImport::class.java].of(this, ::take)
        setContent {
            HexTheme {
                DressWindow(this)
                Box(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Label(stringResource(R.string.settings_file), size = 25, weight = FontWeight.SemiBold)
                        SettingsReview(incoming, ::finish)
                    }
                }
            }
        }
    }

    private fun take(incoming: SettingsImport) {
        val sent = intent.action == Intent.ACTION_SEND
        val uri: Uri? = if (!sent) intent.data
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        val text = if (sent) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        when {
            uri != null -> if (uri.scheme == ContentResolver.SCHEME_CONTENT) incoming.open(uri) else incoming.fail(R.string.settings_file_unreadable)
            !text.isNullOrBlank() -> incoming.check(text)
            else -> incoming.fail(R.string.settings_file_unreadable)
        }
    }
}
