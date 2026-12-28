package ly.anoma.hex.own

import android.app.ActivityManager
import android.content.Context

/** Runs the chosen model. SpeechModel calls it under its own lock and frees Hex's models first, so one is in memory at a time. */
internal object OwnSpeech {
    /** What a model needs beside its file: the sound, the text and the keyboard itself. */
    private const val ROOM = 250_000_000L
    private var session = 0L
    private var held: String? = null
    @Volatile private var used = false

    fun holds(model: Model) = session != 0L && held == model.id

    fun needs(model: Model) = model.bytes + ROOM
    private fun memory(context: Context) = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
    /** The memory apps can have now, and what this phone has in all. */
    fun free(context: Context) = memory(context).availMem
    fun whole(context: Context) = memory(context).totalMem

    /** Whether the phone has the memory to load it now. */
    fun fits(context: Context, model: Model) = memory(context).let { !it.lowMemory && it.availMem > needs(model) }

    fun open(context: Context, model: Model, threads: Int): Boolean {
        if (holds(model)) return true
        free()
        val file = model.store.verified(context) ?: return false
        session = try { Native.load(file.absolutePath, threads) } catch (_: UnsatisfiedLinkError) { 0L }
        used = session != 0L || used
        held = model.id.takeIf { session != 0L }
        return session != 0L
    }

    fun decode(pcm: ShortArray, count: Int, language: String?, words: List<String>, job: Long): String? =
        Native.decode(session, pcm, count, language, words.takeIf { it.isNotEmpty() }?.toTypedArray(), job)?.decodeToString()?.trim()

    fun abort(job: Long) { if (used) Native.abort(job) }
    fun free() { if (session != 0L) Native.free(session); session = 0L; held = null }

    private object Native {
        init { System.loadLibrary("hexenglish") }
        external fun load(file: String, threads: Int): Long
        external fun free(session: Long)
        external fun abort(job: Long)
        external fun decode(session: Long, pcm: ShortArray, count: Int, language: String?, words: Array<String>?, job: Long): ByteArray?
    }
}
