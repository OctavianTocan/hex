package ly.anoma.hex.speech

import kotlinx.coroutines.flow.MutableStateFlow

/** Where a dictation was made, for Labs › Diagnostics' last dictation. */
internal enum class DictationPlace { Keyboard, Home, QuickSettings, SpeechRequest, Recognizer }

/** The speech model when ✓ was tapped: loaded before the dictation, loaded while the person spoke, still loading
 * (ready [DictationTimes.modelReadyMs] after ✓), loaded by the decode itself after ✓, or not known. */
internal enum class ModelAtTick { Loaded, LoadedWhileSpeaking, Loading, LoadedAfter, Unknown }

/** [ModelAtTick] from the times (System.nanoTime) of ✓ ([tick]) and of the model's load ahead of the dictation
 * ([prepared], 0 when it never finished), whether that load read the model ([prepareLoaded]), and whether the
 * decode had to load it ([decodeLoaded]). */
internal fun modelAtTick(tick: Long, prepared: Long, prepareLoaded: Boolean, decodeLoaded: Boolean) = when {
    decodeLoaded -> ModelAtTick.LoadedAfter
    prepared == 0L -> ModelAtTick.Unknown
    prepareLoaded && tick != 0L && prepared > tick -> ModelAtTick.Loading
    prepareLoaded -> ModelAtTick.LoadedWhileSpeaking
    else -> ModelAtTick.Loaded
}

/** The last dictation that reached a speech model, for Labs › Diagnostics: durations only, never what was said or typed.
 * Times are ms after ✓ (after recording stopped when it stopped at 10 minutes, [tick] false); [insertedMs] is null
 * when no text went in. [timings] are whisper.cpp's (Whisper.timings; null when today's model didn't run, since the
 * faster model gives no split), [cpuMs] the process's processor time during the decode (-1: unreadable), [ran] the
 * model that wrote the text, [threads] the threads it ran on (0: not known) and [choice] the language Labs › Automatic
 * listens for the language chose (null with the lab off). */
internal class DictationTimes(val place: DictationPlace, val recordedMs: Long, val keptMs: Long, val model: ModelAtTick,
                              val modelReadyMs: Long, val tick: Boolean, val stoppedMs: Long, val decodeStartedMs: Long,
                              val decodeEndedMs: Long, val insertedMs: Long?, val cpuMs: Long, val timings: LongArray?,
                              val ran: RanOn = RanOn.Standard, val threads: Int = 0, val choice: LanguageChoice? = null,
                              /** The model and the engine that ran it. */
                              val used: String = "")

/** Held in memory only, so it goes when Hex's process ends; Home and the keyboard share the process. */
internal val lastDictation = MutableStateFlow<DictationTimes?>(null)

/** [ticket]'s durations once its text went in at [inserted] (0: no text). Arithmetic only. */
internal fun durations(place: DictationPlace, ticket: CaptureTicket, spent: SpeechModel.Spent, inserted: Long): DictationTimes {
    val base = if (ticket.tickAt != 0L) ticket.tickAt else ticket.stoppedAt
    fun ms(at: Long) = (at - base) / 1_000_000
    return DictationTimes(place, ticket.recorded * 1000L / 16_000, ticket.kept * 1000L / 16_000,
        modelAtTick(ticket.tickAt, ticket.preparedAt, ticket.prepareLoaded, spent.loaded),
        if (ticket.preparedAt != 0L) ms(ticket.preparedAt) else 0,
        ticket.tickAt != 0L, ms(ticket.stoppedAt), ms(spent.startedAt), ms(spent.endedAt),
        if (inserted != 0L) ms(inserted) else null, spent.cpuMs, spent.timings, spent.ran, spent.threads, spent.choice, spent.modelUsed)
}
