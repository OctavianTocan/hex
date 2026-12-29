package ly.anoma.hex.own

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** All events, rotation, reads and erasure run in order. Never hand a model request a newer consent. */
internal object KeyboardStats {
    private const val CHUNK = 72 * 1024L
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "h4x local measurements") }
    private val io = worker.asCoroutineDispatcher()
    private val ids = AtomicLong(System.currentTimeMillis() * 1000)
    private lateinit var directory: File
    private val active get() = File(directory, "recent.jsonl")
    private val older get() = File(directory, "previous.jsonl")
    private val setting get() = File(directory, "consent")
    class Session(val examples: Boolean)
    @Volatile var consent: Session? = null
        private set
    @Volatile var error = false
        private set

    fun attach(noBackup: File) {
        directory = File(noBackup, "local-metrics")
        // Opt-in follows this installation only. A missing or unreadable file means off.
        worker.execute {
            synchronized(this) {
                if (!configured) consent = when (runCatching { setting.readText() }.getOrNull()) {
                    "timings" -> Session(false)
                    "examples" -> Session(true)
                    else -> null
                }
            }
        }
    }
    private var configured = false
    @Synchronized fun configure(enabled: Boolean, examples: Boolean = false, erase: Boolean = false) {
        configured = true
        consent = if (enabled) Session(examples) else null
        worker.execute {
            error = false
            runCatching {
                if (setting.exists() && !setting.delete()) {
                    // In particular, never silently keep a prior opt-in on a failed disable.
                    setting.writeText("off")
                }
                if (erase) for (file in listOf(older, active)) if (file.exists() && !file.delete()) error = true
                if (enabled) {
                    directory.mkdirs()
                    setting.writeText(if (examples) "examples" else "timings")
                }
            }.onFailure { error = true }
        }
    }

    /** Reject numbers, links and identifier-like strings even in example mode. */
    private fun sample(s: String) = s.length <= 120 && s.all { it.isLetter() || it in " ,.’'!?-¡¿" } &&
        s.split(' ').none { it.length > 28 } && !s.contains("www.", true)

    fun id() = ids.incrementAndGet()
    fun now() = System.nanoTime() / 1_000_000L
    fun event(session: Session?, type: String, model: String, result: String, ms: Long = -1,
              language: String = "", id: Long = 0, context: String? = null, proposal: String? = null,
              details: Map<String, Long> = emptyMap(), settings: PredictionSettings? = null) {
        if (session == null || session !== consent) return
        val time = System.currentTimeMillis()
        worker.execute {
            if (session !== consent) return@execute
            runCatching {
                val row = JSONObject().put("v", 1).put("time", time).put("task", type)
                    .put("model", model).put("result", result)
                if (settings != null) row.put("settings", settings.summary).put("v", 2)
                if (id > 0) row.put("id", id)
                if (ms >= 0) row.put("ms", ms)
                if (language.isNotEmpty()) row.put("language", language)
                for ((key, value) in details) if (value >= 0) row.put(key, value)
                if (session.examples && proposal != null && sample(proposal) && context != null && sample(context)) {
                    row.put("context", context).put("proposal", proposal)
                }
                val bytes = (row.toString() + "\n").toByteArray()
                if (session !== consent || bytes.size > CHUNK) return@execute
                directory.mkdirs()
                if (active.length() + bytes.size > CHUNK) {
                    if (older.exists()) check(older.delete())
                    check(active.renameTo(older))
                }
                active.appendBytes(bytes)
            }.onFailure { error = true }
        }
    }

    class Snapshot(val count: Int, val report: String, val containsText: Boolean, val log: String)
    suspend fun read() = withContext(io) {
        val records = listOf(older, active).flatMap { file ->
            if (!file.isFile) emptyList() else runCatching {
                file.useLines { lines -> lines.mapNotNull { runCatching { JSONObject(it) }.getOrNull() }.toList() }
            }.getOrElse { error = true; emptyList() }
        }
        val configurations = records.mapNotNull { it.optString("settings").takeIf(String::isNotEmpty) }.distinct()
        val key = configurations.mapIndexed { i, value -> "Setup ${i + 1} · $value" }.joinToString("\n\n")
        val report = records.groupBy {
            val index = configurations.indexOf(it.optString("settings"))
            val setup = if (index >= 0) "Setup ${index + 1} · " else ""
            setup + it.getString("task") + " · " + it.getString("model")
        }
            .map { (title, items) ->
                val times = items.filter { it.has("ms") }.map { it.getLong("ms") }.sorted()
                val breakdown = items.groupingBy { it.getString("result") }.eachCount().entries.joinToString(" · ") { (k,n) -> "$n $k" }
                val latency = if (times.isEmpty()) "" else {
                    val middle = times[(times.size - 1) / 2]
                    val slow = times[(times.size * 95 - 1) / 100]
                    "\nMedian $middle ms · p95 $slow ms"
                }
                "$title\n$breakdown$latency"
            }.joinToString("\n\n")
        Snapshot(records.size, listOf(report, key).filter(String::isNotBlank).joinToString("\n\n"), records.any { it.has("proposal") }, records.joinToString("\n"))
    }
}
