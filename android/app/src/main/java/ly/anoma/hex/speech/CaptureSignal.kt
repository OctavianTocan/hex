package ly.anoma.hex.speech

import java.util.concurrent.locks.LockSupport

/**
 * One recording, one reader. A partial microphone block must never make Stop
 * wait for future audio. Android supplies only what it already has. Between
 * reads the recorder sleeps until the block is due or a tap wakes it.
 */
internal class CaptureSignal {
    @Volatile var stopped = false
        private set
    @Volatile private var waiting: Thread? = null

    fun stop() {
        stopped = true
        LockSupport.unpark(waiting)
    }

    /** At 16 kHz a sample lasts 62.5 µs. A device may deliver several ms at once. */
    fun read(samples: Int, available: (Int, Int) -> Int): Int {
        var used = 0
        var waitingSince = 0L
        // Stop is a cutoff, not permission for another read. Preserve the part
        // of this block already supplied, including after an early wake-up.
        while (used < samples && !stopped) {
            val read = available(used, samples - used)
            if (read < 0) return if (used == 0) read else used
            used += read
            if (stopped || used == samples) break
            if (read > 0) {
                waitingSince = 0L
            } else {
                val now = System.nanoTime()
                if (waitingSince == 0L) waitingSince = now
                // Allow the audio path to start or change route. Avoid waiting
                // forever for a disconnected device that keeps returning zero.
                if (now - waitingSince >= 2_000_000_000L) break
            }
            waiting = Thread.currentThread()
            if (!stopped) LockSupport.parkNanos(this, ((samples - used) * 62_500L).coerceIn(2_000_000L, 20_000_000L))
            waiting = null
        }
        return used
    }
}
