package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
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
    val diagnostic = MutableStateFlow("")
    val rewrite = MutableStateFlow("")
    val grammar = MutableStateFlow("")
    val ghost = MutableStateFlow("")
    data class Recovery(val message: Int, val retryAt: Long = 0)
    val trouble = MutableStateFlow<Recovery?>(null)
    private var busyDelay = 2_000L
    @Volatile private var retryAt = 0L
    @Volatile private var checkedAt = -60_000L
    @Volatile private var test: Job? = null
    private fun now() = android.os.SystemClock.elapsedRealtime()
    fun foreground() { if (now() >= retryAt && now()-checkedAt >= 15_000L) check() }
    private fun installed(state: Int): Boolean {
        if (state == FeatureStatus.AVAILABLE) return true
        status.value = when (state) {
            FeatureStatus.DOWNLOADABLE -> Status.Missing
            FeatureStatus.DOWNLOADING -> Status.Getting
            else -> Status.Unsupported
        }
        return false
    }
    /** Typing in h4x itself, where Android lets Nano answer after refusing it behind another app. */
    @Synchronized fun inside() {
        if (trouble.value?.message != R.string.nano_foreground) return
        retryAt = 0
        trouble.value = null
    }
    /** Why Nano gave no answer, for the local analytics. Never anything it said. */
    private fun reason(error: Throwable?) = when (error) {
        null -> "incomplete"
        is TimeoutCancellationException -> "timed out"
        is GenAiException -> when (error.errorCode) {
            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> "blocked behind another app"
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> "battery limit"
            GenAiException.ErrorCode.BUSY -> "busy"
            else -> "error ${error.errorCode}"
        }
        else -> "error"
    }
    fun canPredict() = status.value == Status.Ready && now() >= retryAt && running == null && test == null
    @Synchronized private fun outcome(ok: Boolean, error: Throwable? = null) {
        if (ok) {
            retryAt = 0; busyDelay = 2_000L; trouble.value = null
            return
        }
        if (error is CancellationException && error !is TimeoutCancellationException) return
        val api = error as? GenAiException
        val delay = api?.retryDelay?.let { runCatching { it.toMillis() }.getOrNull() }?.takeIf { it > 0 }
        var wait = 15_000L
        val message = when (api?.errorCode) {
            GenAiException.ErrorCode.BUSY -> {
                wait = delay ?: busyDelay
                busyDelay = (busyDelay*2).coerceAtMost(60_000L)
                R.string.nano_busy
            }
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> {
                wait = delay ?: 3_600_000L
                R.string.nano_quota
            }
            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> {
                // Asking again in the same app gets the same answer. [inside] lifts this in h4x itself.
                wait = 600_000L
                R.string.nano_foreground
            }
            GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> R.string.nano_storage
            GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE, GenAiException.ErrorCode.AICORE_INCOMPATIBLE -> R.string.nano_update
            GenAiException.ErrorCode.FEATURE_NOT_FOUND, GenAiException.ErrorCode.NOT_SUPPORTED,
            GenAiException.ErrorCode.NOT_AVAILABLE -> R.string.nano_setup
            else -> when (error) {
                is TimeoutCancellationException -> R.string.nano_timeout
                is LinkageError -> R.string.nano_update
                null -> if (status.value == Status.Ready) R.string.nano_incomplete else R.string.nano_setup
                else -> R.string.nano_service
            }
        }
        val time = now()
        retryAt = maxOf(retryAt,time + wait.coerceAtMost(Long.MAX_VALUE-time))
        trouble.value = Recovery(message,retryAt)
    }

    @Synchronized fun diagnose() {
        if (now() < retryAt) return
        if (test != null || running != null) { diagnostic.value = "A writing request is in progress. Try again shortly."; return }
        diagnostic.value = "Testing generation…"
        val job = scope.launch(start = CoroutineStart.LAZY) {
            var failure: Throwable? = null
            val ok = try {
                withTimeout(20_000L) {
                    val client = Generation.getClient()
                    try {
                        if (!installed(client.checkStatus())) return@withTimeout false
                        val reply = client.generateContent("Name one color in a single word.").candidates.firstOrNull()
                        reply?.finishReason == Candidate.FinishReason.STOP && !reply.text.isNullOrBlank()
                    } finally { client.close() }
                } == true
            } catch (e: Exception) { failure = e; false } catch (e: LinkageError) { failure = e; false }
            if (isActive) {
                outcome(ok,failure)
                diagnostic.value = if (ok) "Last test succeeded. Gemini Nano generated a complete response." else "Last test failed. No fallback model was used."
                if (!ok && failure == null) check()
            }
        }
        test = job
        job.invokeOnCompletion { synchronized(this) {
            if (test === job) { test = null; if (job.isCancelled) diagnostic.value = "Test interrupted. Try again." }
        } }
        job.start()
    }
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
        choice(context, grammar) == null && preferred(context) && status.value == Status.Ready && now() >= retryAt

    /** Automatic keeps the previous preference. A manually chosen model never silently changes. */
    fun local(context: Context, grammar: Boolean = false): Writer? {
        choice(context, grammar)?.let { return it.takeIf { it.model.here(context) && it.model.canLoad(context) } }
        return installed(context, grammar).firstOrNull { it.model.canLoad(context) }
    }
    /** Every writer on this phone that Automatic may take, the preferred one first. */
    private fun installed(context: Context, grammar: Boolean): List<Writer> {
        if (!Language.able) return emptyList()
        val first = if (prefs(context).getBoolean("preferGemma", true)) Writer.Gemma else Writer.Lfm
        return listOf(first, Writer.Lfm, Writer.Gemma, Writer.Liquid, Writer.QwenChat, Writer.Qwen,
            Writer.QwenSmall, Writer.Loqira).distinct().filter { (grammar || !it.grammarOnly) && it.model.here(context) }
    }
    /** The writer a tap uses: [local], or the one that needs least, which may fit once h4x let go of its other models. */
    fun candidate(context: Context, grammar: Boolean = false): Writer? {
        choice(context, grammar)?.let { return it.takeIf { it.model.here(context) } }
        return local(context, grammar) ?: installed(context, grammar).minByOrNull { it.model.bytes }
    }
    fun reachable(context: Context, grammar: Boolean = false) = ready(context, grammar) || candidate(context, grammar) != null
    /** Why [candidate] couldn't start, in what Android measured just now. */
    fun shortage(context: Context, grammar: Boolean): String {
        val writer = candidate(context, grammar)
        if (writer == null || Language.pressed(context)) return context.getString(R.string.own_rewrite_memory)
        fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)
        return context.getString(R.string.writing_memory, context.getString(writer.title), size(writer.model.requiredMemory), size(Language.available(context)))
    }
    fun available(context: Context, grammar: Boolean = false) = ready(context, grammar) || local(context, grammar) != null

    @Synchronized fun check(download: Boolean = false) {
        if (probe?.isActive == true) {
            if (download && status.value != Status.Getting) probe?.invokeOnCompletion { check(true) }
            return
        }
        checkedAt = now()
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
                                    is DownloadStatus.DownloadFailed -> throw event.e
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
            } catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                outcome(false,e)
                if (download) Status.DownloadFailed else Status.Retry
            } catch (e: LinkageError) { outcome(false,e); Status.Unsupported }
        }
    }

    /** Called only on the writer worker, for an explicit edit or review. A partial response is never usable. */
    fun answer(prompt: String, current: () -> Boolean): String? {
        if (now() < retryAt || !current()) return null
        val work = scope.async(start = CoroutineStart.LAZY) {
            withTimeout(45_000L) {
                val model = Generation.getClient()
                try {
                    if (!current() || !installed(model.checkStatus()) || !current()) return@withTimeout null
                    val candidate = model.generateContent(prompt).candidates.firstOrNull() ?: return@withTimeout null
                    candidate.text?.trim()?.takeIf { it.isNotBlank() && candidate.finishReason == Candidate.FinishReason.STOP }
                } finally { model.close() }
            }
        }
        synchronized(this) {
            if (!current()) { work.cancel(); return null }
            running = work
            test?.cancel()
            stopPrediction()
        }
        var failure: Throwable? = null
        val result = try {
            if (current()) runBlocking { work.await() } else null
        } catch (e: Exception) { failure = e; null } catch (e: LinkageError) { failure = e; null }
        finally { work.cancel(); synchronized(this) { if (running === work) running = null } }
        if (current()) outcome(result != null,failure)
        return result
    }

    // Independent of the explicit writer. Never interrupt a review for a completion.
    @Volatile private var predicting: Job? = null
    fun stopPrediction() { predicting?.cancel() }

    /** [refused] hears why Nano was asked and gave nothing. */
    @Synchronized fun predict(prompt: String, current: () -> Boolean, refused: (String) -> Unit = {}, done: (String?) -> Unit) {
        if (!current()) return
        stopPrediction()
        if (!canPredict()) { done(null); return }
        val work = scope.launch(start = CoroutineStart.LAZY) {
            var failure: Throwable? = null
            val text = try {
                withTimeout(1800L) {
                    if (!current() || running != null || status.value != Status.Ready) throw CancellationException()
                    val client = Generation.getClient()
                    try {
                        if (!installed(client.checkStatus()) || !current()) return@withTimeout null
                        val candidate = client.generateContent(prompt).candidates.firstOrNull()
                        candidate?.text?.trim()?.takeIf { it.isNotBlank() && candidate.finishReason == Candidate.FinishReason.STOP }
                    } finally { client.close() }
                }
            } catch (e: Exception) { failure = e; null } catch (e: LinkageError) { failure = e; null }
            val answered = failure is GenAiException || current() && (failure !is CancellationException || failure is TimeoutCancellationException)
            if (isActive && text == null && answered) refused(reason(failure))
            // A fast local answer can win before AICore reports a quota. Respect
            // that delay even though this particular draft no longer needs it.
            if (isActive && failure is GenAiException && !current()) {
                if (failure.errorCode == GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED ||
                    failure.errorCode == GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED ||
                    failure.errorCode == GenAiException.ErrorCode.BUSY) outcome(false, failure)
            } else if (isActive && current()) {
                outcome(!text.isNullOrBlank(),failure)
                done(text)
            }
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
    val result by PhoneWriter.diagnostic.collectAsState()
    val trouble by PhoneWriter.trouble.collectAsState()
    val rewrite by PhoneWriter.rewrite.collectAsState()
    val grammar by PhoneWriter.grammar.collectAsState()
    val ghost by PhoneWriter.ghost.collectAsState()
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) {
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (focused) { PhoneWriter.inside(); PhoneWriter.foreground() } }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
    var prefer by remember { mutableStateOf(PhoneWriter.preferred(context)) }
    LaunchedEffect(state) {
        // Android can be downloading for another client. Observe until the
        // state changes or this card leaves composition. Never request a download here.
        if (state == PhoneWriter.Status.Getting) while (isActive) {
            delay(3_000)
            PhoneWriter.check()
        }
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
        val retry = trouble?.retryAt ?: 0L
        var waiting by remember(retry) { mutableStateOf(retry > android.os.SystemClock.elapsedRealtime()) }
        LaunchedEffect(retry) {
            delay((retry-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            waiting = false
        }
        if (state == PhoneWriter.Status.Ready && !waiting)
            Entry("Test Gemini Nano","Ask for one color using a fixed prompt. This never uses your writing or another model.",action = PhoneWriter::diagnose)
        if (result.isNotEmpty()) Entry(result)
        trouble?.let { recovery ->
            val remaining = (recovery.retryAt-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (waiting) Entry(stringResource(recovery.message),
                stringResource(R.string.nano_wait, remaining / 1000 + 1))
            else if (state != PhoneWriter.Status.Ready) Entry(stringResource(recovery.message))
        }
        if (state != PhoneWriter.Status.Checking) {
            Entry(stringResource(R.string.nano_check_again), stringResource(R.string.nano_check_detail),
                action = { PhoneWriter.check() })
        }
        for ((task,answer) in listOf("Rewrite" to rewrite,"Grammar" to grammar,"Ghost text" to ghost))
            if (answer.isNotBlank()) Entry("Last $task",answer)
    }
}
