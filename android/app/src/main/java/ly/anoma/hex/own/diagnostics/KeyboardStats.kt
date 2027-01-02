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
            if(type=="Dictation outcome"||type=="Dictation lineage"||type=="Phrase lineage"||type=="Grammar lineage"||type=="Vocabulary prefix"||type=="Vocabulary strip"||type=="Next word"&&id>0||type=="Next-word strip"&&id>0||type=="Typing habits"&&"revision" in details||type=="Typing dictionary"&&"dictionaryQueueMs" in details||type=="Next key cue"&&details.keys.any{it.startsWith("terminal")})row.put("v",3)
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
                    val tail = times[(times.size * 99 - 1) / 100]
                    "\n${times.size} timed samples · median $middle ms · p95 $slow ms · p99 $tail ms"
                }
                "$title\n$breakdown$latency"
            }.joinToString("\n\n")
        val hints = records.filter { it.optString("task") == "Next key cue" }
        val hintSummary = if (hints.isEmpty()) "" else {
            fun sum(key: String) = hints.sumOf { it.optLong(key) }
            val compared = sum("compared"); val matches = sum("matched"); val candidates = sum("candidates"); val drawn = sum("drawn")
            val hit = if (compared == 0L) "no compared cues" else "$matches of $compared compared cues matched"
            val latency = if (drawn == 0L) "no drawn cues" else "${sum("drawWithin32ms")} ≤32ms · ${sum("drawWithin100ms")} 33–100ms · ${sum("drawOver100ms")} >100ms"
            val reasons=listOf("NoMass","LowConfidence","WeakMargin","BilingualDisagreement","Ineligible","Unsupported").map{it to sum("decision_$it")}.filter{it.second>0}.joinToString(" · "){"${it.first}: ${it.second}"}
            val lead="${sum("leadNone")} no lead · ${sum("leadUnder17ms")} ≤16ms · ${sum("lead17to32ms")} 17–32ms · ${sum("leadOver32ms")} >32ms before the compared key"
            "Next-key cue · ${sum("requests")} opportunities · $candidates candidates · $drawn drawn · ${sum("abstained")} abstained · ${sum("superseded")} superseded · $hit\n$latency (request to actual draw; not typing accuracy)\n$lead"+(if(reasons.isEmpty())"" else "\nAbstention reasons: $reasons")
        }
        val packQueries=records.filter{it.optString("task")=="Vocabulary prefix"}
        val packStrips=records.filter{it.optString("task")=="Vocabulary strip"}
        val packSummary=if(packQueries.isEmpty()&&packStrips.isEmpty())"" else {
            fun sum(rows:List<JSONObject>,key:String)=rows.sumOf{it.optLong(key)}
            val queryText=packQueries.groupBy{it.optString("language").ifEmpty{"unknown"}}.map{(language,rows)->
                "$language · ${sum(rows,"queryEligible")} eligible passes · ${sum(rows,"prefixMatches")} matching terms · ${sum(rows,"qualified")} qualified · ${sum(rows,"offered")} shortlisted · ${sum(rows,"poolAccepted")} pooled · ${sum(rows,"localRankedPack")} locally ranked; ${sum(rows,"contextRejected")} context rejections · ${sum(rows,"rankDroppedPack")} local rank drops"
            }.joinToString("\n")
            val memberships=linkedMapOf<String,Long>()
            for(row in packStrips)for(key in row.keys())if(key.startsWith("pack_")&&key.endsWith("_drawn_slot")){
                val id=key.removePrefix("pack_").removeSuffix("_drawn_slot");memberships[id]=(memberships[id]?:0)+row.optLong(key)
            }
            val common=memberships.entries.sortedByDescending{it.value}.take(12).joinToString(" · "){"${it.key}: ${it.value}"}
            "Vocabulary packs · $queryText\n${sum(packStrips,"offeredPackSlots")} published pack slots · ${sum(packStrips,"drawnPackSlots")} actually drawn · ${sum(packStrips,"acceptedPackSlots")} accepted. Memberships may overlap; these counts do not measure correctness."+(if(common.isEmpty())"" else "\nMost drawn pack memberships: $common")
        }
        val requests=records.filter{it.optString("task")=="Next word"&&it.optString("episode").isNotEmpty()}
        val nextStrips=records.filter{it.optString("task")=="Next-word strip"&&it.optString("episode").isNotEmpty()}
        val predictionSummary=if(requests.isEmpty()&&nextStrips.isEmpty())"" else {
            val ids=requests.filter{it.optString("result")=="request"}.map{it.optString("episode")}.toSet()
            val drawn=nextStrips.filter{it.optString("result")=="first actual draw"}.map{it.optString("episode")}.toSet()
            val terminal=nextStrips.filter{it.optString("result").startsWith("terminal ")}
            val late=requests.count{it.optString("model")=="LFM2.5"&&it.optString("result")=="ranked late"}
            val canceled=requests.count{it.optString("model")=="request"&&it.optString("result")=="superseded"}
            "Next-word lineage · ${ids.size} requests · ${drawn.size} with a first actual draw · ${terminal.map{it.optString("episode")}.toSet().size} strip terminals · $late late LFM ranks · $canceled superseded model requests. Observed linked outcomes, not typing accuracy."
        }
        val phrases=records.filter{it.optString("task")=="Phrase lineage"}
        val phraseSummary=if(phrases.isEmpty())"" else {
            fun count(result:String)=phrases.count{it.optString("result")==result}
            val terminals=phrases.filter{it.optString("result").startsWith("terminal ")}
            val rejected=phrases.filter{it.optString("result").startsWith("ineligible ")}.groupingBy{it.optString("result").removePrefix("ineligible ")}.eachCount().entries.joinToString(" · "){"${it.key}: ${it.value}"}
            val misses=phrases.filter{it.optString("result")=="model miss"&&it.optString("model")=="h4x Context"}
            "Inline phrase lineage · ${count("request")} requests · ${count("model candidate")} candidate responses · ${count("first actual draw")} actual draws · ${terminals.size} retired · ${terminals.count{it.optLong("modelCandidate")==1L&&it.optLong("drawn")==0L}} candidates retired without draw. ${misses.size} h4x Context misses (candidate/threshold/asset counters in export; no typed text)."+(if(rejected.isEmpty())"" else "\nIneligibility: $rejected")
        }
        val grammar=records.filter{it.optString("task")=="Grammar lineage"}
        val grammarSummary=if(grammar.isEmpty())"" else {
            fun count(result:String)=grammar.count{it.optString("result")==result}
            fun total(key:String)=grammar.sumOf{it.optLong(key)}
            val stopped=grammar.filter{it.optString("result")=="model Stopped"}
            val reasons=listOf("NewRequest","NewEdit","SurfaceHidden","FieldEnded","ReviewClosed","Other").joinToString(" · "){"$it ${stopped.sumOf{row->row.optLong("cancel_$it")}}"}
            "Grammar lineage · ${count("request")} checks/reviews · ${total("coalescedSuggestionRefreshes")} redundant suggestion refreshes coalesced · ${count("model Done")} model completions · ${stopped.size} canceled generations ($reasons)\n${count("first underline draw")} underline draw events · ${count("first issue draw")} review card draws · ${count("applied")+count("applied in group")} verified applies · ${count("ignored")} ignores · ${count("undo verified")} verified undos. Draw events are not distinct mistakes or accuracy."
        }
        val dictation=records.filter{it.optString("task")=="Dictation lineage"}
        val dictationSummary=if(dictation.isEmpty())"" else {
            fun count(result:String)=dictation.count{it.optString("result")==result}
            val terminals=dictation.filter{it.optString("result").startsWith("capture terminal ")}
            "Dictation lineage · ${count("capture request")} eligible starts · ${terminals.size} capture terminals · ${terminals.count{it.optString("result")=="capture terminal decoded"}} decoded · ${count("editor readback verified")} verified editor writes · ${count("editor dispatch only")} dispatch-only · ${count("retained for explicit recovery")} retained recovery events. ${terminals.sumOf{it.optLong("modelPreparedAtStop")}} models ready at Stop · ${terminals.sumOf{it.optLong("exactPreviewReadyAtStop")}} exact previews prepared at Stop · ${terminals.sumOf{it.optLong("reusedPreview")}} reused preview. Decoded text does not guarantee delivery or transcription accuracy."
        }
        val outcomes=records.filter{it.optString("task")=="Dictation outcome"}
        val outcomeSummary=if(outcomes.isEmpty())"" else outcomes.groupBy{row->row.keys().asSequence().firstOrNull{it.startsWith("route_")}?.removePrefix("route_")?:"unknown"}.map{(route,rows)->
            val commits=rows.filter{it.optString("result")=="stage Commit"}
            val observed=rows.filter{it.optString("result") in setOf("terminal Observed","terminal Partial")&&it.has("afterRetainedWords")}
            val terminals=rows.count{it.optString("result").startsWith("terminal ")}
            val requests=rows.count{it.optString("result")=="stage Request"}
            "$route · $requests requests · $terminals terminals · ${commits.sumOf{it.optLong("committedWords")}} verified committed words · ${observed.size} editor observations (${observed.sumOf{it.optLong("fullWindow")}} near-full windows) · ${observed.sumOf{it.optLong("afterRemovedWords")}} removed · ${observed.sumOf{it.optLong("afterReplacedWords")}} replaced. Non-editor captures have no subsequent editor-edit observation; partial windows and unlinked requests are not accuracy."
        }.joinToString("\n")
        val learningTasks=setOf("Typing habits","Typing dictionary","Typing learning eligibility","typing-learning")
        val learningFields=listOf("words","pairs","pending","fixes","providerEntries","packCandidates","javaHeapMiB","revision","persistedRevision","dirtyRevisionDelta","parseRejected","writeVerified")
        val learning=records.filter{it.optString("task") in learningTasks}
        val counts=learning.asReversed().distinctBy{it.optString("task")+":"+it.optString("language")}.mapNotNull{row->
            val fields=learningFields.filter{row.has(it)}
            if(fields.isEmpty())null else row.optString("language")+" · "+row.optString("task")+" · "+fields.joinToString(" · "){"$it ${row.optLong(it)}"}
        }.joinToString("\n")
        return listOf(packSummary,predictionSummary,phraseSummary,hintSummary,grammarSummary,dictationSummary,outcomeSummary,counts,report,key).filter(String::isNotBlank).joinToString("\n\n")
    }
}
