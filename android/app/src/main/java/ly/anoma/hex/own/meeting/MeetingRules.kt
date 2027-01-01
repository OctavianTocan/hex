package ly.anoma.hex.own

import java.io.File
import java.io.RandomAccessFile

/** What a meeting's recorder decides, without Android: when the microphone is open, where silence is filled in, where the
 * sound is cut for the speech model and what a crash leaves behind. */
internal object MeetingRules {
    const val RATE = 16_000
    const val HEADER = 44L
    /** It stops by itself after this long, and says so [WARN_MS] before. */
    const val MOST_MS = 4 * 60 * 60_000L
    const val WARN_MS = 10 * 60_000L
    const val START_ROOM = 500_000_000L
    const val STOP_ROOM = 200_000_000L
    /** The model is woken once this much new sound waits, or at the end. */
    const val BATCH = RATE * 60L * 3
    /** One piece for the model, cut where it is quietest in its last third. */
    const val PIECE = RATE * 30
    /** While somebody reads along: shorter pieces, and each at once. */
    const val LIVE_PIECE = RATE * 12
    /** A screen that is gone without a word no longer counts. */
    const val WATCH_MS = 15_000L
    /** Dictation stops after 10 minutes; a keyboard that crashed meanwhile never says it is done. */
    const val DICTATION_MS = 11 * 60_000L

    /** Why the microphone is closed for now. Each one ends only its own pause. */
    enum class Hold { Person, Dictation, Unknown }
    data class Control(val holds: Set<Hold> = emptySet(), val stopping: Boolean = false) {
        val open get() = holds.isEmpty() && !stopping
        fun hold(why: Hold) = if (stopping) this else copy(holds = holds + why)
        fun release(why: Hold) = if (why == Hold.Unknown) this else copy(holds = holds - why)
        /** Nothing starts it again. */
        fun stop() = Control(stopping = true)
    }

    /** How many samples of silence come before a block of [size], so that the file keeps the meeting's own time. [written]
     * are in it, [now] is how many there would be without any gap. While the microphone runs only a second or more counts,
     * as blocks come in bursts; one that was just opened really did miss what is missing. */
    fun gap(written: Long, size: Int, now: Long, reopened: Boolean): Long {
        val missing = now - written - size
        return if (missing >= if (reopened) RATE / 50 else RATE) missing else 0
    }

    /** Where the piece that starts at [from] ends, or -1 to wait for more. [quietest] finds the best cut between two places. */
    fun cut(from: Long, committed: Long, ending: Boolean, piece: Int = PIECE, quietest: (Long, Long) -> Long): Long = when {
        committed - from > piece -> quietest(from + piece * 2L / 3, from + piece).coerceIn(from + piece * 2L / 3, from + piece)
        ending && committed > from -> committed
        else -> -1
    }

    /** Middle of the quietest 200 ms, sampled every 20 ms. Keep the first
     * tied window, exactly as the former full-window scan did. */
    fun quietest(pcm:ShortArray):Int {
        val wide=RATE/5;val step=RATE/50
        if(pcm.size<wide)return wide/2
        var sum=0L
        for(k in 0 until wide)sum+=Math.abs(pcm[k].toInt())
        var best=sum;var at=0
        for(i in step..pcm.size-wide step step){
            // Every neighboring window overlaps by 90%. Remove exactly the
            // exiting samples and add the new samples; integer sums do not
            // accumulate floating-point error or change equal-energy ties.
            for(k in i-step until i)sum-=Math.abs(pcm[k].toInt())
            for(k in i+wide-step until i+wide)sum+=Math.abs(pcm[k].toInt())
            if(sum<best){best=sum;at=i}
        }
        return at+wide/2
    }

    /** The caller owns [pcm] and does not use it after handing the segment
     * to speech decoding. Use it unchanged if the complete sufficiently
     * long segment is selected; otherwise allocate the padded range once. */
    fun speechSamples(pcm:ShortArray,from:Int,to:Int):ShortArray {
        require(from in 0..to&&to<=pcm.size)
        val count=to-from
        if(from==0&&to==pcm.size&&count>=RATE)return pcm
        return ShortArray(maxOf(count,RATE)).also{pcm.copyInto(it,0,from,to)}
    }

    fun header(bytes: Long): ByteArray {
        val size = bytes.coerceIn(0, 0xFFFF_FFFFL - 36)
        val out = java.nio.ByteBuffer.allocate(HEADER.toInt()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt((size + 36).toInt()).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(size.toInt())
        return out.array()
    }

    /** Makes a file that a crash left open whole again by its length. Returns its samples. */
    fun repair(file: File): Long {
        if (!file.exists()) return 0
        RandomAccessFile(file, "rw").use {
            val samples = ((it.length() - HEADER) / 2).coerceAtLeast(0)
            it.setLength(HEADER + samples * 2)
            it.seek(0); it.write(header(samples * 2)); it.fd.sync()
            return samples
        }
    }

    /** One finished piece of a transcript, in samples; [text] is empty where nobody spoke. */
    data class Line(val from: Long, val to: Long, val text: String)
    /** The lines that hold after a crash: each follows on from the one before, and the first broken one ends them. */
    fun whole(lines: List<Line?>): List<Line> {
        val kept = ArrayList<Line>()
        for (line in lines) {
            if (line == null || line.from != (kept.lastOrNull()?.to ?: 0L) || line.to <= line.from) break
            kept += line
        }
        return kept
    }

    /** What one person said without another in between, in ms. */
    data class Turn(val from: Long, val to: Long, val who: Int, val text: String? = null)
    /** The turns to read: in order, one after the other, a person's own pauses inside them. Where two speak at once the longer
     * one keeps the moment, and what is left shorter than a word is nobody's turn. Long ones are cut, as a model hears half a
     * minute well. */
    fun turns(found: List<Turn>): List<Turn> {
        val out = ArrayList<Turn>()
        for (next in found.filter { it.to > it.from }.sortedWith(compareBy({ it.from }, { it.to }))) {
            val last = out.lastOrNull()
            when {
                last == null -> out += next
                last.who == next.who && next.from - last.to <= PAUSE_MS -> out[out.lastIndex] = last.copy(to = maxOf(last.to, next.to))
                next.to <= last.to -> Unit
                next.from >= last.to -> out += next
                next.to - next.from > last.to - last.from && next.from > last.from -> { out[out.lastIndex] = last.copy(to = next.from); out += next }
                else -> out += next.copy(from = last.to)
            }
        }
        // Leaving a short one out can bring two of the same person together.
        val joined = ArrayList<Turn>()
        for (turn in out.filter { it.to - it.from >= SHORT_MS }) {
            val last = joined.lastOrNull()
            if (last != null && last.who == turn.who && turn.from - last.to <= PAUSE_MS) joined[joined.lastIndex] = last.copy(to = turn.to) else joined += turn
        }
        return joined.flatMap { turn ->
            val pieces = ((turn.to - turn.from + TURN_MS - 1) / TURN_MS).toInt()
            List(pieces) { i -> turn.copy(from = turn.from + (turn.to - turn.from) * i / pieces, to = turn.from + (turn.to - turn.from) * (i + 1) / pieces) }
        }
    }
    private const val PAUSE_MS = 1_500L
    private const val SHORT_MS = 400L
    private const val TURN_MS = 30_000L

    fun clock(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }
}
