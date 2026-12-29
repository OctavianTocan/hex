package ly.anoma.hex.own

import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** All mutations share one queue. Document I/O never holds the database or the keyboard. */
internal object LocalHistory {
    enum class Kind(val code: Int) { Performance(0), Spacing(1) }
    class Page(val kind: Kind, val count: Long, val through: Long, val before: Long,
               val rows: List<JSONObject>, val more: Boolean, val generation: Long)

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "h4x local measurements") }
    private val io = worker.asCoroutineDispatcher()
    private val pending = AtomicInteger()
    private lateinit var directory: File
    private var opened: SQLiteDatabase? = null
    private val generation = LongArray(Kind.entries.size)
    var error by mutableStateOf(false)
        private set

    fun attach(root: File) {
        directory = File(root, "local-metrics")
        enqueue {
            val consent = File(directory, "consent")
            if (consent.exists()) KeyboardStats.restore(consent.readText())
        }
        enqueue {
            if (legacy().any { it.exists() }) database()
        }
    }

    fun configure(enabled: Boolean) = enqueue {
        val file = File(directory, "consent")
        if (file.exists() && !file.delete()) file.writeText("off")
        if (enabled) {
            directory.mkdirs()
            file.writeText("timings")
        }
    }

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
            error = true
            return
        }
        enqueue {
            try { insert(database(), kind, row()) } finally { pending.decrementAndGet() }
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
            Page(kind, count, through, before, rows, more, version)
        } catch (_: Exception) { error = true; null }
    }

    suspend fun export(page: Page, destination: () -> OutputStream?) = withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            requireNotNull(destination()).bufferedWriter().use { writer ->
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
            true
        } catch (_: Exception) { false }
    }
}
