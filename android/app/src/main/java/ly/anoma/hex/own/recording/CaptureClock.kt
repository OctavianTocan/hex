package ly.anoma.hex.own

/** A recording's own clock: a real pause excludes the paused interval, and stopping is absorbing. */
internal class CaptureClock(private val began: Long) {
    enum class State { Recording, Paused, Stopped }
    private var heldAt: Long? = null
    private var heldFor = 0L
    private var endedAt: Long? = null
    val state: State @Synchronized get() = when {
        endedAt != null -> State.Stopped
        heldAt != null -> State.Paused
        else -> State.Recording
    }
    @Synchronized fun elapsed(now: Long) = ((endedAt ?: heldAt ?: now) - began - heldFor).coerceAtLeast(0L)
    @Synchronized fun pause(now: Long): Boolean {
        if (state != State.Recording) return false
        heldAt = now.coerceAtLeast(began + heldFor)
        return true
    }
    @Synchronized fun resume(now: Long): Boolean {
        val at = heldAt ?: return false
        if (state != State.Paused) return false
        heldFor += (now - at).coerceAtLeast(0L)
        heldAt = null
        return true
    }
    @Synchronized fun stop(now: Long): Long {
        if (endedAt == null) endedAt = heldAt ?: now.coerceAtLeast(began + heldFor)
        return elapsed(now)
    }
}
