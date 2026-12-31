package ly.anoma.hex.own

/** Main-thread authorization for one explicit, visible reader. A late start/stop cannot belong to another reader. */
internal class PlaybackRules(seed: Long = 0L) {
    enum class Phase { Empty, Opening, Ready }
    var ticket = 0L; private set
    var phase = Phase.Empty; private set
    private var next = seed
    fun open(): Long { ticket = ++next; phase = Phase.Opening; return ticket }
    fun owns(value: Long) = value != 0L && ticket == value && phase != Phase.Empty
    fun started(value: Long) = owns(value) && phase == Phase.Ready
    fun ready(value: Long): Boolean {
        if (!owns(value) || phase != Phase.Opening) return false
        phase = Phase.Ready; return true
    }
    fun close(value: Long): Boolean {
        if (!owns(value)) return false
        ticket = 0; phase = Phase.Empty; return true
    }
}

/** A bounded no-progress clock for actual queued PCM or repeated zero writes. Synthesis gaps and explicit pauses are not stalls. */
internal class PlaybackWatch(private val limit: Long = 4_000L) {
    companion object { fun spoken(head: Long, firstVoiceFrame: Long) = firstVoiceFrame >= 0L && head > firstVoiceFrame }
    private var last = -1L
    private var since = -1L
    fun reset() { last = -1; since = -1 }
    fun stalled(now: Long, progress: Long, waiting: Boolean): Boolean {
        if (!waiting) { reset(); return false }
        if (progress != last || since < 0 || now < since) { last = progress; since = now; return false }
        return now - since >= limit
    }
}
