package ly.anoma.hex.speech

/** Mark an in-flight call optimistically. A true native process death never reaches finish. */
internal object Recovery {
    fun mark(before: Int) = 1 + before.coerceIn(0, 1)
    fun finish(before: Int, wroteWords: Boolean) = if (wroteWords) 0 else before.coerceIn(0, 2)

    /** Null: not loaded; empty: the bundled file. The caller has already checked that its handle is live. */
    fun reuse(loaded: String?, installed: String?, bundledFor: String?) =
        loaded == (installed ?: "") || loaded == "" && installed != null && installed == bundledFor
}
