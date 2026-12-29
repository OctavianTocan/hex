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
