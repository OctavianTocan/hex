package ly.anoma.hex.own

import android.app.ActivityManager
import android.content.Context

/** Runs the chosen model. SpeechModel calls it under its own lock and frees Hex's models first, so one is in memory at a time. */
internal object OwnSpeech {
    /** What a model needs beside its file: the sound, the text and the keyboard itself. */
    private const val ROOM = 250_000_000L
    private var session = 0L
    private var held: String? = null
    /** Whose [session] is. */
    private var engine = Engine.Transcribe
    /** The engines whose library is loaded, so that stopping a dictation loads none. */
    private val used = java.util.concurrent.ConcurrentHashMap.newKeySet<Engine>()

    /** For Diagnostics: the model, and which engine has it. */
    fun name(context: Context, model: Model) = model.name + when {
        !holds(model) -> ""
        model.engine == Engine.Freya -> " · Freya engine (Blood STT does not support Miskal)"
        engine == Engine.Blood -> " · Blood STT"
        else -> Ears.older(context, model.id)
    }
    /** The caller holds SpeechModel's lock. */
    val isLoaded get() = session != 0L
    fun holds(model: Model) = session != 0L && held == model.id

    fun needs(model: Model) = ROOM + when (model.engine) {
        Engine.Blood -> Ears.TINY_MEMORY
        Engine.Freya -> Freya.MEMORY
        // A tenth more than its file: the largest are laid out anew for the processor.
        else -> model.bytes * 11 / 10
    }
    private fun memory(context: Context) = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
    /** The memory apps can have now, and what this phone has in all. */
    fun free(context: Context) = memory(context).availMem
    fun whole(context: Context) = memory(context).totalMem

    /** Whether the phone has the memory to load it now. */
    private fun admits(info: ActivityManager.MemoryInfo, model: Model) =
        !info.lowMemory && info.availMem > needs(model)

    fun fits(context: Context, model: Model) = admits(memory(context), model)
    fun roomFor(context: Context, bytes: Long) = memory(context).let { !it.lowMemory && it.availMem > bytes }

    fun requireRoom(context: Context, model: Model) {
        val info = memory(context)
        val required = needs(model)
        if (admits(info, model)) return
        val reason = if (info.lowMemory) ly.anoma.hex.R.string.voice_system_pressure
            else ly.anoma.hex.R.string.model_voice_memory
        throw SpeechUnavailable(context.getString(reason, model.name, info.availMem / 1_048_576, required / 1_048_576 + 1),pressure=true,canRetryMemory=info.totalMem>required)
    }

    fun open(context: Context, model: Model, threads: Int): Boolean {
        if(model.requiresBlood&&!Ears.runs(context,model.id))throw SpeechUnavailable(context.getString(ly.anoma.hex.R.string.granite_q4_ears_required))
        if(!NativeFeatures.has(context,if(model.requiresBlood)NativeFeature.Speech else when(model.engine){Engine.Freya->NativeFeature.Freya;Engine.Blood->NativeFeature.Speech;Engine.Transcribe->NativeFeature.Recognition}))return false
        if (holds(model)) return true
        free()
        val file = model.store.verified(context) ?: return false
        fun pressure(opened:Boolean):Boolean {
            if(!opened)requireRoom(context,model)
            return opened
        }
        fun blood() = pressure(keep(model, opened(context, model) { Ears.open(context, file, threads) }, Engine.Blood))
        if (model.engine == Engine.Freya) return pressure(keep(model, opened(context, model) { Freya.open(context, file) }))
        if (model.engine == Engine.Blood) return blood()
        if(model.requiresBlood)return blood()
        if (Ears.runs(context, model.id)) {
            if (blood()) return true
            // A generic failure observed while under pressure is retryable above,
            // not a persistent model/engine refusal. Other failure handling is unchanged.
            Ears.refuse(context, model.id)
        }
        val result = try { Native.load(file.absolutePath, threads) } catch (_: UnsatisfiedLinkError) { 0L }
        catch (_: OutOfMemoryError) { -2L }
        val reason = when (result) {
            -1L -> ly.anoma.hex.R.string.voice_architecture
            -2L -> ly.anoma.hex.R.string.voice_allocation
            -3L -> ly.anoma.hex.R.string.voice_invalid_file
            else -> null
        }
        if (reason != null) throw SpeechUnavailable(context.getString(reason, model.name),allocation=result==-2L)
        return pressure(keep(model, result))
    }

    private fun opened(context: Context, model: Model, open: () -> Long) = try { open() } catch (_: UnsatisfiedLinkError) { 0L } catch (_: OutOfMemoryError) {
        throw SpeechUnavailable(context.getString(ly.anoma.hex.R.string.voice_allocation, model.name),allocation=true)
    }

    private fun keep(model: Model, opened: Long, by: Engine = model.engine): Boolean {
        if (opened == 0L) return false
        session = opened; held = model.id; engine = by; used += by
        return true
    }

    /** After a decode that failed: whether [model] can be tried once more, on transcribe.cpp. */
    fun otherwise(context: Context, model: Model): Boolean {
        if (engine != Engine.Blood || model.engine == Engine.Blood || model.requiresBlood || !holds(model)) return false
        Ears.refuse(context, model.id)
        free()
        return true
    }

    fun decode(context: Context, pcm: ShortArray, count: Int, language: String?, among: List<String>, words: List<String>, job: Long): Ears.Hearing? =
        when (engine) {
            Engine.Freya -> Freya.decode(session, pcm, count, words, job)?.let { Ears.Hearing(it) }
            Engine.Blood -> Ears.decode(context, session, pcm, count, language, among, words, job)
            Engine.Transcribe -> Native.decode(session, pcm, count, language, among.toTypedArray(), words.toTypedArray(), job)?.decodeToString()?.trim()?.let { Ears.Hearing(it) }
        }

    fun abort(job: Long) = used.forEach {
        when (it) { Engine.Freya -> Freya.abort(job); Engine.Blood -> Ears.abort(job); Engine.Transcribe -> Native.abort(job) }
    }
    fun free() {
        if (session != 0L) when (engine) {
            Engine.Freya -> Freya.free(session); Engine.Blood -> Ears.free(session)
            Engine.Transcribe -> Native.free(session)
        }
        session = 0L; held = null
    }

    private object Native {
        init { System.loadLibrary("hexenglish") }
        external fun load(file: String, threads: Int): Long
        external fun free(session: Long)
        external fun abort(job: Long)
        external fun decode(session: Long, pcm: ShortArray, count: Int, language: String?, among: Array<String>, words: Array<String>, job: Long): ByteArray?
    }
}
