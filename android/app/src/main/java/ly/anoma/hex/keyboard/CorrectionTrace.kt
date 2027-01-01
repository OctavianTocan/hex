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
        DECODER_OPPORTUNITY, DECODER_CANDIDATE, PACK_PICK,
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

    /** The saved switch, unless it was already changed in this process. True when it turned recording on. */
    @Synchronized fun restore(value: String): Boolean {
        if (configured || value != "timings") return false
        active = true
        return true
    }
    /** [LocalHistory.configure] calls this and remembers the choice. */
    @Synchronized fun configure(enabled: Boolean) { configured = true; active = enabled }

    fun record(reason: Reason, settings: PredictionSettings, slip: Slip? = null, language: String? = null, episode:Long=0, origin:String?=null, details:Map<String,Int> = emptyMap()) {
        if (!active) return
        // To the minute: enough to see when it happened, too coarse to show how somebody types.
        val time = System.currentTimeMillis() / 60_000 * 60_000
        LocalHistory.append(LocalHistory.Kind.Spacing) {
            JSONObject().put("v", 2).put("time", time).put("reason", reason.name).apply {
                if (slip != null) put("slip", slip.name)
                if (!language.isNullOrEmpty()) put("language", language)
                ly.anoma.hex.own.KeyboardStats.episode(episode)?.let{put("episode",it)}
                if(origin!=null)put("source",origin)
                details.forEach{(key,value)->if(value>=0)put(key,value)}
            }.put("settings", settings.summary)
        }
    }

    /** What happened most often in [rows], the commonest first. */
    fun report(rows: List<JSONObject>): String {
        fun count(reason:Reason)=rows.count{it.optString("reason")==reason.name}
        val eligible=count(Reason.DECODER_OPPORTUNITY);val candidates=count(Reason.DECODER_CANDIDATE)
        val accepted=rows.filter{it.optString("reason") in setOf(Reason.CORRECTION_ON_SPACE.name,Reason.CORRECTION_ON_MARK.name)}
        val ids=accepted.mapNotNull{it.optString("episode").takeIf(String::isNotEmpty)}.toSet()
        val undone=rows.filter{it.optString("reason")==Reason.CORRECTION_UNDONE.name&&it.optString("episode") in ids}.map{it.optString("episode")}.distinct().size
        val funnel=if(eligible>0)"Decoder opportunities: $eligible · candidates: $candidates · confirmed replacements: ${ids.size} · linked immediate undos: $undone. These are observed events, not ground-truth accuracy.\nPack selections: ${count(Reason.PACK_PICK)}.\n\n" else ""
        val bySource=rows.mapNotNull{row->row.optString("source").takeIf(String::isNotEmpty)?.let{it+" · "+row.optString("reason").lowercase().replace('_',' ')}}.groupingBy{it}.eachCount().entries.sortedByDescending{it.value}
            .joinToString("\n"){(source,n)->"$n × $source"}
        val breakdown=rows.groupingBy {
            listOf(it.optString("reason"), it.optString("slip"), it.optString("language")).filter(String::isNotEmpty)
                .joinToString(" · ") { part -> part.lowercase().replace('_', ' ') }
        }.eachCount().entries.sortedByDescending { it.value }.joinToString("\n") { (what, count) -> "$count × $what" }
        val manualCandidates=rows.filter{it.optString("reason")==Reason.PICK_OPPORTUNITY.name}.mapNotNull{it.optString("episode").takeIf(String::isNotEmpty)}.toSet()
        val manualAccepted=rows.filter{it.optString("reason")==Reason.PICK_ACCEPTED.name&&it.optString("episode") in manualCandidates}.map{it.optString("episode")}.distinct().size
        val manualFix=rows.filter{it.optString("reason")==Reason.FIXED_BY_HAND.name&&it.optString("episode") in manualCandidates}.map{it.optString("episode")}.distinct().size
        val picks=if(manualCandidates.isNotEmpty())"Displayed picks attempted: ${manualCandidates.size} · accepted: $manualAccepted · linked spelling fixes: $manualFix" else ""
        val comparisons=rows.filter{it.optString("reason") in setOf(Reason.DECODER_OPPORTUNITY.name,Reason.DECODER_CANDIDATE.name,Reason.CORRECTION_ON_SPACE.name,Reason.CORRECTION_ON_MARK.name)}
            .groupBy{row->val selected=Regex("(?:^| )packs=(\\d+)").find(row.optString("settings"))?.groupValues?.get(1)?:"unknown"
                row.optString("language").ifEmpty{"unknown"}+" · "+selected+" packs"}
            .map{(setup,events)->val n=events.count{it.optString("reason")==Reason.DECODER_OPPORTUNITY.name}
                val c=events.count{it.optString("reason")==Reason.DECODER_CANDIDATE.name}
                val a=events.count{it.optString("reason") in setOf(Reason.CORRECTION_ON_SPACE.name,Reason.CORRECTION_ON_MARK.name)}
                "$setup: $n opportunities, $c candidates, $a replacements"}.joinToString("\n")
        val days=rows.filter{it.optLong("time")>0&&it.optString("reason") in setOf(Reason.DECODER_OPPORTUNITY.name,Reason.CORRECTION_ON_SPACE.name,Reason.CORRECTION_ON_MARK.name)}
            .groupBy{it.optLong("time")/86_400_000L}.toSortedMap().entries.toList().takeLast(7).joinToString("\n"){(day,events)->
                val n=events.count{it.optString("reason")==Reason.DECODER_OPPORTUNITY.name};val a=events.size-n
                "${java.time.LocalDate.ofEpochDay(day)} UTC: $n opportunities, $a replacements"}
        return funnel+listOf(picks,comparisons,days,bySource,breakdown).filter(String::isNotBlank).joinToString("\n\n")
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
