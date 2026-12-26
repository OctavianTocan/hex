package ly.anoma.hex.own

import android.app.ActivityManager
import android.content.Context
import androidx.core.content.edit
import ly.anoma.hex.speech.ModelStore
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** A language model on this phone, run by llama.cpp (cpp/words.cpp). Each has a thread of its own and is only touched there;
 * [stop] may come from anywhere. It is loaded when it is first asked for, and what it is told is kept nowhere. */
internal class Language private constructor(private val name: String, val bytes: Long, hash: String, path: String,
                                            private val threads: Int, private val room: Int, private val idle: Long) {
    val store = ModelStore(name, bytes, hash, "https://huggingface.co/$path", "gguf", wifiFirst = true)
    private val thread = Executors.newSingleThreadScheduledExecutor { Thread(it, "Hex $name").apply { isDaemon = true } }
    private var handle = 0L
    private var used = 0L
    /** The same as [handle], for [stop], which must not reach one that is being freed. */
    private val lock = Any()

    fun run(work: () -> Unit) { thread.execute { Crashes.guard(name, Unit) { work() } } }

    /** Whether it is on this phone and this phone can run it. */
    fun here(context: Context) = able && store.installed(context) != null && !broken(context)

    /** Loads it if need be. Only on its own thread, as everything below but [stop]. */
    fun ready(context: Context): Boolean {
        used = System.nanoTime()
        if (handle != 0L) return true
        if (!here(context) || !fits(context)) return false
        val file = store.verified(context) ?: return false
        // The process ends if the phone can't do it after all. After two such ends it is left alone.
        val kept = kept(context)
        kept.edit(commit = true) { putInt(name, kept.getInt(name, 0) + 1) }
        val made = try { Native.load(file.absolutePath.toByteArray(), threads, room, memory(context).totalMem > ROOMY) } catch (_: LinkageError) { 0L }
        if (made == 0L) { kept.edit { remove(name) }; return false }
        synchronized(lock) { handle = made }
        rest()
        return true
    }

    /** It has done something once: it can run here. */
    private fun worked(context: Context) { if (kept(context).contains(name)) kept(context).edit { remove(name) } }

    fun starts(words: List<String>): IntArray? = Native.starts(handle, words.joinToString("\n").toByteArray())
    fun next(context: Context, said: String): FloatArray? = Native.next(handle, said.toByteArray())?.also { worked(context) }
    /** Reads a task: above 0 when it did, below when it is too long. */
    fun ask(context: Context, head: String, body: String, tail: String, longer: Float) =
        Native.ask(handle, head.toByteArray(), body.toByteArray(), tail.toByteArray(), longer).also { worked(context) }
    fun more(context: Context): ByteArray? = Native.more(handle)?.also { worked(context) }

    /** Ends what it is doing now, until [on] is false again. */
    fun stop(on: Boolean) = synchronized(lock) { if (handle != 0L) Native.stop(handle, on) }

    /** Gives its memory back. */
    fun free() = thread.execute { let() }
    private fun let() {
        val old = handle
        if (old == 0L) return
        synchronized(lock) { handle = 0L }
        Native.free(old)
    }

    /** Gives its memory back once nobody asked for a while. */
    private fun rest() {
        thread.schedule({
            if (handle == 0L) return@schedule
            if (System.nanoTime() - used > idle * 1_000_000_000) let() else rest()
        }, idle, TimeUnit.SECONDS)
    }

    private fun fits(context: Context) = memory(context).let { !it.lowMemory && it.availMem > bytes + bytes / 4 + SPARE }
    /** Whether this phone could ever hold it. */
    fun roomy(context: Context) = bytes + SPARE < memory(context).totalMem / 3
    fun broken(context: Context) = kept(context).getInt(name, 0) >= 2
    fun forgive(context: Context) = kept(context).edit { remove(name) }
    fun delete(context: Context) { forgive(context); free(); store.delete(context) }

    companion object {
        private const val SPARE = 200_000_000L
        /** With this much memory a model may take twice its size to be quicker. */
        private const val ROOMY = 7_000_000_000L
        private fun kept(context: Context) = context.getSharedPreferences("own-language", Context.MODE_PRIVATE)
        private fun memory(context: Context) = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
        /** The processor has the instructions the library is built with. */
        val able: Boolean by lazy {
            runCatching { File("/proc/cpuinfo").readLines().filter { it.startsWith("Features") } }.getOrDefault(emptyList())
                .let { cores -> cores.isNotEmpty() && cores.all { " asimddp" in it && " asimdhp" in it } }
        }

        /** What comes next while typing. */
        val words = Language("lfm2.5-230m", 149081056L, "e75f83268de11b2a1bcfab5f3b5c5c0c97569ddbbc0990aad88437e45b8ba292",
            "LiquidAI/LFM2.5-230M-GGUF/resolve/03502067c64ce32ac4fe87b0cec0310a1a13d3e9/LFM2.5-230M-QAD-Q4_0.gguf",
            threads = 2, room = 384, idle = 300)
        /** Rewriting. */
        val writer = Language("lfm3-1.7b", 1049615680L, "43a7d09a0e9cba91b63eb7052488b9564569bddfd65754d2e426465e572a7452",
            "LiquidAI/LFM3-1.7B-GGUF/resolve/cd0c74c575b5c416f3011b5b4c298077f26ca8c2/LFM3-1.7B-QAD-Q4_0.gguf",
            threads = 4, room = 4096, idle = 90)

        /** The phone is short of memory. */
        fun freeAll() { words.free(); writer.free() }
    }

    private object Native {
        init { System.loadLibrary("hexwords") }
        external fun load(file: ByteArray, threads: Int, room: Int, quick: Boolean): Long
        external fun free(handle: Long)
        external fun stop(handle: Long, on: Boolean)
        external fun starts(handle: Long, words: ByteArray): IntArray?
        external fun next(handle: Long, said: ByteArray): FloatArray?
        external fun ask(handle: Long, head: ByteArray, body: ByteArray, tail: ByteArray, longer: Float): Int
        external fun more(handle: Long): ByteArray?
    }
}
