package ly.anoma.hex.keyboard

import ly.anoma.hex.own.LocalHistory
import ly.anoma.hex.own.PredictionSettings
import org.json.JSONObject

/** What autocorrect, picks and spacing did, and what was taken back. Off until somebody turns it on in Settings › Local
 * analytics, then on until they turn it off ([LocalHistory] remembers it). Never a word or a letter: only the reason, the kind
 * of slip, the language and the settings. */
internal object CorrectionTrace {
    enum class Reason {
        PICK_ADVANCE, PICK_INSERT, PICK_HOLD, PICK_UNVERIFIED, PICK_OPPORTUNITY, PICK_ACCEPTED,
        ACCEPTED_SPACE_CONSUMED, MANUAL_PERIOD, MARK_HOLD, MARK_PAD, MARK_UNCHANGED,
        DECODER_OPPORTUNITY, DECODER_CANDIDATE, DECODER_DISPATCHED, DECODER_EDITOR_OBSERVED, DECODER_TERMINAL, PACK_PICK,
        CORRECTION_ON_SPACE, CORRECTION_ON_MARK,
        /** A correction taken back, and what was typed chosen over one: it was wrong. */
        CORRECTION_UNDONE, TYPED_KEPT,
        /** A near spelling picked by hand: autocorrect could have made it. */
        FIXED_BY_HAND,
        SENTENCE_CORRECTED, SENTENCE_UNDONE, SWIPE_TAKEN_BACK
    }
    @Volatile var active = false
        private set
    private var configured = false
    @Volatile private var generation=0L
    fun epoch()=generation.takeIf{active}

    /** The saved switch, unless it was already changed in this process. True when it turned recording on. */
    @Synchronized fun restore(value: String): Boolean {
        if (configured || value != "timings") return false
        active = true;generation++
        return true
    }
    /** [LocalHistory.configure] calls this and remembers the choice. */
    @Synchronized fun configure(enabled: Boolean) { configured = true; active = enabled;generation++ }

    fun record(reason: Reason, settings: PredictionSettings, slip: Slip? = null, language: String? = null, episode:Long=0, origin:String?=null, details:Map<String,Int> = emptyMap(),offerEpisode:Long=0) {
        if (!active) return
        // To the minute: enough to see when it happened, too coarse to show how somebody types.
        val time = System.currentTimeMillis() / 60_000 * 60_000
        LocalHistory.append(LocalHistory.Kind.Spacing) {
            JSONObject().put("v", 2).put("time", time).put("reason", reason.name).apply {
                if (slip != null) put("slip", slip.name)
                if (!language.isNullOrEmpty()) put("language", language)
                ly.anoma.hex.own.KeyboardStats.episode(episode)?.let{put("episode",it)}
                ly.anoma.hex.own.KeyboardStats.episode(offerEpisode)?.let{put("offerEpisode",it);put("v",3)}
                if(origin!=null)put("source",origin)
                details.forEach{(key,value)->if(value>=0)put(key,value)}
            }.put("settings", settings.summary)
        }
    }

    /** What happened most often in [rows], the commonest first. */
    fun report(rows: List<JSONObject>): String {
        class Comparison(var opportunities:Int=0,var candidates:Int=0,var replacements:Int=0)
        class Day(var opportunities:Int=0,var replacements:Int=0)
        var eligible=0;var candidates=0;var packSelections=0
        val accepted=HashSet<String>();val undone=HashSet<String>()
        val manualCandidates=HashSet<String>();val manualAccepted=HashSet<String>();val manualFix=HashSet<String>()
        val boundaryTerminals=LinkedHashMap<String,String>();val editorObserved=HashSet<String>()
        val sources=LinkedHashMap<String,Int>();val groups=LinkedHashMap<String,Int>()
        val comparisons=LinkedHashMap<String,Comparison>();val days=java.util.TreeMap<Long,Day>()
        // Fixed diagnostic labels and settings repeat across the report. Keep
        // these short-lived caches only while building that report.
        val groupLabels=HashMap<Triple<String,String,String>,String>()
        val labels=HashMap<String,String>();val packLabels=HashMap<String,String>()
        fun label(raw:String)=labels.getOrPut(raw){raw.lowercase().replace('_',' ')}
        val packCount=Regex("(?:^| )packs=(\\d+)")
        for(row in rows){
            val reason=row.optString("reason")
            val language=row.optString("language")
            val applied=reason==Reason.CORRECTION_ON_SPACE.name||reason==Reason.CORRECTION_ON_MARK.name
            val opportunity=reason==Reason.DECODER_OPPORTUNITY.name
            val candidate=reason==Reason.DECODER_CANDIDATE.name
            if(opportunity)eligible++ else if(candidate)candidates++ else if(reason==Reason.PACK_PICK.name)packSelections++
            val linked=when{
                applied->accepted
                reason==Reason.CORRECTION_UNDONE.name->undone
                reason==Reason.PICK_OPPORTUNITY.name->manualCandidates
                reason==Reason.PICK_ACCEPTED.name->manualAccepted
                reason==Reason.FIXED_BY_HAND.name->manualFix
                else->null
            }
            if(linked!=null)row.optString("episode").takeIf(String::isNotEmpty)?.let(linked::add)
            val source=row.optString("source")
            val episode=row.optString("episode")
            if(episode.isNotEmpty()&&reason==Reason.DECODER_TERMINAL.name)boundaryTerminals.putIfAbsent(episode,source)
            if(episode.isNotEmpty()&&reason==Reason.DECODER_EDITOR_OBSERVED.name)editorObserved.add(episode)
            if(source.isNotEmpty()){
                val key="$source · ${label(reason)}";sources[key]=(sources[key]?:0)+1
            }
            val slip=row.optString("slip")
            val group=groupLabels.getOrPut(Triple(reason,slip,language)){
                listOf(reason,slip,language).filter(String::isNotEmpty).joinToString(" · ",transform=::label)
            }
            groups[group]=(groups[group]?:0)+1
            if(opportunity||candidate||applied){
                val selected=packLabels.getOrPut(row.optString("settings")){
                    packCount.find(row.optString("settings"))?.groupValues?.get(1)?:"unknown"
                }
                val setup=language.ifEmpty{"unknown"}+" · "+selected+" packs"
                val count=comparisons.getOrPut(setup){Comparison()}
                if(opportunity)count.opportunities++ else if(candidate)count.candidates++ else count.replacements++
            }
            if(opportunity||applied){
                val time=row.optLong("time")
                if(time>0){
                    val count=days.getOrPut(time/86_400_000L){Day()}
                    if(opportunity)count.opportunities++ else count.replacements++
                }
            }
        }
        val linkedUndos=undone.count{it in accepted}
        val funnel=if(eligible>0)"Decoder opportunities: $eligible · candidates: $candidates · reported replacement dispatches: ${accepted.size} · linked immediate undos: $linkedUndos. These are observed events, not ground-truth accuracy.\nPack selections: $packSelections.\n\n" else ""
        val observed=if(boundaryTerminals.isEmpty())"" else {
            val counts=boundaryTerminals.values.groupingBy{it}.eachCount().entries.joinToString(" · "){"${it.key}: ${it.value}"}
            "Decoder terminal outcomes: $counts. Actual editor suffix observed in ${editorObserved.size} linked episodes; retained is not spelling accuracy.\n\n"
        }
        val bySource=sources.entries.sortedByDescending{it.value}.joinToString("\n"){(source,n)->"$n × $source"}
        val breakdown=groups.entries.sortedByDescending{it.value}.joinToString("\n"){(what,n)->"$n × $what"}
        val picked=manualAccepted.count{it in manualCandidates};val fixed=manualFix.count{it in manualCandidates}
        val picks=if(manualCandidates.isNotEmpty())"Displayed picks attempted: ${manualCandidates.size} · accepted: $picked · linked spelling fixes: $fixed" else ""
        val setups=comparisons.entries.joinToString("\n"){(setup,count)->
            "$setup: ${count.opportunities} opportunities, ${count.candidates} candidates, ${count.replacements} replacements"}
        val daily=days.entries.toList().takeLast(7).joinToString("\n"){(day,count)->
            "${java.time.LocalDate.ofEpochDay(day)} UTC: ${count.opportunities} opportunities, ${count.replacements} replacements"}
        return funnel+observed+listOf(picks,setups,daily,bySource,breakdown).filter(String::isNotBlank).joinToString("\n\n")
    }
}

/** The kind of difference between what was typed and what was meant: worked out in memory, and all that is kept of the two. */
internal enum class Slip {
    CASE_OR_ACCENT, APOSTROPHE, MISSING_SPACE, EXTRA_SPACE, MISSING_LETTER, EXTRA_LETTER, SWAPPED_LETTERS, WRONG_LETTER, SEVERAL;

    companion object {
        private val accents = Regex("\\p{Mn}+")
        private fun plain(text: String) = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(accents, "").replace('’', '\'')

        fun of(typed: String, meant: String): Slip {
            val a = plain(typed); val b = plain(meant)
            if (a == b) return CASE_OR_ACCENT
            if (a.replace("'", "") == b.replace("'", "")) return APOSTROPHE
            if (a.replace(" ", "") == b.replace(" ", "")) return if (b.length > a.length) MISSING_SPACE else EXTRA_SPACE
            // The first mismatch is the only possible point at which to
            // omit one UTF-16 code unit. Compare the remaining suffix once
            // instead of allocating a trial string for every position.
            fun without(long:String,short:String):Boolean{
                if(long.length!=short.length+1)return false
                var i=0
                while(i<short.length&&long[i]==short[i])i++
                while(i<short.length&&long[i+1]==short[i])i++
                return i==short.length
            }
            if (without(b, a)) return MISSING_LETTER
            if (without(a, b)) return EXTRA_LETTER
            if (a.length != b.length) return SEVERAL
            var first=-1;var second=-1
            for(i in a.indices)if(a[i]!=b[i]){
                if(first<0)first=i else if(second<0)second=i else return SEVERAL
            }
            return when {
                first>=0&&second<0 -> WRONG_LETTER
                first>=0&&second==first+1&&a[first]==b[second]&&a[second]==b[first] -> SWAPPED_LETTERS
                else -> SEVERAL
            }
        }
    }
}
