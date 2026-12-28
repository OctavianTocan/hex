package ly.anoma.hex.own

import android.content.Context
import org.json.JSONObject

internal const val thumbExtras = "0123456789@#&-()!?"
internal const val thumbSamples = "abcdefghijklmnopqrstuvwxyz" + thumbExtras
internal val thumbRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

/** Coordinates in pitches, independent of screen width, handedness and keyboard height. */
internal class ThumbFit(val data: JSONObject = JSONObject()) {
    val mode get() = data.optInt("mode").coerceIn(0, 3)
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
    val names get() = listOf("Both thumbs","Left thumb","Right thumb") +
        prefs.getStringSet("names", emptySet()).orEmpty().sorted()
    val active get() = prefs.getString("active","").orEmpty()
    val revision get() = prefs.getLong("revision",0)
    fun load(name: String = active) = ThumbFit(runCatching { JSONObject(prefs.getString("fit:$name","{}")!!) }.getOrDefault(JSONObject()))
    fun save(name: String, fit: ThumbFit) {
        val edit = prefs.edit().putString("active",name).putLong("revision",revision+1)
        if (name.isNotEmpty()) {
            if (name !in names) edit.putStringSet("names", prefs.getStringSet("names",emptySet()).orEmpty()+name)
            val saved = fit.data.toString()
            if (prefs.getString("fit:$name",null) != saved) FitEvidence.clear(context,name)
            edit.putString("fit:$name",saved)
        }
        edit.apply()
    }
    fun next() {
        val options = listOf("") + names
        val name = options[(options.indexOf(active)+1)%options.size]
        save(name,load(name))
    }
    fun remove(name: String) {
        FitEvidence.clear(context,name)
        prefs.edit().remove("fit:$name").putString("active","")
            .putStringSet("names",prefs.getStringSet("names",emptySet()).orEmpty()-name)
            .putLong("revision",revision+1).apply()
    }

    fun forgetTraining() {
        FitEvidence.clear(context)
        val edit = prefs.edit()
        for (name in names) {
            val fit = load(name)
            fit.clearSamples()
            edit.putString("fit:$name",fit.data.toString())
        }
        edit.putLong("revision",revision+1).apply()
    }
}
