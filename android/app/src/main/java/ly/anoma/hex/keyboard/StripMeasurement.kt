package ly.anoma.hex.keyboard

import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.own.PredictionSettings

/** A strip publication is not proof of a displayed frame. A backspace is not
 * proof that the word was wrong. Keep both observations literal. */
internal class StripMeasurement(
    val session: KeyboardStats.Session, val revision: Int, val source: String,
    val settings: PredictionSettings, val id: Long = KeyboardStats.id()
) {
    fun event(result: String) = KeyboardStats.event(session, "Next-word strip", source, result,
        id = id, settings = settings)
}

/** A revision can publish a replacement source without starting a second offer. */
internal class StripOffers {
    var current: StripMeasurement? = null

    fun publish(session: KeyboardStats.Session, edits: Int, source: String,
                predictionSettings: () -> PredictionSettings): StripMeasurement {
        val same = current?.takeIf { it.revision == edits && it.session === session }
        return when {
            same == null -> StripMeasurement(session, edits, source, predictionSettings()).also { it.event("offered") }
            same.source != source -> StripMeasurement(session, edits, source, predictionSettings(), same.id)
                .also { it.event("updated") }
            else -> same
        }
    }
}
