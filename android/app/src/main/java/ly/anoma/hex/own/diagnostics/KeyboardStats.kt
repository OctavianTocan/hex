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
              details: Map<String, Long> = emptyMap(), settings: PredictionSettings? = null) {
        if (session == null || session !== consent) return
        TypingStats.diagnostic(type,model,result,details)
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
        class Group {
            val times=ArrayList<Long>()
            val results=LinkedHashMap<String,Int>()
        }
        val configurations=LinkedHashMap<String,Int>()
        val groups=LinkedHashMap<String,Group>()
        val hintKeys=listOf("compared","matched","candidates","drawn","drawWithin32ms","drawWithin100ms","drawOver100ms","requests","abstained","superseded")
        val hintTotals=LongArray(hintKeys.size)
        var hasHints=false
        for(row in records) {
            val settings=row.optString("settings")
            val setup=if(settings.isEmpty())"" else "Setup ${configurations.getOrPut(settings){configurations.size+1}} · "
            val task=row.optString("task")
            val title=setup+task+" · "+row.optString("model")
            val group=groups.getOrPut(title){Group()}
            if(row.has("ms"))group.times+=row.optLong("ms")
            val result=row.optString("result")
            group.results[result]=(group.results[result]?:0)+1
            if(task=="Next key cue") {
                hasHints=true
                for(i in hintKeys.indices)hintTotals[i]+=row.optLong(hintKeys[i])
            }
        }
        val key=configurations.entries.joinToString("\n\n"){(value,index)->"Setup $index · $value"}
        val report=groups.entries.joinToString("\n\n"){(title,group)->
            group.times.sort()
            val breakdown=group.results.entries.joinToString(" · "){(result,n)->"$n $result"}
            val times=group.times
            val latency=if(times.isEmpty())"" else {
                val middle=times[(times.size-1)/2]
                val slow=times[(times.size*95-1)/100]
                "\nMedian $middle ms · p95 $slow ms"
            }
            "$title\n$breakdown$latency"
        }
        val hintSummary=if(!hasHints)"" else {
            fun sum(key:String)=hintTotals[hintKeys.indexOf(key)]
            val compared=sum("compared");val matches=sum("matched");val candidates=sum("candidates");val drawn=sum("drawn")
            val hit=if(compared==0L)"no compared cues" else "$matches of $compared compared cues matched"
            val latency=if(drawn==0L)"no drawn cues" else "${sum("drawWithin32ms")} ≤32ms · ${sum("drawWithin100ms")} 33–100ms · ${sum("drawOver100ms")} >100ms"
            "Next-key cue · ${sum("requests")} opportunities · $candidates candidates · $drawn drawn · ${sum("abstained")} abstained · ${sum("superseded")} superseded · $hit\n$latency (request to actual draw; not typing accuracy)"
        }
        val learningTasks=setOf("Typing habits","Typing dictionary","Typing learning eligibility","typing-learning")
        val learningFields=listOf("words","pairs","pending","fixes","providerEntries","packCandidates","javaHeapMiB")
        val seen=HashSet<String>()
        val counts=ArrayList<String>()
        for(i in records.indices.reversed()) {
            val row=records[i]
            val task=row.optString("task")
            if(task !in learningTasks)continue
            val language=row.optString("language")
            if(!seen.add("$task:$language"))continue
            val fields=learningFields.filter{row.has(it)}
            if(fields.isNotEmpty())counts+=language+" · "+task+" · "+fields.joinToString(" · "){"$it ${row.optLong(it)}"}
        }
        return listOf(hintSummary,counts.joinToString("\n"),report,key).filter(String::isNotBlank).joinToString("\n\n")
    }

}
