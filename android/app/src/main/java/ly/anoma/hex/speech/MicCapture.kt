package ly.anoma.hex.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class SpeechPhase { Idle, Opening, Listening, Transcribing }

private const val LOG_TAG = "HexSpeech"

/** Audio Whisper hears before the first voiced 40 ms block and after the last. A word's soft edges (an
 * initial "h" or "f", a final "s" or "t", a quiet speaker's last syllable) can sit under the voiced test's
 * −48 dBFS for a few hundred milliseconds. The 40 benchmark clips and 15 long ones kept the same text with
 * 0.3, 0.4 and 0.5 s after the speech; the longer end costs nothing measurable, so it gets 0.5 s. */
internal const val SPEECH_LEAD_MS = 300
internal const val SPEECH_TAIL_MS = 500

/** The part of a recording Whisper transcribes: from [SPEECH_LEAD_MS] before the speech ([first], -1 for none:
 * all of it) to [SPEECH_TAIL_MS] after it ([last], where it ends), within the [count] samples recorded ([SpeechEdges]).
 * Quiet around the speech only slows Whisper (3 s of speech in a 60 s recording took 8.5× as long) and
 * invites stray words ("you", a repeated sentence); pauses between words stay. */
internal fun speechSpan(first: Int, last: Int, count: Int, rate: Int = 16_000): IntRange =
    if (first < 0) 0 until count
    else maxOf(0, first - rate * SPEECH_LEAD_MS / 1000) until minOf(count, last + rate * SPEECH_TAIL_MS / 1000)

/** An open audio path can return a continuous line tone instead of silence. Its level
 * alone can trigger dictation and make the decoder invent words. For a pure sinusoid
 * x[i-k] + x[i+k] is a fixed multiple of x[i]. Require a close fit at two different
 * lags, without assuming a frequency or rejecting normal changes in speech level. */
private fun steadyTone(samples: ShortArray, start: Int, length: Int): Boolean {
    if (length < 160) return false
    fun fits(lag: Int): Boolean {
        var energy = 0.0
        var adjacent = 0.0
        var cross = 0.0
        for (i in start + lag until start + length - lag) {
            val x = samples[i].toDouble()
            val sum = (samples[i - lag] + samples[i + lag]).toDouble()
            energy += x * x
            adjacent += sum * sum
            cross += x * sum
        }
        // Less than 0.01% unexplained energy, even for near-zero sums.
        return energy > 0 && adjacent - cross * cross / energy < energy * .0001
    }
    return fits(5) && fits(13)
}

/** Voiced 40 ms blocks less than SPEECH_GAP_MS apart form a stretch, which is speech once it holds SPEECH_MIN_MS of
 * voice. A click, a knock or the tap on ✓ (one or two loud blocks) away from the speech never is, so it doesn't stretch
 * what Whisper hears; any word is longer. */
internal const val SPEECH_GAP_MS = 300
internal const val SPEECH_MIN_MS = 120

/** Where speech starts ([first], -1 for none yet) and ends ([last]) in a recording, fed its blocks in order. */
internal class SpeechEdges(private val rate: Int = 16_000) {
    var first = -1
        private set
    var last = 0
        private set
    private var start = -1
    private var end = 0
    private var voice = 0
    fun block(at: Int, n: Int, voiced: Boolean) {
        if (!voiced) return
        if (start < 0 || at - end > rate * SPEECH_GAP_MS / 1000) { start = at; voice = 0 }
        voice += n; end = at + n
        if (voice >= rate * SPEECH_MIN_MS / 1000) { if (first < 0) first = start; last = end }
    }
}

/** Labs › Dictation › Speech recognizer for apps: a recording nobody stops with ✓ ends by itself [quietMs] after
 * the speech ([SpeechEdges]) ends, or [waitMs] in when no speech came by then. */
internal class SpeechEnd(private val quietMs: Int, private val waitMs: Int, private val rate: Int = 16_000) {
    /** Whether a recording [count] samples long, its speech where [edges] puts it, has ended. */
    fun reached(edges: SpeechEdges, count: Int) =
        if (edges.first < 0) count >= rate.toLong() * waitMs / 1000
        else count - edges.last >= rate.toLong() * quietMs / 1000
}

/** A microphone's own noise never reads exactly 0, so this long a run of nothing but zero samples, before any other,
 * means the phone muted the capture (Samsung's Modes and Routines when Hex isn't allowed, Android's microphone access
 * switch): the recorder starts and reports recording, but every buffer is silence. */
internal const val SILENCED_MS = 1000

/** Said instead of "No speech heard" when [Silenced] ends a dictation. */
internal const val MIC_MUTED_NOTE = "The phone muted the microphone"

/** Whether a recording has so far read only exact zeros for [SILENCED_MS], fed its samples in order (leaving out the
 * head Labs › Dictation sounds zeroes itself). Once one sample isn't 0 it never is. */
internal class Silenced(private val rate: Int = 16_000) {
    private var zeros = 0
    private var live = false
    fun block(pcm: ShortArray, from: Int, to: Int): Boolean {
        if (live) return false
        for (i in from until to) if (pcm[i].toInt() != 0) { live = true; return false }
        zeros += to - from
        return zeros >= rate * SILENCED_MS / 1000
    }
}

/** Names a dictation's decode to whisper.cpp, in this process (Home and the keyboard share the model). */
private val jobs = AtomicLong()

/** Where a dictation was made, for Labs › Diagnostics' last dictation. */
internal enum class DictationPlace { Keyboard, Home, QuickSettings, SpeechRequest, Recognizer }

/** The speech model when ✓ was tapped: loaded before the dictation, loaded while the person spoke, still loading
 * (ready [DictationTimes.modelReadyMs] after ✓), loaded by the decode itself after ✓, or not known. */
internal enum class ModelAtTick { Loaded, LoadedWhileSpeaking, Loading, LoadedAfter, Unknown }

/** [ModelAtTick] from the times (System.nanoTime) of ✓ ([tick]) and of the model's load ahead of the dictation
 * ([prepared], 0 when it never finished), whether that load read the model ([prepareLoaded]), and whether the
 * decode had to load it ([decodeLoaded]). */
internal fun modelAtTick(tick: Long, prepared: Long, prepareLoaded: Boolean, decodeLoaded: Boolean) = when {
    decodeLoaded -> ModelAtTick.LoadedAfter
    prepared == 0L -> ModelAtTick.Unknown
    prepareLoaded && tick != 0L && prepared > tick -> ModelAtTick.Loading
    prepareLoaded -> ModelAtTick.LoadedWhileSpeaking
    else -> ModelAtTick.Loaded
}

/** The last dictation that reached a speech model, for Labs › Diagnostics: durations only, never what was said or typed.
 * Times are ms after ✓ (after recording stopped when it stopped at 10 minutes, [tick] false); [insertedMs] is null
 * when no text went in. [timings] are whisper.cpp's (Whisper.timings; null when today's model didn't run, since the
 * faster model gives no split), [cpuMs] the process's processor time during the decode (-1: unreadable), [ran] the
 * model that wrote the text, [threads] the threads it ran on (0: not known) and [choice] the language Labs › Automatic
 * listens for the language chose (null with the lab off). */
internal class DictationTimes(val place: DictationPlace, val recordedMs: Long, val keptMs: Long, val model: ModelAtTick,
                              val modelReadyMs: Long, val tick: Boolean, val stoppedMs: Long, val decodeStartedMs: Long,
                              val decodeEndedMs: Long, val insertedMs: Long?, val cpuMs: Long, val timings: LongArray?,
                              val ran: RanOn = RanOn.Standard, val threads: Int = 0, val choice: LanguageChoice? = null)

/** Held in memory only, so it goes when Hex's process ends; Home and the keyboard share the process. */
internal val lastDictation = MutableStateFlow<DictationTimes?>(null)

// The IME calls start/finish/cancel on the main thread. One worker records, another transcribes,
// so a dictation can start while the one before is still transcribing (as desktop Hex queues
// them); results are inserted in the order they were spoken. Every posted result belongs to its
// original ticket, including failures.
internal class MicCapture(
    /** Reads Labs › Dictation sounds at each start. */
    private val context: Context,
    private val recognizer: Recognizer,
    private val place: DictationPlace,
    private val update: (SpeechPhase, String?) -> Unit,
    private val meter: (Float) -> Unit,
    /** The text, what was heard, the options it was written with and the field number [start] was given. */
    private val insert: (String, String, SpeechOptions, Int) -> Unit,
    /** Speech began in a recording started with a [SpeechEnd] (Labs › Dictation › Speech recognizer for apps). */
    private val speaking: () -> Unit = {},
    /** What was understood so far, while a recording started with `live` goes on. Only the finished text counts. */
    private val partly: (String, Int) -> Unit = { _, _ -> },
) {
    // The recorder only appends samples. On one ticket the same unpadded range,
    // start, options and padding therefore describe exactly the same decoder input.
    private class Preview(val first: Int, val end: Int, val heard: Heard, val spent: SpeechModel.Spent?)
    private class Ticket(val options: SpeechOptions, val field: Int, val end: SpeechEnd?, val audio: Context?, val live: Boolean, val command: ((String, Int) -> Unit)?) {
        val job = jobs.incrementAndGet()
        @Volatile var finish = false
        @Volatile var cancelled = false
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
        var preparedAt = 0L
        var prepareLoaded = false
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
        @Volatile var preview: Preview? = null
        @Volatile var looking = false
        @Volatile var glance = 0L
        @Volatile var nextLook = 0L
        @Volatile var slow = false
        @Volatile var settled = -1
        @Volatile var words = ""
        /** The recognizer's note comes with whichever decode is first. */
        @Volatile var early: String? = null
    }
    private val main = Handler(Looper.getMainLooper())
    private val recorder = Executors.newSingleThreadExecutor { Thread(it, "Hex dictation") }
    private val transcriber = Executors.newSingleThreadExecutor { Thread(it, "Hex transcription") }
    /** The dictation holding the microphone. */
    private var active: Ticket? = null
    /** Dictations that stopped recording, oldest first, until their text is inserted. */
    private val queue = ArrayDeque<Ticket>()
    /** The dictation Whisper is decoding, so discarding it stops the decode. */
    @Volatile private var decoding: Ticket? = null
    var phase = SpeechPhase.Idle
        private set
    /** Whether a new dictation can start: nothing holds the microphone. */
    val canStart get() = active == null
    // Called while delivering a result, immediately after its ticket has left the queue.
    val hasNewerRecording get() = active != null || queue.isNotEmpty()

    /** [field]: the keyboard's number for the field it is spoken in, handed back with the text. [end]: the recording
     * also stops by itself once the speech ends (null: only ✓ or the 1-minute stop end it). [audio]: the context the
     * microphone is opened with, so Android counts it for the app that asked (null: Hex's own). */
    fun start(options: SpeechOptions, field: Int = 0, end: SpeechEnd? = null, audio: Context? = null, live: Boolean = false,
              command: ((String, Int) -> Unit)? = null) {
        if (active != null) return
        val ticket = Ticket(options, field, end, audio, live && command == null, command)
        DictationSounds.prepare(context)?.let { ticket.sounds = true; ticket.guardMs = it; ticket.startPending = true }
        active = ticket
        publish(SpeechPhase.Opening)
        // The model loads while the person speaks, not after they let go.
        transcriber.execute {
            try {
                if (!ticket.cancelled) { ticket.prepareLoaded = recognizer.prepare(ticket.options); ticket.preparedAt = System.nanoTime() }
            } catch (_: Throwable) {}
        }
        recorder.execute {
            try {
                record(ticket)
            } catch (_: SecurityException) {
                complete(ticket, "Allow the microphone in " + ly.anoma.hex.BuildConfig.APP_TITLE, failed = true)
            } catch (_: Throwable) {
                complete(ticket, "Microphone unavailable. Try again.", failed = true)
            }
        }
    }

    /** ✓, a hold's release, or the keyboard hiding with its field still there: the microphone stops now and what
     * was heard is transcribed. */
    fun finish() {
        val ticket = active ?: return
        if (ticket.finish || ticket.cancelled) return
        if (ticket.tickAt == 0L) ticket.tickAt = System.nanoTime()
        ticket.finish = true
        stopLooking(ticket)
        publish(current())
    }

    /** Cancel the newest take only, including after the microphone has closed.
     * Earlier accepted takes still arrive in order. */
    fun cancelLatest() {
        val ticket = active
        if (ticket?.left == true) return
        if (ticket != null) {
            // Like the stop sound, only once the microphone has opened.
            val cue = ticket.sounds && ticket.listeningBegan
            ticket.cancelled = true
            stopLooking(ticket)
            active = null
            publish(current())
            if (cue) DictationSounds.play(SoundCue.Cancel)
        } else {
            val latest = queue.lastOrNull()?.takeUnless { it.left } ?: return
            queue.removeLast()
            latest.cancelled = true
            if (decoding === latest) recognizer.abort(latest.job)
            publish(current())
            if (latest.sounds) DictationSounds.play(SoundCue.Cancel)
        }
    }

    /** The keyboard's field went away: a recording stops as with ✓ and is still transcribed, and nothing of it is shown
     * in the next field; [insert] gets each text with its old field number, so the keyboard keeps it rather than type it. */
    fun leave() {
        queue.forEach { it.left = true }
        active?.let { it.left = true; finish() }
        if (phase != current()) publish(current())
    }

    /** Nothing recording or transcribing goes in: Next keyboard, Home or the Quick Settings sheet closing. A decode in progress stops too, or the next dictation's load and decode would wait for it. */
    fun cancel(sound: Boolean = false) {
        // Labs › Dictation sounds: the cancel sound only when the person discards a dictation (✕, Cancel, Home's pages)
        // and something was discarded; Hex closing, the screen going off or a field going away discard silently.
        // A recording counts once the microphone opened, like the stop sound; a transcribing one already sounded both.
        val discarded = active?.takeIf { it.listeningBegan } ?: queue.firstOrNull()
        if (sound && discarded?.sounds == true) DictationSounds.play(SoundCue.Cancel)
        active?.let { it.cancelled = true; stopLooking(it) }
        active = null
        queue.forEach { it.cancelled = true }
        queue.clear()
        decoding?.takeIf { it.cancelled }?.let { recognizer.abort(it.job) }
        publish(SpeechPhase.Idle)
    }

    fun close() { cancel(); recorder.shutdownNow(); transcriber.shutdownNow() }

    private fun current() = when {
        active?.left == true -> SpeechPhase.Idle
        active?.finish == true -> SpeechPhase.Transcribing
        active != null -> if (phase == SpeechPhase.Opening) phase else SpeechPhase.Listening
        queue.any { !it.left } -> SpeechPhase.Transcribing
        else -> SpeechPhase.Idle
    }

    private fun publish(value: SpeechPhase, note: String? = null) {
        phase = value
        update(value, note)
    }

    /** A dictation ends: recording stopped with nothing to transcribe, or its text is ready. */
    private fun complete(ticket: Ticket, note: String? = null, text: String? = null, heard: String? = null,
                         written: SpeechOptions? = null, failed: Boolean = false) = main.post {
        if (active === ticket) active = null
        if (ticket.cancelled) return@post
        ticket.done = true; ticket.note = note; ticket.text = text; ticket.heard = heard; ticket.written = written
        ticket.failed = failed
        if (ticket !in queue) queue.addLast(ticket)
        var shown: String? = null
        while (queue.firstOrNull()?.done == true) {
            val next = queue.removeFirst()
            if (!next.left) shown = next.note ?: shown
            next.text?.let { text ->
                // A spoken instruction belongs only to its own recording. Never type it
                // as a transcript, including after its original editor has gone away.
                if (next.command == null) insert(text, next.heard ?: text, next.written ?: next.options, next.field)
                else if (!next.left) next.command.invoke(text, next.field)
            }
            sound(next)
            next.spent?.let {
                val times = durations(next, it, if (next.text != null) System.nanoTime() else 0L)
                lastDictation.value = times
                // Labs › Pick the English model for this phone: numbers only, and never at a dictation's cost.
                try { recognizer.timed(times, next.options) } catch (_: Exception) {}
            }
        }
        publish(current(), shown)
    }

    /** Labs › Dictation sounds once [ticket]'s outcome is shown: the error sound for a failure, and done for text that
     * went in [DONE_AFTER_STOP_MS] or more after the stop sound. Neither plays while another dictation records, which
     * would hear it. */
    private fun sound(ticket: Ticket) {
        if (!ticket.sounds || active != null) return
        when {
            ticket.failed -> DictationSounds.play(SoundCue.Error)
            ticket.text != null && ticket.stopSoundAt != 0L &&
                SystemClock.uptimeMillis() - ticket.stopSoundAt >= DONE_AFTER_STOP_MS -> DictationSounds.play(SoundCue.Done)
        }
    }

    /** The start sound played at [at] (uptime ms), or never (null): the recorder zeroes up to its end and the guard, and
     * stops zeroing everything it reads. */
    private fun startPlayed(ticket: Ticket, at: Long?) {
        if (at != null) ticket.muteEndsAt = at + ticket.guardMs
        ticket.startPending = false
    }

    /** [ticket]'s durations once its text went in at [inserted] (0: no text). Arithmetic only. */
    private fun durations(ticket: Ticket, spent: SpeechModel.Spent, inserted: Long): DictationTimes {
        val base = if (ticket.tickAt != 0L) ticket.tickAt else ticket.stoppedAt
        fun ms(at: Long) = (at - base) / 1_000_000
        return DictationTimes(place, ticket.recorded * 1000L / 16_000, ticket.kept * 1000L / 16_000,
            modelAtTick(ticket.tickAt, ticket.preparedAt, ticket.prepareLoaded, spent.loaded),
            if (ticket.preparedAt != 0L) ms(ticket.preparedAt) else 0,
            ticket.tickAt != 0L, ms(ticket.stoppedAt), ms(spent.startedAt), ms(spent.endedAt),
            if (inserted != 0L) ms(inserted) else null, spent.cpuMs, spent.timings, spent.ran, spent.threads, spent.choice)
    }

    /** Recording stopped with audio to transcribe: queue it behind earlier dictations. [note] goes with its text. */
    private fun transcribe(ticket: Ticket, pcm: ShortArray, count: Int, note: String?, preview: Preview?) = main.post {
        if (active === ticket) active = null
        if (ticket.cancelled) return@post
        queue.addLast(ticket)
        publish(current())
        transcriber.execute {
            // Set before the check: cancel() either sees it and stops the decode, or this sees the ticket cancelled.
            decoding = ticket
            try {
                if (ticket.cancelled) return@execute
                val heard = preview?.heard ?: decode(ticket, pcm, count)
                ticket.spent = if (preview != null) preview.spent else recognizer.spent(ticket.job)
                if (ticket.cancelled) return@execute
                // Labs › Automatic listens for the language: formatted and inserted in the language it was written in.
                val options = heard.spoken?.let(ticket.options::writtenIn) ?: ticket.options
                when (val text = heard.text?.let { SpokenText.format(it, options) }) {
                    null -> complete(ticket, "Couldn’t transcribe. Try again.", failed = true)
                    "" -> complete(ticket, "No speech heard")
                    else -> complete(ticket, dictationNote(note, heard.note ?: ticket.early), text, heard.text, options)
                }
            } catch (_: UnsatisfiedLinkError) {
                complete(ticket, "Speech model unavailable", failed = true)
            } catch (_: Throwable) {
                complete(ticket, "Couldn’t transcribe. Try again.", failed = true)
            } finally {
                decoding = null
            }
        }
    }

    /** A look at what was said so far, while [ticket] records: [pcm] up to [count], from where the words are settled. A long
     * stretch is parted at a quiet spot, and what lies before it is read a last time. One at a time, never more than half of the
     * time, and no more once the phone turns out to be slow at it. Called on the recording thread. */
    private fun look(ticket: Ticket, pcm: ShortArray, count: Int, speechFrom: Int) {
        if (ticket.preview?.end == count || ticket.settled >= count) return
        ticket.looking = true
        val whole = ticket.settled < 0
        val from = if (!whole) ticket.settled else maxOf(0, speechFrom - 16 * SPEECH_LEAD_MS)
        val parts = count - from > LOOK
        val to = if (parts) quietest(pcm, from + LOOK / 2, count - 16_000) else count
        val part = pcm.copyOfRange(from, to).let { if (it.size < SHORTEST) it.copyOf(SHORTEST) else it }
        transcriber.execute {
            try {
                val job = jobs.incrementAndGet()
                ticket.glance = job
                // Set before the check: whoever stops the recording either sees it, or is seen here.
                if (ticket.finish || ticket.cancelled) return@execute
                val began = SystemClock.elapsedRealtime()
                val heard = recognizer.decode(part, part.size, ticket.options, job)
                val took = SystemClock.elapsedRealtime() - began
                ticket.early = ticket.early ?: heard.note
                ticket.nextLook = SystemClock.elapsedRealtime() + took.coerceAtLeast(350)
                if (took > 4_500) ticket.slow = true
                if (ticket.finish || ticket.cancelled) return@execute
                // Noises are named in brackets.
                val said = heard.text?.trim()?.takeUnless { it.startsWith("[") || it.startsWith("(") }.orEmpty()
                if (whole && !parts && said.isNotEmpty()) ticket.preview = Preview(from, to, heard, recognizer.spent(job))
                val all = listOf(ticket.words, said).filter { it.isNotEmpty() }.joinToString(" ")
                if (parts) { ticket.words = all; ticket.settled = to }
                if (all.isNotEmpty()) main.post { if (active === ticket && !ticket.finish && !ticket.cancelled) partly(all, ticket.field) }
            } catch (_: Throwable) {
                // The whole recording is still read at the end.
                ticket.slow = true
            } finally {
                ticket.glance = 0L
                ticket.looking = false
            }
        }
    }
    private fun stopLooking(ticket: Ticket) { ticket.glance.takeIf { it != 0L }?.let(recognizer::abort) }

    /** The middle of the quietest [QUIET] samples of [pcm] between [from] and [to]. */
    private fun quietest(pcm: ShortArray, from: Int, to: Int): Int {
        var least = Double.MAX_VALUE
        var best = to; var at = from
        while (at + QUIET <= to) {
            var loud = 0.0
            for (i in at until at + QUIET) loud += pcm[i].toDouble() * pcm[i]
            if (loud < least) { least = loud; best = at + QUIET / 2 }
            at += QUIET / 4
        }
        return best
    }

    /** A long dictation is read a minute or less at a time, parted where it was quietest, so it needs no more memory than a
     * short one and no word is cut. */
    private fun decode(ticket: Ticket, pcm: ShortArray, count: Int): Heard {
        if (count <= PART) return recognizer.decode(pcm, count, ticket.options, ticket.job)
        val texts = ArrayList<String>()
        var first: Heard? = null; var from = 0
        while (from < count && !ticket.cancelled) {
            var to = count
            if (count - from > PART) to = quietest(pcm, from + PART * 2 / 3, from + PART)
            // The rest may be too short to be read alone: silence fills it up.
            val part = pcm.copyOfRange(from, to).let { if (it.size < SHORTEST) it.copyOf(SHORTEST) else it }
            val heard = recognizer.decode(part, part.size, ticket.options, ticket.job)
            // When a part fails, what was read before it still goes in, and the note says that the rest is missing.
            val text = heard.text ?: return if (texts.isEmpty()) heard else Heard(texts.joinToString(" "), "Couldn’t transcribe. Try again.", first?.spoken)
            if (first == null) first = heard
            text.trim().takeIf { it.isNotEmpty() }?.let(texts::add)
            from = to
        }
        return Heard(texts.joinToString(" "), first?.note, first?.spoken)
    }

    // Transient exclusive audio focus pauses/ducks media while listening, VOICE_RECOGNITION selects Android's
    // speech input path, and API 31 setCommunicationDevice routes connected Bluetooth HFP/BLE headsets.
    // Capture dies before inference starts. No audio or transcript is written to storage.
    @SuppressLint("MissingPermission")
    private fun record(ticket: Ticket) {
        if (ticket.cancelled) return
        val rate = 16_000
        val block = rate / 25
        val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minBuffer > 0)
        // Grown as the dictation goes on.
        var pcm = ShortArray(rate * 60)
        val most = rate * 60 * MOST_MINUTES
        val audioManager = context.getSystemService(AudioManager::class.java)
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            .setOnAudioFocusChangeListener {}
            .build()
        var hasFocus = false
        var routedBt = false
        val record = AudioRecord.Builder()
            .apply { ticket.audio?.let { setContext(it) } }
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            // Two seconds, so the reader can fall behind while an earlier dictation transcribes.
            .setBufferSizeInBytes(maxOf(minBuffer, rate * 2 * 2)).build()
        var count = 0
        var voiced = 0
        val edges = SpeechEdges(rate)
        var lastUpdate = 0L
        var recordingStarted = 0L
        val silence = Silenced(rate)
        var silenced = false
        var spoke = false
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED)
            if (!ticket.cancelled && !ticket.finish) {
                hasFocus = runCatching {
                    audioManager?.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                }.getOrDefault(false)
                val btComm = runCatching {
                    audioManager?.availableCommunicationDevices?.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    }
                }.getOrNull()
                if (btComm != null) {
                    routedBt = runCatching { audioManager?.setCommunicationDevice(btComm) == true }.getOrDefault(false)
                    runCatching {
                        audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        }?.let(record::setPreferredDevice)
                    }
                }
                record.startRecording()
                recordingStarted = SystemClock.uptimeMillis()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                main.post {
                    if (active === ticket && !ticket.finish) {
                        ticket.listeningBegan = true
                        publish(SpeechPhase.Listening)
                        // Labs › Dictation sounds: the microphone is open. What it hears of this is zeroed below.
                        // A start sound still waiting for its set is dropped once the dictation stopped or was discarded,
                        // so it never plays after the microphone closed.
                        if (ticket.sounds) DictationSounds.play(SoundCue.Start,
                            wanted = { active === ticket && !ticket.finish && !ticket.cancelled }) { at -> startPlayed(ticket, at) }
                    } else ticket.startPending = false
                }
            }
            var emptyReads = 0
            while (!ticket.finish && !ticket.cancelled && !silenced && count < most) {
                if (count == pcm.size) pcm = pcm.copyOf(minOf(most, pcm.size * 2))
                val n = record.read(pcm, count, minOf(block, pcm.size - count), AudioRecord.READ_BLOCKING)
                if (n == 0) {
                    if (++emptyReads <= 10) continue
                    if (count > 0) break
                    error("AudioRecord returned 0")
                }
                if (n < 0) {
                    if (count > 0) break
                    error("AudioRecord read error: $n")
                }
                emptyReads = 0
                // The start sound and START_GUARD_EXTRA_MS after it are silence to Whisper (0 with the lab off).
                val muted = startMuteSamples(ticket.startPending, ticket.muteEndsAt, recordingStarted, rate)
                if (count < muted) pcm.fill(0, count, minOf(count + n, muted))
                val heardFrom = maxOf(count, muted)
                if (heardFrom < count + n && silence.block(pcm, heardFrom, count + n)) silenced = true
                var energy = 0.0
                for (i in count until count + n) energy += pcm[i].toDouble() * pcm[i]
                val rms = sqrt(energy / n) / 32768.0
                val voice = rms > .004 && !steadyTone(pcm, count, n)
                if (voice) voiced += n
                edges.block(count, n, voice)
                count += n
                val end = ticket.end
                if (end != null) {
                    if (!spoke && edges.first >= 0) {
                        spoke = true
                        main.post { if (active === ticket && !ticket.cancelled && !ticket.finish) speaking() }
                    }
                    // The speech ended: stopped as with ✓, which Diagnostics' last dictation counts it as.
                    if (end.reached(edges, count)) { if (ticket.tickAt == 0L) ticket.tickAt = System.nanoTime(); break }
                }
                val now = SystemClock.elapsedRealtime()
                if (ticket.live && !ticket.looking && !ticket.slow && edges.first >= 0 && now >= ticket.nextLook && count - edges.first > rate / 2)
                    look(ticket, pcm, minOf(count, edges.last + rate * SPEECH_TAIL_MS / 1000), edges.first)
                if (now - lastUpdate >= 75) {
                    lastUpdate = now
                    main.post { if (active === ticket && phase == SpeechPhase.Listening) meter(rms.toFloat()) }
                }
            }
        } finally {
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            } finally {
                try { record.release() } finally {
                    if (routedBt) runCatching { audioManager?.clearCommunicationDevice() }
                    if (hasFocus) runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
                }
            }
        }
        ticket.stoppedAt = System.nanoTime()
        stopLooking(ticket)
        // Labs › Dictation sounds: the stop sound once the microphone is closed, so the recording never holds it; a
        // dictation stopped before the microphone opened stays silent.
        if (ticket.sounds && !ticket.cancelled) main.post {
            if (ticket.listeningBegan && !ticket.cancelled) { ticket.stopSoundAt = SystemClock.uptimeMillis(); DictationSounds.play(SoundCue.Stop) }
        }
        ticket.recorded = count
        val span = speechSpan(edges.first, edges.last, count, rate)
        // Only with "setprop log.tag.HexSpeech DEBUG": how much audio arrived, never the audio or its words.
        if (Log.isLoggable(LOG_TAG, Log.DEBUG)) Log.d(LOG_TAG, "captured $count samples, $voiced voiced, kept ${span.first}..${span.last + 1}")
        if (ticket.cancelled) return
        // A muted capture stops at once with its own note, rather than listening on and reading as a quiet room.
        if (silenced) {
            complete(ticket, MIC_MUTED_NOTE, failed = true)
            return
        }
        if (edges.first < 0 || count < rate / 4) {
            complete(ticket, "No speech heard")
            return
        }
        // Whisper hears the speech and its margins, at least 1.1 s (zeros after it, as before).
        val kept = span.last + 1 - span.first
        ticket.kept = kept
        val padded = maxOf(kept, rate + rate / 10)
        val trimmed = ShortArray(padded)
        pcm.copyInto(trimmed, 0, span.first, span.last + 1)
        // A pause after a complete partial often leaves no new speech. Only reuse
        // a result for the exact final span. Even one added sample forces a new pass.
        val preview = ticket.preview?.takeIf { it.first == span.first && it.end == span.last + 1 }
        ticket.preview = null
        transcribe(ticket, trimmed, padded, if (count == most) "Stopped at 10 minutes" else null, preview)
    }
}

/** A dictation stops by itself after this long. */
private const val MOST_MINUTES = 10
/** The longest stretch read at once, the shortest, and how long a quiet spot to part at is, in samples. */
private const val PART = 16_000 * 55
private const val SHORTEST = 17_600
private const val QUIET = 3_200
/** How much is read again each time while somebody still speaks, at most. */
private const val LOOK = 16_000 * 12
