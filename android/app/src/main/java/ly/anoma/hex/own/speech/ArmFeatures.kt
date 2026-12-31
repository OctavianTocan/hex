package ly.anoma.hex.own

/** A half or dot instruction can run on any core the scheduler picks. Unknown flags keep the baseline. */
internal object ArmFeatures {
    private val spaces = Regex("\\s+")
    fun fast(lines: List<String>): Boolean {
        var seen = false
        for (line in lines) {
            if (!line.trimStart().startsWith("Features")) continue
            if (line.substringBefore(':').trim() != "Features") return false
            val flags = line.substringAfter(':', "").trim().split(spaces)
            if ("asimddp" !in flags || "asimdhp" !in flags) return false
            seen = true
        }
        return seen
    }

    fun speechLibrary(fast: Boolean) = if (fast) "hexears" else "hexearsbase"
}
