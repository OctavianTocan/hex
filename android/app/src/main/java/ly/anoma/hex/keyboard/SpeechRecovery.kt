package ly.anoma.hex.keyboard

import android.os.Handler
import ly.anoma.hex.speech.SpeechOptions

internal class SpeechRecovery(private val main: Handler, private val offer: () -> Unit, expire: () -> Unit) {
    private companion object {
        /** How long a dictation whose field went away waits, in memory only, to be offered. */
        const val KEPT_MS = 120_000L
    }

    /** A dictation whose field went away, held in memory only for [KEPT_MS], never written to disk, the clipboard or a
     * log. The strip offers it once, in a field of the same app that isn't a password one; it goes when inserted,
     * dismissed, when that showing ends, or after [KEPT_MS]. Several join in the order they were spoken. */
    class Kept(val text: String, val heard: String, val options: SpeechOptions, val app: String) {
        var offered = false
    }
    var current: Kept? = null
        private set
    private val forgetKept = Runnable { expire() }
    fun keep(text: String, heard: String, options: SpeechOptions, app: String?, offerNow:Boolean=true) {
        if (app == null) return
        val earlier = current?.takeIf { it.app == app }
        current = Kept(earlier?.let { it.text + " " + text } ?: text, earlier?.let { it.heard + " " + heard } ?: heard,
            options.copy(mayLearn = options.mayLearn && earlier?.options?.mayLearn != false,measurement=null), app)
        main.removeCallbacks(forgetKept)
        main.postDelayed(forgetKept, KEPT_MS)
        if(offerNow)offer()
    }

    fun clear(): Boolean {
        val had = current != null
        current = null
        main.removeCallbacks(forgetKept)
        return had
    }
}
