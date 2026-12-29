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

    /** Who found an issue: these rules, the word lists ([Words] for a spelling nobody has, [Context] for a real word out of
     * place), a writing model, or the spell checker chosen in Android. */
    enum class By { Rules, Words, Context, Model, System }
    /** [fixes] are the ways to put it right, [suggestion] the one chosen. [sure]: it may go into Fix all. */
    data class Issue(val start: Int, val original: String, val suggestion: String, val kind: Int, val why: Int,
                     val by: By = By.Rules, val fixes: List<String> = emptyList(), val sure: Boolean = false,
                     val language: String? = null) {
        val end get() = start + original.length
    }

    private val token = Regex("""`[^`\n]*`|(?<!\S)\S*[@/#_\\]\S*|(?<!\S)\S*://\S*|\b[\p{L}\d]+(?:['’.-][\p{L}\d]+)*\b""")
    private val english = Regex("[A-Za-z]+(?:['’][A-Za-z]+)?")
    private val repeatable = setOf("the", "a", "an", "and", "or", "but", "for", "of", "from", "to", "with", "by",
        "is", "are", "was", "were", "at", "on", "in", "it", "we", "you", "they", "she", "he", "my", "our", "your")
    private val gerunds = mapOf("see" to "seeing", "hear" to "hearing", "meet" to "meeting", "work" to "working",
        "speak" to "speaking", "read" to "reading", "join" to "joining", "visit" to "visiting", "receive" to "receiving",
        "discuss" to "discussing", "talk" to "talking", "get" to "getting", "learn" to "learning", "try" to "trying")
    private val periods = Regex("""^\s+(?:seconds?|minutes?|hours?|days?|weeks?|months?|years?)\b""", RegexOption.IGNORE_CASE)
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
    private val perfect = setOf("have", "has", "had", "i've", "we've", "they've", "you've", "haven't", "hasn't", "hadn't")
    private val adverbs = setOf("just", "already", "never", "always", "recently", "finally", "also", "ever", "often")
    private val reasonsForTo = setOf("want", "wants", "wanted", "need", "needs", "needed", "going", "trying", "tried",
        "have", "has", "had", "hope", "hopes", "plan", "plans", "intend", "intends", "decided", "able", "unable")
    private val modalQuestions = helpers + setOf("does","may")
    private val linking = setOf("am", "is", "are", "was", "were")
    private val articleExceptions = setOf("a", "an", "and", "of", "on", "or", "at", "in", "it", "if", "is", "out", "up")
    private val blockers = setOf("of", "on", "in", "for", "from", "to", "about", "at", "by", "with", "over", "under")
    private val definitePredicates = setOf("going", "doing", "coming", "making", "trying", "waiting", "working",
        "looking", "getting", "leaving", "wearing", "watching", "talking", "being", "saying", "playing", "taking",
        "planning", "learning", "asking", "calling", "feeling", "starting", "running", "missing", "using", "thinking")
    private val confused = mapOf("your" to "you’re", "their" to "they’re", "there" to "they’re", "its" to "it’s")
    private val singularPerson = setOf("person", "man", "woman", "student", "doctor", "teacher", "friend", "worker",
        "employee", "parent", "user", "child", "customer")
    private val descriptiveVerbs = setOf("want", "need", "know", "believe", "think", "understand", "like", "prefer",
        "work", "live", "try", "study", "give", "take", "make", "come", "go", "say", "feel", "see", "expect")
    private val startsClause = setOf("and", "but", "because", "or", "so", "when", "while", "then", "think", "know", "said")
    private val spaces = Regex("""(?<=\p{L})[ \t]+([,;!?])(?=\s|$)""")
    private val missingSpace = Regex("""(?<=\p{L})[,;](?=\p{L})""")

    /** Only offer agreement changes when the pronoun is likely to be the subject of a statement.
     * "Does she work", "Can he go", "I suggest he go" and "If I were" are all legitimate. */
    private fun statement(previous: String) = previous.isEmpty() ||
        previous in startsClause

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
        var earlier = ""
        for (match in token.findAll(text)) {
            val raw = match.value
            val left = last?.takeIf { a -> (a.range.last + 1 until match.range.first).all { text[it] == ' ' || text[it] == '\t' } }
            val a = left?.value?.lowercase()?.replace('’', '\'').orEmpty()
            val b = raw.lowercase().replace('’', '\'')
            val pre = if (left == null) "" else previous
            val beforeModifier = earlier
            earlier = pre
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
            fun replaceFirst(fix: String, kind: Int, why: Int) {
                val word = left ?: return
                val wanted = when {
                    word.value.length > 1 && word.value.all(Char::isUpperCase) -> fix.uppercase()
                    word.value.first().isUpperCase() -> fix.replaceFirstChar { it.uppercase() }
                    else -> fix
                }
                add(word.range, wanted, kind, why)
            }
            fun startsSentence(): Boolean {
                var i = (left ?: return false).range.first - 1
                while (i >= 0 && text[i].isWhitespace()) i--
                return i < 0 || text[i] in ".!?"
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
                pre == "forward" && a == "to" && beforeModifier in setOf("look", "looks", "looking", "looked") && b in gerunds ->
                    replace(gerunds.getValue(b), R.string.grammar_verb, R.string.grammar_gerund)
                a == "since" && b in quantity && periods.containsMatchIn(text.substring(match.range.last + 1).take(16)) &&
                    !text.substring(match.range.last + 1).take(24).contains(" ago", ignoreCase = true) ->
                    replaceFirst("for", R.string.grammar_preposition, R.string.grammar_since)
                a == b && b in repeatable -> pair(left!!.value, R.string.grammar_repeat, R.string.grammar_repeat_why)
                agree != null && statement(pre) && pre != "and" -> replace(agree, R.string.grammar_agreement,
                    if (a in third) R.string.grammar_third else R.string.grammar_agreement_why)
                // "Did he went?" and "I want to went", but never "What did the book say?"
                b in base && ((a in subjects && pre in modalQuestions && b !in linking) ||
                    (a == "to" && pre in reasonsForTo) || (pre in helpers && a == "not")) ->
                    replace(base.getValue(b), R.string.grammar_verb, R.string.grammar_base_why)
                a in singularPerson && pre in setOf("each", "every", "a", "an") && b in descriptiveVerbs ->
                    replace(verbs[b] ?: continue, R.string.grammar_agreement, R.string.grammar_singular)
                a in singularPerson && pre in setOf("each", "every", "a", "an") && b in setOf("are","have","do","don't") ->
                    replace(mapOf("are" to "is", "have" to "has", "do" to "does", "don't" to "doesn’t").getValue(b),
                        R.string.grammar_agreement, R.string.grammar_singular)
                a in confused && statement(pre) && (b in definitePredicates || (a == "your" && b in setOf("wrong","invited"))) &&
                    !(a in setOf("your","their","its") && text.startsWith(" ", match.range.last + 1) &&
                        text.substring(match.range.last + 2).takeWhile(Char::isLetter).lowercase() in
                            setOf("is","was","has","had","will","can","time","room","shoes","clothes","class","style","team","group","skills","days","life","hours","order","plan")) ->
                    replaceFirst(confused.getValue(a), R.string.grammar_apostrophe, R.string.grammar_contracted_be)
                a == "to" && b in setOf("much", "many", "late", "early", "big", "small", "expensive", "difficult",
                    "fast", "slow", "long", "short", "hard", "far", "high", "low", "hot", "cold", "tired") &&
                    pre in setOf("is", "are", "was", "were", "i'm", "it's", "that's", "you're", "they're", "seems", "looks") ->
                    replaceFirst("too", R.string.grammar_word_choice, R.string.grammar_too)
                a == "less" && b in setOf("mistakes", "errors", "people", "students", "children", "questions", "problems", "files") ->
                    replaceFirst("fewer", R.string.grammar_number, R.string.grammar_fewer)
                a == "more" && b == "then" && text.getOrNull(match.range.last + 2)?.isDigit() == true ->
                    replace("than", R.string.grammar_comparison, R.string.grammar_than_why)
                a in modals && b == "of" && pre !in setOf("the", "a", "our", "my", "their", "his", "her") &&
                    !text.startsWith(" course", match.range.last + 1, true) ->
                    replace("have", R.string.grammar_verb, R.string.grammar_modal_why)
                (a in perfect || (pre in perfect && a in adverbs)) && b in participles ->
                    replace(participles.getValue(b), R.string.grammar_verb, R.string.grammar_participle_why)
                a in helpers && b in base && !(a == "did" && b in linking) && !(a == "will" && (pre.endsWith("'s") ||
                    pre in setOf("the", "a", "my", "his", "her", "their", "your", "our", "free"))) &&
                    !(a in setOf("can","may") && b in setOf("is","was","has","does") && pre !in subjects) ->
                    replace(base.getValue(b), R.string.grammar_verb, R.string.grammar_base_why)
                a == "more" && b in EnglishForms.comparisons ->
                    pair(if (left!!.value.first().isUpperCase()) b.replaceFirstChar { it.uppercase() } else b,
                        R.string.grammar_comparison, R.string.grammar_more_why)
                (a in EnglishForms.comparisons || a == "rather") && b == "then" && a !in setOf("later","sooner") ->
                    replace("than", R.string.grammar_comparison, R.string.grammar_than_why)
                a in EnglishForms.pluralSubjects && (pre.isEmpty() || pre in quantity) &&
                    (if (pre.isEmpty()) startsSentence() else beforeModifier !in blockers) &&
                    b in setOf("is","has","was","does","doesn't") ->
                    replace(mapOf("is" to "are", "was" to "were", "has" to "have", "does" to "do", "doesn't" to "don’t").getValue(b),
                        R.string.grammar_agreement, R.string.grammar_multiple)
                a in quantity && b in EnglishForms.singularToPlural && (match.range.last + 1 == text.length ||
                    text[match.range.last + 1] in ".!?,;:" || text.startsWith(" are ", match.range.last + 1, true)) ->
                    replace(EnglishForms.singularToPlural.getValue(b), R.string.grammar_number, R.string.grammar_several)
                b in EnglishForms.massNouns && raw == b ->
                    replace(b.dropLast(1), R.string.grammar_number, R.string.grammar_mass)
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
                a in setOf("this","that") && b in setOf("are","have","do") && pre.isEmpty() && startsSentence() ->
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
                a in setOf("between","with","from","to","about") && b == "i" && raw == "I" &&
                    (text.length == match.range.last + 1 || text[match.range.last + 1] in ",.!?;") ->
                    add(match.range, "me", R.string.grammar_pronoun, R.string.grammar_object)
                a in setOf("each","every") && b in EnglishForms.singular && b !in setOf("people","lives") &&
                    (match.range.last + 1 == text.length || text[match.range.last + 1] in ".!?,;:" ||
                        listOf(" is ", " was ", " has ").any { text.startsWith(it, match.range.last + 1, true) }) ->
                    replace(EnglishForms.singular.getValue(b), R.string.grammar_number, R.string.grammar_each)
                a in setOf("a", "an") && b in EnglishForms.uncountable &&
                    b in setOf("advice","information","equipment","furniture","homework","luggage","evidence") &&
                    (text.length == match.range.last + 1 || text[match.range.last + 1] in ".!?,;:" ||
                        listOf(" and ", " to ", " about ", " from ", " for ").any { text.startsWith(it, match.range.last + 1, true) }) ->
                    replaceFirst("some", R.string.grammar_article, R.string.grammar_some)
                a in setOf("a", "an") && b !in articleExceptions && raw.length > 1 && raw.all(Char::isLowerCase) && !ambiguous.containsMatchIn(b) -> {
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
                b in apostrophes && !raw.all(Char::isUpperCase) -> replace(apostrophes.getValue(b), R.string.grammar_apostrophe, R.string.grammar_apostrophe_why)
                raw == b && b in EnglishForms.spelling -> {
                    val fixed = EnglishForms.spelling.getValue(b)
                    if (fixed.contains('\'')) replace(fixed, R.string.grammar_apostrophe, R.string.grammar_apostrophe_why)
                    else replace(fixed, R.string.grammar_spelling, R.string.grammar_spelling_why)
                }
            }
        }
        val punctuation = spaces.findAll(text).map { Issue(it.range.first, it.value, it.groupValues[1],
            R.string.grammar_spacing, R.string.grammar_space_before) } +
            missingSpace.findAll(text).map { Issue(it.range.first, it.value, it.value + " ",
                R.string.grammar_spacing, R.string.grammar_space_after) }
        return (found + punctuation.filter { mark -> skipped.none { mark.start in it } }).sortedBy { it.start }
    }
}
