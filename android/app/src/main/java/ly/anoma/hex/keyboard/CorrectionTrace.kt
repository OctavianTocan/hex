package ly.anoma.hex.keyboard

import ly.anoma.hex.own.LocalHistory
import ly.anoma.hex.own.PredictionSettings
import org.json.JSONObject

/** What autocorrect, picks and spacing did, and what was taken back. Off until somebody turns it on in Settings › Local
 * analytics, then on until they turn it off ([LocalHistory] remembers it). Never a word or a letter: only the reason, the kind
 * of slip, the language and the settings. */
internal object CorrectionTrace {
    enum class Reason {
        PICK_ADVANCE, PICK_INSERT, PICK_HOLD, PICK_UNVERIFIED,
        ACCEPTED_SPACE_CONSUMED, MANUAL_PERIOD, MARK_HOLD, MARK_PAD, MARK_UNCHANGED,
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

    fun record(reason: Reason, settings: PredictionSettings, slip: Slip? = null, language: String? = null) {
        if (!active) return
        // To the minute: enough to see when it happened, too coarse to show how somebody types.
        val time = System.currentTimeMillis() / 60_000 * 60_000
        LocalHistory.append(LocalHistory.Kind.Spacing) {
            JSONObject().put("v", 2).put("time", time).put("reason", reason.name).apply {
                if (slip != null) put("slip", slip.name)
                if (!language.isNullOrEmpty()) put("language", language)
            }.put("settings", settings.summary)
        }
    }

    /** What happened most often in [rows], the commonest first. */
    fun report(rows: List<JSONObject>): String = rows.groupingBy {
        listOf(it.optString("reason"), it.optString("slip"), it.optString("language")).filter(String::isNotEmpty)
            .joinToString(" · ") { part -> part.lowercase().replace('_', ' ') }
    }.eachCount().entries.sortedByDescending { it.value }.joinToString("\n") { (what, count) -> "$count × $what" }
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
            fun without(long: String, short: String) = long.length == short.length + 1 && long.indices.any { long.removeRange(it, it + 1) == short }
            if (without(b, a)) return MISSING_LETTER
            if (without(a, b)) return EXTRA_LETTER
            if (a.length != b.length) return SEVERAL
            val off = a.indices.filter { a[it] != b[it] }
            return when {
                off.size == 1 -> WRONG_LETTER
                off.size == 2 && off[1] == off[0] + 1 && a[off[0]] == b[off[1]] && a[off[1]] == b[off[0]] -> SWAPPED_LETTERS
                else -> SEVERAL
            }
        }
    }
}
