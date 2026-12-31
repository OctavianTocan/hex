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
    private val DROP = listOf(Regex("^$PLEASE(?:delete|remove|erase|take out)\\s+(?:the word\\s+)?(.+)$", I), Regex("^$PLEASE(?:borra|quita|elimina)\\s+(?:la palabra\\s+)?(.+)$", I))
    private val LAST = Regex("^(?:the\\s+)?last\\s+(word|sentence)$|^la\\s+última\\s+(palabra|frase)$", I)
    /** "Could you change it?" and "Replace the battery with a new one" are as likely meant for the reader. */
    private val TOLD = Regex("^(?:please[, ]+)?(?:can|could|would|will) you\\b.*|^(?:puedes|podrías)\\b.*", I)
    private val THING = Regex("^(?:the|a|an|my|your|our|his|her|their|this|that|these|those|el|la|los|las|un|una|mi|tu|su|este|esta)\\s.*", I)
    private val NAMED = Regex("^$PLEASE(?:(?:delete|remove|erase)\\s+(?:the word\\s+.+|(?:the\\s+)?last\\s+(?:word|sentence))|(?:borra|quita|elimina)\\s+(?:la palabra\\s+.+|la\\s+última\\s+(?:palabra|frase)))$", I)
    private const val TEXT = "(?:it|this|that|everything|(?:the|my)\\s+(?:text|message|email|draft|tone))"
    private const val LIKE = "(?:shorter|longer|formal|informal|casual|professional|friendly|friendlier|polite|direct|concise|brief|clear|clearer|simple|simpler|" +
        "funny|funnier|warm|warmer|natural|confident|enthusiastic|serious|detailed|nicer|softer|persuasive)"
    /** Whole sentences that can hardly mean anything but the text at hand. */
    private val STYLE = listOf(
        Regex("^${PLEASE}make\\s+$TEXT\\s+(?:sound\\s+)?(?:(?:a (?:bit|little)|much|even|slightly|way)\\s+)?(?:(?:more|less)\\s+)?$LIKE(?:(?:,|,? and)\\s+(?:(?:more|less)\\s+)?$LIKE)*(?:,?\\s+please)?$", I),
        Regex("^$PLEASE(?:rewrite|rephrase|reword|shorten|simplify|proofread)\\s+(?:the|my)\\s+(?:text|message|email|draft)(?:,?\\s+please)?$", I),
        Regex("^${PLEASE}(?:rephrase|reword|shorten|proofread)\\s+(?:it|this|that)(?:,?\\s+please)?$", I),
        Regex("^${PLEASE}translate\\s+$TEXT\\s+(?:in)?to\\s+\\p{L}+(?:,?\\s+please)?$", I),
        Regex("^$PLEASE(?:fix|correct)\\s+(?:the|my)\\s+(?:grammar|spelling|punctuation|typos)(?:,?\\s+please)?$", I),
        Regex("^${PLEASE}turn\\s+$TEXT\\s+into\\s+(?:a (?:bulleted )?list|bullet points)$", I),
        Regex("^${PLEASE}(?:hazlo|haz(?:\\s+que\\s+suene)?(?:\\s+(?:esto|el texto|el mensaje))?)\\s+(?:un poco\\s+)?(?:más|menos)\\s+(?:cort[oa]|larg[oa]|formal|informal|casual|profesional|amable|direct[oa]|clar[oa]|simple|sencill[oa]|breve|natural)$", I),
        Regex("^${PLEASE}(?:reescribe|reformula|acorta|corrige)\\s+(?:esto|el texto|el mensaje)$", I),
        Regex("^${PLEASE}(?:tradúcelo|traduce\\s+(?:esto|el texto|el mensaje))\\s+al\\s+\\p{L}+$", I))
    /** These name the text, not a word in it: "change it to formal" is for the model. */
    private val ALL = setOf("it", "this", "that", "them", "everything", "the text", "the message", "the tone", "the style",
        "esto", "eso", "todo", "el texto", "el mensaje", "el tono")
    /** How an instruction at the end of a dictation starts. Read only where the person said there is one. */
    private val ASKS = Regex("^$PLEASE(?:make (?:it|this|that)|change|replace|swap|rewrite|rephrase|shorten|translate|turn (?:it|this|that) into|" +
        "(?:add|insert|put|use) .*emojis?|hazlo|cambia|reemplaza|sustituye|reescribe|traduce|acorta|(?:añade|agrega|pon) .*emojis?)\\b.*", I)

    private val COURTESY = Regex(",?\\s+(?:please|por favor)$", I)
    private fun bare(said: String) = said.trim().trimEnd('.', '!', '?', '…', ',').trim().replace(COURTESY, "")
    private fun unquoted(word: String) = word.trim().trim('"', '“', '”', '\'', '‘', '’').trim()

    fun wantsEmoji(said: String) = SOME.matches(bare(said))
    fun emojiName(said: String) = if (wantsEmoji(said)) null else EMOJI.firstNotNullOfOrNull { it.matchEntire(bare(said)) }?.groupValues?.get(1)?.let(::unquoted)

    private fun word(old: String) = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(old) + "(?![\\p{L}\\p{N}])", I)
    private fun dropped(text: String, said: String): String? {
        val what = unquoted(DROP.firstNotNullOfOrNull { it.matchEntire(bare(said)) }?.groupValues?.get(1) ?: return null)
        LAST.matchEntire(what)?.let { last ->
            val whole = text.trimEnd()
            val sentence = last.groupValues[1].lowercase() == "sentence" || last.groupValues[2].lowercase() == "frase"
            val from = if (sentence) Regex("[.!?…]\\s+").findAll(whole).lastOrNull()?.let { it.range.first + 1 } ?: 0 else whole.indexOfLast(Char::isWhitespace).coerceAtLeast(0)
            return whole.take(from).trimEnd()
        }
        if (what.isEmpty() || what.lowercase() in ALL) return null
        val at = word(what).findAll(text).toList().singleOrNull()?.range ?: return null
        val before = text.take(at.first).trimEnd(' '); val after = text.drop(at.last + 1)
        return if (after.isNotEmpty() && after[0].isLetterOrDigit()) "$before $after" else if (before.isEmpty()) after.trimStart() else before + after
    }

    /** A dictation with its own changes made. [late] are the ones for the text in the field or for a model. */
    class Said(val words: String, val late: List<String>, val changed: Boolean)

    /** Takes a sentence back, said by itself or with a pause after it: "Strike that deal" does not. "Forget that" and "never mind"
     * are as likely meant for the reader. */
    private val SCRATCH = Regex("^(?:(?:(?:no|oh|wait|actually)[, ]+)*(?:scratch|strike) that|(?:no[, ]+)?(?:borra|tacha) eso)(?:\\s*[,.!…:;–—]+\\s*|\\s*$)", I)
    /** "I meant Sunday, not Saturday." The first is the new word. */
    private val MEANT = listOf(
        Regex("^(?:(?:no|oh|wait|sorry|actually)[, ]+)*(?:i mean|i meant|make that|make it)\\s+(.+?),?\\s+(?:not|instead of)\\s+(.+)$", I),
        Regex("^(?:(?:no|oh|wait|sorry|actually)[, ]+)*(?:say|put|write)\\s+(.+?)\\s+instead of\\s+(.+)$", I),
        Regex("^(?:(?:no|perdón)[, ]+)*(?:quise decir|quería decir)\\s+(.+?),?\\s+(?:no|en vez de)\\s+(.+)$", I))
    private fun meant(one: String) = MEANT.firstNotNullOfOrNull { it.matchEntire(one) }?.let { unquoted(it.groupValues[2]) to unquoted(it.groupValues[1]) }

    /** Whether [part] can only be a change of [before], the text up to it. An exact change has to name something there. */
    private fun asks(part: String, before: String): Boolean {
        val one = bare(part)
        return before.isNotEmpty() && !part.trimEnd().endsWith("?") && !TOLD.matches(one) && (STYLE.any { it.matches(one) } || SOME.matches(one) ||
            emojiName(one)?.let { it.count(' '::equals) < 3 } == true || meant(one)?.let { !THING.matches(it.first) && word(it.first).containsMatchIn(before) } == true ||
            CHANGE.firstNotNullOfOrNull { it.matchEntire(one) }?.let { unquoted(it.groupValues[1]) }?.let { it.lowercase() !in ALL && !THING.matches(it) && word(it).containsMatchIn(before) } == true ||
            NAMED.matches(one) && dropped(before, one) != null)
    }

    /** Reads a dictation sentence by sentence and makes each change where it was said, wherever that is. Pure and always from
     * the start, so the live words and the finished ones come out the same. [field] is the text already there. */
    fun fold(said: String, field: String, emoji: (String) -> String?): Said {
        var words = ""
        val late = ArrayList<String>()
        var changed = false
        var from = 0
        val gaps = Regex("(?<=[.!?…])\\s+").findAll(said).map { it.range } + sequenceOf(said.length until said.length)
        for (gap in gaps) {
            var part = said.substring(from, gap.first)
            val space = if (from == 0) "" else said.substring(0, from).takeLastWhile(Char::isWhitespace)
            from = gap.last + 1
            SCRATCH.find(part)?.takeIf { words.isNotBlank() }?.let {
                words = words.take(Regex("[.!?…]\\s+").findAll(words).lastOrNull()?.let { end -> end.range.first + 1 } ?: 0)
                changed = true
                part = part.drop(it.value.length).replaceFirstChar(Char::uppercase)
            }
            if (part.isBlank()) continue
            if (asks(part, (field.trimEnd() + " " + words).trim())) {
                val now = if (words.isBlank()) null else apply(words, part, emoji)
                if (now != null) { words = now; changed = true } else late += part.trim()
            } else words = if (words.isBlank()) part else words + space.ifEmpty { " " } + part
        }
        return Said(words.trim(), late, changed)
    }

    /** Somebody changing their mind in words no rule knows: "Oh wait, Tuesday doesn't work, say Thursday." */
    private val DOUBT = Regex("[.!?…,;–—]\\s+(?:(?:oh|no|or|well|and|but),?\\s+)?(?:wait\\b(?! (?:for|until|till|a|to|in|on|at|here|there))|actually\\b|scratch that|correction\\b|on second thought|" +
        "i meant?\\b|make that\\b|(?:no|sorry),? (?:make|it's|not|let's|say)\\b|let's (?:say|make it)|say\\b.*\\binstead\\b|mejor dicho|quise decir|no, espera|perdón,)", I)
    fun doubts(said: String) = DOUBT.containsMatchIn(said)
    const val TIDY = "The person dictated this and may have corrected themselves while speaking. Where they did, keep only what they settled on and " +
        "remove the words they took back and the words that only announce the correction. Use only words that are in the text. Change nothing else. " +
        "If they corrected nothing, answer with the same text."

    private fun counted(text: String) = Regex("[\\p{L}\\p{N}]+(?:['’][\\p{L}]+)*").findAll(text).map { it.value.lowercase().replace('’', '\'') }.toList()
    /** A tidied dictation only leaves words out, in the order they were said. Any other answer, or one that drops most of it, isn't used. */
    fun onlyLess(said: String, tidied: String): Boolean {
        val had = counted(said); val has = counted(tidied)
        if (has.isEmpty() || has.size * 4 < had.size) return false
        var at = 0
        for (word in had) if (at < has.size && word == has[at]) at++
        return at == has.size
    }

    /** [text] with the one change [said] names, or null when that is for the model. [emoji] finds one by its name. */
    fun apply(text: String, said: String, emoji: (String) -> String?): String? {
        emojiName(said)?.let { name -> return emoji(name)?.let { text.trimEnd() + " " + it } }
        dropped(text, said)?.let { return it }
        val (old, new) = meant(bare(said)) ?: CHANGE.firstNotNullOfOrNull { it.matchEntire(bare(said)) }
            ?.let { unquoted(it.groupValues[1]) to unquoted(it.groupValues[2]) } ?: return null
        if (old.isEmpty() || new.isEmpty() || old.lowercase() in ALL) return null
        // A word of its own, once: with several the person may mean one of them, and the model reads which.
        val found = word(old).findAll(text).toList()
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
