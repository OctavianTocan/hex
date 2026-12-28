package ly.anoma.hex.own

/** An address as it is said, "john dot smith at example dot com", the way it is written. Null when [text] is none. */
internal object SaidAddress {
    private val SIGNS = listOf(
        Regex("""\s*(?:\bat\b|\barroba\b|\bät\b|\barobase\b|\bchiocciola\b|\bkrøllalfa\b)\s*""", RegexOption.IGNORE_CASE) to "@",
        Regex("""\s*(?:\bdot\b|\bpunto\b|\bpunkt\b|\bpoint\b|\bponto\b|\bpunktum\b)\s*""", RegexOption.IGNORE_CASE) to ".",
        Regex("""\s*\b(?:underscore|guion bajo|guión bajo|unterstrich)\b\s*""", RegexOption.IGNORE_CASE) to "_",
        Regex("""\s*\b(?:dash|hyphen|minus|guion|guión|bindestrich|tiret|trattino)\b\s*""", RegexOption.IGNORE_CASE) to "-")
    private val ADDRESS = Regex("""[\w.+%-]+@[\w-]+(?:\.[\w-]+)+""")
    fun of(text: String): String? {
        var now = text.trim().trimEnd('.', ',', '!', '?')
        for ((said, sign) in SIGNS) now = said.replace(now, sign)
        return now.replace(Regex("\\s+"), "").lowercase().takeIf(ADDRESS::matches)
    }
}
