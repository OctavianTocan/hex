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
    private val mayLogHistory: () -> Boolean = { false },
    private val measureDetached: () -> Boolean = { false },
    /** What was understood so far, while a recording started with `live` goes on. Only the finished text counts. */
    partly: (String, Int) -> Unit = { _, _ -> },
) {
    private fun deliver(ticket: CaptureTicket, ready: PreparedSpeech, note: String?) {
        if (ticket.cancelled) return
        ticket.formattedAt = System.nanoTime()
        val heard = ready.heard
        when (val text = ready.text) {
            null -> complete(ticket,if(ticket.backup.used&&ticket.backup.initialReason!=null)
                backupFailed(ticket.backup.initialReason,ticket.activeOptions.modelId,context.getString(ly.anoma.hex.R.string.backup_runtime_failed))else "Couldn’t transcribe. Try again.",failed=true)
            "" -> if(ticket.backup.used&&ticket.backup.initialReason!=null)complete(ticket,
                backupFailed(ticket.backup.initialReason,ticket.activeOptions.modelId,context.getString(ly.anoma.hex.R.string.backup_no_words)),failed=true) else complete(ticket, "No speech heard")
            else -> {
                val backupNote=if(ticket.backup.used)context.getString(ly.anoma.hex.R.string.backup_used,
                    ticket.spent?.modelUsed?.takeIf{it.isNotBlank()}?:ly.anoma.hex.own.Models.nameFor(context,ticket.activeOptions.modelId))else null
                val ordinary=dictationNote(note,heard.note?:ticket.early)
                val status=if(backupNote==null)ordinary else listOfNotNull(backupNote,ordinary).joinToString("\n")
                complete(ticket,status,text,heard.text,ready.options)
            }
        }
    }
    private val main = Handler(Looper.getMainLooper())
    private val recorder = Executors.newSingleThreadExecutor { Thread(it, "Hex dictation") }
    private val transcriber = Executors.newSingleThreadExecutor { Thread(it, "Hex transcription") }
    /** The dictation holding the microphone. */
    private var active: CaptureTicket? = null
    /** Dictations that stopped recording, oldest first, until their text is inserted. */
    private val queue = ArrayDeque<CaptureTicket>()
    /** The dictation Whisper is decoding, so discarding it stops the decode. */
    @Volatile private var decoding: CaptureTicket? = null
    private val decoder = CaptureDecoder(context, recognizer, transcriber, main,
        isRecording = { active === it },
        isOnlyPending = { active == null && queue.size == 1 && queue.firstOrNull() === it },
        partly = partly)

    var phase = SpeechPhase.Idle
        private set
    /** Whether a new dictation can start: nothing holds the microphone. */
    val canStart get() = active == null
    val spokenLanguage get() = active?.activeOptions?.spoken
    var modelUnavailable = false
        private set
    // Called while delivering a result, immediately after its ticket has left the queue.
    val awaitingEarlier get() = queue.isNotEmpty()
    val hasNewerRecording get() = active != null || queue.isNotEmpty()

    /** [field]: the keyboard's number for the field it is spoken in, handed back with the text. [end]: the recording
     * also stops by itself once the speech ends (null: only ✓ or the 1-minute stop end it). [audio]: the context the
     * microphone is opened with, so Android counts it for the app that asked (null: Hex's own). */
    fun start(options: SpeechOptions, field: Int = 0, end: SpeechEnd? = null, audio: Context? = null, live: Boolean = false,
              command: ((String, Int) -> Unit)? = null,originOutcome:SpeechOutcomeMetrics?=null):Boolean {
        if (active != null) return false
        modelUnavailable = false
        val eligibleKeyboard=place==DictationPlace.Keyboard&&options.mayLearn&&command==null&&mayLogHistory()
        val eligibleDetached=place==DictationPlace.QuickSettings&&command==null&&measureDetached()
        val outcome=when{
            place==DictationPlace.Keyboard&&command==null->originOutcome?.takeIf{it.active}
            eligibleDetached->SpeechOutcomeMetrics.start(SpeechOutcomeMetrics.Route.Detached)
            else->null
        }
        // The third-party streaming recognizer has separate partial-buffer semantics.
        // H4X-owned explicit captures alone may use this immutable user-selected backup.
        val backup=if(recognizer is LocalSpeech&&place!=DictationPlace.Recognizer)ly.anoma.hex.own.Models.backupOptions(options)else null
        var firstFailure:String?=null
        var initialBackup=false
        val resolved = try { ly.anoma.hex.own.Models.resolve(context,options) }
        catch (error: ly.anoma.hex.own.SpeechUnavailable) {
            firstFailure=error.reason
            if(backup==null){
                outcome?.finish(SpeechOutcomeMetrics.End.Failed,mapOf("stop_ModelUnavailable" to 1L));modelUnavailable=true;publish(current(),error.reason);return false
            }
            try{ly.anoma.hex.own.Models.resolve(context,backup).also{initialBackup=true}}
            catch(other:ly.anoma.hex.own.SpeechUnavailable){
                outcome?.finish(SpeechOutcomeMetrics.End.Failed,mapOf("stop_ModelUnavailable" to 1L));modelUnavailable=true
                publish(current(),backupFailed(error.reason,backup.modelId,other.reason));return false
            }
        }
        val ticket = CaptureTicket(resolved, field, end, audio, live && command == null, command,CaptureBackup(backup,initialBackup,firstFailure))
        if(eligibleKeyboard&&mayMeasure()){
            ticket.measure=ly.anoma.hex.own.KeyboardStats.consent
            ticket.stats=ly.anoma.hex.own.TypingStats.consent
        }
        if(ticket.measure!=null||outcome!=null){
            val id=outcome?.id?:ly.anoma.hex.own.KeyboardStats.id()
            ticket.measurement=SpeechMeasurement(ticket.measure,id,outcome,keyboard=eligibleKeyboard)
            ticket.eventId=id
            ticket.measurement?.event("capture request")
        }
        DictationSounds.prepare(context)?.let { ticket.sounds = true; ticket.guardMs = it; ticket.startPending = true }
        if(recognizer is LocalSpeech)ticket.memoryLease=SpeechModel.protectCapture()
        active = ticket
        publish(SpeechPhase.Opening,if(initialBackup)context.getString(ly.anoma.hex.R.string.backup_start,firstFailure,
            ly.anoma.hex.own.Models.nameFor(context,resolved.modelId))else null)
        // The model loads while the person speaks, not after they let go.
        ticket.prepareQueuedAt=System.nanoTime()
        transcriber.execute {
            try {
                if (!ticket.cancelled) { ticket.prepareStartedAt=System.nanoTime();ticket.prepareLoaded = if(recognizer is LocalSpeech){if(ticket.backup.used)recognizer.prepareBackup(ticket.recognitionOptions){!ticket.cancelled}else recognizer.prepare(ticket.recognitionOptions){!ticket.cancelled}}else recognizer.prepare(ticket.options); ticket.preparedAt = System.nanoTime()
                    ticket.measurement?.event("model prepare complete",mapOf("prepareQueueMs" to (ticket.prepareStartedAt-ticket.prepareQueuedAt)/1_000_000L,
                        "prepareWorkMs" to (ticket.preparedAt-ticket.prepareStartedAt)/1_000_000L,"ready" to if(ticket.prepareLoaded)1L else 0L)) }
            } catch (error: ly.anoma.hex.own.SpeechUnavailable) {
                if(ticket.cancelled)return@execute
                val failure=if(ticket.backup.used)null else (recognizer as? LocalSpeech)?.memoryFailure(error,ticket.recognitionOptions)
                val retry=failure!=null&&ticket.memoryRetry.defer(failure)
                preloadFailed(ticket,error.reason,retry)
            } catch (_: Throwable) {
                if (ticket.activeOptions.modelId.isNotEmpty()&&!ticket.cancelled) {
                    val model = ly.anoma.hex.own.Models.pinned(context,ticket.activeOptions)
                    preloadFailed(ticket,context.getString(ly.anoma.hex.R.string.voice_load_error,
                        model?.name ?: ticket.activeOptions.modelId),false)
                }
            }
        }
        recorder.execute {
            try {
                record(ticket)
            } catch (_: SecurityException) {
                ticket.measurement?.stopped(SpeechMeasurement.Stop.PermissionDenied)
                complete(ticket, "Allow the microphone in " + ly.anoma.hex.BuildConfig.APP_TITLE, failed = true)
            } catch (_: Throwable) {
                ticket.measurement?.stopped(SpeechMeasurement.Stop.CaptureFailure)
                complete(ticket, "Microphone unavailable. Try again.", failed = true)
            }
        }
        return true
    }

    private fun backupFailed(primary:String,id:String,reason:String)=context.getString(ly.anoma.hex.R.string.backup_failed,primary,
        ly.anoma.hex.own.Models.nameFor(context,id),reason)
    private fun preloadFailed(ticket:CaptureTicket,reason:String,retry:Boolean){
        if(ticket.cancelled)return
        val candidate=ticket.backup.choice
        val backupProblem=candidate?.let{ly.anoma.hex.own.Models.problem(context,it)}
        val backupReady=candidate!=null&&backupProblem==null
        ticket.unavailable=if(ticket.backup.used&&ticket.backup.initialReason!=null)backupFailed(ticket.backup.initialReason,ticket.activeOptions.modelId,reason)
            else if(!retry&&candidate!=null&&backupProblem!=null)backupFailed(reason,candidate.modelId,backupProblem)else reason
        ticket.measurement?.event("model prepare failed")
        if(retry||backupReady){
            // Neither a transient primary refusal nor a selected available backup ends this
            // explicit capture. The worker decides after Stop, on its existing PCM window.
            main.post{if(active===ticket&&!ticket.cancelled&&!ticket.finish)publish(current(),context.getString(
                if(retry)ly.anoma.hex.R.string.voice_memory_retry_on_finish else ly.anoma.hex.R.string.backup_on_finish))}
        }else{
            if(!ticket.backup.used)ticket.backup.close()
            ticket.measurement?.stopped(SpeechMeasurement.Stop.ModelUnavailable);ticket.signal.stop()
        }
    }

    /** ✓ or a deliberate hold release: the microphone stops now and what
     * was heard is transcribed. */
    fun finish() = finishFrom(null)

    /** Finishes the recording as an instruction: its text goes to [command] and never into the field. */
    fun finishAs(panel: android.view.View?, command: (String, Int) -> Unit) {
        val ticket = active?.takeUnless { it.finish || it.cancelled } ?: return
        ticket.command = command
        finishFrom(panel)
    }

    fun finishFrom(panel: android.view.View?) {
        val ticket = active ?: return
        if (ticket.finish || ticket.cancelled) return
        if (ticket.tickAt == 0L) ticket.tickAt = System.nanoTime()
        ticket.measurement?.stopped(SpeechMeasurement.Stop.ExplicitFinish)
        ticket.measurement?.event("stop requested")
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
        val id = ticket.eventId.takeIf{it>0}?:ly.anoma.hex.own.KeyboardStats.id()
        ticket.eventId = id
        observer.registerFrameCommitCallback {
            val us = (System.nanoTime() - requestAt) / 1000
            ly.anoma.hex.own.KeyboardStats.event(session, "Stop feedback", "Keyboard", "Frame committed",
                us / 1000, id = id, details = mapOf("firstFrameUs" to us))
        }
        panel.invalidate()
    }

    /** Privacy changed while this explicit recording was active. Do not retain analytics for the take. */
    fun retireOutcome() { (listOfNotNull(active)+queue).forEach{it.measurement?.outcome?.finish(SpeechOutcomeMetrics.End.Protected)} }

    /** Cancel the newest take only, including after the microphone has closed.
     * Earlier accepted takes still arrive in order. */
    fun cancelLatest() {
        val ticket = active
        if (ticket?.left == true) return
        if (ticket != null) {
            // Like the stop sound, only once the microphone has opened.
            val cue = ticket.sounds && ticket.listeningBegan
            ticket.cancelled = true
            ticket.measurement?.stopped(SpeechMeasurement.Stop.Canceled)
            ticket.measurement?.terminal("canceled")
            active = null
            publish(current())
            decoder.stopLooking(ticket)
            if (decoding === ticket) recognizer.abort(ticket.job)
            if (cue) DictationSounds.play(SoundCue.Cancel)
        } else {
            val latest = queue.lastOrNull()?.takeUnless { it.left } ?: return
            queue.removeLast()
            latest.cancelled = true
            latest.measurement?.stopped(SpeechMeasurement.Stop.Canceled)
            latest.measurement?.terminal("canceled pending decode")
            publish(current())
            decoder.stopLooking(latest)
            if (decoding === latest) recognizer.abort(latest.job)
            if (latest.sounds) DictationSounds.play(SoundCue.Cancel)
        }
    }

    /** Nothing recording or transcribing goes in: Next keyboard, Home or the Quick Settings sheet closing. A decode in progress stops too, or the next dictation's load and decode would wait for it. */
    fun cancel(sound: Boolean = false,interrupted:Boolean=false) {
        // Labs › Dictation sounds: the cancel sound only when the person discards a dictation (✕, Cancel, Home's pages)
        // and something was discarded; Hex closing, the screen going off or a field going away discard silently.
        // A recording counts once the microphone opened, like the stop sound; a transcribing one already sounded both.
        val discarded = active?.takeIf { it.listeningBegan } ?: queue.firstOrNull()
        val stopped = listOfNotNull(active) + queue
        stopped.forEach { it.cancelled = true
            it.measurement?.stopped(if(interrupted)SpeechMeasurement.Stop.ServiceInterrupted else SpeechMeasurement.Stop.Canceled)
            it.measurement?.terminal(if(interrupted)"service interrupted" else "canceled")
        }
        active = null
        queue.clear()
        publish(SpeechPhase.Idle)
        stopped.forEach(decoder::stopLooking)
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
        // A meeting that records gives the microphone up for as long as somebody dictates.
        ly.anoma.hex.own.MeetingLink.dictation(context, value == SpeechPhase.Opening || value == SpeechPhase.Listening)
        update(value, note)
    }

    /** A dictation ends: recording stopped with nothing to transcribe, or its text is ready. */
    private fun complete(ticket: CaptureTicket, note: String? = null, text: String? = null, heard: String? = null,
                         written: SpeechOptions? = null, failed: Boolean = false) = main.post {
        ticket.memoryRetry.close()
        ticket.backup.close()
        ticket.releaseMemoryLease()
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
            val outcome=next.measurement?.outcome
            outcome?.model(next.spent?.modelUsed.orEmpty(),(next.written?:next.options).spoken.code)
            if(ly.anoma.hex.own.PrivateTyping.on(context))outcome?.finish(SpeechOutcomeMetrics.End.Protected)
            next.measurement?.outcomeStop(mapOf("recordedMs" to next.recorded.toLong()/16L,"keptMs" to next.kept.toLong()/16L,
                "hadCapture" to if(next.listeningBegan)1L else 0L))
            if(outcome?.active==true)next.text?.let{text->
                val raw=next.heard?:text
                outcome.stage(SpeechOutcomeMetrics.Stage.Decoded,mapOf("recognizedWords" to OutcomeWords.count(raw),
                    "formattedWords" to OutcomeWords.count(text),"recordedMs" to next.recorded.toLong()/16L,
                    "decodeMs" to (next.spent?.let{(it.endedAt-it.startedAt)/1_000_000L}?:-1L))+
                    OutcomeWords.compare(raw,text)?.fields("format").orEmpty())
            }
            next.text?.let { text ->
                // A spoken instruction belongs only to its own recording. Never type it
                // as a transcript, including after its original editor has gone away.
                val command = next.command
                if (command == null) insert(text, next.heard ?: text, (next.written ?: next.options).let{if(next.measurement==null)it else it.copy(measurement=next.measurement)}, next.field)
                else if (!next.left) {next.measurement?.event("voice command callback");command(text, next.field);outcome?.finish(SpeechOutcomeMetrics.End.VoiceEditDispatched)}
                else outcome?.finish(SpeechOutcomeMetrics.End.RecoveryUnavailable)
            }
            val returnedAt = System.nanoTime()
            next.measurement?.terminal(if(next.failed)"failed" else if(next.text==null)"no speech" else "decoded",
                mapOf("recordedMs" to next.recorded.toLong()/16L,"keptMs" to next.kept.toLong()/16L,
                    "modelPreparedAtStop" to if(next.prepareLoaded&&next.preparedAt>0&&next.preparedAt<=(next.tickAt.takeIf{it>0L}?:next.drainedAt))1L else 0L,
                    "exactPreviewReadyAtStop" to if(next.preparedAtStop)1L else 0L,"reusedPreview" to if(next.reused)1L else 0L,
                    "hadCapture" to if(next.listeningBegan)1L else 0L))
            sound(next)
            next.spent?.takeIf { place != DictationPlace.Keyboard ||
                next.command == null && next.options.mayLearn && !next.left && mayMeasure() }?.let {
                val times = durations(place, next, it, if (next.text != null) returnedAt else 0L)
                val measured = next.measure != null && next.measure === ly.anoma.hex.own.KeyboardStats.consent && mayLogHistory()
                if (place != DictationPlace.Keyboard || measured) lastDictation.value = times
                if(next.stats!=null&&!next.left&&mayLogHistory())ly.anoma.hex.own.TypingStats.dictation(next.stats,
                    it.modelUsed.ifEmpty{"Unknown"},(next.written?:next.options).spoken.code,times.recordedMs,
                    (times.decodeEndedMs-times.decodeStartedMs).coerceAtLeast(0),!next.failed&&next.text!=null)
                if (measured && !next.left) {
                    val model = it.modelUsed.ifEmpty { "Unknown" } + " · " + times.ran.name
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
    private fun sound(ticket: CaptureTicket) {
        if (!ticket.sounds || active != null) return
        when {
            ticket.failed -> DictationSounds.play(SoundCue.Error)
            ticket.text != null && ticket.stopSoundAt != 0L &&
                SystemClock.uptimeMillis() - ticket.stopSoundAt >= DONE_AFTER_STOP_MS -> DictationSounds.play(SoundCue.Done)
        }
    }

    /** The start sound played at [at] (uptime ms), or never (null): the recorder zeroes up to its end and the guard, and
     * stops zeroing everything it reads. */
    private fun startPlayed(ticket: CaptureTicket, at: Long?) {
        if (at != null) ticket.muteEndsAt = at + ticket.guardMs
        ticket.startPending = false
    }

    /** The serial worker can attempt only the original explicit backup, and only on the exact
     * existing full final window. No primary-prefix splice, recapture or second fallback. */
    private fun attemptBackup(ticket:CaptureTicket,pcm:ShortArray,window:FinishWindow,note:String?,primaryReason:String):Boolean{
        if(ticket.cancelled)return true
        val local=recognizer as? LocalSpeech?:return false
        val candidate=ticket.backup.claim(ticket.activeOptions.modelId)?:return false
        fun failed(reason:String){if(!ticket.cancelled){ticket.unavailable=backupFailed(primaryReason,candidate.modelId,reason);complete(ticket,ticket.unavailable,failed=true)}}
        try{
            val resolved=ly.anoma.hex.own.Models.resolve(context,candidate)
            if(!ticket.useBackup(resolved))return true
            val name=ly.anoma.hex.own.Models.nameFor(context,resolved.modelId)
            main.post{if(!ticket.cancelled&&!ticket.done&&active==null&&ticket in queue)
                publish(current(),primaryReason+"\n"+context.getString(ly.anoma.hex.R.string.backup_try,name))}
            val ready=local.exclusiveBackup(ticket.recognitionOptions,{!ticket.cancelled}){decoder.finalResult(ticket,pcm,window)}
            if(ticket.cancelled)return true
            if(ready?.text.isNullOrBlank())failed(context.getString(ly.anoma.hex.R.string.backup_no_words))
            else deliver(ticket,checkNotNull(ready),note)
        }catch(error:ly.anoma.hex.own.SpeechUnavailable){failed(error.reason)}
        catch(_:UnsatisfiedLinkError){failed(context.getString(ly.anoma.hex.R.string.voice_load_error,ly.anoma.hex.own.Models.nameFor(context,candidate.modelId)))}
        catch(_:Throwable){failed(context.getString(ly.anoma.hex.R.string.backup_runtime_failed))}
        return true
    }

    /** Recording stopped with audio to transcribe: queue it behind earlier dictations. [note] goes with its text. */
    private fun transcribe(ticket: CaptureTicket, pcm: ShortArray, window: FinishWindow, note: String?) {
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
                // Stop may beat preload. Only a proven memory failure of the original
                // pin can keep this exact PCM for one final, worker-owned attempt.
                ticket.unavailable?.let {reason->
                    val local=recognizer as? LocalSpeech
                    val recovered=local!=null&&ticket.memoryRetry.resume(ticket.options.modelId,{!ticket.cancelled}){failure->
                        local.prepareAfterPressure(ticket.recognitionOptions,failure){!ticket.cancelled}
                    }
                    if(!recovered){
                        if(ticket.cancelled)return@execute
                        if(!attemptBackup(ticket,pcm,window,note,reason))complete(ticket,reason,failed=true)
                        return@execute
                    }
                    ticket.unavailable=null
                }
                val ready = decoder.finalResult(ticket, pcm, window) ?: return@execute
                if(ready.text==null&&attemptBackup(ticket,pcm,window,note,context.getString(ly.anoma.hex.R.string.voice_decode_error,
                    ly.anoma.hex.own.Models.nameFor(context,ticket.activeOptions.modelId))))return@execute
                deliver(ticket, ready, note)
            } catch (error: ly.anoma.hex.own.SpeechUnavailable) {
                if(!attemptBackup(ticket,pcm,window,note,error.reason)){
                    ticket.unavailable=if(ticket.backup.used&&ticket.backup.initialReason!=null)backupFailed(ticket.backup.initialReason,ticket.activeOptions.modelId,error.reason)else error.reason
                    complete(ticket,ticket.unavailable,failed=true)
                }
            } catch (_: UnsatisfiedLinkError) {
                val reason=context.getString(ly.anoma.hex.R.string.voice_load_error,ly.anoma.hex.own.Models.nameFor(context,ticket.activeOptions.modelId))
                if(!attemptBackup(ticket,pcm,window,note,reason))complete(ticket,if(ticket.backup.used&&ticket.backup.initialReason!=null)backupFailed(ticket.backup.initialReason,ticket.activeOptions.modelId,reason)else "Speech model unavailable",failed=true)
            } catch (_: Throwable) {
                complete(ticket, "Couldn’t transcribe. Try again.", failed = true)
            } finally {
                decoding = null
            }
        }
    }

    // Transient exclusive audio focus pauses/ducks media while listening, VOICE_RECOGNITION selects Android's
    // speech input path, and API 31 setCommunicationDevice routes connected Bluetooth HFP/BLE headsets.
    // Capture dies before inference starts. No audio or transcript is written to storage.
    @SuppressLint("MissingPermission")
    private fun record(ticket: CaptureTicket) {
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
        var legacySco = false
        val record = AudioRecord.Builder()
            .apply { if (android.os.Build.VERSION.SDK_INT >= 31) ticket.audio?.let { setContext(it) } }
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
                val btComm = if (android.os.Build.VERSION.SDK_INT >= 31) runCatching {
                    audioManager?.availableCommunicationDevices?.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    }
                }.getOrNull() else null
                if (btComm != null) {
                    routedBt = runCatching { audioManager?.setCommunicationDevice(btComm) == true }.getOrDefault(false)
                    runCatching {
                        audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        }?.let(record::setPreferredDevice)
                    }
                } else if (android.os.Build.VERSION.SDK_INT < 31) {
                    // The older documented SCO route is requested only for a connected headset and this explicit take.
                    // Retire only a SCO route that we started, never one already in use before dictation.
                    @Suppress("DEPRECATION") runCatching {
                        val headset = audioManager?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                        if (headset != null && audioManager != null) {
                            if (!audioManager.isBluetoothScoOn && audioManager.isBluetoothScoAvailableOffCall) {
                                audioManager.startBluetoothSco(); legacySco = true
                            }
                            record.setPreferredDevice(headset)
                        }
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
                ticket.measurement?.event("microphone opened")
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
                    ticket.measurement?.stopped(SpeechMeasurement.Stop.AudioReadEnded)
                    if (count > 0) break
                    error("AudioRecord returned 0")
                }
                if (n < 0) {
                    ticket.measurement?.stopped(SpeechMeasurement.Stop.AudioReadError)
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
                    if (end.reached(edges, count)) { if (ticket.tickAt == 0L) ticket.tickAt = System.nanoTime(); ticket.measurement?.stopped(SpeechMeasurement.Stop.SpeechEnd);break }
                }
                val now = SystemClock.elapsedRealtime()
                if (!ticket.finish && !ticket.looking && decoding == null && edges.first >= 0) {
                    decoder.considerPreview(ticket, pcm, count, edges, now, rate)
                }
                if (now - lastUpdate >= 75) {
                    lastUpdate = now
                    main.post { if (active === ticket && !ticket.finish && phase == SpeechPhase.Listening) meter(rms.toFloat()) }
                }
            }
            // Stop the audio source first. Model work can run concurrently with
            // releasing AudioRecord, Bluetooth routing and audio focus.
            ticket.drainedAt = System.nanoTime()
            if(silenced)ticket.measurement?.stopped(SpeechMeasurement.Stop.Muted)
            else if(count==most)ticket.measurement?.stopped(SpeechMeasurement.Stop.Limit)
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            ticket.stoppedAt = System.nanoTime()
            ticket.measurement?.event("microphone closed",mapOf("recordedMs" to count.toLong()/16L))
            if (ticket.cancelled) return
            ticket.unavailable?.let { if(!ticket.memoryRetry.pending&&!ticket.backup.pending){complete(ticket,it,failed = true); return} }
            val edges = monitor.edges
            val window = FinishWindow.final(edges.first, edges.last, count)
            ticket.finalWindow = window
            if (ticket.runningWindow != window || silenced || ticket.cancelled) decoder.stopLooking(ticket)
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
            if (ticket.finalWindow == null) decoder.stopLooking(ticket)
            // Delivery may already be queued. A cleanup error must not post a second result.
            runCatching { if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop() }
            runCatching { record.release() }
            if (routedBt && android.os.Build.VERSION.SDK_INT >= 31) runCatching { audioManager?.clearCommunicationDevice() }
            if (legacySco) @Suppress("DEPRECATION") runCatching { audioManager?.stopBluetoothSco() }
            if (hasFocus) runCatching { audioManager?.abandonAudioFocusRequest(focusRequest) }
        }
    }

    private fun noSpeech(ticket: CaptureTicket) {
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
    private fun finishRecording(ticket: CaptureTicket, pcm: ShortArray, window: FinishWindow, note: String?,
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
                ticket.measurement?.note(SpeechMeasurement.Work.ExactPreviewReused)
                deliver(ticket, prepared.ready, note)
            }
            else -> transcribe(ticket, pcm, window, note)
        }
    }
}

/** A dictation stops by itself after this long. */
private const val MOST_MINUTES = 10
