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
                HintMotion.Sweep -> HintFrame(.65f + .35f * ease, .5f + .5f * ease, 0f, 1f, .4f + .6f * ease, false)
                HintMotion.Still -> rest
            }
        }
    }
}

/** Render-local counts only. There are no letters, words, field identifiers or identifiers for individual offers here. */
internal enum class HintDecision { Unspecified, Ineligible, NoMass, LowConfidence, WeakMargin, Unsupported, BilingualDisagreement, PrimaryOnly, SecondaryOnly, Agreement, PrimaryClear, SecondaryClear, Error }
internal enum class HintEnd { Other, NextKey, Edit, FieldEnded, Unavailable }
internal class HintTally {
    private var phase = Phase.Idle
    private enum class Phase { Idle, Thinking, Abstained, Candidate, Drawn }
    private var requests = 0L; private var candidates = 0L; private var abstained = 0L; private var superseded = 0L
    private var drawn = 0L; private var notDrawn = 0L; private var compared = 0L; private var matched = 0L; private var notCompared = 0L
    private var computeMs = 0L; private var drawMs = 0L; private var drawFast = 0L; private var drawModerate = 0L; private var drawSlow = 0L
    private var lastDraw=0L
    private val extra=LinkedHashMap<String,Long>()
    private fun add(key:String,n:Long=1){extra[key]=(extra[key]?:0)+n}
    fun request() { finish(null); requests++; phase = Phase.Thinking }
    fun result(found: Boolean, ms: Long, decision:HintDecision=HintDecision.Unspecified,confidence:Double?=null,queue:Long=-1,work:Long=-1,main:Long=-1) {
        if (phase != Phase.Thinking) return
        computeMs += ms.coerceAtLeast(0)
        add("decision_${decision.name}")
        confidence?.takeIf{it.isFinite()&&it>=0}?.let{add(if(it<.55)"confidenceUnder55" else if(it<.7)"confidence55to70" else if(it<.85)"confidence70to85" else "confidence85Plus")}
        if(queue>=0)add("queueMs",queue);if(work>=0)add("workMs",work);if(main>=0)add("mainDispatchMs",main)
        if (found) { candidates++; phase = Phase.Candidate } else { abstained++; phase = Phase.Abstained;add("terminalAbstained") }
    }
    fun seen(ms: Long,strength:Int=-1,edgeAlpha:Int=-1,reveal:Float=-1f) {
        if (phase != Phase.Candidate) return
        drawn++; phase = Phase.Drawn; drawMs += ms.coerceAtLeast(0);lastDraw=ms.coerceAtLeast(0)
        when { ms <= 32 -> drawFast++; ms <= 100 -> drawModerate++; else -> drawSlow++ }
        if(strength>=0)add(if(strength<50)"strengthLow" else if(strength<80)"strengthMedium" else "strengthHigh")
        if(edgeAlpha>=0)add(if(edgeAlpha<100)"edgeAlphaLow" else if(edgeAlpha<195)"edgeAlphaMedium" else "edgeAlphaHigh")
        if(reveal>=0)add(if(reveal<.5f)"firstRevealPartial" else "firstRevealHalfOrMore")
    }
    fun finish(match: Boolean?,reason:HintEnd=HintEnd.Other,interval:Long=-1) {
        when (phase) {
            Phase.Thinking -> {superseded++;add("terminalSuperseded_${reason.name}")}
            Phase.Candidate -> {notDrawn++;add("terminalNotDrawn_${reason.name}")}
            Phase.Drawn -> if (match == null) {notCompared++;add("terminalNotCompared_${reason.name}")}
                else { compared++; if (match) matched++;add(if(match)"terminalMatched" else "terminalDifferent");
                    if(interval>=0){val lead=interval-lastDraw;add("comparedIntervalMs",interval);add("visibleLeadMs",lead.coerceAtLeast(0));add(if(lead<=0)"leadNone" else if(lead<=16)"leadUnder17ms" else if(lead<=32)"lead17to32ms" else "leadOver32ms")} }
            else -> Unit
        }
        phase = Phase.Idle;lastDraw=0
    }
    val full get() = requests >= 48 && phase == Phase.Idle
    fun drain(): Map<String, Long> {
        finish(null)
        if (requests == 0L) return emptyMap()
        return (mapOf("requests" to requests, "candidates" to candidates, "abstained" to abstained, "superseded" to superseded,
            "drawn" to drawn, "notDrawn" to notDrawn, "compared" to compared, "matched" to matched, "notCompared" to notCompared,
            "computeMs" to computeMs, "drawMs" to drawMs, "drawWithin32ms" to drawFast, "drawWithin100ms" to drawModerate, "drawOver100ms" to drawSlow)+extra).also { reset() }
    }
    fun reset() {
        phase = Phase.Idle; requests = 0; candidates = 0; abstained = 0; superseded = 0; drawn = 0; notDrawn = 0
        compared = 0; matched = 0; notCompared = 0; computeMs = 0; drawMs = 0; drawFast = 0; drawModerate = 0; drawSlow = 0;lastDraw=0;extra.clear()
    }
}
