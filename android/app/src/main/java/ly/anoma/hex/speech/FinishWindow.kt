package ly.anoma.hex.speech

/** One append-only recording and one fixed set of recognizer options. An end
 * offset is exclusive. Never substitute a partial or an older, shorter take. */
internal data class FinishWindow(val from: Int, val end: Int) {
    val size get() = end - from

    fun audio(source: ShortArray): ShortArray =
        ShortArray(maxOf(size, 17_600)).also { source.copyInto(it, 0, from, end) }

    companion object {
        fun final(first: Int, last: Int, count: Int): FinishWindow {
            val span = speechSpan(first, last, count)
            return FinishWindow(span.first, span.last + 1)
        }

        // Wait for the full quiet margin. Never trim a soft last consonant for speed.
        fun prepare(first: Int, last: Int, count: Int, previousEnd: Int): FinishWindow? {
            if (first < 0 || count - last < 16 * SPEECH_TAIL_MS) return null
            val window = final(first, last, count)
            if (window.size > 24 * 16_000 || window.end == previousEnd) return null
            return window
        }
    }
}
