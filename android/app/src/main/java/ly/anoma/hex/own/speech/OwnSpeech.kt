package ly.anoma.hex.own

import android.app.ActivityManager
import android.content.Context

/** Runs the chosen model. SpeechModel calls it under its own lock and frees Hex's models first, so one is in memory at a time. */
internal object OwnSpeech {
    /** What a model needs beside its file: the sound, the text and the keyboard itself. */
    private const val ROOM = 250_000_000L
    private var session = 0L
    private var held: String? = null
    /** Whether [session] is [TinyAsr]'s. */
    private var tiny = false
    @Volatile private var tinyUsed = false
    @Volatile private var used = false

    fun holds(model: Model) = session != 0L && held == model.id

    fun needs(model: Model) = (if (model.tiny) TinyAsr.MEMORY else model.bytes) + ROOM
    private fun memory(context: Context) = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
    /** The memory apps can have now, and what this phone has in all. */
    fun free(context: Context) = memory(context).availMem
    fun whole(context: Context) = memory(context).totalMem

    /** Whether the phone has the memory to load it now. */
    private fun admits(info: ActivityManager.MemoryInfo, model: Model) =
        !info.lowMemory && info.availMem > needs(model)

    fun fits(context: Context, model: Model) = admits(memory(context), model)

    fun requireRoom(context: Context, model: Model) {
        val info = memory(context)
        val required = needs(model)
        if (admits(info, model)) return
        val reason = if (info.lowMemory) ly.anoma.hex.R.string.voice_system_pressure
            else ly.anoma.hex.R.string.model_voice_memory
        throw SpeechUnavailable(context.getString(reason, model.name, info.availMem / 1_048_576, required / 1_048_576 + 1))
    }

    fun open(context: Context, model: Model, threads: Int): Boolean {
        if (holds(model)) return true
        free()
        val file = model.store.verified(context) ?: return false
        if (model.tiny) return openTiny(context, model, file)
        val result = try { Native.load(file.absolutePath, threads) } catch (_: UnsatisfiedLinkError) { 0L }
        val reason = when (result) {
            -1L -> ly.anoma.hex.R.string.voice_architecture
            -2L -> ly.anoma.hex.R.string.voice_allocation
            -3L -> ly.anoma.hex.R.string.voice_invalid_file
            else -> null
        }
        if (reason != null) throw SpeechUnavailable(context.getString(reason, model.name))
        session = result
        used = session != 0L || used
        held = model.id.takeIf { session != 0L }
        return session != 0L
    }

    private fun openTiny(context: Context, model: Model, file: java.io.File): Boolean {
        val opened = try { TinyAsr.open(context, file) } catch (_: UnsatisfiedLinkError) { 0L } catch (_: OutOfMemoryError) {
            throw SpeechUnavailable(context.getString(ly.anoma.hex.R.string.voice_allocation, model.name))
        }
        if (opened == 0L) return false
        session = opened; held = model.id; tiny = true; tinyUsed = true
        return true
    }

    fun decode(pcm: ShortArray, count: Int, language: String?, words: List<String>, job: Long): String? =
        if (tiny) TinyAsr.decode(session, pcm, count, language.orEmpty(), words, job)
        else Native.decode(session, pcm, count, language, words.takeIf { it.isNotEmpty() }?.toTypedArray(), job)?.decodeToString()?.trim()

    fun abort(job: Long) { if (used) Native.abort(job); if (tinyUsed) TinyAsr.abort(job) }
    fun free() {
        if (session != 0L) { if (tiny) TinyAsr.free(session) else Native.free(session) }
        session = 0L; held = null; tiny = false
    }

    private object Native {
        init { System.loadLibrary("hexenglish") }
        external fun load(file: String, threads: Int): Long
        external fun free(session: Long)
        external fun abort(job: Long)
        external fun decode(session: Long, pcm: ShortArray, count: Int, language: String?, words: Array<String>?, job: Long): ByteArray?
    }
}
