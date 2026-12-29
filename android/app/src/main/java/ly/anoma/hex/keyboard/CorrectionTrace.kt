package ly.anoma.hex.keyboard

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Main-thread only. No strings, cursor positions, editor identities or per-key events enter the buffer. */
internal object CorrectionTrace {
    enum class Reason {
        PICK_ADVANCE, PICK_INSERT, PICK_HOLD, PICK_UNVERIFIED, STALE_OFFER,
        ACCEPTED_SPACE_CONSUMED, MANUAL_PERIOD, MARK_HOLD, MARK_PAD, MARK_UNCHANGED,
        CORRECTION_ON_SPACE, CORRECTION_ON_MARK
    }
    private data class Decision(val order: Int, val field: Int, val action: Int, val reason: Reason,
                                val correct: Boolean, val spacing: Boolean, val touch: Boolean)
    private val rows = ArrayDeque<Decision>()
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val expire = Runnable { stop() }
    private var field = 0
    private var sequence = 0
    private var action = 0
    private var lastRevision: Int? = null
    var active by mutableStateOf(false)
        private set
    var count by mutableStateOf(0)
        private set

    fun start() {
        stop()
        active = true
        handler.postDelayed(expire, 10 * 60_000L)
    }

    fun stop() {
        handler.removeCallbacks(expire)
        active = false
        rows.clear()
        count = 0
        sequence = 0
        action = 0
        field = 0
        lastRevision = null
    }

    fun changeField() { lastRevision = null }

    fun record(revision: Int, reason: Reason, correct: Boolean, spacing: Boolean, touch: Boolean) {
        if (!active) return
        if (lastRevision == null) field++
        if (lastRevision != revision) action++
        lastRevision = revision
        if (rows.size == 128) rows.removeFirst()
        rows.addLast(Decision(++sequence, field, action, reason, correct, spacing, touch))
        count = rows.size
    }

    fun preview() = buildString {
        appendLine("order field action reason autocorrect punctuation adaptive")
        for (r in rows) appendLine("${r.order} ${r.field} ${r.action} ${r.reason} ${r.correct} ${r.spacing} ${r.touch}")
    }
}
