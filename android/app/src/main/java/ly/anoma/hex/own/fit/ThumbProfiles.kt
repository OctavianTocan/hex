package ly.anoma.hex.own

import android.content.Context
import org.json.JSONObject

internal class ThumbProfiles(private val context: Context) {
    private val prefs = context.getSharedPreferences("thumb.profiles", Context.MODE_PRIVATE)
    val names get() = builtins +
        prefs.getStringSet("names", emptySet()).orEmpty().sorted()
    val active get() = prefs.getString("active","").orEmpty().takeIf { it.isEmpty() || it in names }.orEmpty()
    val remembered get() = active.ifEmpty { prefs.getString("last","").orEmpty().takeIf { it in names }.orEmpty() }
    fun hasPractice(layout: ThumbLayout?) = layout != null && active.isNotEmpty() && load(layout = layout).let { it.mode == 0 && it.trained }
    val hasProfiles get() = remembered.isNotEmpty() || prefs.getStringSet("names",emptySet()).orEmpty().isNotEmpty() ||
        builtins.any { name -> ThumbLayout.entries.any { prefs.contains(fitKey(name,it)) } }
    val revision get() = prefs.getLong("revision",0)
    fun id(name: String) = prefs.getLong("id:$name", -1)

    init {
        // The three fixed slots have never moved. Freeze the remaining names
        // once, then allocate monotonically, even after deleting the last one.
        // A named quality record has an owner. Old custom decoder slots, which
        // changed with sort order, do not, and stay in the legacy namespace.
        if (!prefs.contains("nextId")) {
            val edit = prefs.edit()
            val existing = names
            for ((index, name) in existing.withIndex()) {
                edit.putLong("id:$name", index.toLong())
                prefs.getString("quality:$name", null)?.let { saved ->
                    val suffix = load(name).geometry
                    val migrated = if (suffix.isEmpty()) saved else runCatching {
                        val old = JSONObject(saved)
                        val record = JSONObject()
                        for (key in old.keys()) record.put(key + suffix,old.get(key))
                        record.toString()
                    }.getOrDefault(saved)
                    edit.putString("evidence:$index", migrated)
                }
            }
            prefs.all.keys.filter { it.startsWith("quality:") }.forEach { edit.remove(it) }
            if (active.isNotEmpty()) edit.putString("last",active)
            edit.putLong("nextId",existing.size.toLong()).apply()
        }
    }

    // Keep the pre-existing English keys byte-compatible. Spanish is a distinct
    // namespace; a custom profile name containing a colon cannot alias it.
    private fun fitKey(name: String, layout: ThumbLayout) =
        if (layout == ThumbLayout.English) "fit:$name" else "fit.${layout.code}:$name"

    fun load(name: String = active, layout: ThumbLayout = ThumbLayout.English) =
        ThumbFit(runCatching { JSONObject(prefs.getString(fitKey(name,layout),"{}")!!) }.getOrDefault(JSONObject()),layout)
    fun select(name: String) {
        if (name == active || name.isNotEmpty() && name !in names) return
        FitEvidence.flushPending()
        val edit = prefs.edit().putString("active",name).putLong("revision",revision+1)
        if (name.isNotEmpty()) edit.putString("last",name)
        edit.apply()
    }
    fun save(name: String, fit: ThumbFit, replacePractice: Boolean = false) {
        FitEvidence.flushPending()
        val edit = prefs.edit().putString("active",name).putLong("revision",revision+1)
        if (name.isNotEmpty()) {
            if (name !in names) {
                val next = prefs.getLong("nextId",builtins.size.toLong())
                edit.putLong("id:$name",next).putLong("nextId",next+1)
                    .putStringSet("names", prefs.getStringSet("names",emptySet()).orEmpty()+name)
            } else {
                val old = load(name,fit.layout).data
                if (replacePractice || fit.layout.samples.any { c ->
                    "nxyst".any { axis -> old.optDouble("$axis$c",0.0) != fit.data.optDouble("$axis$c",0.0) } ||
                        old.optDouble("anchor$c",0.0) != fit.data.optDouble("anchor$c",0.0)
                }) edit.remove(FitEvidence.key(id(name),fit.layout))
            }
            edit.putString("last",name).putString(fitKey(name,fit.layout),fit.data.toString())
        }
        edit.apply()
    }
    fun next() {
        val options = listOf("") + names
        val name = options[(options.indexOf(active)+1)%options.size]
        select(name)
    }
    fun remove(name: String) {
        if (name !in names || name in builtins) return
        FitEvidence.flushPending()
        val edit = prefs.edit().remove("id:$name")
            .putStringSet("names",prefs.getStringSet("names",emptySet()).orEmpty()-name)
        for (layout in ThumbLayout.entries) edit.remove(fitKey(name,layout)).remove(FitEvidence.key(id(name),layout))
        if (remembered == name) edit.remove("last")
        if (active == name) edit.putString("active","")
        edit.putLong("revision",revision+1).apply()
    }

    fun resetRefinement(name: String, layout: ThumbLayout) {
        if (name !in names) return
        FitEvidence.clear(context,id(name),layout)
        prefs.edit().putLong("revision",revision+1).apply()
    }

    fun forgetTraining() {
        FitEvidence.clear(context)
        val edit = prefs.edit()
        for (name in names) for (layout in ThumbLayout.entries) {
            if (!prefs.contains(fitKey(name,layout))) continue
            val fit = load(name,layout)
            fit.clearSamples()
            edit.putString(fitKey(name,layout),fit.data.toString())
        }
        edit.putLong("revision",revision+1).apply()
    }

    companion object {
        val builtins = listOf("Both thumbs","Left thumb","Right thumb")
    }
}
