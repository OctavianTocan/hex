package ly.anoma.hex.own

import android.content.Context
import org.json.JSONObject
import kotlin.math.sqrt

internal val thumbRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

/** Coordinates in pitches, independent of screen width, handedness and keyboard height. */
internal class ThumbFit(val data: JSONObject = JSONObject()) {
    val mode get() = data.optInt("mode").coerceIn(0, 3)
    val hidden get() = data.optBoolean("hidden")
    val gap get() = number("gap", 100, 25, 175)
    fun number(key: String, initial: Int, low: Int, high: Int) = data.optInt(key, initial).coerceIn(low, high)
    fun copy() = ThumbFit(JSONObject(data.toString()))
    fun sample(c: Char, x: Float, y: Float) {
        val row = thumbRows.indexOfFirst { c in it }
        val dx = (x - (10 - thumbRows[row].length) / 2f - thumbRows[row].indexOf(c) - .5f).coerceIn(-.85f,.85f)
        val dy = (y - row - .5f).coerceIn(-.45f,.45f)
        val n = data.optInt("n$c") + 1
        data.put("n$c", n)
        for ((key, v) in listOf("x$c" to dx, "y$c" to dy, "s$c" to dx*dx, "t$c" to dy*dy)) {
            val mean = data.optDouble(key, 0.0)
            data.put(key, mean + (v - mean) / n)
        }
    }
    private fun offset(c: Char, axis: String): Float {
        val n = data.optInt("n$c")
        return (data.optDouble("$axis$c",0.0).toFloat() * n / (n + 1) +
            data.optInt("edit$axis$c") / 100f).coerceIn(-.85f,.85f)
    }
    private fun size(c: Char, vertical: Boolean): Float {
        val mean = data.optDouble(if (vertical) "y$c" else "x$c",0.0)
        val variance = data.optDouble(if (vertical) "t$c" else "s$c",0.0) - mean*mean
        return number(if (vertical) "edith$c" else "editw$c",100,60,150)/100f +
            sqrt(variance.coerceAtLeast(0.0)).toFloat().coerceAtMost(.35f)
    }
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

    /** Project each group's learned bias onto its own seam, keeping the outer edges fixed. */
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

internal class ThumbProfiles(context: Context) {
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
            edit.putString("fit:$name",fit.data.toString())
        }
        edit.apply()
    }
    fun next() {
        val options = listOf("") + names
        val name = options[(options.indexOf(active)+1)%options.size]
        save(name,load(name))
    }
    fun remove(name: String) {
        prefs.edit().remove("fit:$name").putString("active","")
            .putStringSet("names",prefs.getStringSet("names",emptySet()).orEmpty()-name)
            .putLong("revision",revision+1).apply()
    }

    fun forgetTraining() {
        val edit = prefs.edit()
        for (name in names) {
            val fit = load(name)
            for (letter in 'a'..'z') for (axis in "nxyst") fit.data.remove("$axis$letter")
            edit.putString("fit:$name",fit.data.toString())
        }
        edit.putLong("revision",revision+1).apply()
    }
}
