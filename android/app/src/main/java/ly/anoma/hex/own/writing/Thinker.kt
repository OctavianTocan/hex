package ly.anoma.hex.own

import android.app.Service
import ly.anoma.hex.typing.TypingModel
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Process
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Where the language models live: a process of its own that is there only while one is loaded. Its memory goes back to the
 * phone as a whole when it ends, and if a model takes it down the keyboard merely goes without. Only Hex can reach it. */
class Thinker : Service() {
    /** The loaded models. One is stopped from another thread than the one that uses it, which must not reach a freed one. */
    private val loaded = HashSet<Long>()

    // The single LFM predictor owns one language mapping. No editor text is stored in it.
    private var projection: Pair<String, WordProjection>? = null
    private fun pair(handle: Long, language: String, prompt: ByteArray): IntArray? {
        if (language !in Sentence.KNOWN) return null
        val map = projection?.takeIf { it.first == language }?.second ?: run {
            val model = LeanTyping.available(this, language) ?: return null
            WordProjection.build(model) { words ->
                Language.Native.starts(handle, words.joinToString("\n").toByteArray())
            }?.also { projection = language to it }
        } ?: return null
        return Language.Native.next(handle, prompt, true)?.let(map::pair)
    }

    private val line = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in LOAD..CLEAR || reply == null) return super.onTransact(code, data, reply, flags)
            if (code == LOAD) {
                val made = if(!NativeFeatures.has(this@Thinker,NativeFeature.Language))0L else try {
                    Language.Native.load(data.createByteArray()!!, data.readInt(), data.readInt(), data.readInt() == 1, data.readInt() == 1)
                } catch (_: LinkageError) { 0L }
                if (made > 0L) synchronized(loaded) { loaded.add(made) }
                reply.writeLong(made)
                return true
            }
            val handle = data.readLong()
            when (code) {
                STOP -> synchronized(loaded) { if (handle in loaded) Language.Native.stop(handle, data.readInt() == 1) }
                FREE -> {val removed=synchronized(loaded){loaded.remove(handle)};if(removed)Language.Native.free(handle);reply.writeInt(if(removed)1 else 0)}
                STARTS -> reply.writeIntArray(Language.Native.starts(handle, data.createByteArray()!!))
                NEXT -> reply.writeFloatArray(Language.Native.next(handle, data.createByteArray()!!, false))
                PAIR -> reply.writeIntArray(pair(handle, data.readString()!!, data.createByteArray()!!))
                CLEAR -> Language.Native.clear(handle)
                ASK -> reply.writeInt(Language.Native.ask(handle, data.createByteArray()!!, data.createByteArray()!!, data.createByteArray()!!, data.readFloat()))
                MORE -> {
                    val piece = Language.Native.more(handle)
                    reply.writeInt(if (piece == null) 0 else 1)
                    if (piece != null) reply.writeByteArray(piece)
                }
            }
            return true
        }
    }

    override fun onBind(intent: Intent): IBinder { ending.removeCallbacks(end); return line }
    /** Nobody has a model any more, so the process has nothing left to be there for, unless it is asked for again just then. */
    override fun onDestroy() { super.onDestroy(); ending.postDelayed(end, 500) }

    internal companion object {
        private val ending = Handler(Looper.getMainLooper())
        private val end = Runnable { Process.killProcess(Process.myPid()) }
        const val LOAD = IBinder.FIRST_CALL_TRANSACTION
        const val FREE = LOAD + 1
        const val STARTS = LOAD + 2
        const val NEXT = LOAD + 3
        const val ASK = LOAD + 4
        const val MORE = LOAD + 5
        const val STOP = LOAD + 6
        const val PAIR = LOAD + 7
        const val CLEAR = LOAD + 8
    }
}

/** The way to [Thinker] from the keyboard and the app. Never from the main thread but for [call]. */
internal object Thinking {
    private class Line : ServiceConnection {
        @Volatile var far: IBinder? = null
        val told = CountDownLatch(1)
        override fun onServiceConnected(name: ComponentName, service: IBinder) { far = service; told.countDown() }
        override fun onServiceDisconnected(name: ComponentName) { far = null }
        override fun onBindingDied(name: ComponentName) { far = null; told.countDown() }
        override fun onNullBinding(name: ComponentName) { told.countDown() }
    }
    private val users = HashSet<String>()
    private var line: Line? = null

    /** The process for the model named [who], started if need be, or null when Android doesn't give one. */
    @Synchronized fun open(context: Context, who: String): IBinder? {
        val app = context.applicationContext
        line?.far?.takeIf { it.isBinderAlive }?.let { users.add(who); return it }
        end(app)
        val new = Line()
        line = new
        // Told on whichever thread hears it first: the main one may be busy.
        val asked = runCatching { app.bindService(Intent(app, Thinker::class.java), Context.BIND_AUTO_CREATE, { it.run() }, new) }.getOrDefault(false)
        if (asked) runCatching { new.told.await(PATIENCE, TimeUnit.SECONDS) }
        val far = new.far
        if (far == null) end(app) else users.add(who)
        return far
    }

    /** The model named [who] is gone. After the last one the process ends. */
    @Synchronized fun close(context: Context, who: String) {
        users.remove(who)
        if (users.isEmpty()) end(context.applicationContext)
    }

    private fun end(app: Context) {
        val old = line ?: return
        line = null
        runCatching { app.unbindService(old) }
    }

    /** One question and its answer, or null when the process is no longer there. */
    fun <T> call(far: IBinder, code: Int, put: Parcel.() -> Unit, get: Parcel.() -> T?): T? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.put()
            if (far.transact(code, data, reply, 0)) { reply.setDataPosition(0); reply.get() } else null
        } catch (why: Exception) {
            if (why !is android.os.DeadObjectException) Crashes.note("models", why)
            null
        } finally { data.recycle(); reply.recycle() }
    }

    private const val PATIENCE = 8L
}
