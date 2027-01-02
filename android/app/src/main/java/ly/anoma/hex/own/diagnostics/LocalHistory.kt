package ly.anoma.hex.own

import android.database.sqlite.SQLiteDatabase
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.OutputStream
import java.io.Writer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLongArray
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import ly.anoma.hex.keyboard.CorrectionTrace
import org.json.JSONObject

/** All mutations share one queue. Document I/O never holds the database or the keyboard. */
internal object LocalHistory {
    /** [consent]: the file that remembers its switch. [export]: its name in a shared copy. */
    enum class Kind(val code: Int, val consent: String, val export: String) {
        Performance(0, "consent", "performance.jsonl"), Spacing(1, "consent-spacing", "corrections.jsonl")
    }
    /** [oldest] and [newest]: when its first and last events happened, null for an event saved without a time. */
    class Page(val kind: Kind, val count: Long, val through: Long, val before: Long,
               val rows: List<JSONObject>, val more: Boolean, val generation: Long,
               val oldest: Long? = null, val newest: Long? = null)

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "h4x local measurements") }
    private val io = worker.asCoroutineDispatcher()
    private val pending = AtomicInteger()
    private val dropped=AtomicLongArray(Kind.entries.size)
    private val failedWrites=AtomicLongArray(Kind.entries.size)
    /** Process-lifetime aggregate diagnostics only, not a count for the selected export range. */
    fun writeCoverage(kind:Kind)=dropped.get(kind.code) to failedWrites.get(kind.code)
    private lateinit var directory: File
    private var opened: SQLiteDatabase? = null
    private val generation = LongArray(Kind.entries.size)
    var error by mutableStateOf(false)
        private set
    /** Each history being recorded and when its switch was turned on. The one answer to "is it on", for the page too. */
    val since = mutableStateMapOf<Kind, Long>()
    /** Switches whose last change could not be saved: they hold only until the keyboard restarts. */
    val unsaved = mutableStateMapOf<Kind, Boolean>()

    fun attach(root: File) {
        directory = File(root, "local-metrics")
        // One at a time, so an unreadable file leaves the other switch as it was.
        for (kind in Kind.entries) enqueue {
            val saved = consent(kind)
            if (saved.baseFile.exists()) restore(kind, saved.readFully().decodeToString(), saved.baseFile.lastModified())
        }
        enqueue {
            if (legacy().any { it.exists() }) database()
        }
    }

    private fun consent(kind: Kind) = AtomicFile(File(directory, kind.consent))

    @Synchronized private fun restore(kind: Kind, value: String, time: Long) {
        val on = if (kind == Kind.Performance) KeyboardStats.restore(value) else CorrectionTrace.restore(value)
        if (on) since[kind] = time
    }

    /** Turns [kind] on or off, now and after a restart. The file is replaced whole: a crash leaves the old choice or the new
     * one, never none. */
    @Synchronized fun configure(kind: Kind, enabled: Boolean) {
        if (kind == Kind.Performance) KeyboardStats.configure(enabled) else CorrectionTrace.configure(enabled)
        if (enabled) since[kind] = System.currentTimeMillis() else since.remove(kind)
        enqueue {
            try {
                directory.mkdirs()
                val file = consent(kind)
                val out = file.startWrite()
                try { out.write((if (enabled) "timings" else "off").toByteArray()); file.finishWrite(out) }
                catch (failure: Exception) { file.failWrite(out); throw failure }
                // finishWrite only logs a failed rename.
                check(file.readFully().decodeToString() == if (enabled) "timings" else "off")
                unsaved.remove(kind)
            } catch (failure: Exception) { unsaved[kind] = true; throw failure }
        }
    }

    /** Bytes the saved histories take on this phone. */
    fun size() = directory.listFiles().orEmpty().filter { it.name.startsWith("history.db") }.sumOf { it.length() }

    private fun enqueue(block: () -> Unit) {
        worker.execute { try { block() } catch (_: Exception) { error = true } }
    }

    private fun legacy() = listOf("previous.jsonl", "recent.jsonl").map { File(directory, it) }

    private fun database(): SQLiteDatabase {
        opened?.let { return it }
        directory.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(File(directory, "history.db"), null)
        try {
            db.execSQL("CREATE TABLE IF NOT EXISTS events(seq INTEGER PRIMARY KEY AUTOINCREMENT, kind INTEGER, body TEXT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS by_kind ON events(kind, seq)")
            db.rawQuery("PRAGMA secure_delete=ON", null).use { check(it.moveToFirst() && it.getInt(0) == 1) }
            // A crash between commit and unlink must never duplicate or resurrect events.
            if (db.version == 0) {
                db.beginTransaction()
                try {
                    for (file in legacy()) if (file.exists()) file.forEachLine { line ->
                        val row = try { JSONObject(line) } catch (_: org.json.JSONException) {
                            error = true
                            return@forEachLine
                        }
                        row.remove("proposal")
                        row.remove("context")
                        row.remove("id")
                        insert(db, Kind.Performance, row)
                    }
                    db.version = 1
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            }
            for (file in legacy()) if (file.exists() && !file.delete()) error = true
            opened = db
            return db
        } catch (failure: Exception) {
            db.close()
            throw failure
        }
    }

    private fun insert(db: SQLiteDatabase, kind: Kind, row: JSONObject) {
        db.execSQL("INSERT INTO events(kind, body) VALUES(?, ?)", arrayOf<Any>(kind.code, row.toString()))
    }

    fun append(kind: Kind, row: () -> JSONObject) {
        // Bound in-flight work during a storage stall, never evict saved history.
        if (pending.incrementAndGet() > 256) {
            pending.decrementAndGet()
            dropped.incrementAndGet(kind.code)
            error = true
            return
        }
        enqueue {
            try { insert(database(), kind, row()) } catch(failure:Exception){failedWrites.incrementAndGet(kind.code);throw failure} finally { pending.decrementAndGet() }
        }
    }

    suspend fun delete(kind: Kind) = withContext(io) {
        try {
            val db = database()
            if (kind == Kind.Performance) for (file in legacy()) check(!file.exists() || file.delete())
            db.delete("events", "kind=?", arrayOf(kind.code.toString()))
            generation[kind.code]++
            true
        } catch (_: Exception) { error = true; false }
    }

    suspend fun page(kind: Kind, previous: Page? = null): Page? = withContext(io) {
        try {
            val db = database()
            val key = kind.code.toString()
            val version = generation[kind.code]
            val prior = previous?.takeIf { it.generation == version && it.kind == kind }
            val (count, through) = if (prior != null) prior.count to prior.through else
                db.rawQuery("SELECT count(*), max(seq) FROM events WHERE kind=?", arrayOf(key)).use {
                    it.moveToFirst()
                    it.getLong(0) to it.getLong(1)
                }
            val rows = mutableListOf<JSONObject>()
            var before = prior?.before ?: (through + 1)
            var more = false
            db.rawQuery("SELECT seq, body FROM events WHERE kind=? AND seq<? ORDER BY seq DESC LIMIT 33",
                arrayOf(key, before.toString())).use {
                while (it.moveToNext()) {
                    if (rows.size == 32) { more = true; break }
                    before = it.getLong(0)
                    rows.add(JSONObject(it.getString(1)))
                }
            }
            fun edge(order: String) = db.rawQuery("SELECT body FROM events WHERE kind=? AND seq<=? ORDER BY seq $order LIMIT 1",
                arrayOf(key, through.toString())).use { if (it.moveToFirst()) JSONObject(it.getString(0)).optLong("time") else 0L }
                .takeIf { it > 0L }
            Page(kind, count, through, before, rows, more, version, prior?.oldest ?: edge("ASC"), prior?.newest ?: edge("DESC"))
        } catch (_: Exception) { error = true; null }
    }

    /** The last [most] events of [page]'s history, newest first, for a summary of what keeps happening. */
    suspend fun recent(page: Page, most: Int): List<JSONObject> = withContext(io) {
        try {
            check(page.generation == generation[page.kind.code])
            database().rawQuery("SELECT body FROM events WHERE kind=? AND seq<=? ORDER BY seq DESC LIMIT ?",
                arrayOf(page.kind.code.toString(), page.through.toString(), most.toString())).use {
                buildList { while (it.moveToNext()) add(JSONObject(it.getString(0))) }
            }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun export(page: Page, destination: () -> OutputStream?) = withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            requireNotNull(destination()).bufferedWriter().use { write(page, it) }
            true
        } catch (_: Exception) { false }
    }

    /** A cleared history invalidates a prepared combined review, just as a live export's generation check does. */
    suspend fun matchesReview(pages:List<Page>)=withContext(io) {
        pages.all{it.generation==generation[it.kind.code]}
    }

    /** One zip with every history in [pages] and optional already frozen stats files,
     * and [about], which says exactly what is in it. Caller stages the complete ZIP privately. */
    suspend fun bundle(pages: List<Page>, about: String, additional:List<File> = emptyList(), destination: () -> OutputStream?) =
        withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                ZipOutputStream(requireNotNull(destination()).buffered()).use { zip ->
                    val writer = zip.writer()
                    zip.putNextEntry(ZipEntry("README.txt"))
                    writer.write(about); writer.flush()
                    zip.closeEntry()
                    for (page in pages) {
                        zip.putNextEntry(ZipEntry(page.kind.export))
                        write(page, writer); writer.flush()
                        zip.closeEntry()
                    }
                    for(file in additional) {
                        zip.putNextEntry(ZipEntry(file.name))
                        file.inputStream().buffered().use{it.copyTo(zip)}
                        zip.closeEntry()
                    }
                }
                true
            } catch (_: Exception) { false }
        }

    /** Every event up to the one [page] was reviewed at, oldest first. */
    private suspend fun write(page: Page, writer: Writer) {
        var after = 0L
        while (after < page.through) {
            val chunk = withContext(io) {
                check(page.generation == generation[page.kind.code])
                database().rawQuery("SELECT seq, body FROM events WHERE kind=? AND seq>? AND seq<=? ORDER BY seq LIMIT 64",
                    arrayOf(page.kind.code.toString(), after.toString(), page.through.toString())).use {
                    buildString {
                        while (it.moveToNext()) {
                            after = it.getLong(0)
                            appendLine(it.getString(1))
                        }
                    }
                }
            }
            check(chunk.isNotEmpty())
            writer.write(chunk)
        }
    }
}
