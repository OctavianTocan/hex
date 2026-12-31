package ly.anoma.hex.own

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

/** An annotation while it is made: what its package needs besides the stills and the sound. It is written out after each change, so
 * one that was cut off can still be finished. The names in it are the ones android/annotate reads. */
internal class Annotating(val folder: File, private val all: JSONObject) {
    val id = folder.name.removeSuffix(AnnotateStore.KIND)
    val sound = File(folder, "audio.wav")
    /** How much of the sound has been written down, in samples. */
    val heard: Long get() = synchronized(this) { all.optLong("heard") }
    private fun list(name: String) = all.optJSONArray(name) ?: JSONArray().also { all.put(name, it) }
    private inline fun change(by: () -> Unit) = synchronized(this) { by(); save() }

    fun pen(t: Long) = change { list("pens").put(t) }
    fun stroke(one: JSONObject) = change { list("strokes").put(one) }
    fun still(t: Long) = change { list("stills").put(JSONObject().put("t", t).put("file", still(folder, t).relativeTo(folder).path)) }
    /** Takes back the last stroke, and the stills that show it. */
    fun undo() = change {
        val strokes = list("strokes")
        if (strokes.length() == 0) return@change
        val since = (strokes.remove(strokes.length() - 1) as JSONObject).getLong("t0")
        val stills = list("stills")
        while (stills.length() > 0 && stills.getJSONObject(stills.length() - 1).getLong("t") >= since)
            still(folder, (stills.remove(stills.length() - 1) as JSONObject).getLong("t")).delete()
    }
    /** The sound up to [samples] is written down, with what was [said] there. */
    fun heard(samples: Long, said: MeetingWords.Said?) = change {
        if (!said?.text.isNullOrBlank()) list("pieces").put(JSONObject().put("t0", said!!.from * 1000 / MeetingRules.RATE).put("t1", said.to * 1000 / MeetingRules.RATE).put("text", said.text.trim()))
        all.put("heard", samples)
    }
    /** [missing] is why there are no words, or fewer than were said. */
    fun missing(why: String?) = change { all.put("missing", why ?: JSONObject.NULL) }
    fun lasted(ms: Long) = change { all.put("durationMs", ms) }
    /** The same for one that was cut off: until the last thing there is of it, with [sound] milliseconds of sound. */
    fun cutOff(sound: Long) = change {
        fun last(name: String, end: String) = list(name).let { if (it.length() == 0) 0L else it.getJSONObject(it.length() - 1).getLong(end) }
        if (all.optLong("durationMs") == 0L) all.put("durationMs", maxOf(sound, last("stills", "t"), last("strokes", "t1")))
    }

    fun save() = AtomicFile(File(folder, AnnotateStore.KEPT)).put(all.toString())

    /** Makes the package. The stills are in its pictures then, so they go. */
    fun finish() {
        AnnotatePack.make(folder, synchronized(this) { all.toString() })
        File(folder, AnnotateStore.STILLS).deleteRecursively()
        AtomicFile(File(folder, AnnotateStore.KEPT)).delete()
    }

    companion object { fun still(folder: File, t: Long) = File(File(folder, AnnotateStore.STILLS), "$t.webp") }
}

/** One that is in the list. Without a [summary] it was cut off and can be finished. */
internal class Annotation(val id: String, val at: Long, val durationMs: Long, val said: String, val summary: String?, val pictures: List<File>, val sheet: File)

/** Annotations on this phone, each a folder as the desktop writes it (docs/hex-annotation.md), so either can read the other's. */
internal class AnnotateStore(private val context: Context) {
    private val root = File(context.filesDir, "annotations")
    private val prefs = context.getSharedPreferences("annotations", Context.MODE_PRIVATE)
    private fun folder(id: String) = File(root, id + KIND)

    /** The person was told what is kept. */
    var told: Boolean
        get() = prefs.getBoolean("told", false)
        set(value) { prefs.edit().putBoolean("told", value).apply() }
    /** Days one stays; 0 is for good. */
    var days: Int
        get() = prefs.getInt("days", 7)
        set(value) { prefs.edit().putInt("days", value).apply() }

    /** [width] and [height] are the screen's, in pixels; [app] is where it was started. */
    fun create(now: Long, width: Int, height: Int, density: Float, model: String, app: String?): Annotating {
        val folder = folder("$now-" + java.util.UUID.randomUUID().toString().replace("-", ""))
        check(File(folder, STILLS).mkdirs())
        val wide = (width / density).toDouble(); val high = (height / density).toDouble()
        return Annotating(folder, JSONObject().put("createdAtMs", now).put("durationMs", 0).put("model", model)
            .put("device", JSONObject().put("name", Build.MODEL).put("capture", "h4x").put("model", Build.MODEL).put("system", "Android " + Build.VERSION.RELEASE)
                .put("width", width).put("height", height).put("screen", JSONArray(listOf(wide, high, density.toDouble()))))
            .put("frame", JSONObject().put("x", 0).put("y", 0).put("width", wide).put("height", high).put("scale", density.toDouble()))
            .put("context", JSONObject().apply { if (app != null) put("Started in", app) })
            .put("pens", JSONArray()).put("strokes", JSONArray()).put("stills", JSONArray()).put("pieces", JSONArray())).also(Annotating::save)
    }
    fun open(id: String): Annotating? = runCatching {
        Annotating(folder(id), JSONObject(AtomicFile(File(folder(id), KEPT)).readFully().decodeToString()))
    }.getOrNull()

    fun read(id: String): Annotation? = runCatching {
        val folder = folder(id)
        val whole = File(folder, "annotation.json")
        val sheet = File(folder, "contact-sheet.webp")
        if (!whole.exists()) {
            val kept = JSONObject(AtomicFile(File(folder, KEPT)).readFully().decodeToString())
            return@runCatching Annotation(id, kept.getLong("createdAtMs"), kept.getLong("durationMs"), "", null, emptyList(), sheet)
        }
        val made = JSONObject(whole.readText()).getJSONObject("annotation")
        val pictures = made.getJSONArray("keyframes").let { list -> List(list.length()) { File(folder, list.getJSONObject(it).getString("file")) } }
        Annotation(id, made.getLong("createdAtMs"), made.getLong("durationMs"), made.getJSONObject("transcript").getString("text"), File(folder, "summary.md").readText(), pictures, sheet)
    }.getOrNull()
    /** Newest first. */
    fun all() = root.listFiles().orEmpty().filter { it.name.endsWith(KIND) }.mapNotNull { read(it.name.removeSuffix(KIND)) }.sortedByDescending { it.at }
    fun title(one: Annotation) = one.said.trim().take(80).ifEmpty { date(one) }
    fun date(one: Annotation): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(one.at))

    fun delete(id: String) = folder(id).deleteRecursively()
    /** The ones that were kept as long as the person chose; one that isn't finished stays. */
    fun sweep(now: Long) { if (days > 0) all().filter { it.summary != null && now - it.at > days * 86_400_000L }.forEach { delete(it.id) } }

    /** Copies for the app that is chosen, gone the next time something is shared. */
    private fun outbox() = File(context.cacheDir, "annotations-out").apply { deleteRecursively(); mkdirs() }
    fun copies(one: Annotation): List<File> = outbox().let { to -> one.pictures.map { from -> File(to, from.name).also { from.copyTo(it) } } }
    /** Everything but the sound, as the desktop's own light copy. */
    fun light(one: Annotation): File = File(outbox(), "annotation-${one.at}.zip").also { to ->
        val folder = folder(one.id)
        ZipOutputStream(to.outputStream().buffered()).use { zip ->
            for (file in listOf(File(folder, "annotation.json"), File(folder, "summary.md"), one.sheet) + one.pictures) if (file.exists()) {
                zip.putNextEntry(ZipEntry(file.relativeTo(folder).path)); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
    }

    companion object { const val KIND = ".hexannotation"; const val KEPT = "kept.json"; const val STILLS = "stills" }
}

/** The desktop's annotation code (android/annotate) through libhexannotate.so: it finds the marks, chooses the pictures, draws on
 * them and writes the package. */
internal object AnnotatePack {
    fun make(folder: File, kept: String) {
        val why = arrayOfNulls<ByteArray>(1)
        Native.pack(folder.path.encodeToByteArray(), kept.encodeToByteArray(), why) ?: throw IOException(why[0]?.decodeToString())
    }
    private object Native {
        init { System.loadLibrary("hexannotate") }
        external fun pack(folder: ByteArray, kept: ByteArray, why: Array<ByteArray?>): ByteArray?
    }
}
