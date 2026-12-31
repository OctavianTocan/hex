package ly.anoma.hex.verify

import ly.anoma.hex.updates.Release
import ly.anoma.hex.updates.UpdateChoice
import org.json.JSONObject

/** Actual offer-choice kernel over two distinct APKs, a new hash for the same code, refreshes and relaunches. */
internal object UpdateCheck {
    @JvmStatic fun main(args: Array<String>) {
        fun release(code: Int, hash: Char) = Release(JSONObject().put("versionCode", code).put("versionName", "same name")
            .put("minSdk", 31).put("size", 10L).put("sha256", hash.toString().repeat(64)).put("file", "hex-$code.apk"))
        val keys = listOf(release(2, 'a').key, release(2, 'b').key, release(3, 'a').key)
        check(keys.toSet().size == keys.size)
        var cases = 0
        for (trace in 0 until 262144) {
            var gate = UpdateChoice()
            var offer = keys[0]
            var stored: String? = null
            var manuallyOpened = false
            for (step in 0 until 6) {
                when ((trace ushr (step * 3)) and 7) {
                    0 -> { gate = gate.skip(offer); stored = offer; manuallyOpened = false }
                    1 -> { gate = gate.reopen(); manuallyOpened = true }
                    2 -> { gate = UpdateChoice(skipped = stored); manuallyOpened = false } // process restart
                    3, 4, 5 -> { offer = keys[((trace ushr (step * 3)) and 7) - 3] }
                    6 -> { /* identical cached manifest refreshed (a fresh object) */ }
                    7 -> { /* offline: no offer replacement */ }
                }
                check(gate.skipped == stored)
                check(gate.show(offer) == (offer != stored || manuallyOpened))
                check(gate.automatic(offer) == (offer != stored))
                cases++
            }
        }
        val skipped = UpdateChoice().skip(keys.first())
        check(!skipped.show(keys.first()) && !skipped.automatic(keys.first()))
        check(skipped.reopen().show(keys.first()) && !skipped.reopen().automatic(keys.first()))
        check(skipped.show(keys[1]) && skipped.show(keys[2]))
        println("$cases actual offer-choice transitions; refresh, same code/different SHA, manual reopen, relaunch and offline; zero broken")
    }
}
