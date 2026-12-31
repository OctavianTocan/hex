package ly.anoma.hex.keyboard

/** One explicitly requested, completed audio attachment. Prefer the original editor's advertised rich-content route.
 * If it rejects the attachment or does not advertise support, the same tap may open a chooser only while that editor
 * remains active. A completed handoff and a synchronous reentry never launch a second destination. */
internal class AudioDelivery {
    enum class Result { Ignored, Stale, Inserted, Shared, Failed }
    private var delivering = false
    private var finished = false
    val available get() = !delivering && !finished
    private fun retire(result: Result): Result { finished = true; return result }

    fun route(supported: Boolean, active: () -> Boolean, commit: () -> Boolean, share: () -> Boolean): Result {
        if (!available) return Result.Ignored
        delivering = true
        return try {
            when {
                !active() -> retire(Result.Stale)
                supported && commit() -> retire(Result.Inserted)
                !active() -> retire(Result.Stale)
                share() -> retire(Result.Shared)
                !active() -> retire(Result.Stale)
                else -> Result.Failed
            }
        } finally { delivering = false }
    }
}
