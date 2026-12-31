package ly.anoma.hex.own

import ly.anoma.hex.own.MeetingRules.Control
import ly.anoma.hex.own.MeetingRules.Hold

/** The causes at a file boundary are a set, not whichever pause the listener happened to observe last. */
internal enum class GapCause(val wire: String) {
    Start("start"), Manual("manual"), Dictation("dictation"), Microphone("microphone"), Taken("taken"), Unknown("unknown")
}
internal object MeetingReasons {
    enum class State { Recording, Manual, Dictation, Both, Unknown }
    fun state(holds: Set<Hold>): State = when {
        Hold.Unknown in holds -> State.Unknown
        Hold.Person in holds && Hold.Dictation in holds -> State.Both
        Hold.Person in holds -> State.Manual
        Hold.Dictation in holds -> State.Dictation
        else -> State.Recording
    }
    fun holdNames(holds: Set<Hold>): List<String> = Hold.entries.filter { it in holds }.map(::holdName)
    private fun holdName(hold: Hold) = when (hold) { Hold.Person -> "manual"; Hold.Dictation -> "dictation"; Hold.Unknown -> "unknown" }
    /** A reasonless held flag from the older live.json is not authorization to resume. */
    fun readHolds(names: List<String>?, oldHeld: Boolean): Set<Hold> {
        val known = names.orEmpty().mapTo(LinkedHashSet()) { name -> Hold.entries.firstOrNull { holdName(it) == name } ?: Hold.Unknown }
        if (oldHeld && known.isEmpty()) known += Hold.Unknown
        return known
    }
    fun causes(holds: Set<Hold>): Set<GapCause> = holds.mapTo(LinkedHashSet()) { when (it) {
        Hold.Person -> GapCause.Manual; Hold.Dictation -> GapCause.Dictation; Hold.Unknown -> GapCause.Unknown
    } }
    fun names(causes: Set<GapCause>) = GapCause.entries.filter { it in causes }.map { it.wire }
    /** Keep the older singular field readable, but new files carry the full explicit list. */
    fun legacy(causes: Set<GapCause>): String = names(causes.ifEmpty { setOf(GapCause.Unknown) }).joinToString("+") { if (it == "manual") "paused" else it }
    fun readGap(names: List<String>?, old: String?): Set<GapCause> {
        val words = names ?: old.orEmpty().split('+').filter { it.isNotBlank() }
        return words.mapTo(LinkedHashSet()) { name ->
            if (name == "paused") GapCause.Manual else GapCause.entries.firstOrNull { it.wire == name } ?: GapCause.Unknown
        }.ifEmpty { setOf(GapCause.Unknown) }
    }
}

/** Guarded by the recording service's existing monitor. A block crossing a hold/resume/stop edge is not accepted. The
 * pending cause union is consumed only by the next accepted block, or emitted as a final zero-length boundary marker. */
internal class MeetingBoundary {
    var epoch = 0L; private set
    var pending: Set<GapCause> = setOf(GapCause.Start); private set
    fun changed(before: Control, after: Control) {
        if (before == after) return
        epoch++
        pending = pending + MeetingReasons.causes(after.holds)
    }
    fun microphoneFailed(ticket: Long, control: Control) {
        if (ticket == epoch && control.open) pending = pending + GapCause.Microphone
    }
    fun accept(ticket: Long, control: Control, missingSamples: Long): Set<GapCause>? {
        if (ticket != epoch || !control.open) return null
        val causes = if (missingSamples > 0) pending.ifEmpty { setOf(GapCause.Unknown) } else pending - GapCause.Start
        pending = emptySet()
        return causes
    }
    fun end(): Set<GapCause> = (pending - GapCause.Start).also { pending = emptySet() }
}
