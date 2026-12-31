package ly.anoma.hex.keyboard

import kotlin.math.PI
import kotlin.math.sin

/** A next-key cue is purely a visual choice; neither the model's confidence nor the touch targets depends on it. */
internal enum class HintShape { Outline, Tint, Underline, Corners }
internal enum class HintColor { Accent, Ink, Warm, Cool }
internal enum class HintMotion(val durationMs: Long) { Expand(95), Fade(120), Pulse(160), Sweep(175), Still(0) }

internal data class HintLook(
    val shape: HintShape = HintShape.Outline,
    val color: HintColor = HintColor.Accent,
    val motion: HintMotion = HintMotion.Expand,
    val strength: Int = DEFAULT_STRENGTH,
) {
    companion object {
        const val DEFAULT_STRENGTH = 75
        val STRENGTH = 25..100
        const val FRAME_MS = 30L
    }
}

/** A short, one-shot entrance. At rest every motion has the same selected appearance, and system Still never animates. */
internal data class HintFrame(val edge: Float, val tint: Float, val outsetDp: Float, val width: Float, val reveal: Float, val done: Boolean) {
    companion object {
        private val rest = HintFrame(1f, 1f, 0f, 1f, 1f, true)
        fun at(motion: HintMotion, elapsedMs: Long, allowed: Boolean): HintFrame {
            if (!allowed || motion == HintMotion.Still || elapsedMs >= motion.durationMs) return rest
            val time = elapsedMs.coerceAtLeast(0) / motion.durationMs.toFloat()
            val ease = 1f - (1f - time) * (1f - time)
            val wave = sin(PI * time).toFloat().coerceIn(0f, 1f)
            return when (motion) {
                // The original ring: open from just beyond the keycap, with a quiet fill.
                HintMotion.Expand -> HintFrame((145f + 50f * time) / 195f, (24f + 14f * time) / 38f, 2f * (1f - time), 1f, 1f, false)
                HintMotion.Fade -> HintFrame(.3f + .7f * ease, .25f + .75f * ease, 0f, 1f, 1f, false)
                HintMotion.Pulse -> HintFrame(.72f + .28f * ease, .5f + .5f * ease, wave, 1f + .65f * wave, 1f, false)
                HintMotion.Sweep -> HintFrame(.65f + .35f * ease, .5f + .5f * ease, 0f, 1f, .18f + .82f * ease, false)
                HintMotion.Still -> rest
            }
        }
    }
}

/** Render-local counts only. There are no letters, words, field identifiers or identifiers for individual offers here. */
internal class HintTally {
    private var phase = Phase.Idle
    private enum class Phase { Idle, Thinking, Abstained, Candidate, Drawn }
    private var requests = 0L; private var candidates = 0L; private var abstained = 0L; private var superseded = 0L
    private var drawn = 0L; private var notDrawn = 0L; private var compared = 0L; private var matched = 0L; private var notCompared = 0L
    private var computeMs = 0L; private var drawMs = 0L; private var drawFast = 0L; private var drawModerate = 0L; private var drawSlow = 0L
    fun request() { finish(null); requests++; phase = Phase.Thinking }
    fun result(found: Boolean, ms: Long) {
        if (phase != Phase.Thinking) return
        computeMs += ms.coerceAtLeast(0)
        if (found) { candidates++; phase = Phase.Candidate } else { abstained++; phase = Phase.Abstained }
    }
    fun seen(ms: Long) {
        if (phase != Phase.Candidate) return
        drawn++; phase = Phase.Drawn; drawMs += ms.coerceAtLeast(0)
        when { ms <= 32 -> drawFast++; ms <= 100 -> drawModerate++; else -> drawSlow++ }
    }
    fun finish(match: Boolean?) {
        when (phase) {
            Phase.Thinking -> superseded++
            Phase.Candidate -> notDrawn++
            Phase.Drawn -> if (match == null) notCompared++ else { compared++; if (match) matched++ }
            else -> Unit
        }
        phase = Phase.Idle
    }
    val full get() = requests >= 48 && phase == Phase.Idle
    fun drain(): Map<String, Long> {
        finish(null)
        if (requests == 0L) return emptyMap()
        return mapOf("requests" to requests, "candidates" to candidates, "abstained" to abstained, "superseded" to superseded,
            "drawn" to drawn, "notDrawn" to notDrawn, "compared" to compared, "matched" to matched, "notCompared" to notCompared,
            "computeMs" to computeMs, "drawMs" to drawMs, "drawWithin32ms" to drawFast, "drawWithin100ms" to drawModerate, "drawOver100ms" to drawSlow).also { reset() }
    }
    fun reset() {
        phase = Phase.Idle; requests = 0; candidates = 0; abstained = 0; superseded = 0; drawn = 0; notDrawn = 0
        compared = 0; matched = 0; notCompared = 0; computeMs = 0; drawMs = 0; drawFast = 0; drawModerate = 0; drawSlow = 0
    }
}
