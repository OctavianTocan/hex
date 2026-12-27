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

    fun acceptSpace(): Boolean {
        val accept = acceptVisible ?: return false
        if (!moves.acceptSpace || !moves.phrases || !preview.visiblePrediction ||
            anchor != ime.engine.selectionStart || edit != ime.engine.editRevision) return false
        clear()
        return accept()
    }

    private fun queue(delay: Long, work: (Int) -> Unit) {
        clear()
        if (!moves.phrases) return
        val at = revision
        edit = ime.engine.editRevision
        anchor = ime.engine.selectionStart
        pending = Runnable {
            pending = null
            if (at == revision && host.isShown && moves.phrases && edit == ime.engine.editRevision &&
                anchor == ime.engine.selectionStart) work(at)
        }.also { host.postDelayed(it, delay) }
    }

    fun schedule() {
        // A better ranking of the same three suggestions isn't another keystroke. Keep the
        // original deadline, in-flight inference and any preview the user is already reading.
        if (edit == ime.engine.editRevision && anchor == ime.engine.selectionStart) return
        val pause = moves.phrasePause.toLong()
        val showAfter = android.os.SystemClock.uptimeMillis() + pause
        // Start inference during the pause. Give fast typists a chance to cancel expensive work.
        queue(minOf(pause, 40L)) { at ->
            ime.engine.predictPhrase(moves.phraseLength, moves.phraseThreshold, moves.phraseModel, showAfter, { at == revision }) { phrase, accept ->
                if (at == revision && host.isShown && moves.phrases && anchor == ime.engine.selectionStart) {
                    acceptVisible = accept
                    preview.show(phrase, false, phrase = true)
                }
            }
        }
    }

    fun completion(typed: String, suffix: String) {
        if (suffix.isBlank()) return clear()
        queue(minOf(100L, moves.phrasePause.toLong())) {
            acceptVisible = ime.engine.completion(typed, suffix) ?: return@queue
            preview.show(suffix, false)
        }
    }

    fun selectionMoved(start: Int, end: Int) {
        if (start != end || start != anchor) clear()
    }

    fun clear() {
        revision++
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
