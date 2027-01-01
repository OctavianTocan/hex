package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.R
import ly.anoma.hex.typing.TapComparison
import org.json.JSONObject
import kotlin.math.abs

/**
 * Per profile, keyboard geometry and local letter boundary. A trial is built on
 * one set of taps and scored on later, independently labelled disagreements.
 * Never save a tap, character, sequence, timestamp, editor or application.
 */
internal class FitEvidence private constructor(
    private val context: Context, private val profileId: Long, private val geometry: String, private val layout: ThumbLayout
) {
    private val prefs = context.getSharedPreferences("thumb.profiles", Context.MODE_PRIVATE)
    private val key = Companion.key(profileId,layout)
    private val revision = prefs.getLong("revision",0)
    private val record = read(context,profileId,layout)
    // Taken out and put back last, so that the first is the one not used for longest.
    private val plane = (record.remove(geometry) as? JSONObject ?: JSONObject()).also {
        // Rotation, number row, keyboard height and one-handed widths have
        // independent evidence. Bound storage even with custom resize steps.
        if (record.length() >= 12) record.keys().asSequence().firstOrNull()?.let(record::remove)
        record.put(geometry,it)
    }

    // Each region covers one key pitch around a boundary. A correction near
    // E/R must not shift the rest of the hand, let alone another row.
    private val regions = Array(33) { index ->
        val id = index.toString()
        plane.optJSONObject(id) ?: JSONObject().also { plane.put(id,it) }
    }
    private var valid = true
    val available get() = valid && revision == prefs.getLong("revision",0)
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var dirty = false
    private val flush = Runnable {
        if (dirty && valid && revision == prefs.getLong("revision",0))
            prefs.edit().putString(key,record.toString()).apply()
        dirty = false
    }
    private fun close(save: Boolean) {
        handler.removeCallbacks(flush)
        if (save) flush.run()
        valid = false
    }
    private var session = -1
    private val counted = BooleanArray(regions.size)

    fun region(u: Float, v: Float): Int {
        val row = v.toInt().coerceIn(0,2)
        // QWERTY seams fall at whole pitches, the lower two rows at half pitches.
        val column = if (row == 0 || row == 1 && layout == ThumbLayout.Spanish) (u+.5f).toInt() else u.toInt()
        return row*11 + column.coerceIn(0,10)
    }

    val hasApplied get() = regions.indices.any { delta(it,"X",false) != 0f || delta(it,"Y",false) != 0f }

    fun delta(region: Int, axis: String, shadow: Boolean): Float {
        if (!available) return 0f
        val r = regions[region]
        if (!r.optBoolean("trial")) return 0f
        val share = if (shadow) 1f else r.optInt("steps").coerceIn(0,4)/4f
        return r.optDouble("next$axis",0.0).toFloat().coerceIn(-LIMIT,LIMIT)*share
    }

    /** Compare standard, saved, proposed and currently applied decisions.
     * Each callback lives only as long as AdaptiveTouch's existing word span. */
    fun comparison(region: Int, original: Char, trained: Char, shadow: Char, applied: Char, field: Int,
                   residual: (Char) -> Pair<Double,Double>?): TapComparison {
        val r = regions[region]
        val round = r.optInt("round")
        return TapComparison { intended, independent ->
            if (!valid || revision != prefs.getLong("revision",0) || round != r.optInt("round")) return@TapComparison
            val offset = residual(intended) ?: return@TapComparison
            if (abs(offset.first) > 1.05 || abs(offset.second) > .85) return@TapComparison
            if (independent && original != trained) {
                if (intended == trained) r.increment("help")
                if (intended == original) r.increment("hurt")
            }
            if (!r.optBoolean("trial")) {
                // A known word may contribute a weak estimate, never a vote.
                val weight = if (independent) 1.0 else .15
                val total = r.optDouble("weight",0.0) + weight
                r.put("weight",total)
                r.put("sumX",r.optDouble("sumX",0.0)+weight*offset.first.coerceIn(-.45,.45))
                r.put("sumY",r.optDouble("sumY",0.0)+weight*offset.second.coerceIn(-.38,.38))
                if (total >= 12.0) {
                    for (axis in listOf("X","Y")) {
                        val change = (r.getDouble("sum$axis")/total).coerceIn(-.055,.055)
                        r.put("next$axis",change)
                    }
                    r.put("trial",true)
                    r.increment("round")
                    counted[region] = false
                }
            } else if (independent) {
                val versusSaved = shadow != trained && (intended == trained || intended == shadow)
                val versusStandard = shadow != original && (intended == original || intended == shadow)
                if (r.optBoolean("active")) {
                    // Start at one quarter of the trial. A confirmed regression
                    // in the actual treatment immediately takes one step back.
                    val harmed = applied != intended && (trained == intended || original == intended)
                    val supports = shadow == intended && (versusSaved || versusStandard)
                    if (harmed) {
                        r.put("support",0)
                        r.increment("regressions")
                        r.put("steps",r.optInt("steps")-1)
                        if (r.optInt("steps") <= 0 || r.optInt("regressions") >= 3) restart(r,region)
                    } else if (supports && r.optInt("steps") < 4) {
                        r.increment("support")
                        if (r.optInt("support") >= 4) {
                            r.increment("steps")
                            r.put("support",0)
                        }
                    }
                } else if (versusSaved || versusStandard) {
                    if (session != field) { session = field; counted.fill(false) }
                    if (!counted[region]) { counted[region] = true; r.increment("sessions") }
                    if (versusSaved) r.increment(if (intended == shadow) "wins" else "losses")
                    if (versusStandard) r.increment(if (intended == shadow) "standardWins" else "standardLosses")
                    evaluate(r,region)
                }
            }
            if (!dirty) { dirty = true; handler.postDelayed(flush,2500L) }
        }
    }

    private fun evaluate(r: JSONObject, region: Int) {
        val wins = r.optInt("wins")
        val losses = r.optInt("losses")
        val beatsStandard = r.optInt("standardWins")
        val losesToStandard = r.optInt("standardLosses")
        if (losses >= 4 || losesToStandard >= 4) { restart(r,region); return }
        if (wins+losses < 16 || beatsStandard+losesToStandard < 16 || r.optInt("sessions") < 3) return
        if (wins < 4*losses || beatsStandard < 4*losesToStandard) { restart(r,region); return }
        // Two separate windows must agree. Keep the saved fit intact so a
        // retreat is immediate, without retraining or changing any key face.
        r.increment("windows")
        r.increment("round")
        for (k in listOf("wins","losses","standardWins","standardLosses","sessions")) r.remove(k)
        counted[region] = false
        if (r.optInt("windows") >= 2) {
            r.put("active",true)
            r.put("steps",1)
        }
    }

    private fun restart(r: JSONObject, region: Int) {
        val round = r.optInt("round")+1
        for (k in r.keys().asSequence().toList()) if (k != "help" && k != "hurt") r.remove(k)
        r.put("round",round)
        counted[region] = false
    }

    private fun JSONObject.increment(key: String) { put(key,(optInt(key)+1).coerceAtMost(1_000_000)) }

    companion object {
        private const val LIMIT = .08f
        private var current: FitEvidence? = null
        fun key(profileId: Long, layout: ThumbLayout) =
            if (layout == ThumbLayout.English) "evidence:$profileId" else "evidence.${layout.code}:$profileId"
        private fun read(c: Context,profileId: Long,layout: ThumbLayout) = runCatching {
            JSONObject(c.getSharedPreferences("thumb.profiles",0).getString(key(profileId,layout),"{}") ?: "{}")
        }.getOrElse { JSONObject() }

        // An exercise never switches the live learner or flushes its pending data.
        fun snapshot(c: Context, profileId: Long, geometry: String, layout: ThumbLayout) =
            FitEvidence(c.applicationContext,profileId,geometry,layout)

        fun of(c: Context, profileId: Long, geometry: String, layout: ThumbLayout): FitEvidence {
            val old = current
            if (old != null && old.valid && old.profileId == profileId && old.geometry == geometry && old.layout == layout &&
                old.revision == old.prefs.getLong("revision",0)) return old
            old?.close(save = true)
            return FitEvidence(c.applicationContext,profileId,geometry,layout).also { current = it }
        }

        fun flushPending() {
            current?.close(save = true)
            current = null
        }

        fun clear(c: Context, profileId: Long? = null, layout: ThumbLayout? = null) {
            current?.let { it.close(save = profileId != null &&
                (profileId != it.profileId || layout != null && layout != it.layout)) }
            current = null
            val prefs = c.getSharedPreferences("thumb.profiles",0)
            val edit = prefs.edit()
            if (profileId != null) {
                for (target in ThumbLayout.entries.filter { layout == null || it == layout }) edit.remove(key(profileId,target))
            } else for (key in prefs.all.keys) if (key.startsWith("evidence:") ||
                key.startsWith("evidence.es:") || key.startsWith("quality:")) edit.remove(key)
            edit.apply()
        }

        fun status(c: Context,profileId: Long,layout: ThumbLayout): String {
            val record = current?.takeIf { it.profileId == profileId && it.layout == layout && it.valid }?.record ?: read(c,profileId,layout)
            var helped = 0
            var hurt = 0
            var active = false
            for (key in record.keys()) {
                val plane = record.optJSONObject(key) ?: continue
                for (id in plane.keys()) {
                    val r = plane.optJSONObject(id) ?: continue
                    helped += r.optInt("help")
                    hurt += r.optInt("hurt")
                    active = active || r.optBoolean("active")
                }
            }
            return when {
                active -> c.getString(R.string.fit_refined)
                helped+hurt < 12 -> c.getString(R.string.fit_comparing)
                else -> c.getString(R.string.fit_evidence,helped,hurt)
            }
        }
    }
}
