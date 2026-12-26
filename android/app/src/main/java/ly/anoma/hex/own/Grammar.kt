package ly.anoma.hex.own

import android.content.Context
import androidx.core.content.edit
import ly.anoma.hex.R

/** Small, explainable checks. Offsets are UTF-16 indices, as in InputConnection.
 * Never guess the spelling of an unfamiliar name or rewrite the rest of the sentence. */
internal object Grammar {
    private fun prefs(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
    fun live(context: Context) = prefs(context).getBoolean("grammarHints", true)
    fun live(context: Context, enabled: Boolean) = prefs(context).edit { putBoolean("grammarHints", enabled) }

    data class Issue(val start: Int, val original: String, val suggestion: String, val kind: Int, val why: Int) {
        val end get() = start + original.length
    }

    private val token = Regex("""`[^`\n]*`|(?<!\S)\S*[@/#_\\]\S*|(?<!\S)\S*://\S*|\b[\p{L}\d]+(?:['’.-][\p{L}\d]+)*\b""")
    private val english = Regex("[A-Za-z]+(?:['’][A-Za-z]+)?")
    private val repeatable = setOf("the", "a", "an", "and", "or", "but", "for", "of", "from", "to", "with", "by",
        "is", "are", "was", "were", "at", "on", "in", "it", "we", "you", "they", "she", "he", "my", "our", "your")
    private val subjects = setOf("i", "we", "you", "they", "he", "she", "it")
    private val third = setOf("he", "she", "it")
    private val modals = setOf("could", "would", "should", "might", "must")
    private val participles = EnglishForms.participle
    private val verbs = EnglishForms.present
    private val pluralVerbs = EnglishForms.plain
    private val base = EnglishForms.infinitive
    private val helpers = setOf("did", "didn't", "doesn't", "don't", "can", "cannot", "will", "shall", "would",
        "should", "could", "might", "must", "won't", "can't", "couldn't", "wouldn't", "shouldn't", "mustn't")
    private val quantity = setOf("many", "several", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "few", "these", "those")
    private val contractions = mapOf("im" to "I’m", "ive" to "I’ve", "ill" to "I’ll", "id" to "I’d",
        "weve" to "we’ve", "youve" to "you’ve", "theyve" to "they’ve", "whats" to "what’s", "thats" to "that’s",
        "shouldve" to "should’ve", "wouldve" to "would’ve", "couldve" to "could’ve", "mustve" to "must’ve",
        "youll" to "you’ll", "theyll" to "they’ll", "itll" to "it’ll", "theres" to "there’s", "wont" to "won’t")
    private val apostrophes = mapOf("dont" to "don’t", "doesnt" to "doesn’t", "didnt" to "didn’t",
        "isnt" to "isn’t", "arent" to "aren’t", "wasnt" to "wasn’t", "werent" to "weren’t",
        "cant" to "can’t", "couldnt" to "couldn’t", "wouldnt" to "wouldn’t", "shouldnt" to "shouldn’t",
        "hasnt" to "hasn’t", "havent" to "haven’t", "hadnt" to "hadn’t", "youre" to "you’re", "theyre" to "they’re")
    private val soundsLikeVowel = Regex("^(?:hour|honest|honou?r|heir)")
    private val soundsLikeConsonant = Regex("^(?:uni(?:t|ver|f|on|que|corn|form|later)|user|use|usual|util|euro|once|one$|ubiq)")
    private val ambiguous = Regex("^(?:herb|historic|hotel|u[kr]|u[rs]l|sql|gif|xray|ufo|html|http|mba|mri|faq)")
    private val spaces = Regex("""(?<=\p{L})[ \t]+([,;!?])(?=\s|$)""")
    private val missingSpace = Regex("""(?<=\p{L})[,;](?=\p{L})""")

    /** Only offer agreement changes when the pronoun is likely to be the subject of a statement.
     * "Does she work", "Can he go", "I suggest he go" and "If I were" are all legitimate. */
    private fun statement(previous: String) = previous.isEmpty() ||
        previous in setOf("and", "but", "because", "or", "so", "when", "while", "then", "think", "know", "said")

    fun check(text: String): List<Issue> {
        val found = mutableListOf<Issue>()
        val skipped = mutableListOf<IntRange>()
        fun add(range: IntRange, fix: String, kind: Int, why: Int) {
            val old = text.substring(range)
            if (found.lastOrNull()?.end?.let { it > range.first } == true || old == fix) return
            found += Issue(range.first, old, fix, kind, why)
        }
        // Only adjacent words separated by horizontal space belong to the same construction.
        var last: MatchResult? = null
        var previous = ""
        for (match in token.findAll(text)) {
            val raw = match.value
            val left = last?.takeIf { a -> (a.range.last + 1 until match.range.first).all { text[it] == ' ' || text[it] == '\t' } }
            val a = left?.value?.lowercase()?.replace('’', '\'').orEmpty()
            val b = raw.lowercase().replace('’', '\'')
            val pre = if (left == null) "" else previous
            previous = a
            last = match
            if (raw.length > 35 || !english.matches(raw)) { skipped.add(match.range); continue }
            fun replace(fix: String, kind: Int, why: Int) {
                val wanted = when {
                    raw.length > 1 && raw.all { it.isUpperCase() } -> fix.uppercase()
                    raw[0].isUpperCase() -> fix.replaceFirstChar { it.uppercase() }
                    else -> fix
                }
                add(match.range, wanted, kind, why)
            }
            fun pair(fix: String, kind: Int, why: Int) {
                if (left != null) add(left.range.first..match.range.last, fix, kind, why)
            }
            val agree = when {
                a == "i" && b in setOf("is", "are") -> "am"
                a in third && b in setOf("am", "are") -> "is"
                a in setOf("we", "they", "you") && b in setOf("am", "is") -> "are"
                a in setOf("we", "they", "you") && b == "was" -> "were"
                a in third && b == "have" -> "has"
                a in third && b == "do" -> "does"
                a in third && b == "don't" -> "doesn’t"
                a in third -> verbs[b]
                a in subjects && b == "has" -> "have"
                a in subjects && b == "does" -> "do"
                a in subjects && b == "doesn't" -> "don’t"
                a in subjects -> pluralVerbs[b]
                else -> null
            }
            when {
                a == b && b in repeatable -> pair(left!!.value, R.string.grammar_repeat, R.string.grammar_repeat_why)
                agree != null && statement(pre) -> replace(agree, R.string.grammar_agreement, R.string.grammar_agreement_why)
                a in modals && b == "of" && !text.startsWith(" course", match.range.last + 1, true) ->
                    replace("have", R.string.grammar_verb, R.string.grammar_modal_why)
                a in setOf("have", "has", "had", "i've", "we've", "they've", "you've", "haven't", "hasn't", "hadn't") && b in participles ->
                    replace(participles.getValue(b), R.string.grammar_verb, R.string.grammar_participle_why)
                a in helpers && b in base ->
                    replace(base.getValue(b), R.string.grammar_verb, R.string.grammar_base_why)
                a == "more" && b in EnglishForms.comparisons ->
                    pair(if (left!!.value.first().isUpperCase()) b.replaceFirstChar { it.uppercase() } else b,
                        R.string.grammar_comparison, R.string.grammar_more_why)
                (a in EnglishForms.comparisons || a == "rather") && b == "then" && a !in setOf("later","sooner") ->
                    replace("than", R.string.grammar_comparison, R.string.grammar_than_why)
                b in EnglishForms.regularized && a in subjects && statement(pre) ->
                    replace(EnglishForms.regularized.getValue(b), R.string.grammar_verb, R.string.grammar_past)
                b in EnglishForms.plurals && a in quantity && b !in setOf("persons","peoples") ->
                    replace(EnglishForms.plurals.getValue(b), R.string.grammar_number, R.string.grammar_plural)
                a == "many" && b in EnglishForms.uncountable || a == "much" && b in EnglishForms.countable -> {
                    val fixed = if (a == "many") "much" else "many"
                    add(left!!.range, if (left.value.first().isUpperCase()) fixed.replaceFirstChar { it.uppercase() } else fixed,
                        R.string.grammar_number, R.string.grammar_much)
                }
                a in setOf("these","those") && b in setOf("is","was","has","does") ->
                    replace(mapOf("is" to "are", "was" to "were", "has" to "have", "does" to "do").getValue(b),
                        R.string.grammar_agreement, R.string.grammar_agreement_why)
                a in setOf("this","that") && b in setOf("are","have","do") && pre.isEmpty() ->
                    replace(mapOf("are" to "is", "have" to "has", "do" to "does").getValue(b),
                        R.string.grammar_agreement, R.string.grammar_agreement_why)
                a in setOf("everyone","somebody","anyone","nobody","everybody","someone","everything","nothing","something") &&
                    b in setOf("are","have","do","don't") && statement(pre) ->
                    replace(mapOf("are" to "is", "have" to "has", "do" to "does", "don't" to "doesn’t").getValue(b),
                        R.string.grammar_agreement, R.string.grammar_indefinite)
                "$a $b" in EnglishForms.prepositions -> replace(EnglishForms.prepositions.getValue("$a $b"),
                    R.string.grammar_preposition, R.string.grammar_pair)
                b in EnglishForms.phrases && raw.drop(1).all(Char::isLowerCase) ->
                    replace(EnglishForms.phrases.getValue(b), R.string.grammar_spacing, R.string.grammar_separate)
                a in setOf("between","with","from","to","about") && b == "i" && pre != "and" && raw == "I" ->
                    replace("me", R.string.grammar_pronoun, R.string.grammar_object)
                a == "your" && b in setOf("wrong","doing","getting","invited") &&
                    pre.isEmpty() && left != null ->
                    add(left.range, if (left.value[0].isUpperCase()) "You’re" else "you’re", R.string.grammar_apostrophe, R.string.grammar_your)
                a in setOf("a", "an") && raw.length > 1 && raw.all(Char::isLowerCase) && !ambiguous.containsMatchIn(b) -> {
                    val vowel = soundsLikeVowel.containsMatchIn(b) || (b.first() in "aeiou" && !soundsLikeConsonant.containsMatchIn(b))
                    if (vowel != (a == "an")) {
                        val article = if (vowel) "an" else "a"
                        add(left!!.range, if (left.value.first().isUpperCase()) article.replaceFirstChar { it.uppercase() } else article,
                            R.string.grammar_article, R.string.grammar_article_why)
                    }
                }
                b in contractions && b !in setOf("ill","id") && !raw.all(Char::isUpperCase) ->
                    replace(contractions.getValue(b), R.string.grammar_apostrophe, R.string.grammar_apostrophe_why)
                raw == "i" -> replace("I", R.string.grammar_case, R.string.grammar_case_why)
                b in apostrophes -> replace(apostrophes.getValue(b), R.string.grammar_apostrophe, R.string.grammar_apostrophe_why)
            }
        }
        val punctuation = spaces.findAll(text).map { Issue(it.range.first, it.value, it.groupValues[1],
            R.string.grammar_spacing, R.string.grammar_space_before) } +
            missingSpace.findAll(text).map { Issue(it.range.first, it.value, it.value + " ",
                R.string.grammar_spacing, R.string.grammar_space_after) }
        return (found + punctuation.filter { mark -> skipped.none { mark.start in it } }).sortedBy { it.start }
    }
}
