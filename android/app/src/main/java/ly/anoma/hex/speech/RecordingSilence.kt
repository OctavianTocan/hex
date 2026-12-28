package ly.anoma.hex.speech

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

internal const val QUIET = 3_200

internal fun speechBreak(pcm: ShortArray, from: Int, end: Int): Int? {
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
internal fun quietest(pcm: ShortArray, from: Int, to: Int): Int {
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
