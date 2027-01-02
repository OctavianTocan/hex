package ly.anoma.hex.keyboard

import android.view.View
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.PhoneWriter

/** Ghost text belongs to the field. The three ordinary suggestions remain usable throughout. */
internal class InlinePredictions(private val host: View, private val ime: HexKeyboard, private val preview: DraftPreview) {
    private val moves = Moves.of(host.context)
    @Volatile private var revision = 0
    private var edit = -1
    private var anchor = -1
    private var acceptVisible: (() -> Boolean)? = null
    private var pending: Runnable? = null
    private var run: PredictionRun? = null
    private var acceptedRun: PredictionRun? = null
    private var waitingForSpace = false
    private fun show(suffix: String, provider: String = PhoneWriter.ghost.value) {
        val record = run
        val at = revision
        preview.show(suffix, false, displayed = {
            if (revision == at) {
                PhoneWriter.ghost.value = provider
                record?.show(suffix)
            }
        },
            canAccept = !waitingForSpace)
    }
    fun atRest() {
        if (acceptVisible != null || pending != null || !moves.phrases || !moves.idlePredictions) return
        val token = ime.engine.predictions.restToken() ?: return
        if (token.isEmpty()) schedule() else if (edit != ime.engine.editRevision || anchor != ime.engine.selectionStart)
            completion(token, "")
    }

    // Only the current field learns. One disagreement can be a typo. Two retire an offer.
    // Keep bounded counts of model phrases, never the text before them or a saved history.
    private val feedback = LinkedHashMap<String, Int>()
    private class Offer(val typed: String, val phrase: String, val revision: Int, val anchor: Int)
    private var offer: Offer? = null
    private var matching: Offer? = null
    private var accepted: Offer? = null

    fun newField() {
        clear()
        feedback.clear()
        acceptedRun = null
        accepted = null
        matching = null
    }

    private fun vote(phrase: String, delta: Int) {
        feedback[phrase] = ((feedback[phrase] ?: 0) + delta).coerceIn(-2, 1)
        if (feedback.size > 32) feedback.remove(feedback.keys.first())
    }

    fun beforeKey(letter: String?) {
        val engine = ime.engine
        matching = null
        val last = accepted
        val earlier = acceptedRun
        acceptedRun = null
        accepted = null
        if (letter == null) {
            if (last != null && engine.editRevision == last.revision && engine.selectionStart == last.anchor) {
                vote(last.phrase, -2)
                earlier?.undone()
            }
            if (preview.visiblePrediction) run?.close("backspace")
            return
        }
        val visible = offer ?: return
        if (!preview.visiblePrediction || engine.editRevision != visible.revision || engine.selectionStart != visible.anchor) return
        if (visible.phrase.startsWith(visible.typed + letter, ignoreCase = true)) {
            matching = visible
            run?.close(if (letter == " ") "typed space" else "matched next letter")
        } else {
            vote(visible.phrase, -1)
            run?.close("diverged")
        }
    }

    fun acceptSpace(): Boolean {
        val accept = acceptVisible ?: return false
        if (waitingForSpace || !moves.acceptSpace || !moves.phrases || !preview.visiblePrediction ||
            anchor != ime.engine.selectionStart || edit != ime.engine.editRevision) return false
        val visible = offer
        val input = ime.currentInputConnection?.takeIf { ime.editorPreview.predicting }
        val clicked = run
        run = null
        input?.beginBatchEdit()
        val done = try {
            clear()
            accept()
        } finally { input?.endBatchEdit() }
        clicked?.close(if (done) "accepted" else "stale")
        if (done && visible != null) {
            acceptedRun = clicked
            vote(visible.phrase, 1)
            accepted = Offer("", visible.phrase, ime.engine.editRevision, ime.engine.selectionStart)
        }
        return done
    }

    private fun queue(delay: Long, work: (Int) -> Unit) {
        clear()
        if (!moves.phrases) return
        run = ime.engine.predictions.measurePrediction()
        val at = revision
        edit = ime.engine.editRevision
        anchor = ime.engine.selectionStart
        pending = Runnable {
            pending = null
            if (at == revision && host.isShown && moves.phrases && edit == ime.engine.editRevision &&
                anchor == ime.engine.selectionStart) work(at)
        }.also { host.postDelayed(it, delay) }
    }

    /** Advance an already visible suffix immediately when the user types through it.
     * A normal inter-word Space still belongs to typing until the hint appears. */
    private fun advance(typed: String, phrase: String, required: String = typed): Boolean {
        if (!moves.phrases || !moves.phraseCompose || !host.isShown || !phrase.startsWith(typed, true)) return false
        val rest = phrase.drop(typed.length)
        val accept = ime.engine.predictions.following(typed, rest, required) ?: return false
        clear()
        edit = ime.engine.editRevision
        anchor = ime.engine.selectionStart
        offer = Offer(typed, phrase, edit, anchor)
        acceptVisible = accept
        waitingForSpace = rest.startsWith(" ")
        run = ime.engine.predictions.measurePrediction()
        run?.start("Continuation")
        run?.response("Continuation", "candidate")
        show(rest)
        if (waitingForSpace) {
            val at = revision
            pending = Runnable {
                pending = null
                if (at == revision && host.isShown && moves.phrases && preview.visiblePrediction &&
                    edit == ime.engine.editRevision && anchor == ime.engine.selectionStart) {
                    waitingForSpace = false
                    show(rest)
                }
            }.also { host.postDelayed(it, maxOf(380L, moves.phrasePause.toLong())) }
        }
        return true
    }

    fun schedule(completed: String = "") {
        // A better ranking of the same three suggestions isn't another keystroke. Keep the
        // original deadline, in-flight inference and any preview the user is already reading.
        if (edit == ime.engine.editRevision && anchor == ime.engine.selectionStart) return
        val prior = matching
        if (completed.isEmpty() && prior != null && prior.typed.isNotEmpty() &&
            ime.engine.editRevision == prior.revision + 1 && ime.engine.selectionStart == prior.anchor + 1) {
            val prefix = prior.typed + " "
            if (prior.phrase.startsWith(prefix, true) && advance("", prior.phrase.drop(prefix.length), prefix)) return
        }
        val pause = moves.phrasePause.toLong()
        // An ordinary Space must stay ordinary at natural typing speeds. Only
        // offer the next words after an actual pause on a completed word.
        val wait = if (completed.isNotEmpty()) maxOf(380L, pause) else pause
        val showAfter = android.os.SystemClock.uptimeMillis() + wait
        // Start inference during the pause. Give fast typists a chance to cancel expensive work.
        queue(when {
            completed.isNotEmpty() -> wait - 45L
            moves.phraseModel == 0 -> 0L
            else -> minOf(pause, 40L)
        }) { at ->
            ime.engine.predictions.predictPhrase(run, moves.phraseLength, moves.phraseThreshold, moves.phraseModel, moves.sentenceStarts, showAfter, completed, { at == revision }) { phrase, accept ->
                if (at == revision && host.isShown && moves.phrases && anchor == ime.engine.selectionStart) {
                    if ((feedback[phrase] ?: 0) <= -2) return@predictPhrase
                    acceptVisible = accept
                    offer = Offer("", phrase, edit, anchor)
                    show(phrase,ime.engine.predictions.phraseProvider)
                }
            }
        }
    }

    fun completion(typed: String, suffix: String) {
        val partial = moves.phraseModel == 0 && typed.length in 1..16
        val prior = matching
        val carry = prior?.phrase?.takeIf {
            partial && typed.length == prior.typed.length + 1 && typed.startsWith(prior.typed) &&
                ime.engine.editRevision == prior.revision + 1 && ime.engine.selectionStart == prior.anchor + 1
        }
        if (offer?.typed == typed && edit == ime.engine.editRevision && anchor == ime.engine.selectionStart) return
        if (carry != null && advance(typed, carry)) return
        if (moves.phrases && moves.idlePredictions && ime.engine.predictions.completedToken(typed)) {
            schedule(typed)
            return
        }
        if (!partial && suffix.isBlank()) return clear()
        val pause = moves.phrasePause.toLong()
        val deadline = android.os.SystemClock.uptimeMillis() + pause
        queue(if (partial) 0L else minOf(100L, pause)) { at ->
            fun ordinary() {
                if (suffix.isBlank() || at != revision || !host.isShown || !moves.phrases ||
                    anchor != ime.engine.selectionStart || (feedback[typed + suffix] ?: 0) <= -2) return
                acceptVisible = ime.engine.predictions.completion(typed, suffix) ?: return
                offer = Offer(typed, typed + suffix, edit, anchor)
                run?.start()
                run?.response("Word completion", "candidate")
                show(suffix,"Word completion")
            }
            if (!partial) return@queue ordinary()
            val started = ime.engine.predictions.predictSuffix(run, moves.sentenceStarts, typed, moves.phraseLength, moves.phraseThreshold, deadline, carry, { at == revision }) { rest, accept ->
                if (at == revision && host.isShown && moves.phrases && anchor == ime.engine.selectionStart) {
                    val full = typed + rest
                    // An explicit miss or rejection leaves the strip usable without
                    // turning its first word into an unscored inline prediction.
                    if (rest.isNotEmpty() && (feedback[full] ?: 0) > -2) {
                        offer = Offer(typed, full, edit, anchor)
                        acceptVisible = accept
                        show(rest,"h4x Context · word completion")
                    }
                }
            }
            if (!started && suffix.isNotBlank()) {
                pending = Runnable { ordinary() }.also {
                    host.postDelayed(it, minOf(100L, pause))
                }
            }
        }
    }

    fun selectionMoved(start: Int, end: Int) {
        if (start != end || start != anchor) clear()
    }

    fun clear() {
        revision++
        waitingForSpace = false
        run?.close("dismissed")
        run = null
        offer = null
        if (edit >= 0) PhoneWriter.stopPrediction()
        edit = -1
        anchor = -1
        pending?.let(host::removeCallbacks)
        pending = null
        if (acceptVisible != null) {
            acceptVisible = null
            preview.clear()
        }
    }
}
