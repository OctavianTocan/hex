package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import ly.anoma.hex.*
import ly.anoma.hex.R

/** AICore owns the model. Probing availability never starts a download or sends any text. */
internal object PhoneWriter {
    enum class Status { Checking, Ready, Missing, Getting, Unsupported, Retry, DownloadFailed }
    val status = MutableStateFlow(Status.Checking)
    data class Bytes(val received: Long = 0, val total: Long = 0)
    val progress = MutableStateFlow(Bytes())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var probe: Job? = null
    @Volatile private var running: Job? = null
    private fun prefs(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun preferred(context: Context) = prefs(context).getBoolean("nano", true)
    fun prefer(context: Context, on: Boolean) { prefs(context).edit().putBoolean("nano", on).apply() }
    private fun key(grammar: Boolean) = if (grammar) "grammarModel" else "rewriteModel"
    fun choice(context: Context, grammar: Boolean): Writer? {
        val name = prefs(context).getString(key(grammar), null)
        return Writer.entries.firstOrNull { it.model.name == name && (grammar || !it.grammarOnly) }
    }
    fun choose(context: Context, grammar: Boolean, writer: Writer?) {
        require(grammar || writer?.grammarOnly != true)
        prefs(context).edit().putString(key(grammar), writer?.model?.name).apply()
        Language.freeOthers(writer?.model)
    }
    fun removed(context: Context, writer: Writer) {
        for (grammar in listOf(true, false)) if (choice(context, grammar) == writer) choose(context, grammar, null)
    }
    fun ready(context: Context, grammar: Boolean = false) =
        choice(context, grammar) == null && preferred(context) && status.value == Status.Ready

    /** Automatic keeps the previous preference. A manually chosen model never silently changes. */
    fun local(context: Context, grammar: Boolean = false): Writer? {
        choice(context, grammar)?.let { return it.takeIf { it.model.here(context) && it.model.canLoad(context) } }
        if (!Language.able) return null
        val first = if (prefs(context).getBoolean("preferGemma", true)) Writer.Gemma else Writer.Lfm
        val order = listOf(first, Writer.Lfm, Writer.Gemma, Writer.Liquid, Writer.QwenChat, Writer.Qwen,
            Writer.QwenSmall, Writer.Loqira).distinct().filter { (grammar || !it.grammarOnly) && it.model.here(context) }
        return order.firstOrNull { it.model.canLoad(context) }
    }
    fun shortOfMemory(context: Context, grammar: Boolean): Boolean {
        val selected = choice(context, grammar)
        return Writer.entries.any {
            (selected == null || it == selected) && (grammar || !it.grammarOnly) &&
                it.model.here(context) && !it.model.canLoad(context)
        }
    }
    fun available(context: Context, grammar: Boolean = false) = ready(context, grammar) || local(context, grammar) != null

    @Synchronized fun check(download: Boolean = false) {
        if (probe?.isActive == true) return
        // Bytes belong to one download observation only. AICore can own a transfer started elsewhere.
        progress.value = Bytes()
        if (download) status.value = Status.Getting
        probe = scope.launch {
            status.value = try {
                withTimeout(if (download) 900_000L else 10_000L) {
                    val model = Generation.getClient()
                    try {
                        if (download && model.checkStatus() == FeatureStatus.DOWNLOADABLE) {
                            model.download().collect { event ->
                                when (event) {
                                    is DownloadStatus.DownloadStarted -> progress.value = Bytes(0, event.bytesToDownload)
                                    is DownloadStatus.DownloadProgress ->
                                        progress.value = progress.value.copy(received = event.totalBytesDownloaded)
                                    is DownloadStatus.DownloadFailed -> error("Download failed")
                                    else -> Unit
                                }
                            }
                        }
                        when (model.checkStatus()) {
                            FeatureStatus.AVAILABLE -> Status.Ready
                            FeatureStatus.DOWNLOADABLE -> Status.Missing
                            FeatureStatus.DOWNLOADING -> Status.Getting
                            else -> Status.Unsupported
                        }
                    } finally { model.close() }
                }
            } catch (_: Exception) { if (download) Status.DownloadFailed else Status.Retry } catch (_: LinkageError) { Status.Unsupported }
        }
    }

    /** Called only on the writer worker, for an explicit edit or review. A partial response is never usable. */
    fun answer(prompt: String, current: () -> Boolean): String? {
        val work = scope.async(start = CoroutineStart.LAZY) {
            withTimeout(45_000L) {
                val model = Generation.getClient()
                try {
                    if (!current() || model.checkStatus() != FeatureStatus.AVAILABLE) return@withTimeout null
                    val candidate = model.generateContent(prompt).candidates.firstOrNull() ?: return@withTimeout null
                    candidate.text?.trim()?.takeIf { it.isNotBlank() && candidate.finishReason == Candidate.FinishReason.STOP }
                } finally { model.close() }
            }
        }
        running = work
        return try {
            if (current()) runBlocking { work.await() } else null
        } catch (_: Exception) { null } catch (_: LinkageError) { null }
        finally { work.cancel(); running = null }
    }

    // Independent of the explicit writer. Never interrupt a review for a completion.
    @Volatile private var predicting: Job? = null
    fun stopPrediction() { predicting?.cancel() }

    @Synchronized fun predict(prompt: String, current: () -> Boolean, done: (String?) -> Unit) {
        if (!current()) return
        stopPrediction()
        val work = scope.launch(start = CoroutineStart.LAZY) {
            val text = try {
                withTimeoutOrNull(1800L) {
                    if (!current() || running?.isActive == true || status.value != Status.Ready) return@withTimeoutOrNull null
                    val client = Generation.getClient()
                    try {
                        if (client.checkStatus() != FeatureStatus.AVAILABLE || !current()) return@withTimeoutOrNull null
                        val candidate = client.generateContent(prompt).candidates.firstOrNull()
                        candidate?.text?.trim()?.takeIf { candidate.finishReason == Candidate.FinishReason.STOP }
                    } finally { client.close() }
                }
            } catch (_: Exception) { null } catch (_: LinkageError) { null }
            if (isActive && current()) done(text)
        }
        predicting = work
        work.invokeOnCompletion { synchronized(this) { if (predicting === work) predicting = null } }
        work.start()
    }

    fun stop() { running?.cancel() }
}

@Composable
internal fun PhoneWriterCard(showPreference: Boolean = true, changed: () -> Unit) {
    val context = LocalContext.current
    val state by PhoneWriter.status.collectAsState()
    var prefer by remember { mutableStateOf(PhoneWriter.preferred(context)) }
    LaunchedEffect(state) {
        if (state == PhoneWriter.Status.Getting) while (isActive) { delay(3_000); PhoneWriter.check() }
    }
    LaunchedEffect(Unit) { PhoneWriter.check() }
    Card {
        if (showPreference) {
            Toggle(stringResource(R.string.own_nano), stringResource(R.string.own_nano_detail), prefer, default = true, noteLines = Int.MAX_VALUE) {
                prefer = it; PhoneWriter.prefer(context, it); changed()
            }
            Rule()
        }
        Entry(stringResource(when (state) {
            PhoneWriter.Status.Checking -> R.string.own_nano_check
            PhoneWriter.Status.Ready -> R.string.own_nano_ready
            PhoneWriter.Status.Missing -> R.string.own_nano_missing
            PhoneWriter.Status.Getting -> R.string.own_nano_getting
            PhoneWriter.Status.Unsupported -> R.string.own_nano_unsupported
            PhoneWriter.Status.Retry -> R.string.own_nano_retry
            PhoneWriter.Status.DownloadFailed -> R.string.nano_failed
        }))
        if (state == PhoneWriter.Status.Getting) {
            val bytes by PhoneWriter.progress.collectAsState()
            ProgressMeter(bytes.received, bytes.total)
        } else if (state == PhoneWriter.Status.Missing)
            Entry(stringResource(R.string.models_system))
        if (state == PhoneWriter.Status.Missing) Action(stringResource(R.string.own_writing_get)) { PhoneWriter.check(true) }
        if (state == PhoneWriter.Status.DownloadFailed) Action(stringResource(R.string.grammar_again)) { PhoneWriter.check(true) }
        if (state == PhoneWriter.Status.Retry || state == PhoneWriter.Status.Unsupported)
            Action(stringResource(R.string.grammar_again)) { PhoneWriter.check() }
    }
}
