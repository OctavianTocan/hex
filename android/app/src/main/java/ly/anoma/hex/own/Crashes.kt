package ly.anoma.hex.own

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.keyboard.hexClip
import java.io.File
import kotlin.math.abs

/** Remembers why Hex stopped, so that a crash can be looked into afterwards. Everything stays in a few small files on the
 * phone, which no backup copies and nothing sends. */
internal object Crashes {
    private const val FOLDER = "crashes"
    private const val MOST = 12
    /** Android notes a crash a moment after Hex did. */
    private const val SAME_MS = 15_000L
    @Volatile private var folder: File? = null
    @Volatile private var version = ""
    private val told = HashSet<String>()

    /** One time Hex stopped, or got over something that went wrong: what it was in a line, and all that is known. */
    class Stop(val at: Long, val title: String, val details: String)

    fun start(context: Context) {
        folder = File(context.noBackupFilesDir, FOLDER)
        version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, why ->
            runCatching { write("stopped", thread.name, why) }
            before?.uncaughtException(thread, why)
        }
    }

    /** Runs [block]; when it fails, the failure is written down and [instead] stands in for its answer, so that a suggestion
     * which can't be worked out never takes the keyboard away from under the fingers. */
    inline fun <T> guard(what: String, instead: T, block: () -> T): T =
        try { block() } catch (why: Exception) { note(what, why); instead }

    /** The same failure is written once for each time Hex runs. */
    fun note(what: String, why: Throwable) {
        val key = what + why.javaClass.name + why.stackTrace.firstOrNull()
        if (synchronized(told) { !told.add(key) }) return
        runCatching { write("went on", what, why) }
    }

    private fun write(kind: String, where: String, why: Throwable) {
        val folder = folder ?: return
        folder.mkdirs()
        folder.listFiles()?.sortedByDescending { it.name }?.drop(MOST - 1)?.forEach(File::delete)
        File(folder, "${System.currentTimeMillis()}.txt").writeText(buildString {
            append(why.javaClass.simpleName).append('\n')
            append("Hex ").append(version).append(", Android ").append(Build.VERSION.RELEASE).append(", ")
                .append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            append(kind).append(": ").append(where).append('\n')
            append(shape(why))
        })
    }

    /** Where it happened, without the messages of the exceptions: those can quote what was being typed. */
    private fun shape(why: Throwable): String = buildString {
        var now: Throwable? = why
        var depth = 0
        while (now != null && depth++ < 5) {
            if (depth > 1) append("Caused by ")
            append(now.javaClass.name).append('\n')
            now.stackTrace.take(40).forEach { append("    at ").append(it).append('\n') }
            now = now.cause
        }
    }

    /** Everything known, the newest first: Hex's own notes, and what Android itself says about the times Hex was stopped. */
    fun all(context: Context): List<Stop> {
        val own = File(context.noBackupFilesDir, FOLDER).listFiles().orEmpty().mapNotNull { file ->
            val at = file.name.removeSuffix(".txt").toLongOrNull() ?: return@mapNotNull null
            val text = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
            Stop(at, text.substringBefore('\n'), text)
        }
        val system = runCatching {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 32)
        }.getOrDefault(emptyList()).mapNotNull { exit -> name(exit)?.let { it to exit } }
            .filter { (_, exit) -> own.none { abs(it.at - exit.timestamp) < SAME_MS } }
            .map { (name, exit) ->
                val trace = if (exit.reason != ApplicationExitInfo.REASON_ANR) null else runCatching {
                    exit.traceInputStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull()?.let { all ->
                    // Only the thread that didn't answer.
                    val from = all.indexOf("\"main\"")
                    if (from < 0) null else all.substring(from).substringBefore("\n\n")
                }
                Stop(exit.timestamp, name, listOfNotNull(name, exit.description?.takeIf { it.isNotBlank() },
                    "Memory ${exit.pss / 1024} MB, status ${exit.status}", trace).joinToString("\n"))
            }
        return (own + system).sortedByDescending { it.at }
    }

    private fun name(exit: ApplicationExitInfo) = when (exit.reason) {
        ApplicationExitInfo.REASON_CRASH -> "Crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Crash in native code"
        ApplicationExitInfo.REASON_ANR -> "Not responding"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Could not start"
        // Android takes memory back from apps in the background all the time; that is no crash.
        ApplicationExitInfo.REASON_LOW_MEMORY -> if (exit.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) "Out of memory" else null
        else -> null
    }

    fun forget(context: Context) { File(context.noBackupFilesDir, FOLDER).listFiles()?.forEach(File::delete) }
}

/** Settings › Crash reports. */
@Composable
internal fun CrashPage() {
    val context = LocalContext.current
    var read by remember { mutableIntStateOf(0) }
    var known by remember { mutableStateOf<List<Crashes.Stop>?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }
    var copied by remember { mutableStateOf(false) }
    // What Android noted can be long to read.
    LaunchedEffect(read) { known = withContext(Dispatchers.IO) { Crashes.all(context) } }
    val stops = known ?: return
    Label(stringResource(if (stops.isEmpty()) R.string.own_crash_none else R.string.own_crash_intro), muted = true, size = 14, lines = Int.MAX_VALUE,
        mod = Modifier.padding(horizontal = 16.dp))
    if (stops.isEmpty()) return
    Card {
        Entry(stringResource(if (copied) R.string.own_crash_copied else R.string.own_crash_copy), value = "", action = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(hexClip("Hex",
                stops.joinToString("\n\n") { java.util.Date(it.at).toString() + "\n" + it.details }.take(100_000)))
            copied = true
        })
        Rule()
        Entry(stringResource(R.string.own_crash_forget), value = "", action = { Crashes.forget(context); read++; open = null; copied = false })
    }
    Card {
        stops.forEachIndexed { i, stop ->
            if (i > 0) Rule()
            Entry(stop.title, DateUtils.formatDateTime(context, stop.at,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL),
                value = if (open == stop.at) "⌃" else "⌄", action = { open = if (open == stop.at) null else stop.at }, titleLines = 2)
            if (open == stop.at) Label(stop.details.take(6_000), muted = true, size = 13, lines = Int.MAX_VALUE,
                mod = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
        }
    }
}
