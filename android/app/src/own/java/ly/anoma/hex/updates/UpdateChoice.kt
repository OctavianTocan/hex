package ly.anoma.hex.updates

/** A skipped APK stays skipped through repeated checks and restarts. A manual check can show it again without
 * undoing the person's choice about quiet installation. A different APK has its own identity, even under the same name. */
internal data class UpdateChoice(val skipped: String? = null, val requested: Boolean = false) {
    fun show(key: String) = skipped != key || requested
    fun automatic(key: String) = skipped != key
    fun skip(key: String) = UpdateChoice(skipped = key)
    fun reopen() = copy(requested = true)
}
