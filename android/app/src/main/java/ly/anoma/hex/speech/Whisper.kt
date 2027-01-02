package ly.anoma.hex.speech

import ly.anoma.hex.own.Ears
import ly.anoma.hex.own.Models
import ly.anoma.hex.own.OwnSpeech
import ly.anoma.hex.own.ModelMemory
import ly.anoma.hex.own.ModelWork
import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.own.AnnotateLink
import android.app.ActivityManager
import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.typing.TypingModel
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** A dictation's text (null when it failed), the note that goes with it, if any, and the language Labs › Automatic listens
 * for the language chose for it among several ([spoken]; null when it chose none). */
internal class Heard(val text: String?, val note: String? = null, val spoken: DictationLanguage? = null)

internal interface Recognizer {
    /** Loads the model [options] dictate with ahead of a dictation, while it records (on the transcription thread).
     * Returns whether it read a model, false when the one it needs was already loaded. */
    fun prepare(options: SpeechOptions): Boolean = false
    /** [job] names this decode, so [abort] can stop it. */
    fun decode(pcm: ShortArray, count: Int, options: SpeechOptions, job: Long = nextDecodeJob()): Heard
    /** Stops [job]'s decode, from any thread, if it is running: the person discarded it. */
    fun abort(job: Long) {}
    /** [job]'s decode times for Labs › Diagnostics, once it has run; null for another or none. */
    fun spent(job: Long): SpeechModel.Spent? = null
    /** A dictation's durations once it went in, with the options it started with (Labs › Pick the English model for this
     * phone). */
    fun timed(times: DictationTimes, options: SpeechOptions) {}
}

/** Shown when a shortage of memory sent an English dictation to today's model; at most once a day. */
internal const val LOW_MEMORY_NOTE = "Low on memory: used standard dictation."

internal class LocalSpeech(private val app: Context) : Recognizer {
    override fun prepare(options: SpeechOptions):Boolean=prepare(options){true}
    fun prepare(options:SpeechOptions,current:()->Boolean):Boolean {
        if(!current())return false
        ly.anoma.hex.own.NativeFeatures.speechProblem(app,options)?.let{throw ly.anoma.hex.own.SpeechUnavailable(it)}
        return if (options.modelId.isEmpty()) SpeechModel.prepare(app,engineFor(options),options.measurement?.memoryConsent(),current) else SpeechModel.prepareOwn(app,options,current=current)
    }
    fun memoryFailure(error:ly.anoma.hex.own.SpeechUnavailable,options:SpeechOptions):PinnedMemoryRetry.Failure? {
        if(!error.canRetryMemory||options.modelId.isEmpty())return null
        val model=Models.pinned(app,options)?:return null
        val observed=ModelMemory.snapshot(app)
        if(observed.total<=OwnSpeech.needs(model))return null
        return PinnedMemoryRetry.Failure(options.modelId,error,observed.available)
    }
    fun prepareAfterPressure(options:SpeechOptions,failure:PinnedMemoryRetry.Failure,current:()->Boolean):Boolean {
        check(options.modelId.isNotEmpty()&&options.modelId==failure.model)
        ly.anoma.hex.own.NativeFeatures.speechProblem(app,options)?.let{throw ly.anoma.hex.own.SpeechUnavailable(it)}
        return SpeechModel.prepareOwn(app,options,retry=failure,current=current)
    }
    /** A backup explicit pin gets one actual preparation attempt. Hold the model worker's lock
     * across the final backup's parts so another take can't retire its exact handle between them. */
    fun prepareBackup(options:SpeechOptions,current:()->Boolean):Boolean{
        if(!current())return false
        ly.anoma.hex.own.NativeFeatures.speechProblem(app,options)?.let{throw ly.anoma.hex.own.SpeechUnavailable(it)}
        if(options.modelId.isEmpty())return SpeechModel.prepare(app,engineFor(options),options.measurement?.memoryConsent(),current)
        return SpeechModel.prepareOwn(app,options,allowAllocationRetry=false,current=current)
    }
    fun <T> exclusiveBackup(options:SpeechOptions,current:()->Boolean,decode:()->T):T?=SpeechModel.exclusive{
        if(!current())null else {prepareBackup(options,current);if(current())decode()else null}
    }
    override fun decode(pcm: ShortArray, count: Int, options: SpeechOptions, job: Long): Heard =
        decode(pcm,count,options,job,false)
    fun decodeHeld(pcm:ShortArray,count:Int,options:SpeechOptions,job:Long)=decode(pcm,count,options,job,true)
    private fun decode(pcm:ShortArray,count:Int,options:SpeechOptions,job:Long,mustHoldPin:Boolean):Heard {
        ly.anoma.hex.own.NativeFeatures.speechProblem(app,options)?.let{throw ly.anoma.hex.own.SpeechUnavailable(it)}
        val decoded = SpeechModel.decode(app, pcm, count, options, job,mustHoldPin)
        return Heard(decoded.text, if (decoded.lowMemory && lowMemoryNoteDue()) LOW_MEMORY_NOTE else null,
            decoded.choice?.takeIf { it.candidates.size > 1 }?.language
                // The other models write several languages but don't say which they heard: the words do.
                ?: decoded.text?.takeIf { options.candidates.size > 1 && it.isNotBlank() && !options.translate }
                    ?.let { runCatching { ly.anoma.hex.own.TwoLanguages.heard(app, it, options.candidates) }.getOrNull() })
    }
    override fun abort(job: Long) = SpeechModel.abort(job)
    override fun spent(job: Long) = SpeechModel.spent(job)
    override fun timed(times: DictationTimes, options: SpeechOptions) {
        if (options.modelId.isEmpty()) ModelChoiceStore(app).dictated(times,options)
    }

    private fun lowMemoryNoteDue(): Boolean {
        val prefs = app.getSharedPreferences("speech", Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay()
        if (prefs.getLong("lowMemoryNoteDay", -1) == today) return false
        prefs.edit().putLong("lowMemoryNoteDay", today).apply()
        return true
    }
}

/** The one speech model in Hex's process, shared by the keyboard and Home. It loads when a dictation
 * starts (the downloaded model, else the bundled one, or Labs › Faster English dictation's for English),
 * stays loaded between dictations and is freed after [KEEP_MS] without one, or when Android asks for
 * memory. Nothing runs while it waits. Loading one model frees the other. */
internal object SpeechModel {
    private const val KEEP_MS = 120_000L
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "Hex speech model").apply { isDaemon = true } }
    private val captures=ModelWork()
    val captureInUse get()=captures.hasUsers()
    private val retirement=SpeechRetirement()
    fun protectCapture():AutoCloseable {
        val lease=captures.enter()
        val ended=java.util.concurrent.atomic.AtomicBoolean(false)
        return AutoCloseable{if(ended.compareAndSet(false,true)){
            lease.close()
            if(retirement.deferred&&!captures.hasUsers())timer.execute(::drainDeferred)
        }}
    }
    fun requestIdleReclaim(deadline:Long,wanted:()->Boolean)=if(AnnotateLink.memoryCaptureActive)null else captures.request(timer,deadline,wanted=wanted){
        synchronized(this){
            // A different worker could have held this monitor until the deadline.
            // Never execute stale reclaim work, nor free a capture that just acquired its lease.
            if(System.nanoTime()>=deadline||!wanted()||AnnotateLink.memoryCaptureActive||captures.hasUsers())false
            else if(handle==0L&&english==0L&&blood==0L&&!OwnSpeech.isLoaded)false
            else{release();true}
        }
    }
    private var pending: ScheduledFuture<*>? = null
    private var idleEpoch=0L
    private var handle = 0L
    /** The loaded model: the downloaded file's path, "" for the bundled one, null for none. */
    private var loaded: String? = null
    /** Verified download that failed in this warm session. Keep its file; retry after release. */
    private var bundledFor: String? = null
    /** Faster English dictation's session, while it is the model loaded. */
    private var english = 0L
    /** One of Hex's own files on Blood STT ([Ears]), with its name; the two handles are then 0. */
    private var blood = 0L
    private var bloodFor = ""
    /** Whether that engine has been loaded: until then nothing touches it. */
    @Volatile private var bloodUsed = false
    @Volatile private var whisperUsed = false
    /** Whether libhexenglish.so has been loaded in this process: until then nothing touches [Parakeet]. */
    @Volatile private var englishUsed = false
    /** Android's available memory below which an English dictation keeps today's model, when that is the one loaded,
     * rather than load another: loading is what gets the keyboard's process killed. */
    private const val SHORT_OF_MEMORY = 300_000_000L
    /** Hex's own files, as [Ears] knows them: the two it downloads and the one that comes with it. */
    private const val SMALL = "hex-small"
    private const val TINY = "hex-tiny"
    private const val ENGLISH = "hex-english"

    /** Debug builds only: core ratings that stand in for the kernel's, so an emulator (which rates none) can take the
     * pinned branch once. MainActivity sets it from `--es cpu_capacity 300,300,1024,1024` before anything reads them. */
    @Volatile var capacityOverride: List<Int?>? = null

    /** The kernel's cpu_capacity for each core, or null for one it doesn't rate (an emulator's). */
    private val capacities: List<Int?> by lazy {
        capacityOverride?.takeIf { BuildConfig.DEBUG } ?: (0 until Runtime.getRuntime().availableProcessors()).map {
            runCatching { File("/sys/devices/system/cpu/cpu$it/cpu_capacity").readText().trim().toInt() }.getOrNull()
        }
    }

    /** One thread per fast core, at most four: the work is split evenly, so a slow core holds up the
     * rest. A core is fast with at least half the strongest core's capacity as the kernel rates it
     * (cpu_capacity: 2 of 8 on a Snapdragon 695, all 8 on an 8 Elite); unrated cores all count. */
    internal val threads: Int by lazy {
        val rated = capacities.filterNotNull()
        val fast = if (rated.size == capacities.size && rated.max() > 0) rated.count { it * 2 >= rated.max() } else capacities.size
        fast.coerceIn(1, 4)
    }

    /** The cores [threads] counts, for the pool the model keeps ([open]): 0 when Hex can't tell them apart. */
    internal val poolMask: Long by lazy { fastCoreMask(capacities) }

    /** Where dictation's threads are kept, for Labs › Diagnostics: the loaded model's pool (-1 for none, 0 for any core,
     * else a bit per core), or, before a model loads, where its pool would be (the same check, the kernel asked). */
    @Synchronized fun dictationCores(): Long =
        if(!ly.anoma.hex.own.NativeFeatures.has(ly.anoma.hex.own.NativeFeature.Speech))-1L else (if (handle != 0L) Whisper.poolCores(handle) else -1L).takeIf { it >= 0 } ?: Whisper.usableCores(poolMask, threads)

    /** The debug ratings standing in for the kernel's, or null (always null outside debug builds). */
    val debugRatings: List<Int?>? get() = capacityOverride?.takeIf { BuildConfig.DEBUG }

    /** Dictation's pool, made on the calling thread (the transcription thread) when the model has none, as after the
     * speed test, which leaves none of its own behind. A no-op when it is already there. */
    private fun ensurePool() { if (handle != 0L) Whisper.threadPool(handle, threads, poolMask) }

    /** Models opened since the process started (today's or the faster one), so a caller can tell whether a load read one. */
    private var opened = 0L

    @Synchronized fun prepare(app: Context, engine: Engine,consent:KeyboardStats.Session?=null,current:()->Boolean={true}): Boolean {
        if(!ly.anoma.hex.own.NativeFeatures.has(app,ly.anoma.hex.own.NativeFeature.Speech))return false
        val before = opened
        if (engine == Engine.Standard || openEnglish(app,consent,current) != null) if(current()&&standardOnBlood(app)==null){load(app);ensurePool()}
        if(!current())return false
        if(handle==0L&&blood==0L&&english==0L&&!ly.anoma.hex.own.LeanSpeechAssets.tiny.bundled(app))
            throw ly.anoma.hex.own.SpeechUnavailable(app.getString(ly.anoma.hex.R.string.lean_speech_no_fallback))
        keep()
        return opened != before
    }

    /** A dictation decode's times for Labs › Diagnostics: its start and end (System.nanoTime), the process's processor
     * time over it (-1: unreadable), whisper.cpp's timings when today's model ran, copied before the speed test can
     * replace them, whether it loaded a model itself, the model that wrote the text, the threads it ran on and the language
     * Labs › Automatic listens for the language chose. Only [decode] writes it; the speed test's [measure] never does. */
    class Spent(val job: Long, val startedAt: Long, val endedAt: Long, val cpuMs: Long, val timings: LongArray?, val loaded: Boolean,
                val ran: RanOn = RanOn.Standard, val threads: Int = 0, val choice: LanguageChoice? = null,
                val modelUsed: String = "")
    @Volatile private var spent: Spent? = null
    fun spent(job: Long) = spent?.takeIf { it.job == job }
    private fun cpuMs() = runCatching { android.os.Process.getElapsedCpuTime() }.getOrDefault(-1L)
    /** When this decode's first model call began (System.nanoTime, 0: none yet) and the processor time then; a load
     * before it isn't counted, as before. [whisperRan]: today's model decoded, so whisper.cpp's timings are this one's. */
    private var decodeAt = 0L
    private var decodeCpu = -1L
    private var whisperRan = false
    private var bloodLanguage: String? = null
    /** The model of the last dictation and the engine that ran it. */
    @Volatile var modelUsed = ""
        private set
    private fun decodeStarts() { if (decodeAt == 0L) { decodeAt = System.nanoTime(); decodeCpu = cpuMs() } }

    /** The last decodes stopped by [abort], the keyboard's and the speech service's: their empty results say nothing about the model. */
    private val abandoned = ConcurrentLinkedDeque<Long>()

    @Synchronized fun decode(app: Context, pcm: ShortArray, count: Int, options: SpeechOptions, job: Long,mustHoldPin:Boolean=false): Decoded {
        val before = opened
        decodeAt = 0L; decodeCpu = -1L; whisperRan = false; bloodLanguage = null; modelUsed = ""
        // Only Automatic can retry through a different engine. A pin stays
        // fixed even if the user changes Settings while this take queues.
        val decoded = if (options.modelId.isNotEmpty()) decodeOwn(app,pcm,count,options,job,mustHoldPin)
            else transcribe(engineFor(options), pcm, count, { job in abandoned },
            english = { audio, n -> openEnglish(app,options.measurement?.memoryConsent()){job !in abandoned} ?: decodeEnglish(app, audio, n, options.recognitionHints, job) },
            standard = { audio, n -> decodeOnBlood(app, audio, n, options, job) ?: if (job in abandoned) null else
                decodeStandard(app, audio, n, options.languages.joinToString(",") { it.code }, options.translate,
                    whisperPrompt(options.recognitionHints), job) })
        val ended = System.nanoTime()
        val started = if (decodeAt != 0L) decodeAt else ended
        val processor = cpuMs().let { if (it < 0 || decodeCpu < 0) -1L else it - decodeCpu }
        val choice = languageChoice(options.candidates)
        spent = Spent(job, started, ended, processor, if (whisperRan) runCatching { Whisper.timings() }.getOrNull() else null,
            opened != before, decoded.ran, threads, choice, modelUsed)
        keep()
        return decoded.copy(choice = choice)
    }

    /** What Labs › Automatic listens for the language chose this decode, read from hexspeech.cpp: null with the lab off
     * (no [candidates]), or when today's model didn't run or chose nothing (it failed first); one candidate is no choice. */
    private fun languageChoice(candidates: List<DictationLanguage>): LanguageChoice? {
        if (candidates.size <= 1) return candidates.firstOrNull()?.let { LanguageChoice(candidates, 0, null) }
        if (!whisperRan) return bloodChoice(candidates, bloodLanguage)
        val made = if (whisperRan) runCatching { Whisper.language() }.getOrNull() else null
        val chosen = made?.takeIf { it.size >= 2 + candidates.size }?.get(0)?.toInt() ?: return null
        if (chosen !in candidates.indices) return null
        return LanguageChoice(candidates, chosen, candidates.indices.map { made[2 + it] / 1e6 }, made[1])
    }

    private fun requireModel(app: Context, options: SpeechOptions): ly.anoma.hex.own.Model =
        Models.pinned(app,options) ?: throw ly.anoma.hex.own.SpeechUnavailable(
            app.getString(ly.anoma.hex.R.string.voice_missing_choice))

    @Synchronized fun <T> exclusive(work:()->T):T=work()
    @Synchronized fun prepareOwn(app: Context, options: SpeechOptions,retry:PinnedMemoryRetry.Failure?=null,
                                 allowAllocationRetry:Boolean=true,current:()->Boolean={true}): Boolean {
        if(!current())return false
        val model = requireModel(app,options)
        check(retry==null||retry.model==model.id)
        val loads = !OwnSpeech.holds(model)
        if (loads) {
            val freedOwn=release()
            val required=OwnSpeech.needs(model)
            val consent=options.measurement?.memoryConsent()
            // A final attempt after an explicit allocator refusal needs real evidence, not
            // merely the same nominal headroom that previously failed.
            val force=retry?.needsImprovement(ModelMemory.snapshot(app),required)==true
            if(!ModelMemory.room(app,ModelMemory.Kind.Speech,required,force=force,current=current,consent=consent,settleOwn=freedOwn||force)){
                if(!current())return false
                if(force)throw checkNotNull(retry).error
                OwnSpeech.requireRoom(app,model)
            }
            if(!current())return false
            OwnSpeech.requireRoom(app,model)
            fun loadExact()=OwnSpeech.open(app,model,threads)
            val loaded=try{loadExact()}catch(error:ly.anoma.hex.own.SpeechUnavailable){
                if(retry!=null||!allowAllocationRetry||!error.canRetryMemory||!ModelMemory.room(app,ModelMemory.Kind.Speech,required,force=true,current=current,consent=consent,settleOwn=true))throw error
                if(!current())return false
                OwnSpeech.requireRoom(app,model)
                loadExact()
            }
            if(!loaded)throw ly.anoma.hex.own.SpeechUnavailable(app.getString(ly.anoma.hex.R.string.voice_load_error,model.name))
            opened++
        }
        keep()
        return loads
    }

    private fun decodeOwn(app: Context, pcm: ShortArray, count: Int, options: SpeechOptions, job: Long,mustHoldPin:Boolean): Decoded {
        val model = requireModel(app,options)
        if(mustHoldPin){
            if(!OwnSpeech.holds(model)&&job !in abandoned)throw ly.anoma.hex.own.SpeechUnavailable(
                app.getString(ly.anoma.hex.R.string.voice_load_error,model.name))
        }else prepareOwn(app,options){job !in abandoned}
        if (job in abandoned) return Decoded(null)
        decodeStarts()
        fun heard() = OwnSpeech.decode(app,pcm,count,model.language(options),model.among(options),options.recognitionHints,job)
        modelUsed = OwnSpeech.name(app,model)
        var text = heard()
        if(!mustHoldPin&&text==null&&job !in abandoned&&OwnSpeech.otherwise(app,model)){prepareOwn(app,options){job !in abandoned};if(job in abandoned)return Decoded(null);modelUsed=OwnSpeech.name(app,model);text=heard()}
        if (text == null && job !in abandoned) throw ly.anoma.hex.own.SpeechUnavailable(
            app.getString(ly.anoma.hex.R.string.voice_decode_error,model.name))
        bloodLanguage = text?.language
        return Decoded(text?.text)
    }

    private fun decodeEnglish(app: Context, pcm: ShortArray, count: Int, vocabulary: List<String>, job: Long): EnglishResult {
        decodeStarts()
        val onBlood = blood != 0L
        modelUsed = "Parakeet English" + if (onBlood) " · Blood STT" else Ears.older(app, ENGLISH)
        val written = if (onBlood) Ears.decode(app, blood, pcm, count, "en", emptyList(), vocabulary, job, times = true)?.also { bloodLanguage = it.language }?.text
            else Parakeet.decode(english, pcm, count, vocabulary.takeIf { it.isNotEmpty() }?.toTypedArray(), job)?.decodeToString()
        if (written == null && onBlood && job !in abandoned) {
            Ears.refuse(app, ENGLISH); unload()
            if (openEnglish(app,current={job !in abandoned}) == null) return decodeEnglish(app, pcm, count, vocabulary, job)
        }
        return written?.let { decoded ->
                // A formatting step never costs a dictation: if it fails, the model's text goes out as it came.
                try {
                    SentenceEnds.restore(decoded, pcm, count) { word -> lowercaseEnglish(app, word) }
                } catch (e: Exception) {
                    Log.w("HexSpeech", "sentence ends skipped: ${e.javaClass.simpleName}")
                    decoded.substringBefore('\n')
                }
            }?.let { text ->
                try {
                    SpokenNumbers.digits(text, vocabulary)
                } catch (e: Exception) {
                    Log.w("HexSpeech", "numbers as digits skipped: ${e.javaClass.simpleName}")
                    text
                }
            }?.trim()
            ?.let(EnglishResult::Text) ?: EnglishResult.Failed
    }

    /** English's typing model, shared with the keyboard when both run in the same process, for [SentenceEnds]. */
    private fun lowercaseEnglish(app: Context, word: String): Boolean {
        val model = ly.anoma.hex.own.LeanTyping.available(app,"en")?:return false
        return model.index(word) >= 0 && (model.capitals?.percent(word) ?: -1) < 0 && model.spellings?.of(word) == null
    }

    private fun decodeStandard(app: Context, pcm: ShortArray, count: Int, language: String, translate: Boolean, prompt: String?, job: Long): String? {
        val small = load(app)
        ensurePool()
        decodeStarts()
        // whisper.cpp's timings belong to this decode only once one ran; with no model they are an earlier one's.
        if (job in abandoned) return null
        if (handle != 0L) whisperRan = true
        modelUsed = standardName(app, small)
        var bytes = if (handle != 0L) Whisper.decode(handle, small, pcm, count, threads, language, translate, prompt, job) else null
        // A failed native decode is not a failed checksum. Retry this utterance with Tiny; keep the download.
        if (bytes == null && small && job !in abandoned) {
            val tried = loaded
            unload()
            if (bundled(app, tried)) { whisperRan = true; bytes = Whisper.decode(handle, false, pcm, count, threads, language, translate, prompt, job) }
            modelUsed = standardName(app, false)
        }
        return bytes?.decodeToString()?.trim()
    }

    /** The normal standard route, not a secretly measured legacy decoder. No weights are removed on open/decode failure. */
    fun bloodDiagnostics(app: Context): Boolean = Ears.runs(app, if (ModelStore.small.installed(app) == null) TINY else SMALL)

    /** Each setting gets a fresh session; wall/CPU time exclude loading and audio is the same fixed clip. Blood maintains
     * its own worker pool. We measure its real thread/affinity configurations, not the ggml-only per-graph mode. */
    @Synchronized fun measureBlood(app: Context, pcm: ShortArray, workers: Int, mask: Long, job: Long): Measured? {
        if(!ly.anoma.hex.own.NativeFeatures.has(app,ly.anoma.hex.own.NativeFeature.Speech))return null
        val hadModel = handle != 0L || english != 0L || blood != 0L || OwnSpeech.isLoaded
        unload(); freeEnglish()
        if (hadModel) purgeUnusedPages()
        val file = ModelStore.small.verified(app)
        if (!Ears.runs(app, if (file == null) TINY else SMALL)) return null
        if (!OwnSpeech.roomFor(app, (file?.length() ?: 32_000_000L) * 11 / 10 + 250_000_000L)) return null
        val loadingAt = System.nanoTime()
        val session = try { if (file == null) Ears.openBundled(app, workers, mask) else Ears.open(app, file, workers, mask) }
            catch (_: LinkageError) { return null } catch (_: OutOfMemoryError) { return null }
        if (session == 0L) return null
        bloodUsed = true
        val loadedMs = (System.nanoTime() - loadingAt) / 1_000_000
        try {
            val cpu = cpuMs()
            val started = System.nanoTime()
            val heard = Ears.decode(app, session, pcm, pcm.size, "en", emptyList(), emptyList(), job) ?: return null
            val wall = (System.nanoTime() - started) / 1_000_000
            val endCpu = cpuMs()
            return Measured(file != null, wall, if (cpu < 0 || endCpu < 0) -1 else endCpu - cpu, LongArray(0), heard.text,
                "Blood STT", workers.coerceIn(1, 4), loadedMs)
        } finally { Ears.free(session); purgeUnusedPages(); keep() }
    }

    /** Labs › Diagnostics' speed test: decodes [pcm] as English on [threads] threads, as a dictation does, the model
     * already loaded, and returns the text and whisper.cpp's timings, or null when it failed. [pool] threads are kept
     * ready with the model for this decode, on the cores [mask] names (0: any core), or none (0 threads: new ones for
     * every graph, ggml's default). Each run makes its own pool on the calling thread (the test's), so its workers take
     * that thread's name, which is how the core sampler finds them, and frees it afterwards: no worker the test made,
     * pinned or not, outlives the run, and dictation makes its own pool again on its own thread when it next starts. */
    @Synchronized fun measure(app: Context, pcm: ShortArray, threads: Int, pool: Int, mask: Long, job: Long): Measured? {
        if(!ly.anoma.hex.own.NativeFeatures.has(app,ly.anoma.hex.own.NativeFeature.Speech))return null
        val small = load(app)
        if (handle == 0L) return null
        try {
            Whisper.threadPool(handle, 0, 0)
            if (pool > 0 && !Whisper.threadPool(handle, pool, mask)) return null
            val cpu = android.os.Process.getElapsedCpuTime()
            val started = System.nanoTime()
            val bytes = Whisper.decode(handle, small, pcm, pcm.size, threads, "en", false, null, job)
            val wall = (System.nanoTime() - started) / 1_000_000
            val processor = android.os.Process.getElapsedCpuTime() - cpu
            val timings = Whisper.timings()
            keep()
            return if (bytes == null || timings == null) null
                else Measured(small, wall, processor, timings, bytes.decodeToString().trim(), "whisper.cpp")
        } finally {
            // This run's pool goes, whatever the decode did: its workers exit (they were pinned on a fast-cores run), and the
            // thread that measured had its own affinity put back by decode. Dictation's next start makes its pool again.
            Whisper.threadPool(handle, 0, 0)
        }
    }
    /** Labs › Diagnostics' speed test with Faster English dictation's model, as an English dictation with that switch on
     * runs it (its own thread count, SentenceEnds included); null when that model isn't downloaded or failed. Opening it
     * frees today's model, as a dictation would; the timing starts once it is open. */
    @Synchronized fun measureEnglish(app: Context, pcm: ShortArray, job: Long): Measured? {
        if(!ly.anoma.hex.own.NativeFeatures.has(app,ly.anoma.hex.own.NativeFeature.Recognition)||!ly.anoma.hex.own.NativeFeatures.has(app,ly.anoma.hex.own.NativeFeature.Speech))return null
        if (ModelStore.english.installed(app) == null || openEnglish(app) != null) return null
        val cpu = android.os.Process.getElapsedCpuTime()
        val started = System.nanoTime()
        val result = decodeEnglish(app, pcm, pcm.size, emptyList(), job)
        val wall = (System.nanoTime() - started) / 1_000_000
        val processor = android.os.Process.getElapsedCpuTime() - cpu
        keep()
        return (result as? EnglishResult.Text)?.let { Measured(true, wall, processor, LongArray(0), it.text, if (blood != 0L) "Blood STT" else "transcribe.cpp", threads) }
    }
    /** [wallMs] and [cpuMs] (the whole process's processor time) cover the decode alone. */
    class Measured(val downloaded: Boolean, val wallMs: Long, val cpuMs: Long, val timings: LongArray, val text: String, val engine: String = "", val workers: Int = 0, val loadMs: Long? = null)

    /** Ends [job]'s decode at whisper.cpp's next check (after an encoder pass or a token). Not under the lock,
     * which that decode holds. */
    fun abort(job: Long) { abandoned.add(job); if (abandoned.size > 16) abandoned.poll(); if (whisperUsed) Whisper.abort(job); OwnSpeech.abort(job); if (bloodUsed) Ears.abort(job); if (englishUsed) Parakeet.abort(job) }

    /** Frees the model off the caller's thread (it may wait for a dictation in progress). */
    fun releaseSoon() { timer.execute(::releaseIdle) }
    /** Explicit handoff by the recording worker. An annotation may release its own failed
     * session, but not another active or queued dictation's session. */
    @Synchronized fun releaseNow() {
        if(retirement.request(captures.hasUsers()))release()else recheckIdle()
    }
    @Synchronized private fun releaseIdle(){
        if(retirement.request(captures.hasUsers()||AnnotateLink.memoryCaptureActive))release()else recheckIdle()
    }
    @Synchronized private fun drainDeferred(){if(retirement.deferred)releaseIdle()}
    private fun scheduleIdle(delay:Long){
        pending?.cancel(false)
        val epoch=++idleEpoch
        pending=timer.schedule({synchronized(this){if(epoch==idleEpoch)releaseIdle()}},delay,TimeUnit.MILLISECONDS)
    }
    private fun recheckIdle()=scheduleIdle(5_000L)

    /** @cc: After the idle timer or an explicit handoff, drop the model first; return free native
     * pages to Android once. No purge on individual decodes or no-op release notifications. */
    @Synchronized private fun release():Boolean {
        pending?.cancel(false); pending = null;idleEpoch++;retirement.released()
        val hadModel = handle != 0L || english != 0L || blood != 0L || OwnSpeech.isLoaded
        unload(); freeEnglish()
        if (hadModel) purgeUnusedPages()
        return hadModel
    }

    private fun purgeUnusedPages() {
        if (Ears.offered && runCatching { Ears.purgeUnusedPages() }.isSuccess) return
        if(ly.anoma.hex.own.NativeFeatures.has(ly.anoma.hex.own.NativeFeature.Speech))Whisper.purgeUnusedPages()
    }

    /** Returns whether the downloaded model is the one loaded. */
    private fun load(app: Context): Boolean {
        val installed = ModelStore.small.installed(app)?.absolutePath
        if (handle != 0L && Recovery.reuse(loaded, installed, bundledFor)) return loaded != ""
        unload(); freeEnglish()
        val path = ModelStore.small.verified(app)?.absolutePath
        if (path != null && open(app, path)) return true
        bundled(app, path)
        return false
    }

    private fun bundled(app: Context, tried: String?): Boolean =
        open(app, null).also { ready -> bundledFor = tried.takeIf { ready } }

    private fun standardName(app: Context, small: Boolean): String {
        if (small) return "Whisper Small" + Ears.older(app, SMALL)
        val kept = if (bundledFor != null) " · downloaded Whisper Small kept for retry" else ""
        return "Whisper Tiny" + Ears.older(app, TINY) + kept
    }

    private fun open(app: Context, path: String?): Boolean {
        whisperUsed = true
        val actual=if(path!=null)path else if(ly.anoma.hex.own.LeanSpeechAssets.tiny.bundled(app))null
            else ly.anoma.hex.own.LeanSpeechAssets.tiny.local(app)?.absolutePath?:return false
        handle = Whisper.load(app.assets, actual)
        opened++
        // A private Tiny file is still Tiny, never Small because it has a path.
        loaded = if (handle != 0L) path ?: "" else null
        // One pool, reused by every decode: ggml otherwise starts and joins one for every graph, each encoder pass and
        // each decoded token, and those short-lived threads land on slow cores.
        if (handle != 0L) Whisper.threadPool(handle, threads, poolMask)
        return handle != 0L
    }

    private fun unload() {
        OwnSpeech.free()
        if (blood != 0L) Ears.free(blood)
        blood = 0L; bloodFor = ""
        if (handle != 0L) Whisper.free(handle)
        handle = 0L; loaded = null; bundledFor = null
    }

    /** Whether [name], one of Hex's own files, is open on Blood STT: opens it there if it can. [store]: null for the one in the app. */
    private fun onBlood(app: Context, store: ModelStore?, name: String): Boolean {
        if (!Ears.runs(app, name)) { if (blood != 0L) unload(); return false }
        if (blood != 0L && bloodFor == name) return true
        val file = store?.let { it.verified(app) ?: return false }
        unload(); freeEnglish()
        blood = try { if (file == null) Ears.openBundled(app, threads) else Ears.open(app, file, threads) } catch (_: UnsatisfiedLinkError) { 0L }
        opened++
        if (blood == 0L) { Ears.refuse(app, name); return false }
        bloodFor = name; bloodUsed = true
        return true
    }

    /** Opens the downloaded Whisper on Blood STT, or the bundled one when none is: its name, or null when whisper.cpp is to do it. */
    private fun standardOnBlood(app: Context): String? {
        val small = ModelStore.small.verified(app) != null
        val name = if (small) SMALL else TINY
        return name.takeIf { onBlood(app, ModelStore.small.takeIf { small }, name) }
    }

    /** A dictation with that; null when it can't be or failed. */
    private fun decodeOnBlood(app: Context, pcm: ShortArray, count: Int, options: SpeechOptions, job: Long): String? {
        val name = standardOnBlood(app) ?: return null
        decodeStarts()
        modelUsed = if (name == SMALL) "Whisper Small · Blood STT" else "Whisper Tiny · Blood STT"
        val codes = options.languages.map { it.code }
        // As today's engine: among several languages only Spanish is translated.
        val english = if (!options.translate) "" else if (codes.size > 1) "es" else "*"
        val text = Ears.decode(app, blood, pcm, count, codes.singleOrNull(), codes, options.recognitionHints, job, english)
        if (text == null && job !in abandoned) { Ears.refuse(app, name); unload() }
        bloodLanguage = text?.language
        return text?.text
    }

    /** Opens Faster English dictation's model, freeing today's; null when it is ready, else why it can't run. Its file is
     * hashed once per process ([ModelStore.verified]): one that is missing or fails goes unused, silently. */
    private fun openEnglish(app: Context,consent:KeyboardStats.Session?=null,current:()->Boolean={true}): EnglishResult.Unavailable? {
        if(!current())return EnglishResult.Unavailable(Unready.LoadFailed)
        if (english != 0L) return null
        val file = ModelStore.english.verified(app) ?: return EnglishResult.Unavailable(Unready.NoFile)
        if (blood != 0L && bloodFor == ENGLISH && Ears.runs(app, ENGLISH)) return null
        if(shortOfMemory(app)){
            // Keep the debug forced-low-memory witness and genuine fallback.
            if(BuildConfig.DEBUG&&Log.isLoggable("HexLowMemory",Log.DEBUG))return EnglishResult.Unavailable(Unready.LowMemory)
            // The previous standard session is not the selected fast session. Drop
            // it once under the same serialized handoff as any ordinary model switch.
            if(handle!=0L||blood!=0L||OwnSpeech.isLoaded)release()
            if(!ModelMemory.room(app,ModelMemory.Kind.Speech,SHORT_OF_MEMORY,current=current,consent=consent))return EnglishResult.Unavailable(Unready.LowMemory)
        }
        if(!current())return EnglishResult.Unavailable(Unready.LoadFailed)
        if (onBlood(app, ModelStore.english, ENGLISH)) return null
        unload()
        fun loadExact()=try{Parakeet.load(file.absolutePath,threads)}catch(_:OutOfMemoryError){-2L}
        var loadedSession=try{loadExact()}catch(_:UnsatisfiedLinkError){return EnglishResult.Unavailable(Unready.LoadFailed)}
        opened++
        if(loadedSession==-2L||loadedSession==0L&&Parakeet.outOfMemory()){
            if(!ModelMemory.room(app,ModelMemory.Kind.Speech,SHORT_OF_MEMORY,force=true,current=current,consent=consent))
                return EnglishResult.Unavailable(Unready.LowMemory)
            if(!current())return EnglishResult.Unavailable(Unready.LoadFailed)
            loadedSession=try{loadExact()}catch(_:UnsatisfiedLinkError){return EnglishResult.Unavailable(Unready.LoadFailed)}
            opened++
        }
        if(loadedSession==-2L)return EnglishResult.Unavailable(Unready.LowMemory)
        if (loadedSession == 0L) {
            return EnglishResult.Unavailable(if (Parakeet.outOfMemory()) Unready.LowMemory else Unready.LoadFailed)
        }
        english = loadedSession
        englishUsed = true
        return null
    }

    private fun freeEnglish() { if (english != 0L) Parakeet.free(english); english = 0L }

    private fun shortOfMemory(app: Context): Boolean {
        // Debug builds only: "adb shell setprop log.tag.HexLowMemory DEBUG" acts out a shortage, to see the fallback.
        if (BuildConfig.DEBUG && Log.isLoggable("HexLowMemory", Log.DEBUG)) return true
        val info = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info) ?: return false
        return info.lowMemory || info.availMem < SHORT_OF_MEMORY
    }

    private fun keep() {
        scheduleIdle(if(retirement.deferred)5_000L else KEEP_MS)
    }
}

/** One bit per core the kernel rates at least half as strong as the strongest (cpu_capacity), the rule [SpeechModel.threads]
 * counts: a decode then runs its workers, and itself, on those cores instead of landing on slow ones.
 * 0, no restriction, when a core is unrated, when none has a positive rating, or when every core counts as fast (an 8
 * Elite: the rule can't tell them apart). Cores past 63 can't be named. */
internal fun fastCoreMask(capacities: List<Int?>): Long {
    if (capacities.isEmpty() || capacities.size > 64) return 0
    val rated = capacities.map { it ?: return 0 }
    val top = rated.max()
    if (top <= 0) return 0
    val fast = rated.withIndex().filter { (_, capacity) -> capacity * 2 >= top }
    if (fast.size == rated.size) return 0
    return fast.fold(0L) { mask, (core, _) -> mask or (1L shl core) }
}

internal object Whisper {
    init { System.loadLibrary("hexspeech") }
    external fun load(assets: AssetManager, file: String?): Long
    external fun free(handle: Long)
    external fun purgeUnusedPages()
    external fun decode(handle: Long, small: Boolean, pcm: ShortArray, count: Int, threads: Int,
                        language: String, translate: Boolean, prompt: String?, job: Long): ByteArray?
    external fun abort(job: Long)
    /** The last decode's timings, for Labs › Diagnostics (hexspeech.cpp says what each is). */
    external fun timings(): LongArray?
    /** What the last decode chose among the languages it was given (hexspeech.cpp says what each value is). */
    external fun language(): LongArray?
    /** Keeps [threads] worker threads ready with the model [handle] for its decodes, or none (0, ggml's default: new
     * threads for every graph), on the cores [fastCores] has a bit for (0: no restriction, and also what a mask leaves
     * fewer cores than [threads] of). The pool is freed with the model. */
    external fun threadPool(handle: Long, threads: Int, fastCores: Long): Boolean
    /** The file this library loaded from, for Labs › Diagnostics. */
    external fun library(): String?
    /** The cores of [fast] a pool of [threads] would be kept on from this thread: 0 (any core) when fewer than [threads]
     * are usable or the kernel refuses to pin to them. */
    external fun usableCores(fast: Long, threads: Int): Long
    /** The cores model [handle]'s pool is kept on: -1 for no pool, 0 for any core. */
    external fun poolCores(handle: Long): Long
}
