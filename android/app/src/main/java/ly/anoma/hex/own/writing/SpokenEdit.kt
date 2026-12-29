package ly.anoma.hex.own

/** What a typed or spoken instruction means before any model is asked. Exact changes ("change Saturday to Sunday", "add a
 * sushi emoji") are made by rule, so they touch nothing else and work without a writing model. English and Spanish. */
internal object SpokenEdit {
    private val I = RegexOption.IGNORE_CASE
    private const val PLEASE = "(?:(?:please|can you|could you|por favor)[, ]+)?"
    private val CHANGE = listOf(
        Regex("^$PLEASE(?:change|replace|swap)\\s+(.+?)\\s+(?:to|with|for)\\s+(.+)$", I),
        Regex("^$PLEASE(?:cambia|reemplaza|sustituye)\\s+(.+?)\\s+(?:a|por)\\s+(.+)$", I))
    private val EMOJI = listOf(
        Regex("^$PLEASE(?:add|insert|put)\\s+(?:an?\\s+|the\\s+)?(.+?)\\s+emojis?(?:\\s+(?:at|to) the end)?$", I),
        Regex("^$PLEASE(?:añade|agrega|pon)\\s+(?:un\\s+|el\\s+)?emoji\\s+de\\s+(.+?)(?:\\s+al final)?$", I))
    private val SOME = Regex("^$PLEASE(?:(?:add|put|use)\\s+(?:some|a few|more)\\s+emojis?|(?:añade|agrega|pon)\\s+(?:unos\\s+|algunos\\s+)?emojis)$", I)
    /** These name the text, not a word in it: "change it to formal" is for the model. */
    private val ALL = setOf("it", "this", "that", "them", "everything", "the text", "the message", "the tone", "the style",
        "esto", "eso", "todo", "el texto", "el mensaje", "el tono")
    /** How an instruction at the end of a dictation starts. Read only where the person said there is one. */
    private val ASKS = Regex("^$PLEASE(?:make (?:it|this|that)|change|replace|swap|rewrite|rephrase|shorten|translate|turn (?:it|this|that) into|" +
        "(?:add|insert|put|use) .*emojis?|hazlo|cambia|reemplaza|sustituye|reescribe|traduce|acorta|(?:añade|agrega|pon) .*emojis?)\\b.*", I)

    private fun bare(said: String) = said.trim().trimEnd('.', '!', '?', '…', ',').trim()
    private fun unquoted(word: String) = word.trim().trim('"', '“', '”', '\'', '‘', '’').trim()

    fun wantsEmoji(said: String) = SOME.matches(bare(said))
    fun emojiName(said: String) = if (wantsEmoji(said)) null else EMOJI.firstNotNullOfOrNull { it.matchEntire(bare(said)) }?.groupValues?.get(1)?.let(::unquoted)

    /** [text] with the one change [said] names, or null when that is for the model. [emoji] finds one by its name. */
    fun apply(text: String, said: String, emoji: (String) -> String?): String? {
        emojiName(said)?.let { name -> return emoji(name)?.let { text.trimEnd() + " " + it } }
        val change = CHANGE.firstNotNullOfOrNull { it.matchEntire(bare(said)) } ?: return null
        val old = unquoted(change.groupValues[1]); val new = unquoted(change.groupValues[2])
        if (old.isEmpty() || new.isEmpty() || old.lowercase() in ALL) return null
        // A word of its own, once: with several the person may mean one of them, and the model reads which.
        val found = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(old) + "(?![\\p{L}\\p{N}])", I).findAll(text).toList()
        val at = found.singleOrNull() ?: return null
        // A capital that only starts a sentence passes on. A name's or a day's own doesn't.
        val starts = text.substring(0, at.range.first).trimEnd().let { it.isEmpty() || it.last() in ".!?…¿¡\n" }
        val cased = if (starts && at.value.first().isUpperCase()) new.replaceFirstChar { it.uppercase() } else new
        return text.replaceRange(at.range, cased)
    }

    /** "See you at seven. Make it more formal." is words and what to do with them. All of it is the instruction when its
     * last sentence doesn't read like one. */
    fun split(said: String): Pair<String, String> {
        val all = said.trim()
        val last = Regex("(?<=[.!?…])\\s+").findAll(all).lastOrNull() ?: return "" to all
        val ask = all.substring(last.range.last + 1)
        return if (ASKS.matches(bare(ask)) && !ASKS.matches(bare(all.substring(0, last.range.first))))
            all.substring(0, last.range.first).trim() to ask else "" to all
    }
}
