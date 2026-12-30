package ly.anoma.hex.keyboard

import ly.anoma.hex.own.KeyboardStats

/** One ID joins the winning model response, first visible frame and the decision about that offer. */
internal class PredictionRun(private val session: KeyboardStats.Session, private val language: String,
                             private val settings: ly.anoma.hex.own.PredictionSettings) {
    private val id = KeyboardStats.id()
    private val requested = KeyboardStats.now()
    private var began = requested
    private var source = "Word completion"
    private var shown = 0L
    private var decided = false
    private var finished = false

    private var started = false

    @Synchronized fun start() {
        if (decided || shown != 0L) return
        // A failed phrase lookup can still yield a normal word ending for the same edit.
        started = true
        finished = false
        began = KeyboardStats.now()
    }

    @Synchronized fun response(model: String, result: String, queue: Long = 0) {
        if (finished) return
        finished = true
        source = model
        KeyboardStats.event(session, "Prediction", model, result, KeyboardStats.now() - began,
            language, id, settings = settings, details = mapOf("queueMs" to queue))
    }

    /** The chosen model was asked and gave nothing. Another one may still answer this run. */
    @Synchronized fun refused(model: String, reason: String) = KeyboardStats.event(session, "Refusal", model, reason,
        KeyboardStats.now() - began, language, id, settings = settings)

    @Synchronized fun show(suffix: String) {
        if (shown != 0L || decided) return
        shown = KeyboardStats.now()
        KeyboardStats.event(session, "Time to preview", source, "shown", shown - requested, language, id,
            mapOf("characters" to suffix.length.toLong()), settings)
    }

    @Synchronized fun close(result: String) {
        if (decided) return
        decided = true
        if (shown > 0) KeyboardStats.event(session, "Choice", source, result, language = language, id = id,
            settings = settings, details = mapOf("visibleMs" to KeyboardStats.now() - shown))
        else if (started && !finished) response(source, "superseded")
    }

    fun undone() = KeyboardStats.event(session, "Correction", source, "backspace after accept", language = language, id = id, settings = settings)
}
