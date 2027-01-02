package ly.anoma.hex.speech

import android.content.Context
import java.util.concurrent.atomic.AtomicLong

/** Names a dictation's decode to whisper.cpp, in this process (Home and the keyboard share the model). */
private val jobs = AtomicLong()

internal fun nextDecodeJob() = jobs.incrementAndGet()


// The recorder only appends samples. On one ticket the same unpadded range,
// start, options and padding therefore describe exactly the same decoder input.
internal class PreparedSpeech(val heard: Heard, val options: SpeechOptions, val text: String?)
internal class PreparedPreview(val window: FinishWindow, val ready: PreparedSpeech, val spent: SpeechModel.Spent?) {
    val completedAt = System.nanoTime()
}

internal class CaptureTicket(val options: SpeechOptions, val field: Int, val end: SpeechEnd?, val audio: Context?, val live: Boolean, command: ((String, Int) -> Unit)?,
                             val backup:CaptureBackup=CaptureBackup(null)) {
    /** Where its text goes instead of into the field. Finishing may still make it one ([MicCapture.finishAs]). */
    @Volatile var command = command
    // Apply the same engine limit to previews, settled phrases and final audio.
    @Volatile var activeOptions=options;private set
    val partLimit get()=16_000 * ly.anoma.hex.own.Models.seconds(activeOptions.modelId)
    var measure: ly.anoma.hex.own.KeyboardStats.Session? = null
    private var measuredOptions:SpeechOptions?=null
    var measurement:SpeechMeasurement?=null
        set(value){field=value;measuredOptions=value?.let{activeOptions.copy(measurement=it)}}
    val recognitionOptions get()=measuredOptions?:activeOptions
    /** The backup must read the entire unchanged final PCM, never a partial primary prefix. */
    fun useBackup(resolved:SpeechOptions):Boolean{
        if(cancelled||!backup.activate())return false
        activeOptions=resolved;measuredOptions=measurement?.let{resolved.copy(measurement=it)}
        memoryRetry.close();unavailable=null;preview=null;prefix=null;origin=-1;settled=-1;early=null
        preparedAtStop=false;reused=false;spent=null
        return !cancelled
    }
    var prepareQueuedAt=0L
    @Volatile var prepareStartedAt=0L
    var stats: ly.anoma.hex.own.TypingStats.Consent? = null
    var reused = false
    val job = nextDecodeJob()
    val memoryRetry=PinnedMemoryRetry()
    var memoryLease:AutoCloseable?=null
    fun releaseMemoryLease(){memoryLease?.close();memoryLease=null}
    val signal = CaptureSignal()
    val finish get() = signal.stopped
    @Volatile var cancelled = false
        set(value) {
            field = value
            if (value) { signal.stop();memoryRetry.close();backup.close();releaseMemoryLease() }
        }
    /** The keyboard's field went away: its notes aren't shown in the next one. */
    var left = false
    var done = false
    var note: String? = null
    var text: String? = null
    /** What the model heard, before formatting: Labs › Learn from my fixes follows the raw words. */
    var heard: String? = null
    /** [options] in the language Labs › Automatic listens for the language chose for it, once decoded. */
    var written: SpeechOptions? = null
    // Labs › Diagnostics' last dictation: System.nanoTime of each step (0: not reached) and sample counts.
    @Volatile var tickAt = 0L
    var feedbackAt = 0L
    var drainedAt = 0L
    var workerAt = 0L
    var formattedAt = 0L
    var queuedAt = 0L
    @Volatile var unavailable: String? = null
    var eventId = 0L
    var preparedAtStop = false
    @Volatile var preparedAt = 0L
    @Volatile var prepareLoaded = false
    var stoppedAt = 0L
    var recorded = 0
    var kept = 0
    var spent: SpeechModel.Spent? = null
    // Labs › Dictation sounds, as it was when the dictation started: whether it plays them, the start sound's length
    // plus START_GUARD_EXTRA_MS, whether the start sound is still to play or be dropped, when the zeroed head of the
    // recording ends (uptime ms: when the start sound played plus that guard; 0: nothing to zero), whether the microphone
    // opened, when the stop sound played (uptime ms, 0: not) and whether the dictation failed (the error sound).
    var sounds = false
    var guardMs = 0L
    @Volatile var startPending = false
    @Volatile var muteEndsAt = 0L
    @Volatile var listeningBegan = false
    var stopSoundAt = 0L
    var failed = false
    // What is understood while the person speaks: whether a look is waiting or running, its decode, when the next may
    // start, up to which sample the words no longer change, and those words.
    @Volatile var preview: PreparedPreview? = null
    @Volatile var looking = false
    @Volatile var finalWindow: FinishWindow? = null
    @Volatile var runningWindow: FinishWindow? = null
    var attemptedEnd = -1
    var nextPreparation = 0L
    @Volatile var glance = 0L
    @Volatile var nextLook = 0L
    var retry = 0L
    var prefix: Heard? = null
    var origin = -1
    var scanFrom = 0
    var lastAttempt: FinishWindow? = null
    var displayedThrough = 0
    @Volatile var settled = -1
    /** The recognizer's note comes with whichever decode is first. */
    @Volatile var early: String? = null
}
