package ly.anoma.hex.verify

import ly.anoma.hex.own.PlaybackRules
import ly.anoma.hex.own.PlaybackWatch

/** Enumerates actual production ticket/ready/close transitions and bounded PCM progress clocks. */
internal object PlaybackCheck {
    @JvmStatic fun main(args: Array<String>) {
        var traces = 0; var frames = 0
        // Open, ready current/prior/zero, close current/prior/zero. Includes pause followed by new explicit authorization.
        fun walk(path: List<Int>) {
            if (path.size < 7) { for (i in 0..6) walk(path + i); return }
            val gate = PlaybackRules(1000L)
            var current = 0L; var before = 0L; var issued = 1000L; var ready = false
            for (event in path) {
                when (event) {
                    0 -> { before = current; current = ++issued; ready = false; check(gate.open() == current) }
                    in 1..3 -> {
                        val called = when (event) { 1 -> current; 2 -> before; else -> 0L }
                        val allowed = current != 0L && called == current && !ready
                        check(gate.ready(called) == allowed); if (allowed) ready = true
                    }
                    else -> {
                        val called = when (event) { 4 -> current; 5 -> before; else -> 0L }
                        val allowed = current != 0L && called == current
                        check(gate.close(called) == allowed); if (allowed) { before = current; current = 0L; ready = false }
                    }
                }
                check(gate.ticket == current)
                check(gate.started(current) == (current != 0L && ready))
                check(!gate.owns(0) && !gate.started(0))
                if (before != current) check(!gate.owns(before) && !gate.started(before))
            }
            traces++
        }
        walk(emptyList())
        for (limit in listOf(1L, 3L, 4000L)) for (first in listOf(0L, 1000L)) for (interval in listOf(0L, 1L, 100L, 3999L, 4000L, 4001L))
            for (advances in listOf(false, true)) for (wait in listOf(false, true)) for (reset in listOf(false, true)) {
                val watch = PlaybackWatch(limit)
                check(!watch.stalled(first, 0, true))
                if (reset) watch.reset()
                check(watch.stalled(first + interval, if (advances) 10 else 0, wait) == (wait && !reset && !advances && interval >= limit))
                check(!watch.stalled(first + interval + 100_000, 20, false))
                check(!watch.stalled(first + interval + 100_000, 20, true))
                check(watch.stalled(first + interval + 100_000 + limit, 20, true))
                check(!watch.stalled(first, 20, true)); frames++
            }
        var speech = 0
        for (first in -1L..128L) for (head in 0L..256L) { check(PlaybackWatch.spoken(head, first) == (first >= 0 && head > first)); speech++ }
        val progress = PlaybackWatch()
        for (i in 0L..100_000L step 40L) check(!progress.stalled(i, i * 24L, true))
        progress.reset(); check(!progress.stalled(5_000_000L, 721, true)); check(progress.stalled(5_004_000L, 721, true))
        println("$traces production foreground-ticket orders, $frames bounded PCM progress/pause/time cases, actual $speech first nonzero frame positions, continuous 24kHz progress and explicit reset; 0 broken")
    }
}
