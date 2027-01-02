package ly.anoma.hex.speech

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import java.util.concurrent.Executor

/** One serial decoder for both previews and final results. Publication is rechecked on the main thread. */
internal class CaptureDecoder(
    private val context: Context,
    private val recognizer: Recognizer,
    private val transcriber: Executor,
    private val main: Handler,
    private val isRecording: (CaptureTicket) -> Boolean,
    private val isOnlyPending: (CaptureTicket) -> Boolean,
    private val partly: (String, Int) -> Unit,
) {
    /** Called on the recording thread only when no final decode is in progress. */
    fun considerPreview(ticket: CaptureTicket, pcm: ShortArray, count: Int, edges: SpeechEdges, now: Long, rate: Int) {
        if(ticket.unavailable!=null)return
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

    /** Called on the serial worker after model preparation. Null means the take was cancelled. */
    fun finalResult(ticket: CaptureTicket, pcm: ShortArray, window: FinishWindow): PreparedSpeech? {
        // This serial worker has now drained the last preview, even if it
        // finished after Stop. Only allocate a second PCM buffer on a miss.
        val preview = ticket.preview?.takeIf { it.window == window }
        ticket.preview = null
        if(preview!=null)ticket.measurement?.note(SpeechMeasurement.Work.ExactPreviewReused)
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
            val result = if (prefix == null) {ticket.measurement?.note(SpeechMeasurement.Work.FinalFullDecode);read(window)} else {
                ticket.measurement?.note(SpeechMeasurement.Work.FinalTailDecode)
                val last = runCatching { read(tail) }.getOrNull()
                if (ticket.cancelled) return null
                if (last == null || last.text.isNullOrBlank() ||
                    !compatible(prefix,last) || last.text.trim().replace(LEADING_NOISE,"").isBlank())
                    {ticket.measurement?.note(SpeechMeasurement.Work.FinalTailRejected);ticket.measurement?.note(SpeechMeasurement.Work.FinalFullDecode);read(window)} else join(prefix,last)
            }
            format(ticket,result)
        }
        ticket.reused = preview != null
        ticket.spent = if (preview != null) preview.spent else recognizer.spent(ticket.job)
        return ready
    }

    private fun format(ticket: CaptureTicket, heard: Heard): PreparedSpeech {
        val options = heard.spoken?.let(ticket.activeOptions::writtenIn) ?: ticket.activeOptions
        return PreparedSpeech(heard, options, heard.text?.let { SpokenText.format(it, options) })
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
    private fun look(ticket: CaptureTicket, pcm: ShortArray, count: Int, speechFrom: Int, prepare: FinishWindow? = null) {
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
        ticket.measurement?.note(SpeechMeasurement.Work.PreviewQueued)
        transcriber.execute {
            try {
                val job = nextDecodeJob()
                ticket.glance = job
                // Set before the check: whoever stops the recording either sees it, or is seen here.
                if (obsolete()) {ticket.measurement?.note(SpeechMeasurement.Work.PreviewObsolete);return@execute}
                ticket.measurement?.note(SpeechMeasurement.Work.PreviewStarted)
                val began = SystemClock.elapsedRealtime()
                val heard = read(ticket,part,part.size,job)
                val took = SystemClock.elapsedRealtime() - began
                ticket.measurement?.note(SpeechMeasurement.Work.PreviewComputeMs,took)
                ticket.early = ticket.early ?: heard.note
                ticket.retry = 0L
                if (prepare != null) ticket.nextPreparation = SystemClock.elapsedRealtime() +
                    (took / 2).coerceIn(250L, 1600L)
                ticket.nextLook = SystemClock.elapsedRealtime() + if (parts) 0L else (took / 3).coerceIn(300L, 1600L)
                if (obsolete()) {ticket.measurement?.note(SpeechMeasurement.Work.PreviewObsolete);return@execute}
                // Noises are named in brackets.
                val said = heard.text.orEmpty().trim().replace(LEADING_NOISE, "").trim()
                if (said.isEmpty()) {
                    ticket.measurement?.note(SpeechMeasurement.Work.PreviewEmpty)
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
                    ticket.measurement?.note(SpeechMeasurement.Work.PrefixSettled)
                    ticket.attemptedEnd = -1
                    ticket.nextPreparation = 0L
                    ticket.scanFrom = 0
                } else if (reusable) {
                    // Format away from the editor, before Stop wherever possible.
                    val ready = format(ticket, combined)
                    if (obsolete()) return@execute
                    ticket.preview = PreparedPreview(window, ready, recognizer.spent(job))
                    ticket.measurement?.note(SpeechMeasurement.Work.ExactPreviewPrepared)
                }
                if (!ticket.live) return@execute
                val all = (if (rolling) "… " else "") + combined.text.orEmpty().trim()
                if (all.isNotEmpty()) main.post {
                    // Settling a prefix can finish after a longer provisional look.
                    // Keep the newer words visible until the tail has caught up.
                    if (isRecording(ticket) && !ticket.finish && !ticket.cancelled && to > ticket.displayedThrough) {
                        ticket.displayedThrough = to
                        partly(all,ticket.field)
                    }
                }
            } catch (_: Throwable) {
                ticket.measurement?.note(SpeechMeasurement.Work.PreviewFailed)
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
    fun stopLooking(ticket: CaptureTicket) { ticket.glance.takeIf { it != 0L }?.let(recognizer::abort) }

    private fun read(ticket:CaptureTicket,pcm:ShortArray,count:Int,job:Long):Heard=
        if((ticket.memoryRetry.recovered||ticket.backup.used)&&ticket.activeOptions.modelId.isNotEmpty()&&recognizer is LocalSpeech)
            recognizer.decodeHeld(pcm,count,ticket.recognitionOptions,job)
        else recognizer.decode(pcm,count,ticket.recognitionOptions,job)

    /** A long dictation is read a minute or less at a time, parted where it was quietest, so it needs no more memory than a
     * short one and no word is cut. */
    private fun decode(ticket: CaptureTicket, pcm: ShortArray, count: Int): Heard {
        // The recovered take has already spent its single final model-load attempt.
        // Decode all parts using that exact held handle; no second reload or pin substitution.
        val limit = ticket.partLimit
        if (count <= limit) return read(ticket,pcm,count,ticket.job)
        val texts = ArrayList<String>()
        var first: Heard? = null; var from = 0
        while (from < count && !ticket.cancelled) {
            var to = count
            if (count - from > limit) to = quietest(pcm, from + limit * 2 / 3, minOf(from + limit,count - SHORTEST))
            // The rest may be too short to be read alone: silence fills it up.
            val part = pcm.copyOfRange(from, to).let { if (it.size < SHORTEST) it.copyOf(SHORTEST) else it }
            val heard = read(ticket,part,part.size,ticket.job)
            // Do not publish a prefix as a complete recording on a failed part.
            val text = heard.text ?: return heard
            if (first == null) first = heard
            text.trim().takeIf { it.isNotEmpty() }?.let(texts::add)
            from = to
            if (from < count && ticket.live && ticket.command == null&&!ticket.backup.used) {
                val recent = texts.lastOrNull() ?: continue
                val through = (ticket.finalWindow?.end ?: count) - count + from
                main.post {
                    // A long final pass may be catching up to a newer rolling
                    // preview. Never rewind the bar or cross into another take.
                    if (through > ticket.displayedThrough && !ticket.cancelled && !ticket.left &&
                        isOnlyPending(ticket)) {
                        ticket.displayedThrough = through
                        partly(recent,ticket.field)
                    }
                }
            }
        }
        // A long pause gives no words and costs only itself; a chosen model without a single one has failed.
        if (ticket.activeOptions.modelId.isNotEmpty() && texts.isEmpty() && !ticket.cancelled)
            throw ly.anoma.hex.own.SpeechUnavailable(context.getString(ly.anoma.hex.R.string.voice_decode_error,
                ly.anoma.hex.own.Models.pinned(context,ticket.activeOptions)?.name ?: ticket.activeOptions.modelId))
        return Heard(texts.joinToString(" "), first?.note, first?.spoken)
    }
}

/** Minimum number of samples in a decoded segment, including padding. */
private const val SHORTEST = 17_600
// A settled phrase can be prepared after four seconds and a safe break
// even if no live words are requested. Rolling tails are never final.
private const val MIN_PREFIX = 16_000 * 4
/** Maximum number of samples to revisit in a rolling preview. */
private const val LOOK = 16_000 * 8
private val LEADING_NOISE = Regex("""^(?:\[[^\]]{1,80}\]\s*)+""")
