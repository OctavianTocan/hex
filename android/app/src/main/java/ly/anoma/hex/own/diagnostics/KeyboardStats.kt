package ly.anoma.hex.own

import java.io.File
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

internal object KeyboardStats {
    private val ids = AtomicLong()
    private val nonce = java.util.UUID.randomUUID().toString()
    class Session
    @Volatile var consent: Session? = null
        private set
    private var configured = false

    fun attach(noBackup: File) = LocalHistory.attach(noBackup)

    /** The saved switch, unless it was already changed in this process. True when it turned recording on. */
    @Synchronized fun restore(value: String): Boolean {
        if (configured || value !in setOf("timings", "examples")) return false
        consent = Session()
        return true
    }

    /** [LocalHistory.configure] calls this and remembers the choice. */
    @Synchronized fun configure(enabled: Boolean) {
        configured = true
        consent = if (enabled) Session() else null
    }

    @Synchronized fun retireOffers() {
        if (consent != null) consent = Session()
    }

    // Random per-process namespace, no account, editor, device or text identifier. Only links events of one episode.
    fun episode(id:Long) = if(id>0) "$nonce:$id" else null
    fun id() = ids.incrementAndGet()
    fun now() = System.nanoTime() / 1_000_000L
    @Synchronized fun event(session: Session?, type: String, model: String, result: String, ms: Long = -1,
              language: String = "", id: Long = 0,
              details: Map<String, Long> = emptyMap(), settings: PredictionSettings? = null,
              statsToken:TypingStats.Consent?=TypingStats.consent.takeIf{session!=null&&session===consent}) {
        TypingStats.diagnostic(type,model,result,details,ms,language,statsToken)
        if (session == null || session !== consent) return
        val time = System.currentTimeMillis()
        LocalHistory.append(LocalHistory.Kind.Performance) {
            val row = JSONObject().put("v", 1).put("time", time).put("task", type)
                .put("model", model).put("result", result)
            if (settings != null) row.put("settings", settings.summary).put("v", 2)
            episode(id)?.let { row.put("episode",it) }
            if (ms >= 0) row.put("ms", ms)
            if (language.isNotEmpty()) row.put("language", language)
            for ((key, value) in details) if (value >= 0) row.put(key, value)
            row
        }
    }

    fun report(records: List<JSONObject>): String {
        val configurations = records.mapNotNull { it.optString("settings").takeIf(String::isNotEmpty) }.distinct()
        val key = configurations.mapIndexed { i, value -> "Setup ${i + 1} · $value" }.joinToString("\n\n")
        val report = records.groupBy {
            val index = configurations.indexOf(it.optString("settings"))
            val setup = if (index >= 0) "Setup ${index + 1} · " else ""
            setup + it.optString("task") + " · " + it.optString("model")
        }
            .map { (title, items) ->
                val times = items.filter { it.has("ms") }.map { it.optLong("ms") }.sorted()
                val breakdown = items.groupingBy { it.optString("result") }.eachCount().entries.joinToString(" · ") { (k,n) -> "$n $k" }
                val latency = if (times.isEmpty()) "" else {
                    val middle = times[(times.size - 1) / 2]
                    val slow = times[(times.size * 95 - 1) / 100]
                    "\nMedian $middle ms · p95 $slow ms"
                }
                "$title\n$breakdown$latency"
            }.joinToString("\n\n")
        val hints = records.filter { it.optString("task") == "Next key cue" }
        val hintSummary = if (hints.isEmpty()) "" else {
            fun sum(key: String) = hints.sumOf { it.optLong(key) }
            val compared = sum("compared"); val matches = sum("matched"); val candidates = sum("candidates"); val drawn = sum("drawn")
            val hit = if (compared == 0L) "no compared cues" else "$matches of $compared compared cues matched"
            val latency = if (drawn == 0L) "no drawn cues" else "${sum("drawWithin32ms")} ≤32ms · ${sum("drawWithin100ms")} 33–100ms · ${sum("drawOver100ms")} >100ms"
            "Next-key cue · ${sum("requests")} opportunities · $candidates candidates · $drawn drawn · ${sum("abstained")} abstained · ${sum("superseded")} superseded · $hit\n$latency (request to actual draw; not typing accuracy)"
        }
        val learningTasks=setOf("Typing habits","Typing dictionary","Typing learning eligibility","typing-learning")
        val learningFields=listOf("words","pairs","pending","fixes","providerEntries","packCandidates","javaHeapMiB")
        val learning=records.filter{it.optString("task") in learningTasks}
        val counts=learning.asReversed().distinctBy{it.optString("task")+":"+it.optString("language")}.mapNotNull{row->
            val fields=learningFields.filter{row.has(it)}
            if(fields.isEmpty())null else row.optString("language")+" · "+row.optString("task")+" · "+fields.joinToString(" · "){"$it ${row.optLong(it)}"}
        }.joinToString("\n")
        return listOf(hintSummary,counts,report,key).filter(String::isNotBlank).joinToString("\n\n")
    }
}
