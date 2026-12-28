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
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class SpeechPhase { Idle, Opening, Listening, Transcribing }

private const val LOG_TAG = "HexSpeech"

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
    private val mayMeasure: () -> Boolean = { false },
    /** What was understood so far, while a recording started with `live` goes on. Only the finished text counts. */
    private val partly: (String, Int) -> Unit = { _, _ -> },
) {
    // The recorder only appends samples. On one ticket the same unpadded range,
    // start, options and padding therefore describe exactly the same decoder input.
    private class Prepared(val heard: Heard, val options: SpeechOptions, val text: String?)
    private class Preview(val window: FinishWindow, val ready: Prepared, val spent: SpeechModel.Spent?) {
        val completedAt = System.nanoTime()
    }

    private fun format(ticket: Ticket, heard: Heard): Prepared {
        val options = heard.spoken?.let(ticket.options::writtenIn) ?: ticket.options
        return Prepared(heard, options, heard.text?.let { SpokenText.format(it, options) })
    }

    private fun deliver(ticket: Ticket, ready: Prepared, note: String?) {
        if (ticket.cancelled) return
        ticket.formattedAt = System.nanoTime()
        val heard = ready.heard
        when (val text = ready.text) {
            null -> complete(ticket, "Couldn’t transcribe. Try again.", failed = true)
            "" -> complete(ticket, "No speech heard")
            else -> complete(ticket, dictationNote(note, heard.note ?: ticket.early), text, heard.text, ready.options)
        }
    }
    private class Ticket(val options: SpeechOptions, val field: Int, val end: SpeechEnd?, val audio: Context?, val live: Boolean, val command: ((String, Int) -> Unit)?) {
        // Apply the same engine limit to previews, settled phrases and final audio.
        val partLimit = if (options.modelId.startsWith("Cohere")) 16_000 * 35 else PART
        var measure: ly.anoma.hex.own.KeyboardStats.Session? = null
        var reused = false
        val job = jobs.incrementAndGet()
        val signal = CaptureSignal()
        val finish get() = signal.stopped
        @Volatile var cancelled = false
            set(value) {
                field = value
                if (value) signal.stop()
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
    val spokenLanguage get() = active?.options?.spoken
    var modelUnavailable = false
        private set
    // Called while delivering a result, immediately after its ticket has left the queue.
    val awaitingEarlier get() = queue.isNotEmpty()
    val hasNewerRecording get() = active != null || queue.isNotEmpty()

    /** [field]: the keyboard's number for the field it is spoken in, handed back with the text. [end]: the recording
     * also stops by itself once the speech ends (null: only ✓ or the 1-minute stop end it). [audio]: the context the
     * microphone is opened with, so Android counts it for the app that asked (null: Hex's own). */
    fun start(options: SpeechOptions, field: Int = 0, end: SpeechEnd? = null, audio: Context? = null, live: Boolean = false,
              command: ((String, Int) -> Unit)? = null) {
        if (active != null) return
        modelUnavailable = false
        val resolved = try { ly.anoma.hex.own.Models.resolve(context,options) }
        catch (error: ly.anoma.hex.own.SpeechUnavailable) {
            modelUnavailable = true
            publish(current(),error.reason)
            return
        }
        val ticket = Ticket(resolved, field, end, audio, live && command == null, command)
        if (place == DictationPlace.Keyboard && options.mayLearn && command == null &&
            mayMeasure()) {
            ticket.measure = ly.anoma.hex.own.KeyboardStats.consent
        }
        DictationSounds.prepare(context)?.let { ticket.sounds = true; ticket.guardMs = it; ticket.startPending = true }
        active = ticket
        publish(SpeechPhase.Opening)
        // The model loads while the person speaks, not after they let go.
        transcriber.execute {
            try {
                if (!ticket.cancelled) { ticket.prepareLoaded = recognizer.prepare(ticket.options); ticket.preparedAt = System.nanoTime() }
            } catch (error: ly.anoma.hex.own.SpeechUnavailable) {
                ticket.unavailable = error.reason
                ticket.signal.stop()
            } catch (_: Throwable) {
                if (ticket.options.modelId.isNotEmpty()) {
                    val model = ly.anoma.hex.own.Models.pinned(context,ticket.options)
                    ticket.unavailable = context.getString(ly.anoma.hex.R.string.voice_load_error,
                        model?.name ?: ticket.options.modelId)
                    ticket.signal.stop()
                }
            }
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
    fun finish() = finishFrom(null)

    fun finishFrom(panel: android.view.View?) {
        val ticket = active ?: return
        if (ticket.finish || ticket.cancelled) return
        if (ticket.tickAt == 0L) ticket.tickAt = System.nanoTime()
        // The recorder still owns the last block. Only it can tell if a running
        // preview already covers the exact audio we need.
        ticket.signal.stop()
        publish(current())
        ticket.feedbackAt = System.nanoTime()
        // Abort is owned by the recorder after stop(), never the input thread.
        // The frame may contain the acknowledgement or an already completed result.
        // Never hold the recording, transcript or a view in the metrics callback.
        val session = ticket.measure ?: return
        if (panel == null || !panel.isShown || !panel.isHardwareAccelerated) return
        val observer = panel.viewTreeObserver
        if (!observer.isAlive) return
        val requestAt = ticket.tickAt
        val id = ly.anoma.hex.own.KeyboardStats.id()
        ticket.eventId = id
        observer.registerFrameCommitCallback {
            val us = (System.nanoTime() - requestAt) / 1000
            ly.anoma.hex.own.KeyboardStats.event(session, "Stop feedback", "Keyboard", "Frame committed",
                us / 1000, id = id, details = mapOf("firstFrameUs" to us))
        }
        panel.invalidate()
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
            active = null
            publish(current())
            stopLooking(ticket)
            if (decoding === ticket) recognizer.abort(ticket.job)
            if (cue) DictationSounds.play(SoundCue.Cancel)
        } else {
            val latest = queue.lastOrNull()?.takeUnless { it.left } ?: return
            queue.removeLast()
            latest.cancelled = true
            publish(current())
            stopLooking(latest)
            if (decoding === latest) recognizer.abort(latest.job)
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
        val stopped = listOfNotNull(active) + queue
        stopped.forEach { it.cancelled = true }
        active = null
        queue.clear()
        publish(SpeechPhase.Idle)
        stopped.forEach(::stopLooking)
        decoding?.takeIf { it.cancelled }?.let { recognizer.abort(it.job) }
        if (sound && discarded?.sounds == true) DictationSounds.play(SoundCue.Cancel)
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
        if (ticket.cancelled || ticket.done) return@post
        ticket.done = true; ticket.note = note; ticket.text = text; ticket.heard = heard; ticket.written = written
        ticket.failed = failed
        if (ticket !in queue) queue.addLast(ticket)
        var shown: String? = null
        while (queue.firstOrNull()?.done == true) {
            val next = queue.removeFirst()
            if (!next.left) {
                shown = next.note ?: shown
                modelUnavailable = next.unavailable != null
            }
            val editorAt = System.nanoTime()
            next.text?.let { text ->
                // A spoken instruction belongs only to its own recording. Never type it
                // as a transcript, including after its original editor has gone away.
                if (next.command == null) insert(text, next.heard ?: text, next.written ?: next.options, next.field)
                else if (!next.left) next.command.invoke(text, next.field)
            }
            val returnedAt = System.nanoTime()
            sound(next)
            next.spent?.takeIf { place != DictationPlace.Keyboard ||
                next.command == null && next.options.mayLearn && !next.left && mayMeasure() }?.let {
                val times = durations(next, it, if (next.text != null) returnedAt else 0L)
                val measured = next.measure != null && next.measure === ly.anoma.hex.own.KeyboardStats.consent
                if (place != DictationPlace.Keyboard || measured) lastDictation.value = times
                if (measured && !next.left) {
                    val model = it.modelUsed + " · " + times.ran.name
                    // Callback timing is not display latency. Missing stamps (including
                    // automatic stops) are distinct from a genuinely fast 0 µs result.
                    fun us(at: Long) = if (next.tickAt > 0 && at >= next.tickAt) (at - next.tickAt) / 1000 else -1L
                    ly.anoma.hex.own.KeyboardStats.event(next.measure, "Dictation", model,
                        if (next.failed) "failed" else if (next.text == null) "empty" else "decoded",
                        times.insertedMs ?: times.decodeEndedMs, (next.written ?: next.options).spoken.code,
                        id = next.eventId, details = mapOf("audioMs" to times.recordedMs, "keptMs" to times.keptMs,
                            "decodeMs" to times.decodeEndedMs - times.decodeStartedMs, "cpuMs" to times.cpuMs,
                            "threads" to times.threads.toLong(), "loadMs" to times.modelReadyMs,
                            "feedbackDispatchUs" to us(next.feedbackAt), "lastReadUs" to us(next.drainedAt),
                            "captureClosedUs" to us(next.stoppedAt),
                            "queuedUs" to us(next.queuedAt), "workerReadyUs" to us(next.workerAt),
                            "formattedUs" to us(next.formattedAt), "editorStartUs" to us(editorAt),
                            "deliveryReturnedUs" to us(returnedAt), "preparedAtStop" to if (next.preparedAtStop) 1L else 0L,
                            "reusedPreview" to if (next.reused) 1L else 0L, "stopMs" to times.stoppedMs,
                            "afterStopMs" to (times.decodeEndedMs - times.stoppedMs).coerceAtLeast(0)))
                }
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
    private fun transcribe(ticket: Ticket, pcm: ShortArray, window: FinishWindow, note: String?) {
        ticket.queuedAt = System.nanoTime()
        // Queue the UI handoff first. complete posts to this same Handler, so
        // delivery stays ordered even when decoding catches up before the UI.
        main.post {
            if (active === ticket) active = null
            if (ticket.cancelled) return@post
            queue.addLast(ticket)
            if (phase != current()) publish(current())
        }
        transcriber.execute {
            // Set before the check: cancel() either sees it and stops the decode, or this sees the ticket cancelled.
            decoding = ticket
            ticket.workerAt = System.nanoTime()
            try {
                if (ticket.cancelled) return@execute
                // Stop can beat a slow model load. This worker is ordered after
                // prepare, so a failed pin must not be retried or silently lost.
                ticket.unavailable?.let {
                    complete(ticket,it,failed = true)
                    return@execute
                }
                // This serial worker has now drained the last preview, even if it
                // finished after Stop. Only allocate a second PCM buffer on a miss.
                val preview = ticket.preview?.takeIf { it.window == window }
                ticket.preview = null
                val ready = preview?.ready ?: run {
                    // Only final-quality, disjoint PCM ranges on this serial worker can be joined.
                    val prefix = ticket.prefix?.takeIf { ticket.origin == window.from && ticket.settled in (window.from+1) until window.end }
                    val tail = if (prefix == null) window else FinishWindow(ticket.settled, window.end)
                    fun read(range: FinishWindow): Heard {
                        val audio = range.audio(pcm)
                        return decode(ticket,audio,audio.size)
                    }
                    // A failed tail must never turn a valid prefix into a truncated
                    // insertion. Retry the original exact range before reporting failure.
                    val result = if (prefix == null) read(window) else {
                        val last = runCatching { read(tail) }.getOrNull()
                        if (ticket.cancelled) return@execute
                        if (last == null || last.text.isNullOrBlank() ||
                            !compatible(prefix,last) || last.text.trim().replace(LEADING_NOISE,"").isBlank())
                            read(window) else join(prefix,last)
                    }
                    format(ticket,result)
                }
                ticket.reused = preview != null
                ticket.spent = if (preview != null) preview.spent else recognizer.spent(ticket.job)
                deliver(ticket, ready, note)
            } catch (error: ly.anoma.hex.own.SpeechUnavailable) {
                ticket.unavailable = error.reason
                complete(ticket,error.reason,failed = true)
            } catch (_: UnsatisfiedLinkError) {
                complete(ticket, "Speech model unavailable", failed = true)
            } catch (_: Throwable) {
                complete(ticket, "Couldn’t transcribe. Try again.", failed = true)
            } finally {
                decoding = null
            }
        }
    }

    private fun compatible(first: Heard, last: Heard) =
        first.spoken == null || last.spoken == null || first.spoken == last.spoken

    private fun join(prefix: Heard?, tail: Heard): Heard {
        if (prefix == null || tail.text == null) return tail
        return Heard(listOfNotNull(prefix.text, tail.text).joinToString(" ") { it.trim() }.trim(),
            prefix.note ?: tail.note, prefix.spoken ?: tail.spoken)
    }

    /** Freeze only a bounded interior range with at least a second of newer audio.
     * The moving tail is provisional until the exact final window is known. */
    private fun look(ticket: Ticket, pcm: ShortArray, count: Int, speechFrom: Int, prepare: FinishWindow? = null) {
        if (ticket.preview?.window == prepare && prepare != null) return
        ticket.looking = true
        val origin = prepare?.from ?: maxOf(0, speechFrom - 16 * SPEECH_LEAD_MS)
        val start = if (ticket.origin == origin) maxOf(origin, ticket.settled) else origin
        if (count <= start || ticket.preview?.window == FinishWindow(origin,count)) {
            ticket.looking = false
            return
        }
        // Never promote a quietest-but-still-voiced syllable to a final boundary.
        // On uninterrupted sound keep looking at the newest words independently.
        val scan = maxOf(start + MIN_PREFIX, ticket.scanFrom)
        val limit = minOf(count - SHORTEST, scan + LOOK / 2, start + ticket.partLimit)
        val split = if (ticket.command == null && limit - scan >= QUIET)
            speechBreak(pcm,scan,limit) else null
        if (split == null && limit - scan >= QUIET) ticket.scanFrom = limit - QUIET
        val parts = split != null
        val rolling = !parts && count - start > LOOK && (prepare == null || count - start > ticket.partLimit)
        val from = if (rolling) count - LOOK else start
        val to = split ?: count
        val window = FinishWindow(origin, to)
        val reusable = !parts && !rolling
        // scanFrom can advance for minutes without a pause. Never send the
        // ever-growing prefix to the model. A rolling look cannot become final.
        val range = FinishWindow(from,to)
        if (range.size > ticket.partLimit || range == ticket.lastAttempt || rolling && !ticket.live) {
            ticket.looking = false
            return
        }
        ticket.runningWindow = if (reusable) window else null
        ticket.lastAttempt = range
        val part = range.audio(pcm)
        fun obsolete() = ticket.cancelled || ticket.unavailable != null || ticket.finish && !reusable || ticket.finalWindow?.let { !reusable || it != window } == true
        transcriber.execute {
            try {
                val job = jobs.incrementAndGet()
                ticket.glance = job
                // Set before the check: whoever stops the recording either sees it, or is seen here.
                if (obsolete()) return@execute
                val began = SystemClock.elapsedRealtime()
                val heard = recognizer.decode(part, part.size, ticket.options, job)
                val took = SystemClock.elapsedRealtime() - began
                ticket.early = ticket.early ?: heard.note
                ticket.retry = 0L
                if (prepare != null) ticket.nextPreparation = SystemClock.elapsedRealtime() +
                    (took / 2).coerceIn(250L, 1600L)
                ticket.nextLook = SystemClock.elapsedRealtime() + if (parts) 0L else (took / 3).coerceIn(300L, 1600L)
                if (obsolete()) return@execute
                // Noises are named in brackets.
                val said = heard.text.orEmpty().trim().replace(LEADING_NOISE, "").trim()
                if (said.isEmpty()) {
                    if (parts) ticket.scanFrom = to + 1600
                    ticket.nextLook = SystemClock.elapsedRealtime() + 1200
                    return@execute
                }
                val clean = Heard(said, heard.note, heard.spoken)
                val prior = ticket.prefix.takeIf { ticket.origin == origin }
                if (!rolling && prior != null && !compatible(prior,clean)) {
                    // Reconsider the complete range if language detection changed.
                    ticket.prefix = null
                    ticket.origin = -1
                    ticket.settled = -1
                    ticket.scanFrom = 0
                    ticket.preview = null
                    return@execute
                }
                val combined = if (rolling) clean else join(prior, clean)
                if (parts) {
                    ticket.origin = origin
                    ticket.prefix = combined
                    ticket.settled = to
                    ticket.attemptedEnd = -1
                    ticket.nextPreparation = 0L
                    ticket.scanFrom = 0
                } else if (reusable) {
                    // Format away from the editor, before Stop wherever possible.
                    val ready = format(ticket, combined)
                    if (obsolete()) return@execute
                    ticket.preview = Preview(window, ready, recognizer.spent(job))
                }
                if (!ticket.live) return@execute
                val all = (if (rolling) "… " else "") + combined.text.orEmpty().trim()
                if (all.isNotEmpty()) main.post {
                    // Settling a prefix can finish after a longer provisional look.
                    // Keep the newer words visible until the tail has caught up.
                    if (active === ticket && !ticket.finish && !ticket.cancelled && to > ticket.displayedThrough) {
                        ticket.displayedThrough = to
                        partly(all,ticket.field)
                    }
                }
            } catch (_: Throwable) {
                if (parts) ticket.scanFrom = to + 1600
                ticket.retry = (ticket.retry * 2).coerceIn(600L, 4000L)
                ticket.nextLook = SystemClock.elapsedRealtime() + ticket.retry
                ticket.nextPreparation = ticket.nextLook
            } finally {
                ticket.glance = 0L
                ticket.runningWindow = null
                ticket.looking = false
            }
        }
    }
    private fun stopLooking(ticket: Ticket) { ticket.glance.takeIf { it != 0L }?.let(recognizer::abort) }

    private fun speechBreak(pcm: ShortArray, from: Int, end: Int): Int? {
        // Choose a sustained valley, including short inter-word gaps. A loud
        // valley is still speech and must be reconsidered with more context.
        val block = 320
        var quiet = 0
        var at = from
        while (at + block <= end) {
            var power = 0L
            for (i in at until at + block) power += pcm[i].toLong() * pcm[i]
            quiet = if (power < block * 96L * 96L) quiet + block else 0
            if (quiet >= 4 * block) return at + block - quiet/2
            at += block
        }
        return null
    }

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
        val limit = ticket.partLimit
        if (count <= limit) return recognizer.decode(pcm, count, ticket.options, ticket.job)
        val texts = ArrayList<String>()
        var first: Heard? = null; var from = 0
        while (from < count && !ticket.cancelled) {
            var to = count
            if (count - from > limit) to = quietest(pcm, from + limit * 2 / 3, minOf(from + limit,count - SHORTEST))
            // The rest may be too short to be read alone: silence fills it up.
            val part = pcm.copyOfRange(from, to).let { if (it.size < SHORTEST) it.copyOf(SHORTEST) else it }
            val heard = recognizer.decode(part, part.size, ticket.options, ticket.job)
            // Do not publish a prefix as a complete recording on a failed part.
            val text = heard.text ?: return heard
            if (ticket.options.modelId.isNotEmpty() && text.isBlank())
                throw ly.anoma.hex.own.SpeechUnavailable(context.getString(ly.anoma.hex.R.string.voice_decode_error,
                    ly.anoma.hex.own.Models.pinned(context,ticket.options)?.name ?: ticket.options.modelId))
            if (first == null) first = heard
            text.trim().takeIf { it.isNotEmpty() }?.let(texts::add)
            from = to
            if (from < count && ticket.live && ticket.command == null) {
                val recent = texts.lastOrNull() ?: continue
                val through = (ticket.finalWindow?.end ?: count) - count + from
                main.post {
                    // A long final pass may be catching up to a newer rolling
                    // preview. Never rewind the bar or cross into another take.
                    if (through > ticket.displayedThrough && !ticket.cancelled && !ticket.left &&
                        active == null && queue.size == 1 && queue.firstOrNull() === ticket) {
                        ticket.displayedThrough = through
                        partly(recent,ticket.field)
                    }
                }
            }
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
        val monitor = VoiceTrack(quietInput = place == DictationPlace.Keyboard && ticket.command == null)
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
                // Bluetooth routing can finish after the user has already
                // stopped. Do not start a new microphone session in that gap.
                if (ticket.finish) {
                    if (!ticket.cancelled) noSpeech(ticket)
                    return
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
            while (recordingStarted != 0L && !ticket.cancelled && !silenced && count < most) {
                if (count == pcm.size) pcm = pcm.copyOf(minOf(most, pcm.size * 2))
                // Keep the same 40 ms speech detection windows. Only the last
                // one may be short. Do not wait for a future sample after Stop.
                val want = minOf(block, pcm.size - count)
                val n = ticket.signal.read(want) { at, length ->
                    record.read(pcm, count + at, length, AudioRecord.READ_NON_BLOCKING)
                }
                if (ticket.cancelled || ticket.finish && n == 0) break
                if (n == 0) {
                    if (count > 0) break
                    error("AudioRecord returned 0")
                }
                if (n < 0) {
                    if (count > 0) break
                    error("AudioRecord read error: $n")
                }
                // The start sound and START_GUARD_EXTRA_MS after it are silence to Whisper (0 with the lab off).
                val muted = startMuteSamples(ticket.startPending, ticket.muteEndsAt, recordingStarted, rate)
                if (count < muted) pcm.fill(0, count, minOf(count + n, muted))
                val heardFrom = maxOf(count, muted)
                if (heardFrom < count + n && silence.block(pcm, heardFrom, count + n)) silenced = true
                val rms = monitor.observe(pcm, count, n)
                val edges = monitor.edges
                if (monitor.voiced) voiced += n
                count += n
                if (ticket.finish) break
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
                if (!ticket.finish && !ticket.looking && decoding == null && edges.first >= 0) {
                    val ready = if (now >= ticket.nextPreparation && ticket.command == null)
                        FinishWindow.prepare(edges.first, edges.last, count, ticket.attemptedEnd) else null
                    if (ready != null) {
                        ticket.attemptedEnd = ready.end
                        // Do not queue another look while the serial worker is busy.
                        // A new quiet boundary may be ready soon after a fast decode.
                        ticket.nextPreparation = now + 350L
                        look(ticket, pcm, ready.end, edges.first, ready)
                    } else if (now >= ticket.nextLook && (ticket.live || ticket.command == null &&
                        edges.last - maxOf(edges.first,ticket.settled) > MIN_PREFIX + SHORTEST) && count - edges.first > rate/2) {
                        look(ticket, pcm, minOf(count, edges.last + rate * SPEECH_TAIL_MS / 1000), edges.first)
                    }
                }
                if (now - lastUpdate >= 75) {
                    lastUpdate = now
                    main.post { if (active === ticket && !ticket.finish && phase == SpeechPhase.Listening) meter(rms.toFloat()) }
                }
            }
            // Stop the audio source first. Model work can run concurrently with
            // releasing AudioRecord, Bluetooth routing and audio focus.
            ticket.drainedAt = System.nanoTime()
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            ticket.stoppedAt = System.nanoTime()
            if (ticket.cancelled) return
            ticket.unavailable?.let { complete(ticket,it,failed = true); return }
            val edges = monitor.edges
            val window = FinishWindow.final(edges.first, edges.last, count)
            ticket.finalWindow = window
            if (ticket.runningWindow != window || silenced || ticket.cancelled) stopLooking(ticket)
            if (ticket.cancelled) return
            if (ticket.sounds) main.post {
                if (ticket.listeningBegan && !ticket.cancelled) {
                    ticket.stopSoundAt = SystemClock.uptimeMillis()
                    DictationSounds.play(SoundCue.Stop)
                }
            }
            ticket.recorded = count
            ticket.kept = window.size
            if (Log.isLoggable(LOG_TAG, Log.DEBUG)) Log.d(LOG_TAG, "captured $count samples, $voiced voiced, kept ${window.size}")
            val note = if (count == most) "Stopped at 10 minutes" else null
            finishRecording(ticket, pcm, window, note, silenced, edges.first >= 0 && count >= rate / 4)
        } finally {
            if (ticket.finalWindow == null) stopLooking(ticket)
            // Delivery may already be queued. A cleanup error must not post a second result.
            runCatching { if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop() }
            runCatching { record.release() }
            if (routedBt) runCatching { audioManager?.clearCommunicationDevice() }
            if (hasFocus) runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
        }
    }

    private fun noSpeech(ticket: Ticket) {
        if (ticket.options.modelId.isEmpty()) {
            complete(ticket,"No speech heard")
            return
        }
        // Even a very short take can end before prepare reports its error.
        // Leave the microphone closed and resolve the outcome on its worker.
        transcriber.execute {
            if (!ticket.cancelled) {
                val reason = ticket.unavailable
                complete(ticket,reason ?: "No speech heard",failed = reason != null)
            }
        }
    }

    /** The recorder has stopped. A matching preview can become the result even
     * if it finished during AudioRecord.stop(). Keep that timing distinct. */
    private fun finishRecording(ticket: Ticket, pcm: ShortArray, window: FinishWindow, note: String?,
                                silenced: Boolean, hasVoice: Boolean) {
        val prepared = ticket.preview?.takeIf { it.window == window }
        ticket.preparedAtStop = prepared != null && prepared.completedAt <= ticket.tickAt
        when {
            silenced -> complete(ticket, MIC_MUTED_NOTE, failed = true)
            !hasVoice -> noSpeech(ticket)
            prepared != null -> {
                // Skip the main → decoder → main round trip. complete still checks
                // cancellation and the recording order on the main thread.
                ticket.preview = null
                ticket.spent = prepared.spent
                ticket.reused = true
                deliver(ticket, prepared.ready, note)
            }
            else -> transcribe(ticket, pcm, window, note)
        }
    }
}

/** A dictation stops by itself after this long. */
private const val MOST_MINUTES = 10
/** The longest stretch read at once, the shortest, and how long a quiet spot to part at is, in samples. */
private const val PART = 16_000 * 55
private const val SHORTEST = 17_600
private const val QUIET = 3_200
/** How much is read again each time while somebody still speaks, at most. */
// A settled phrase can be prepared after four seconds and a safe break
// even if no live words are requested. Rolling tails are never final.
private const val MIN_PREFIX = 16_000 * 4
private const val LOOK = 16_000 * 8
private val LEADING_NOISE = Regex("""^(?:\[[^\]]{1,80}\]\s*)+""")
