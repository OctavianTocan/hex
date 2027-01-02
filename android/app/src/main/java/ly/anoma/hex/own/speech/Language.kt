package ly.anoma.hex.own

import android.app.ActivityManager
import android.content.Context
import android.os.IBinder
import android.os.Parcel
import androidx.core.content.edit
import ly.anoma.hex.speech.ModelStore
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** A language model on this phone, run by llama.cpp (cpp/words.cpp) in a process of its own ([Thinker]), so that neither its
 * memory nor a mistake in it is the keyboard's. Each has a thread of its own and is only touched there; [stop] may come from
 * anywhere. It is loaded when it is first asked for, given back soon after, and what it is told is kept nowhere. */
internal class Language internal constructor(val name: String, val bytes: Long, hash: String, path: String,
                                            private val threads: Int, private val room: Int, private val idle: Long,
                                            /** With this much memory in the phone it may take twice its size to be quicker. */
                                            private val roomy: Long) {
    val store = ModelStore(name, bytes, hash, "https://huggingface.co/$path", "gguf", wifiFirst = true)
    private val work=ModelWork()
    private val thread = Executors.newSingleThreadScheduledExecutor { Thread(it, "h4x $name").apply { isDaemon = true } }
    /** Where it is loaded: the process it lives in and its number there. */
    private class Place(val far: IBinder, val handle: Long)
    @Volatile private var place: Place? = null
    private var used = 0L
    private var due: ScheduledFuture<*>? = null
    /** Nobody has asked for it since it was left. */
    @Volatile private var left = false
    @Volatile private var leftAt = 0L
    private var app: Context? = null
    /** It is loaded and answers at once. */
    val awake get() = place != null

    fun run(work: () -> Unit) {
        val lease=this.work.enter()
        try{thread.execute{try{Crashes.guard(name, Unit){work()}}finally{lease.close()}}}
        catch(error:java.util.concurrent.RejectedExecutionException){lease.close();throw error}
    }
    fun requestIdleReclaim(deadline:Long,wanted:()->Boolean)=if(!awake)null else work.request(thread,deadline,wanted=wanted){let()}

    /** Whether it is on this phone and this phone can run it. */
    fun here(context: Context) = able && NativeFeatures.has(context,NativeFeature.Language) && store.installed(context) != null && !broken(context)

    /** Loads it if need be. Only on its own thread, as everything below but [stop]. */
    fun ready(context: Context,current:()->Boolean={true},consent:KeyboardStats.Session?=null): Boolean {
        used = System.nanoTime()
        left = false
        place?.let { if (it.far.isBinderAlive) return true else lost() }
        if (!current()||!here(context)) return false
        val kind=if(this===words)ModelMemory.Kind.Prediction else ModelMemory.Kind.Writer
        if(!ModelMemory.room(context,kind,requiredMemory,current=current,consent=consent))return false
        val file = store.verified(context) ?: return false
        if(!current())return false
        app = context.applicationContext
        var far = Thinking.open(context, name) ?: return false
        // The process ends if the phone can't do it after all. After two such ends it is left alone.
        val kept = kept(context)
        kept.edit(commit = true) { putInt(name, kept.getInt(name, 0) + 1) }
        fun load(quick:Boolean)=Thinking.call(far,Thinker.LOAD,{
            writeByteArray(file.absolutePath.toByteArray());writeInt(threads);writeInt(room)
            writeInt(if(quick)1 else 0);writeInt(if(this@Language===words)1 else 0)
        }){readLong()}
        // Extra fast buffers can nearly double the weights. Use them only with actual current headroom.
        val first=memory(context)
        val quick=first.totalMem>roomy&&!first.lowMemory&&first.availMem>requiredMemory+bytes
        var made=load(quick)
        if(made==-2L||made==0L&&!fits(context)){
            kept.edit { remove(name) };Thinking.close(context,name)
            // Fast layout can be the allocation culprit. A lean retry on the exact same
            // model with confirmed headroom is meaningful even if there is no other idle handle.
            if(!current()||!ModelMemory.room(context,kind,requiredMemory,force=!quick,current=current,consent=consent))return false
            far=Thinking.open(context,name)?:return false
            kept.edit(commit=true){putInt(name,kept.getInt(name,0)+1)}
            made=load(false)
        }
        // A dead binder is the original crash marker; never repeat that load automatically.
        if(made==null){Thinking.close(context,name);return false}
        if(made<=0L){kept.edit{remove(name)};Thinking.close(context,name);return false}
        place = Place(far, made)
        rest()
        return true
    }

    /** It has done something once: it can run here. */
    private fun worked(context: Context) { if (kept(context).contains(name)) kept(context).edit { remove(name) } }

    private fun <T> ask(code: Int, put: Parcel.() -> Unit = {}, get: Parcel.() -> T?): T? {
        val at = place ?: return null
        val answer = Thinking.call(at.far, code, { writeLong(at.handle); put() }, get)
        used = System.nanoTime()
        if (!at.far.isBinderAlive) lost()
        return answer
    }

    /** The first token of each of [words]. They go over in parts, as one message holds only so much. */
    fun starts(words: List<String>): IntArray? {
        val all = IntArray(words.size)
        var at = 0
        for (part in words.chunked(PART)) {
            val some = ask(Thinker.STARTS, { writeByteArray(part.joinToString("\n").toByteArray()) }) { createIntArray() } ?: return null
            if (some.size != part.size) return null
            some.copyInto(all, at); at += some.size
        }
        return all
    }
    fun next(context: Context, said: String): FloatArray? =
        ask(Thinker.NEXT, { writeByteArray(said.toByteArray()) }) { createFloatArray() }?.also { worked(context) }
    fun pair(context: Context, prompt: String, language: String): IntArray? =
        ask(Thinker.PAIR, { writeString(language); writeByteArray(prompt.toByteArray()) }) { createIntArray() }
            ?.takeIf { it.size == 3 }?.also { worked(context) }

    fun discardContext() = run { ask(Thinker.CLEAR) { true } }

    /** Reads a task: above 0 when it did, below when it is too long. */
    fun ask(context: Context, head: String, body: String, tail: String, longer: Float): Int = ask(Thinker.ASK, {
        writeByteArray(head.toByteArray()); writeByteArray(body.toByteArray()); writeByteArray(tail.toByteArray()); writeFloat(longer)
    }) { readInt() }?.also { worked(context) } ?: 0
    /** The next piece of what it writes, null at the end, or a lone 0 when it broke off. */
    fun more(context: Context): ByteArray? {
        val piece = ask(Thinker.MORE) { if (readInt() == 0) END else createByteArray() } ?: return byteArrayOf(0)
        worked(context)
        return if (piece === END) null else piece
    }

    /** Ends what it is doing now, until [on] is false again. */
    fun stop(on: Boolean) {
        val at = place ?: return
        Thinking.call(at.far, Thinker.STOP, { writeLong(at.handle); writeInt(if (on) 1 else 0) }) { }
    }

    /** Gives its memory back. */
    fun free() = thread.execute { let() }
    private fun let():Boolean {
        val old = place ?: return false
        place = null
        val freed=Thinking.call(old.far, Thinker.FREE, { writeLong(old.handle) }) { readInt()==1 }==true
        app?.let {
            // Given back by a process that is still there: whatever it was starting didn't end it.
            if (old.far.isBinderAlive) worked(it)
            Thinking.close(it, name)
        }
        return freed
    }
    /** Its process is gone, and everything it had with it. */
    private fun lost() { place = null; app?.let { Thinking.close(it, name) } }

    /** Nobody needs it for now: it goes in a moment, unless it is asked again. */
    fun leave() {
        left = true
        val at = System.nanoTime(); leftAt = at
        thread.schedule({ if (left && leftAt == at) let() }, SOON, TimeUnit.SECONDS)
    }

    /** Gives its memory back once nobody asked for a while. */
    private fun rest(wait: Long = idle * 1_000_000_000) {
        due?.cancel(false)
        due = thread.schedule({
            if (place == null) return@schedule
            val more = idle * 1_000_000_000 - (System.nanoTime() - used)
            if (more <= 0) let() else rest(more)
        }, wait, TimeUnit.NANOSECONDS)
    }

    val requiredMemory get() = bytes + bytes / 4 + SPARE
    private fun fits(context: Context) = memory(context).let { !it.lowMemory && it.availMem > requiredMemory }
    /** Whether this phone could ever hold it. */
    fun canLoad(context: Context) = awake || fits(context)
    fun roomy(context: Context) = bytes + SPARE < memory(context).totalMem / 3
    fun broken(context: Context) = kept(context).getInt(name, 0) >= 2
    fun forgive(context: Context) = kept(context).edit { remove(name) }
    fun delete(context: Context) { forgive(context); free(); store.delete(context) }

    companion object {
        private const val SPARE = 200_000_000L
        /** How long one stays after it was left, in seconds. */
        private const val SOON = 10L
        private const val PART = 20_000
        private val END = ByteArray(0)
        private fun kept(context: Context) = context.getSharedPreferences("own-language", Context.MODE_PRIVATE)
        private fun memory(context: Context) = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
        /** What apps can have now, and whether Android itself calls the phone short of it. */
        fun available(context: Context) = memory(context).availMem
        fun pressed(context: Context) = memory(context).lowMemory
        /** This processor can use the accelerated writing library and the fast speech kernel. */
        val able: Boolean by lazy {
            runCatching { ArmFeatures.fast(File("/proc/cpuinfo").readLines()) }.getOrDefault(false)
        }

        /** What comes next while typing. */
        val words = Language("lfm2.5-230m", 149081056L, "e75f83268de11b2a1bcfab5f3b5c5c0c97569ddbbc0990aad88437e45b8ba292",
            "LiquidAI/LFM2.5-230M-GGUF/resolve/03502067c64ce32ac4fe87b0cec0310a1a13d3e9/LFM2.5-230M-QAD-Q4_0.gguf",
            threads = 2, room = 640, idle = 60, roomy = 7_000_000_000L)
        fun refresh(context: Context) {
            words.store.refresh(context)
            Writer.entries.forEach { it.model.store.refresh(context) }
        }
        fun requestIdleReclaims(deadline:Long,wanted:()->Boolean)=buildList {
            words.requestIdleReclaim(deadline,wanted)?.let(::add)
            Writer.entries.map{it.model}.distinct().forEach{it.requestIdleReclaim(deadline,wanted)?.let(::add)}
        }
        fun freeOthers(keep: Language?) { Writer.entries.forEach { if (it.model !== keep && it.model.awake) it.model.free() } }
        /** The phone is short of memory. */
        fun freeAll() { words.free(); freeOthers(null) }
        /** The keyboard went away. */
        fun leaveWriters() { Writer.entries.forEach { if (it.model.awake) it.model.leave() } }
        fun leaveAll() { words.leave(); leaveWriters() }
    }

    /** Only ever used in [Thinker]'s process. */
    internal object Native {
        init { System.loadLibrary("hexwords") }
        external fun load(file: ByteArray, threads: Int, room: Int, quick: Boolean, branching: Boolean): Long
        external fun clear(handle: Long)
        external fun free(handle: Long)
        external fun stop(handle: Long, on: Boolean)
        external fun starts(handle: Long, words: ByteArray): IntArray?
        external fun next(handle: Long, said: ByteArray, draft: Boolean): FloatArray?
        external fun ask(handle: Long, head: ByteArray, body: ByteArray, tail: ByteArray, longer: Float): Int
        external fun more(handle: Long): ByteArray?
    }
}
