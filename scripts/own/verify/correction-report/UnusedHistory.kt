package ly.anoma.hex.own

import org.json.JSONObject

// Reporting-only replay; fail loudly if a recording or history route runs.
internal object LocalHistory {
    enum class Kind { Spacing }
    fun append(kind:Kind,build:()->JSONObject):Unit=error("unused")
}
internal class PredictionSettings(val summary:String)
internal object KeyboardStats { fun episode(value:Long):String?=error("unused") }
