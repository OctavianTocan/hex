package ly.anoma.hex.speech

/** A process ending while the engine is running counts only against the build that ended. */
internal object Recovery {
    fun ends(current: Int, marked: Int, count: Int) = if (current == marked) count.coerceIn(0, 2) else 0

    /** Null: not loaded; empty: the bundled file. The caller has already checked that its handle is live. */
    fun reuse(loaded: String?, installed: String?, bundledFor: String?) =
        loaded == (installed ?: "") || loaded == "" && installed != null && installed == bundledFor
}
