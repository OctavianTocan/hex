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
    private var responseKind = "none"
    val phraseProbe=ly.anoma.hex.own.PhraseProbe()
    init { lineage("request") }
    private fun lineage(result:String,details:Map<String,Long> = emptyMap()) =
        KeyboardStats.event(session,"Phrase lineage",source,result,KeyboardStats.now()-requested,language,id,details,settings)
    @Synchronized fun ineligible(reason:String){if(!decided)lineage("ineligible $reason")}

    private var started = false

    @Synchronized fun start(model:String="Word completion") {
        if (decided || shown != 0L) return
        // A failed phrase lookup can still yield a normal word ending for the same edit.
        started = true
        finished = false
        responseKind="running";source=model
        began = KeyboardStats.now()
        lineage("model started")
    }

    @Synchronized fun response(model: String, result: String, queue: Long = 0) {
        if (finished || decided) return
        finished = true;responseKind=result
        source = model
        KeyboardStats.event(session, "Prediction", model, result, KeyboardStats.now() - began,
            language, id, settings = settings, details = mapOf("queueMs" to queue))
        lineage("model $result",mapOf("queueMs" to queue,"workMs" to (KeyboardStats.now()-began-queue).coerceAtLeast(0))+phraseProbe.snapshot())
    }

    /** The chosen model was asked and gave nothing. Another one may still answer this run. */
    @Synchronized fun refused(model: String, reason: String) = KeyboardStats.event(session, "Refusal", model, reason,
        KeyboardStats.now() - began, language, id, settings = settings)

    @Synchronized fun show(suffix: String) {
        if (shown != 0L || decided) return
        shown = KeyboardStats.now()
        lineage("first actual draw",mapOf("characters" to suffix.length.toLong()))
        KeyboardStats.event(session, "Time to preview", source, "shown", shown - requested, language, id,
            mapOf("characters" to suffix.length.toLong()), settings)
    }

    @Synchronized fun close(result: String) {
        if (decided) return
        if(shown==0L&&started&&!finished)response(source,"superseded")
        decided = true
        lineage("terminal $result",mapOf("modelStarted" to if(started)1L else 0L,"modelCandidate" to if(responseKind=="candidate")1L else 0L,
            "drawn" to if(shown>0)1L else 0L,"visibleMs" to if(shown>0)KeyboardStats.now()-shown else 0L))
        if (shown > 0) KeyboardStats.event(session, "Choice", source, result, language = language, id = id,
            settings = settings, details = mapOf("visibleMs" to KeyboardStats.now() - shown))

    }

    fun undone() = KeyboardStats.event(session, "Correction", source, "backspace after accept", language = language, id = id, settings = settings)
}
