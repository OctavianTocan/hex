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
    enum class Hold { Person, Dictation }
    data class Control(val holds: Set<Hold> = emptySet(), val stopping: Boolean = false) {
        val open get() = holds.isEmpty() && !stopping
        fun hold(why: Hold) = if (stopping) this else copy(holds = holds + why)
        fun release(why: Hold) = copy(holds = holds - why)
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

    fun clock(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }
}
