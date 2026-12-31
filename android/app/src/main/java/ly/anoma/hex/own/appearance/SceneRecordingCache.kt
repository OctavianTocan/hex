package ly.anoma.hex.own

/** Key-only invalidation may reuse a scene recording only at the identical frame and local geometry. */
internal class SceneRecordingCache {
    private var valid = false
    private var revision = 0L
    private var width = 0f
    private var height = 0f
    private var plane = false
    fun matches(frame: Long, w: Float, h: Float, keyPlane: Boolean) =
        valid && revision == frame && width == w && height == h && plane == keyPlane
    fun record(frame: Long, w: Float, h: Float, keyPlane: Boolean) {
        revision = frame; width = w; height = h; plane = keyPlane; valid = true
    }
    fun invalidate() { valid = false }
}

/** Optional aggregate recording costs; no text, touches, per-key timing or editor identity. Only the same active consent
 * and a normal eligible field can contribute. A protected field or revoked consent drops pending data. */
internal class SceneDrawStats(private val scene: BackgroundScene, private val measure: () -> Boolean) {
    private var session: KeyboardStats.Session? = null
    private var since = 0L
    private var recorded = 0L; private var reused = 0L; private var software = 0L; private var micros = 0L
    fun begin(): Long {
        val current = KeyboardStats.consent?.takeIf { measure() }
        if (current !== session) { reset(); session = current }
        if (current == null) return 0L
        return System.nanoTime().also { if (since == 0L) since = it }
    }
    fun end(began: Long, rebuilt: Boolean, fallback: Boolean) {
        if (began == 0L || session == null) return
        if (session !== KeyboardStats.consent || !measure()) { session = null; reset(); return }
        val now = System.nanoTime()
        if (rebuilt) recorded++ else reused++
        if (fallback) software++
        micros += (now - began).coerceAtLeast(0L)/1000L
        if (now - since < 5_000_000_000L) return
        KeyboardStats.event(session,"Background scene",scene.name,"render window",details=mapOf(
            "recordedFrames" to recorded,"reusedFrames" to reused,"softwareFrames" to software,"drawUs" to micros,
            "windowMs" to ((now - since)/1_000_000L)))
        reset()
    }
    private fun reset() { since = 0; recorded = 0; reused = 0; software = 0; micros = 0 }
}
