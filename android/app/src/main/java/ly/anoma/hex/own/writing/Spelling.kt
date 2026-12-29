package ly.anoma.hex.own

import android.content.Context
import androidx.core.content.edit
import ly.anoma.hex.typing.SpellingChoices
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingWord
import java.util.Collections
import java.util.Locale

/** The one spelling decision. The keyboard's underlines, the message review and Android's spell checker service all ask it.
 * It reads the shipped word lists only: no network, no language model, and nothing it is given is kept.
 * Offsets are UTF-16 indices, as in InputConnection. */
internal object Spelling {
    /** Languages whose spelling is judged. Any other active one only says which words are its own. */
    val JUDGED = setOf("en", "es")
    const val LIMIT = 4000

    private fun prefs(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun on(context: Context) = prefs(context).getBoolean("spelling", true)
    fun turn(context: Context, on: Boolean) = prefs(context).edit { putBoolean("spelling", on) }
    /** Whether real words that look out of place are marked while typing. The message review always lists them. */
    fun mixups(context: Context) = prefs(context).getBoolean("spellingMixups", false)
    fun mixups(context: Context, on: Boolean) = prefs(context).edit { putBoolean("spellingMixups", on) }

    /** [known]: a real word that may be the wrong one. [sure]: one fix clearly stands out. */
    class Finding(val start: Int, val word: String, val fixes: List<String>, val sure: Boolean, val known: Boolean,
                  val language: String)

    /** The fixes already worked out for a spelling, for one field at a time. */
    class Memo {
        private val found = Collections.synchronizedMap(object : LinkedHashMap<String, List<SpellingChoices.Choice>>(64, .75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, List<SpellingChoices.Choice>>?) = size > 200
        })
        operator fun get(key: String) = found[key]
        operator fun set(key: String, value: List<SpellingChoices.Choice>) { found[key] = value }
        fun clear() = found.clear()
    }

    private class Word(val start: Int, val text: String) {
        val end = start + text.length
        val plain = text.lowercase(Locale.ROOT).replace('’', '\'')
    }

    // Code, addresses, handles, paths, anything with a digit and dotted names come out as one piece and are left alone.
    private val pieces = Regex("""`[^`\n]*`|(?<!\S)\S*[@/#_\\\d]\S*|(?<!\S)\S*\p{L}\.\p{L}\S*|\p{L}+(?:['’]\p{L}+)*""")
    private val stretched = Regex("""(.)\1\1""")
    private val laughter = Regex("""(?:[hj][aeiou]){2,}[hj]?|(?:[aeiou][hj]){2,}[aeiou]?""")

    /** How far the words around one say which language it is in, how much each may say, and how clear that must be, in nats. */
    private const val NEAR = 5
    private const val MOST = 4.0
    private const val CLEAR = 3.0
    /** What a word costs that only the spelling list has, and one that nothing has. */
    private const val LISTED = 14.0
    private const val UNKNOWN = 17.0
    /** A word this common, in nats, may stand in for one that lacks its accent. */
    private const val COMMON = 12.5
    /** How much worse the second fix must be for the first to stand out. */
    private const val APART = 3.0
    /** How much likelier another real word must be, when the pair written is one the books lack, and when they have it. */
    private const val MISSING = 4.0
    private const val PRESENT = 8.0
    private const val SHORTEST = 4
    /** Unknown words looked up in one text. A text with more is hardly in a language h4x reads. */
    private const val SEARCHES = 150

    // Real words commonly written for each other. Contractions stay with ContextWords and Grammar.
    private val mixed = listOf("form from", "to too", "were where", "lose loose", "quite quiet", "of off", "advice advise",
        "affect effect", "weather whether", "passed past", "though through thought", "hear here", "know now", "their there",
        "then than", "buy by", "trail trial", "angel angle", "dose does", "casual causal", "desert dessert",
        "massage message", "chose choose", "brake break", "peace piece", "principal principle", "accept except",
        "breath breathe", "costumer customer", "fro for", "who how").map { it.split(' ') }
        .let { groups -> groups.flatMap { group -> group.map { it to group } }.groupBy({ it.first }, { it.second })
            .mapValues { (_, all) -> all.flatten().distinct() } }
    private const val PLAIN = "aeiou"
    private const val ACUTE = "áéíóú"

    /** The same letters with one accent put in, or with the one there taken out. ñ is a letter of its own. */
    private fun accents(word: String): List<String> {
        val there = word.indexOfFirst { it in ACUTE }
        if (there >= 0) return listOf(word.replaceRange(there, there + 1, PLAIN[ACUTE.indexOf(word[there])].toString()))
        return word.indices.filter { word[it] in PLAIN }
            .map { word.replaceRange(it, it + 1, ACUTE[PLAIN.indexOf(word[it])].toString()) }
    }

    private fun strangeness(model: TypingModel, plain: String): Double {
        val id = model.index(plain)
        if (id >= 0) return model.unigramCost(id).coerceAtMost(LISTED)
        if (model.known(plain)) return LISTED
        // "country's" is as good a word as "country".
        val owner = if (model.language == "en" && plain.endsWith("'s")) plain.dropLast(2) else return UNKNOWN
        return if (model.index(owner) >= 0 || model.known(owner)) LISTED else UNKNOWN
    }

    private fun eligible(text: String, word: Word): Boolean {
        val one = word.text
        if (one.length !in 2..TypingWord.MAX_LENGTH || one.drop(1).any { it.isUpperCase() }) return false
        val before = text.getOrNull(word.start - 1); val after = text.getOrNull(word.end)
        // Half of a compound, an emoji's name, or a letter with its accent written apart.
        if (before == '-' || before == ':' || after == '-' || after?.category == CharCategory.NON_SPACING_MARK) return false
        return !stretched.containsMatchIn(word.plain) && !laughter.matches(word.plain)
    }

    private fun cased(model: TypingModel, fix: String, typed: String): String {
        val usual = model.spellings?.of(fix) ?: if ((model.capitals?.percent(fix) ?: -1) >= 95)
            fix.replaceFirstChar { it.uppercase(Locale.ROOT) } else fix
        return if (typed[0].isUpperCase()) usual.replaceFirstChar { it.uppercase(Locale.ROOT) } else usual
    }

    /** What looks misspelled in [text], or null once [current] no longer holds.
     * [mine] are words to leave alone, [strange] how often a spelling nobody knows was written before, and [typingAt] the
     * place of a word still being typed, or -1. [context] also looks for real words out of place. */
    fun check(text: String, models: List<TypingModel>, mine: (String) -> Boolean, strange: (String) -> Int = { 0 },
              context: Boolean, typingAt: Int = -1, memo: Memo? = null, current: () -> Boolean): List<Finding>? {
        if (models.isEmpty() || text.length > LIMIT) return emptyList()
        val words = pieces.findAll(text).filter { piece -> piece.value.all { it.isLetter() || it == '\'' || it == '’' } }
            .map { Word(it.range.first, it.value) }.toList()
        val costs = words.map { word -> DoubleArray(models.size) { strangeness(models[it], word.plain) } }
        fun nobodys(at: Int) = costs[at].all { it >= UNKNOWN }
        fun around(at: Int) = maxOf(0, at - NEAR)..minOf(words.lastIndex, at + NEAR)

        /** The language of the words around this one, or null while they don't say. */
        fun language(at: Int): TypingModel? {
            if (models.size == 1) return models[0]
            val sums = DoubleArray(models.size)
            for (i in around(at)) if (i != at) {
                val least = costs[i].minOrNull() ?: continue
                for (m in sums.indices) sums[m] += minOf(costs[i][m] - least, MOST)
            }
            val order = sums.indices.sortedBy { sums[it] }
            return models[order[0]].takeIf { sums[order[1]] - sums[order[0]] >= CLEAR }
        }

        val result = ArrayList<Finding>()
        var searches = 0
        for ((at, word) in words.withIndex()) {
            if (!current()) return null
            if (typingAt in word.start..word.end || !eligible(text, word) || mine(word.plain)) continue
            // A capital inside a sentence is a name.
            val capital = word.text[0].isUpperCase()
            if (capital && !TypingWord.startsSentence(text.substring(maxOf(0, word.start - 80), word.start))) continue
            val lean = language(at)
            val known = models.filterIndexed { m, _ -> costs[at][m] < UNKNOWN }
            when {
                known.isEmpty() -> {
                    if (word.plain.length < SHORTEST || '\'' in word.plain) continue
                    // Several unknown words together are another language, not several typos.
                    val near = around(at)
                    if (near.count(::nobodys) > maxOf(1, near.count() / 3)) continue
                    val among = if (lean != null) listOf(lean) else models
                    if (among.any { it.language !in JUDGED }) continue
                    val found = ArrayList<Pair<TypingModel, SpellingChoices.Choice>>()
                    for (model in among) {
                        val key = model.language + " " + word.plain
                        val choices = memo?.get(key) ?: run {
                            if (++searches > SEARCHES) return@run emptyList<SpellingChoices.Choice>()
                            val fresh = SpellingChoices.find(model, word.plain, -1, false, current)
                                .filter { SentenceCheck.near(word.plain, it.text) }
                            // A search that was stopped found less than there is.
                            if (!current()) return null
                            memo?.set(key, fresh)
                            fresh
                        }
                        choices.forEach { found += model to it }
                    }
                    if (found.isEmpty()) continue
                    found.sortBy { it.second.cost }
                    val fixes = found.distinctBy { it.second.text }
                    val sure = lean != null && word.plain.length > SHORTEST && (fixes.size == 1 || fixes[1].second.cost - fixes[0].second.cost >= APART)
                    // A name that opens a sentence, or a spelling written again and again, is likelier meant.
                    if (!sure && (capital || strange(word.plain) > 2)) continue
                    result += Finding(word.start, word.text, fixes.take(3).map { (model, fix) -> cased(model, fix.text, word.text) },
                        sure, false, fixes[0].first.language)
                }
                lean == null || lean.language !in JUDGED -> continue
                lean !in known -> {
                    // A word of the other language is fine in this sentence, unless only its accent is missing ("opinion").
                    if (lean.language != "es") continue
                    val fix = accents(word.plain).filter { lean.index(it) >= 0 && lean.unigramCost(lean.index(it)) < COMMON &&
                        !lean.neverSuggest.blocks(it, false, -1) }
                        .minByOrNull { lean.unigramCost(lean.index(it)) } ?: continue
                    result += Finding(word.start, word.text, listOf(cased(lean, fix, word.text)), false, false, lean.language)
                }
                context -> {
                    fun beside(i: Int) = words.getOrNull(i)?.takeIf { other ->
                        val gap = if (i < at) text.substring(other.end, word.start) else text.substring(word.end, other.start)
                        gap.isNotEmpty() && gap.all { it == ' ' }
                    }?.plain
                    val before = beside(at - 1) ?: continue
                    val after = beside(at + 1) ?: continue
                    val fix = likelier(lean, word.plain, before, after) ?: continue
                    result += Finding(word.start, word.text, listOf(cased(lean, fix, word.text)), false, true, lean.language)
                }
            }
        }
        return result
    }

    /** A real word that fits between its neighbours far better than [word] does. The books must have it beside both. */
    private fun likelier(model: TypingModel, word: String, before: String, after: String): String? {
        val others = if (model.language == "es") accents(word) else mixed[word].orEmpty()
        fun cost(one: String) = (model.cost(one, before) ?: UNKNOWN) + (model.cost(after, one) ?: UNKNOWN)
        val best = others.filter { it != word && model.hasPair(before, it) && model.hasPair(it, after) &&
            !model.neverSuggest.blocks(it, false, -1) }.minByOrNull(::cost) ?: return null
        val written = model.hasPair(before, word) && model.hasPair(word, after)
        return best.takeIf { cost(word) - cost(best) >= if (written) PRESENT else MISSING }
    }
}
