package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import ly.anoma.hex.*
import ly.anoma.hex.R

/** AICore owns the model. Probing availability never starts a download or sends any text. */
internal object PhoneWriter {
    enum class Status { Checking, Ready, Missing, Getting, Unsupported, Retry }
    val status = MutableStateFlow(Status.Checking)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var probe: Job? = null
    @Volatile private var running: Job? = null
    private fun prefs(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun preferred(context: Context) = prefs(context).getBoolean("nano", true)
    fun prefer(context: Context, on: Boolean) { prefs(context).edit().putBoolean("nano", on).apply() }
    fun ready(context: Context) = preferred(context) && status.value == Status.Ready
    fun preferGemma(context: Context) = prefs(context).getBoolean("preferGemma", true)
    fun preferGemma(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("preferGemma", on).apply()
        if (on) Language.writer.free() else Language.gemma.free()
    }
    fun local(context: Context): Language {
        if (preferGemma(context) && Language.gemma.here(context) && Language.gemma.canLoad(context)) return Language.gemma
        if (Language.writer.here(context)) return Language.writer
        return if (Language.gemma.here(context)) Language.gemma else Language.writer
    }
    fun available(context: Context) = ready(context) || local(context).here(context)

    @Synchronized fun check(download: Boolean = false) {
        if (probe?.isActive == true) return
        if (download) status.value = Status.Getting
        probe = scope.launch {
            status.value = try {
                withTimeout(if (download) 900_000L else 10_000L) {
                    val model = Generation.getClient()
                    try {
                        if (download && model.checkStatus() == FeatureStatus.DOWNLOADABLE) model.download().collect { }
                        when (model.checkStatus()) {
                            FeatureStatus.AVAILABLE -> Status.Ready
                            FeatureStatus.DOWNLOADABLE -> Status.Missing
                            FeatureStatus.DOWNLOADING -> Status.Getting
                            else -> Status.Unsupported
                        }
                    } finally { model.close() }
                }
            } catch (_: Exception) { Status.Retry } catch (_: LinkageError) { Status.Unsupported }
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

    fun stop() { running?.cancel() }
}

@Composable
internal fun PhoneWriterCard() {
    val context = LocalContext.current
    val state by PhoneWriter.status.collectAsState()
    var prefer by remember { mutableStateOf(PhoneWriter.preferred(context)) }
    LaunchedEffect(state) {
        if (state == PhoneWriter.Status.Getting) while (isActive) { delay(3_000); PhoneWriter.check() }
    }
    LaunchedEffect(prefer) { if (prefer) PhoneWriter.check() }
    Card {
        Toggle(stringResource(R.string.own_nano), stringResource(R.string.own_nano_detail), prefer) {
            prefer = it; PhoneWriter.prefer(context, it)
        }
        if (!prefer) return@Card
        Rule()
        Entry(stringResource(when (state) {
            PhoneWriter.Status.Checking -> R.string.own_nano_check
            PhoneWriter.Status.Ready -> R.string.own_nano_ready
            PhoneWriter.Status.Missing -> R.string.own_nano_missing
            PhoneWriter.Status.Getting -> R.string.own_nano_getting
            PhoneWriter.Status.Unsupported -> R.string.own_nano_unsupported
            PhoneWriter.Status.Retry -> R.string.own_nano_retry
        }))
        if (state == PhoneWriter.Status.Missing) Action(stringResource(R.string.own_writing_get)) { PhoneWriter.check(true) }
        if (state == PhoneWriter.Status.Retry || state == PhoneWriter.Status.Unsupported)
            Action(stringResource(R.string.grammar_again)) { PhoneWriter.check() }
    }
}
