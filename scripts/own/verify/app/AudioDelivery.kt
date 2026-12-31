package ly.anoma.hex.verify

import ly.anoma.hex.keyboard.AudioDelivery

/** Tests the production delivery gate, with a synthetic completed audio attachment and fake editor/chooser callbacks. */
internal object AudioDeliveryCheck {
    @JvmStatic fun main(args: Array<String>) {
        var cases = 0
        for (supported in listOf(false, true)) for (initial in listOf(false, true))
            for (accept in listOf(false, true)) for (switchAfter in listOf(false, true))
                for (chooser in listOf(false, true)) for (reenter in listOf(false, true)) {
                    val flow = AudioDelivery()
                    var active = initial
                    var inserts = 0
                    var shares = 0
                    fun reentry() {
                        if (reenter) check(flow.route(true, { true }, { error("duplicate insert") }, { error("duplicate chooser") }) == AudioDelivery.Result.Ignored)
                    }
                    val result = flow.route(supported, { active }, {
                        check(active && supported); inserts++; reentry()
                        if (switchAfter) active = false
                        accept
                    }, {
                        check(active); shares++; reentry(); chooser
                    })
                    check(inserts == if (initial && supported) 1 else 0)
                    val fallback = initial && (!supported || (!accept && !switchAfter))
                    check(shares == if (fallback) 1 else 0)
                    val expected = when {
                        !initial -> AudioDelivery.Result.Stale
                        supported && accept -> AudioDelivery.Result.Inserted
                        supported && switchAfter -> AudioDelivery.Result.Stale
                        chooser -> AudioDelivery.Result.Shared
                        else -> AudioDelivery.Result.Failed
                    }
                    check(result == expected)
                    val finished = result != AudioDelivery.Result.Failed
                    check(flow.available != finished)
                    // A second explicit tap after a failed chooser retries; stale or completed sessions cannot reopen.
                    val retry = flow.route(true, { true }, { check(!finished); true }, { error("unexpected fallback") })
                    check(retry == if (finished) AudioDelivery.Result.Ignored else AudioDelivery.Result.Inserted)
                    cases++
                }
        // The chooser itself may synchronously invalidate the old field; a failed launch must retire that attempt.
        for (supported in listOf(false, true)) {
            val flow = AudioDelivery(); var active = true; var shares = 0
            check(flow.route(supported, { active }, { false }, { shares++; active = false; false }) == AudioDelivery.Result.Stale)
            check(shares == 1 && !flow.available)
            cases++
        }
        // Both external callbacks see the same synthetic completed audio id; no route gets a second callback.
        val fixture = "synthetic-completed-voice.m4a"
        val flow = AudioDelivery(); val destinations = mutableListOf<String>()
        val result = flow.route(true, { true }, { destinations.add(fixture); false }, { destinations.add(fixture); true })
        check(result == AudioDelivery.Result.Shared && destinations == listOf(fixture, fixture))
        cases++
        println("$cases exact-once direct attachment/fallback cases, including rejected/unsupported/stale editor, reentrant taps and retry; zero broken")
    }
}
