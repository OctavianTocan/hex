package ly.anoma.hex.keyboard

import ly.anoma.hex.own.LocalHistory
import ly.anoma.hex.own.PredictionSettings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/** Recording requires a fresh opt-in after process death. History survives independently. */
internal object CorrectionTrace {
    enum class Reason {
        PICK_ADVANCE, PICK_INSERT, PICK_HOLD, PICK_UNVERIFIED,
        ACCEPTED_SPACE_CONSUMED, MANUAL_PERIOD, MARK_HOLD, MARK_PAD, MARK_UNCHANGED,
        CORRECTION_ON_SPACE, CORRECTION_ON_MARK
    }
    var active by mutableStateOf(false)
        private set

    fun start() { active = true }
    fun stop() { active = false }

    fun record(reason: Reason, settings: PredictionSettings) {
        if (!active) return
        LocalHistory.append(LocalHistory.Kind.Spacing) {
            JSONObject().put("v", 1).put("reason", reason.name).put("settings", settings.summary)
        }
    }
}
