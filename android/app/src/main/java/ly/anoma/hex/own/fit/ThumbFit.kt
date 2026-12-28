package ly.anoma.hex.own

import android.content.Context
import org.json.JSONObject

internal const val thumbExtras = "0123456789@#&-()!?"
internal const val thumbSamples = "abcdefghijklmnopqrstuvwxyz" + thumbExtras
internal val thumbRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

/** Coordinates in pitches, independent of screen width, handedness and keyboard height. */
internal class ThumbFit(val data: JSONObject = JSONObject()) {
    val mode get() = data.optInt("mode").coerceIn(0, 3)
    val trained get() = thumbSamples.any { data.optInt("n$it") > 0 }
    // Keep distinct manual geometries reversible. A reset followed by Undo
    // should find the same evidence, regardless of JSON insertion order.
    val geometry: String get() {
        val changes = data.keys().asSequence().filter {
            it.startsWith("edit") || it == "middle" || it == "gap" || it == "minimum"
        }.filter { key ->
            data.optInt(key) != when {
                key == "minimum" -> 60
                key.startsWith("editx") || key.startsWith("edity") -> 0
                else -> 100
            }
        }.sorted().joinToString("|") { "$it=${data.optInt(it)}" }
        return if (changes.isEmpty()) "" else "|manual${ly.anoma.hex.typing.TouchPlane.hash(changes)}"
    }
    val hidden get() = data.optBoolean("hidden")
    val gap get() = number("gap", 100, 25, 175)
    fun number(key: String, initial: Int, low: Int, high: Int) = data.optInt(key, initial).coerceIn(low, high)
    fun copy() = ThumbFit(JSONObject(data.toString()))
    fun clearSamples() {
        for (c in thumbSamples) {
            for (axis in "nxyst") data.remove("$axis$c")
            data.remove("anchor$c")
        }
    }
    fun sample(c: Char, x: Float, y: Float, lines: List<String> = thumbRows) {
        val row = lines.indexOfFirst { c in it }
        if (row < 0) return
        val step = if (row == 2) 7f/lines[row].length else 1f
        val center = (10 - lines[row].length*step)/2 + (lines[row].indexOf(c)+.5f)*step
        val dx = (x-center).coerceIn(-.85f,.85f)
        if (c in thumbExtras) data.put("anchor$c",center.toDouble())
        val dy = (y - row - .5f).coerceIn(-.45f,.45f)
        val n = data.optInt("n$c") + 1
        data.put("n$c", n)
        for ((key, v) in listOf("x$c" to dx, "y$c" to dy, "s$c" to dx*dx, "t$c" to dy*dy)) {
            val mean = data.optDouble(key, 0.0)
            data.put(key, mean + (v - mean) / n)
        }
    }
    // All modes use only manual layout inputs. ThumbReach owns practice data.
    private fun offset(c: Char, axis: String) =
        (data.optInt("edit$axis$c") / 100f).coerceIn(-.85f,.85f)

    private fun size(c: Char, vertical: Boolean) =
        number(if (vertical) "edith$c" else "editw$c",100,60,150)/100f

    fun heights(): List<Float> {
        val values = thumbRows.map { line -> line.map { size(it,true) }.average().toFloat() }
        val shifts = thumbRows.map { line -> line.map { offset(it,"y") }.average().toFloat() }
        val first = (values[0]/values.sum()*3 + (shifts[0]+shifts[1])/2).coerceIn(.75f,1.25f)
        val last = (values[2]/values.sum()*3 - (shifts[1]+shifts[2])/2).coerceIn(.75f,1.25f)
        return listOf(first,3-first-last,last)
    }
    fun vertical(c: Char): Pair<Float,Float> {
        val space = (.13f*gap/100 + (1-size(c,true))*.48f).coerceIn(.03f,.42f)
        val top = (space/2 + offset(c,"y")).coerceIn(0f,space)
        return top to space-top
    }
    fun edges(row: Int, start: Float, end: Float): FloatArray {
        val line = thumbRows[row]
        val pitch = (end-start)/line.length
        val minimum = pitch * number("minimum",60,50,90)/100f
        val edges = FloatArray(line.length+1)
        edges[0] = start
        edges[line.length] = end
        for (i in 1 until line.length) {
            val a = line[i-1]; val b = line[i]
            val shift = (offset(a,"x")+offset(b,"x"))/2 + (size(a,false)-size(b,false))*.55f
            val ceiling = end-(line.length-i)*minimum
            edges[i] = (start + (i+shift)*pitch).coerceIn(minOf(edges[i-1]+minimum,ceiling),ceiling)
        }
        return edges
    }
    fun margin(row: Int) = when(row) {
        1 -> if (mode == 3) 1.15f else (10 - 9 * number("middle",100,85,110)/100f)/2
        2 -> 1.5f
        else -> 0f
    }
    fun previewEdges(row: Int) = edges(row,margin(row),if (mode == 3 && row == 1) 10f else 10-margin(row))

    /** Only explicit manual adjustments may change a key face. Practice data
     * is consumed by ThumbReach, never by layout or rendering. */
    val hasManualLayout: Boolean get() = hidden || data.optBoolean("swap") || gap != 100 ||
        data.optInt("middle",100) != 100 || data.keys().asSequence().any { key ->
            key.startsWith("edit") && data.optInt(key) != if (key.startsWith("editw") || key.startsWith("edith")) 100 else 0
        }

    /** Project manual adjustments onto the group's seams, keeping outer edges fixed. */
    fun flickEdges(groups: List<String>): FloatArray {
        fun bias(group: String, sign: Float): Float {
            val letters = group.filter { it in 'a'..'z' }
            if (letters.isEmpty()) return 0f
            return letters.map { offset(it,"x") + sign*(size(it,false)-1) }.average().toFloat()
        }
        val edges = floatArrayOf(0f,2.5f,5f,7.5f,10f)
        val minimum = 2.5f * number("minimum",60,50,90)/100
        for (i in 1..3) {
            val d = (bias(groups[i-1],1f)+bias(groups[i],-1f))/2
            val ceiling = 10-(4-i)*minimum
            edges[i] = (edges[i]+d).coerceIn(minOf(edges[i-1]+minimum,ceiling),ceiling)
        }
        return edges
    }
}

internal class ThumbProfiles(private val context: Context) {
    private val prefs = context.getSharedPreferences("thumb.profiles", Context.MODE_PRIVATE)
    val names get() = builtins +
        prefs.getStringSet("names", emptySet()).orEmpty().sorted()
    val active get() = prefs.getString("active","").orEmpty().takeIf { it.isEmpty() || it in names }.orEmpty()
    val remembered get() = active.ifEmpty { prefs.getString("last","").orEmpty().takeIf { it in names }.orEmpty() }
    val hasPractice get() = active.isNotEmpty() && load().let { it.mode == 0 && it.trained }
    val hasProfiles get() = remembered.isNotEmpty() || prefs.getStringSet("names",emptySet()).orEmpty().isNotEmpty() ||
        builtins.any { prefs.contains("fit:$it") }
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

    fun load(name: String = active) = ThumbFit(runCatching { JSONObject(prefs.getString("fit:$name","{}")!!) }.getOrDefault(JSONObject()))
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
                val old = load(name).data
                if (replacePractice || thumbSamples.any { c ->
                    "nxyst".any { axis -> old.optDouble("$axis$c",0.0) != fit.data.optDouble("$axis$c",0.0) } ||
                        old.optDouble("anchor$c",0.0) != fit.data.optDouble("anchor$c",0.0)
                }) edit.remove("evidence:${id(name)}")
            }
            edit.putString("last",name).putString("fit:$name",fit.data.toString())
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
        val edit = prefs.edit().remove("fit:$name").remove("id:$name").remove("evidence:${id(name)}")
            .putStringSet("names",prefs.getStringSet("names",emptySet()).orEmpty()-name)
        if (remembered == name) edit.remove("last")
        if (active == name) edit.putString("active","")
        edit.putLong("revision",revision+1).apply()
    }

    fun resetRefinement(name: String) {
        if (name !in names) return
        FitEvidence.clear(context,id(name))
        prefs.edit().putLong("revision",revision+1).apply()
    }

    fun forgetTraining() {
        FitEvidence.clear(context)
        val edit = prefs.edit()
        for (name in names) {
            if (!prefs.contains("fit:$name")) continue
            val fit = load(name)
            fit.clearSamples()
            edit.putString("fit:$name",fit.data.toString())
        }
        edit.putLong("revision",revision+1).apply()
    }

    companion object {
        val builtins = listOf("Both thumbs","Left thumb","Right thumb")
    }
}
