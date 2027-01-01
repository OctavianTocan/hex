package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.DictationField
import ly.anoma.hex.keyboard.EditorWord
import ly.anoma.hex.keyboard.MiddleChoices
import ly.anoma.hex.keyboard.dictationInsertion
import ly.anoma.hex.own.Grammar
import ly.anoma.hex.own.GrammarEdits
import ly.anoma.hex.own.MeetingVoices
import ly.anoma.hex.own.ModelOrder
import ly.anoma.hex.own.ModelRanking
import ly.anoma.hex.own.ModelCatalogFacts
import ly.anoma.hex.own.Models
import ly.anoma.hex.own.PersonalFixes
import ly.anoma.hex.own.Settling
import ly.anoma.hex.own.Spelling
import ly.anoma.hex.own.studies
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.typing.TypingModel

/** Rules about words, on the app's own code with the word lists that ship: digits inside a word, the likely next key, corrections, spelling,
 * grammar, completions in the middle and what goes around a dictation. Then three that stand by themselves: naming voices, the order of
 * the speech models, and when h4x asks to make a fix by itself. */
internal object Words {
    private val broken = AtomicInteger()
    private val said = HashSet<String>()
    private fun wrong(what: String, how: String) = synchronized(said) { broken.incrementAndGet(); if (said.add(what)) println("BROKEN $what\n    $how\n") }
    private lateinit var assets: File
    private val typing = ThreadLocal.withInitial { Typing(assets) }
    private val real = Typing.Way("as the app is set up", true, false, 36, null, emptyList())
    private fun <T> each(all: List<T>, check: (T) -> Unit): Int { IntStream.range(0, all.size).parallel().forEach { check(all[it]) }; return all.size }

    /** The commonest words of only plain letters. */
    private fun common(model: TypingModel, count: Int, long: IntRange) = (0 until model.size).filter { model.length(it) in long }
        .sortedBy { model.unigramCost(it) }.asSequence().map(model::text).filter { word -> word.all { it in 'a'..'z' } }.take(count).toList()

    /** The [most] commonest words with a letter left out, a letter twice, or two letters swapped. */
    private fun slips(model: TypingModel, most: Int) = common(model, most, 3..9).flatMap { word ->
        word.indices.flatMap { at -> listOf(word.removeRange(at, at + 1), word.substring(0, at) + word[at] + word.substring(at)) } +
            (1 until word.length).map { at -> word.substring(0, at - 1) + word[at] + word[at - 1] + word.substring(at + 1) }
    }.distinct()

    /** A digit hit inside a word becomes a letter beside it, or goes, or stays. Nothing else changes. */
    private fun digits(most: Int): Int {
        val model = typing.get().decoder("en").model
        val top = "qwertyuiop"
        fun place(digit: Char) = if (digit == '0') 9 else digit - '1'
        // A digit sits on its key of the top row, so the keys around that one are beside it.
        val under = "asdfghjkl"
        fun beside(digit: Char, letter: Char) = top.indexOf(letter).let { it >= 0 && abs(it - place(digit)) <= 1 } ||
            under.indexOf(letter).let { it >= 0 && abs(it + .5 - place(digit)) <= 1 }
        /** What space may make of [typed]. */
        fun may(typed: String, now: String): Boolean {
            fun from(i: Int, j: Int): Boolean = when {
                i == typed.length -> j == now.length
                typed[i].isDigit() -> j < now.length && beside(typed[i], now[j].lowercaseChar()) && from(i + 1, j + 1) ||
                    (beside(typed[i], typed[i - 1]) || beside(typed[i], typed.getOrElse(i + 1) { ' ' })) && from(i + 1, j)
                else -> j < now.length && now[j].lowercaseChar() == typed[i] && from(i + 1, j + 1)
            }
            return typed == now || from(0, 0)
        }
        class Case(val typed: String, val stays: Boolean, val kind: Int = Typing.SENTENCES, val symbols: Boolean = false)
        val cases = ArrayList<Case>()
        for (word in common(model, most, 2..9)) for (digit in '0'..'9') for (at in 0..word.length)
            cases += Case(word.substring(0, at) + digit + word.substring(at), at == 0 || at == word.length)
        for (word in common(model, most / 6, 4..9)) for (a in 1 until word.length) for (b in a until word.length) for (one in "0359") for (two in "148") {
            val typed = word.substring(0, a) + one + word.substring(a, b) + two + word.substring(b)
            cases += Case(typed, b == a)
            if (b + 1 < word.length) cases += Case(word.substring(0, a) + one + word.substring(a, b) + two + word[b] + one + word.substring(b + 1), true)
        }
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val exact = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        for (word in common(model, most / 6, 3..9)) for (digit in '0'..'9') for (at in 1 until word.length) {
            val typed = word.substring(0, at) + digit + word.substring(at)
            cases += Case(typed, true, password); cases += Case(typed, true, exact); cases += Case(typed, true, symbols = true)
        }
        for (word in listOf("mp3s", "k8s", "log4j", "mp3", "covid19", "b2b", "gr8t", "l8er", "b4hand", "sk8er", "h8ers")) cases += Case(word, true)
        val changed = AtomicInteger()
        each(cases) { case ->
            val run = typing.get().Run(real, "and ", 4, case.kind)
            for (key in case.typed) {
                if (key.isDigit() && case.symbols) run.engine.symbolsPage()
                run.take(if (key.isDigit()) Typing.Mark("$key") else Typing.Type("$key"))
                if (key.isDigit() && case.symbols) run.engine.letters()
            }
            if (run.field.text != "and ${case.typed}") wrong("A digit or a letter beside it changed the text while typing", "${case.typed}: \"${run.field.text}\"")
            run.take(Typing.Space)
            val now = run.field.text
            val how = "\"${case.typed}\" ${if (case.symbols) "from the symbols page " else ""}in a field of kind ${case.kind}: \"$now\""
            if (!now.startsWith("and ") || !now.endsWith(" ") && case.kind == Typing.SENTENCES) return@each wrong("Space after a digit changed something else", how)
            val word = now.removePrefix("and ").trimEnd()
            if (word != case.typed) changed.incrementAndGet()
            if (case.stays && word != case.typed) wrong("A word with a digit had to stay and changed", how)
            else if (!may(case.typed, word)) wrong("More than the digit changed", how)
            if (word != case.typed && run.engine.canUndoAutocorrection) { run.engine.undoAutocorrection(); if (run.field.text.trimEnd() != "and ${case.typed}") wrong("Undo doesn't bring the digit back", "$how, then \"${run.field.text}\"") }
        }
        println("    ${changed.get()} of ${cases.size} changed")
        return cases.size
    }

    /** The ringed key: agreement with the independently enumerated distribution of dictionary continuations, and gone with the word. */
    private fun nextKeys(most: Int): Int = listOf("en", "es").sumOf { nextKeys(it, most) }

    private fun nextKeys(language: String, most: Int): Int {
        val keyboard = Typing.Way("$language key hints", true, false, 36, null, emptyList(), language)
        val decoder = typing.get().decoder(language); val model = decoder.model
        val words = (0 until model.size).map(model::text)
        val starts = common(model, most, 1..12).flatMap { word -> (1..word.length).map(word::take) }.distinct()
        val ringed = AtomicInteger(); val previousPolicy = AtomicInteger()
        val before = if (language == "en") listOf("" to "", "and " to "and", "I would " to "would", "of the " to "the")
            else listOf("" to "", "y " to "y", "me gusta " to "gusta", "de la " to "la")
        val byStart = words.indices.groupBy { words[it].take(1) }
        val cases = before.flatMap { b -> starts.map { b to it } }
        each(cases) { (context, prefix) ->
            val run = typing.get().Run(keyboard, context.first, context.first.length) { nextKey = true }
            val plain = typing.get().Run(keyboard, context.first, context.first.length)
            run.take(Typing.Type(prefix)); plain.take(Typing.Type(prefix))
            val ring = run.strip.next
            val how = "\"${run.field.text}\" rings $ring"
            if (run.field.text != plain.field.text) wrong("The likely key changed what is typed", how)
            val own = typing.get().decoder(language).model; val last = own.context(context.second)
            val mass = HashMap<Char, Double>()
            for (id in byStart[prefix.take(1)].orEmpty()) if (words[id].startsWith(prefix)) {
                val key = words[id].getOrElse(prefix.length) { ' ' }
                // An accent is typed on its letter's key.
                mass.merge(java.text.Normalizer.normalize(key.toString(), java.text.Normalizer.Form.NFD)[0], exp(-own.languageCost(last, id)), Double::plus)
            }
            val total = mass.values.sum()
            // Independently enumerate dictionary continuations. A one-letter prefix has a higher bar;
            // otherwise require both a majority and a margin over the runner-up. A tie must abstain.
            val ranked = mass.entries.sortedByDescending { it.value }
            val winner = ranked.firstOrNull(); val second = ranked.getOrNull(1)?.value ?: 0.0
            val minimum = if (prefix.length == 1) .78 else .58
            val expected = winner?.takeIf { total > 0 && it.value >= minimum * total && it.value >= 1.8 * second }
                ?.key?.takeIf { it == ' ' || it.isLetter() }
            if (ring != null) ringed.incrementAndGet()
            if (winner != null && total > 0 && winner.value >= .8 * total && (winner.key == ' ' || winner.key.isLetter())) previousPolicy.incrementAndGet()
            if (ring != expected) wrong("Next-key choice disagrees with independently counted continuations", "$how: expected $expected, $mass of $total")
            for (step in listOf(Typing.Space, Typing.Mark("."), Typing.Enter)) {
                val one = typing.get().Run(keyboard, context.first, context.first.length) { nextKey = true }
                one.take(Typing.Type(prefix)); one.take(step)
                if (one.strip.next != null) wrong("The ring stays after the word", "$how, then $step")
            }
        }
        println("    $language: ${ringed.get()} of ${cases.size} prefixes have a clear next key (prior 80% threshold: ${previousPolicy.get()}); coverage, not typing accuracy")
        return cases.size
    }

    /** What Space puts in for a misspelled word: a real word, never one that is mostly other letters, the same as a comma and a full stop put in,
     * and never again once it was put back by hand. */
    private fun corrections(most: Int): Int {
        val list = slips(typing.get().decoder("en").model, most)
        val changed = AtomicInteger()
        each(list) { slip ->
            val model = typing.get().decoder("en").model
            fun word(step: Typing.Step): Pair<String, Typing.Run> {
                val run = typing.get().Run(real, "and ", 4); run.take(Typing.Type(slip)); run.take(step)
                return run.field.text.removePrefix("and ").trimEnd(' ', ',', '.') to run
            }
            val (now, run) = word(Typing.Space); val how = "\"$slip\": \"${run.field.text}\""
            if (!run.field.text.startsWith("and ")) return@each wrong("A correction changed another word", how)
            if (now != slip) {
                changed.incrementAndGet()
                // "how's" counts by "how": the lists hold only the commonest of these.
                fun real(word: String) = word.lowercase().replace('’', '\'').let { one -> listOf(one, one.substringBefore('\'')).any { model.index(it) >= 0 || model.known(it) } }
                if (!now.split(' ').all(::real)) wrong("A correction isn't a word", how)
                if (' ' !in now && now.length == slip.length && slip.length >= 5 && now.indices.count { !now[it].equals(slip[it], true) } * 2 > slip.length) wrong("A correction is mostly other letters", how)
                run.engine.undoAutocorrection()
                if (run.field.text.trimEnd() != "and $slip") wrong("Undo doesn't bring the word back", "$how, then \"${run.field.text}\"")
                else { run.take(Typing.Space); run.take(Typing.Mark(".")); if (!run.field.text.startsWith("and $slip")) wrong("A word put back by hand is corrected again", "$how, then \"${run.field.text}\"") }
            }
            if (model.index(slip) < 0 && !model.known(slip)) for (mark in listOf(",", ".")) word(Typing.Mark(mark)).first.let { if (it != now) wrong("Space and a mark correct differently", "$how, with $mark \"$it\"") }
        }
        println("    ${changed.get()} corrected")
        return list.size
    }

    /** Models in the order of their errors: only figures of one test are compared, other figures come after them and none at all last. */
    private fun ranking(): Int {
        val phone = Phone(assets); val all = Models.all(phone); var count = 0
        for (language in DictationLanguage.entries) for (only in listOf(all) + all.map { all - it } + all.map { listOf(it) } + all.zipWithNext { a, b -> listOf(a, b) }) {
            count++
            val ranking = ModelRanking(phone, language, only, only.filter { it.writes(language) })
            val able = only.filter { it.writes(language) }; val order = ranking.sorted(able, ModelOrder.Accuracy)
            fun how() = "${language.code}, ${only.size} models: ${order.map { "${it.id} ${ranking.errors(it)}" }}"
            val groups = order.map { model -> ranking.errors(model).let { if (it == null) 2 else if (it.same) 0 else 1 } }
            if (groups != groups.sorted()) wrong("Models without a comparable figure stand before others", how())
            val same = order.filter { ranking.errors(it)?.same == true }
            if (same.map { ranking.errors(it)!!.percent }.zipWithNext().any { (a, b) -> a > b }) wrong("Models aren't in the order of their errors", how())
            if (order.any { ranking.accuracy(it) != null && ranking.errors(it)?.same != true }) wrong("A bar compares figures from different tests", how())
            if (able.any { model -> ranking.errors(model) != null && model.test?.language != language.code && studies.none { it.language == language.code && model.id in it.wer && it.current(only) } && ModelCatalogFacts.speech(phone,model)?.forLanguage(language.code).orEmpty().none{it.percent==ranking.errors(model)?.percent} }) wrong("A figure from another language or pin is shown", how())
            val tests=same.map{ranking.errors(it)?.group}
            if(tests.distinct().size>1||null in tests)wrong("Figures from different sources or error metrics are compared", "${how()}: $tests")
            for(model in same){val rate=ranking.errors(model)!!;val reviewed=studies.any{it.language==language.code&&it.current(only)&&it.wer[model.id]?.toDoubleOrNull()==rate.percent&&rate.group=="reviewed:${it.source}:${it.language}"}
                val published=ModelCatalogFacts.speech(phone,model)?.forLanguage(language.code).orEmpty().any{it.group==rate.group&&it.percent==rate.percent&&(it.metric=="CER")==rate.letters}
                if(!reviewed&&!published)wrong("Comparable figure lacks exact source/language/metric evidence",how())
            }
            for (model in able) if (R.string.own_badge_accurate in ranking.badges(model) && (ranking.errors(model)?.same != true || same.any { ranking.errors(it)!!.percent < ranking.errors(model)!!.percent })) wrong("A model is called the most accurate and isn't", how())
            for (by in ModelOrder.entries) if (ranking.sorted(able, by).toSet() != able.toSet()) wrong("Ordering loses a model", how())
        }
        return count
    }

    /** Asking to make a fix by itself: only after three times yes to the same one, and never after a no. */
    private fun fixes(): Int {
        val events = listOf("yes", "yes to another", "taken back", "no", "forgotten")
        var orders = listOf(emptyList<String>()); repeat(7) { orders = orders + orders.filter { one -> one.size == it }.flatMap { one -> events.map { one + it } } }
        for (order in orders) {
            val phone = Phone(assets); var yes = 0; var other = 0; var no = false
            for (event in order) when (event) {
                "yes" -> {
                    yes = minOf(yes + 1, 3)
                    if (PersonalFixes.accepted(phone, "Teh", "the") != (yes == 3 && !no)) wrong("h4x asks at the wrong time", "$order")
                }
                "yes to another" -> { other = minOf(other + 1, 3); if (PersonalFixes.accepted(phone, "teh", "tech") != (other == 3)) wrong("h4x asks at the wrong time", "$order") }
                "taken back" -> { PersonalFixes.takenBack(phone, "teh", "The"); if (yes > 0) yes-- }
                "no" -> { PersonalFixes.declined(phone, "teh", "the"); no = true }
                else -> { PersonalFixes.forget(phone); yes = 0; other = 0; no = false }
            }
        }
        return orders.size
    }

    /** Spelling: only words no list has are called misspelled, every fix is a word, and one's own words are left alone. */
    private fun spelling(most: Int): Int {
        val model = typing.get().decoder("en").model
        val slips = slips(model, most)
        val sentences = listOf("we saw the %s in the house", "%s is what they said", "I told you: “%s”, and they left", "send it to %s@mail.com or /home/%s now", "see `%s` and #%s")
        val found = AtomicInteger()
        val cases = slips.flatMap { slip -> sentences.map { slip to it } }
        each(cases) { (slip, sentence) ->
            val text = sentence.replace("%s", slip); val here = typing.get()
            val spanish = listOf(here.decoder("en").model, here.decoder("es").model)
            for (models in listOf(spanish.take(1), spanish)) {
                val all = Spelling.check(text, models, { false }, context = true) { true }!!
                for (one in all) {
                    found.incrementAndGet()
                    val how = "\"$text\": ${one.word} to ${one.fixes}"
                    if (!text.startsWith(one.word, one.start)) wrong("A mark is in the wrong place", how)
                    val plain = one.word.lowercase()
                    if (!one.known && models.any { it.index(plain) >= 0 || it.known(plain) } && one.language == "en") wrong("A real word is called misspelled", how)
                    if (one.fixes.isEmpty() || one.word in one.fixes) wrong("A fix is missing or changes nothing", how)
                    if (one.fixes.any { fix -> models.none { it.index(fix.lowercase()) >= 0 || it.known(fix.lowercase()) } }) wrong("A fix isn't a word", how)
                    if (text.getOrNull(one.start - 1)?.let { it in "@/#`" } == true) wrong("An address or code is marked", how)
                }
                if (all.zipWithNext().any { (a, b) -> a.start + a.word.length > b.start }) wrong("Marks lie over each other", text)
                val at = text.indexOf(slip)
                if (Spelling.check(text, models, { it == slip.lowercase() }, context = false) { true }!!.any { it.word.equals(slip, true) }) wrong("One's own word is marked", text)
                if (Spelling.check(text, models, { false }, context = true, typingAt = at + slip.length) { true }!!.any { it.start == at }) wrong("The word being typed is marked", text)
            }
        }
        println("    ${found.get()} marks")
        return cases.size
    }

    private fun apply(text: String, issues: List<Grammar.Issue>) = issues.sortedByDescending { it.start }.fold(text) { now, one -> now.replaceRange(one.start, one.end, one.suggestion) }

    /** Grammar: every find is where it says, none lies over another, putting them in and out again gives the same text back, and it comes to an end. */
    private fun grammar(): Int {
        val words = listOf("i", "we", "he", "they", "you", "is", "are", "am", "was", "has", "have", "do", "don't", "dont", "a", "an", "the", "apple", "unit", "hour", "your", "its", "there", "their", "going", "want",
            "wants", "to", "too", "of", "should", "could", "went", "gone", "much", "many", "people", "person", "look", "forward", "see", "wont", "im", "id", "ill", "alot", "teh", "since", "two", "days", "less", "more", "then", "than", "Will", "I", "IT")
        val joins = listOf(" ", " , ", ",", ". ", "  ")
        val texts = ArrayList<String>()
        for (a in words) for (b in words) for (c in words) texts += "$a $b $c"
        for (a in words) for (b in words) for (one in joins) for (two in joins) texts += "$a$one$b${two}the"
        for (a in listOf("I look forward to", "a lot of", "they said that he", "one of the")) for (b in words) for (c in words) texts += "$a $b $c."
        val found = AtomicInteger()
        each(texts) { text ->
            val all = Grammar.check(text)
            found.addAndGet(all.size)
            val how = "\"$text\": ${all.map { "${it.original} to ${it.suggestion}" }}"
            if (all.any { !text.startsWith(it.original, it.start) }) wrong("Grammar points at the wrong place", how)
            if (all.any { it.original == it.suggestion }) wrong("Grammar offers what is there", how)
            if (all.sortedBy { it.start }.zipWithNext().any { (a, b) -> a.end > b.start }) wrong("Grammar finds lie over each other", how)
            // Fix all, as GrammarReview.together picks them: last one first, and undone the other way round.
            val sure = all.filter { it.kind == R.string.grammar_spelling || it.kind == R.string.grammar_case || it.kind == R.string.grammar_spacing || it.why == R.string.grammar_apostrophe_why }
            for (some in listOf(sure, all)) {
                val back = ArrayList<Grammar.Issue>(); var now = text
                for (one in some.sortedByDescending { it.start }) { now = now.replaceRange(one.start, one.end, one.suggestion); back += one.copy(original = one.suggestion, suggestion = one.original) }
                for (one in back.asReversed()) { if (!now.startsWith(one.original, one.start)) wrong("Undo doesn't find what it put in", how); now = now.replaceRange(one.start, one.end, one.suggestion) }
                if (now != text) wrong("Undo doesn't give the text back", how)
            }
            var now = text; val was = linkedSetOf(text)
            while (true) {
                val next = apply(now, Grammar.check(now))
                if (next == now) break
                if (!was.add(next)) { wrong("Grammar goes round in circles", "${was.toList()} and back to \"$next\""); break }
                if (was.size > 8) { wrong("Grammar doesn't come to an end", "${was.toList()}"); break }
                now = next
            }
        }
        println("    ${found.get()} finds")
        return texts.size
    }

    /** A model's answer as single changes: each where it says, and together the answer itself. */
    private fun answers(): Int {
        val words = listOf("a", "bee", "c’s", ",", "7", "\n", "é")
        val texts = (1..4).fold(listOf(emptyList<String>())) { all, _ -> all + all.filter { it.size == all.last().size }.flatMap { one -> words.map { one + it } } }.distinct().filter { it.isNotEmpty() }.map { it.joinToString(" ") }
        val news = texts.filter { it.length <= 12 }
        val taken = AtomicInteger()
        each(texts) { before -> for (answer in news) {
            val issues = GrammarEdits.compare(before, answer) ?: continue
            taken.incrementAndGet()
            val now = apply(before, issues); val how = "\"$before\" and \"$answer\": ${issues.map { "${it.start} ${it.original} to ${it.suggestion}" }}, \"$now\""
            if (issues.any { !before.startsWith(it.original, it.start) }) wrong("A model's change points at the wrong place", how)
            if (issues.zipWithNext().any { (a, b) -> a.end > b.start }) wrong("A model's changes lie over each other", how)
            // A change across lines is left out, and the others stand without it.
            if ('\n' !in before && now.trim() != answer.trim()) wrong("A model's changes don't make its answer", how)
            if (before.filter(Char::isDigit) != now.filter(Char::isDigit) || before.count { it == '\n' } != now.count { it == '\n' }) wrong("A model changed a number or a line", how)
        } }
        println("    ${taken.get()} of ${texts.size * news.size} answers are taken")
        return texts.size * news.size
    }

    /** Completions in the middle: around what is there, and the same with either apostrophe. */
    private fun middle(): Int {
        val model = typing.get().decoder("en").model
        val apostrophes = (0 until model.size).map(model::text).filter { '\'' in it }
        val cases = (common(model, 500, 3..9) + apostrophes).flatMap { word -> (1 until word.length).flatMap { a -> (a..word.length).map { b -> word.take(a) to word.drop(b) } } }.distinct()
            .flatMap { (a, b) -> listOf("I know " to " now", "" to "").map { Triple(a, b, it) } }
        val offered = AtomicInteger()
        each(cases) { (a, b, around) ->
            val models = listOf(typing.get().decoder("en").model)
            fun at(a: String, b: String) = MiddleChoices.choices(EditorWord(around.first.length + a.length, around.first.length, a + b, around.first, around.second), models, false) { true }
            val plain = at(a, b); offered.addAndGet(plain.size)
            val how = "${around.first}$a|$b${around.second}: $plain"
            if (plain.any { !it.startsWith(a) || !it.endsWith(b) || it.length <= (a + b).length }) wrong("A completion changes what is there", how)
            if ('\'' in a + b) { val curved = at(a.replace('\'', '’'), b.replace('\'', '’')); if (curved.map { it.replace('’', '\'') } != plain.map { it.replace('’', '\'') } || curved.any { !it.startsWith(a.replace('\'', '’')) || !it.endsWith(b.replace('\'', '’')) }) wrong("Another apostrophe gives other completions", "$how, $curved") }
        }
        println("    ${offered.get()} offers")
        return cases.size
    }

    /** What goes around a dictation, and into which field. */
    private fun spacing(): Int {
        val marks = "aé7漢か。「,.!?:;¿¡«»()[]{}“”‘’\"'-/@#€ \n\t".toList()
        var count = 0
        for (before in marks + null) for (after in marks + null) for (first in marks) for (last in marks) for (alone in listOf(false, true)) for (spanish in listOf(false, true)) {
            count++
            val said = "$first b $last"; val put = dictationInsertion(said, before?.toString(), after, alone, spanish)
            val how = "${if (spanish) "Spanish" else "English"} \"$said\" between \"${before ?: ""}\" and \"${after ?: ""}\": \"$put\""
            val words = said.trim(); val own = if (alone) put.removePrefix("\n") else put
            if (alone && !put.startsWith("\n")) wrong("A dictation of its own isn't on its own line", how)
            if (own.trim() != words) { wrong("A dictation's words changed", how); continue }
            val left = own.substringBefore(words); val right = own.substringAfterLast(words)
            if (left !in listOf("", " ") || right !in listOf("", " ")) wrong("More than one space goes in", how)
            fun open(c: Char?) = c == null || c.isWhitespace()
            if (left == " " && (alone || open(before)) || right == " " && open(after)) wrong("A space goes in beside another", how)
            fun letter(c: Char?) = c != null && c in "aé7"
            if (!alone && letter(before) && letter(words.first()) && left.isEmpty() || letter(words.last()) && letter(after) && right.isEmpty()) wrong("Words run together", how)
            if (words.first() in ".,!?:;)" && left == " " || after != null && after in ".,!?:;)" && right == " ") wrong("A space goes in before a mark", how)
            if (spanish && (before != null && before in "¿¡«" && left == " " || after == '»' && right == " ")) wrong("An inner space beside a Spanish mark", how)
            if (before == '漢' && words.first() in "漢か。" && left == " ") wrong("A space goes in between Chinese or Japanese", how)
        }
        // Whatever happens to the fields, a text goes in only where it was spoken.
        val events = listOf("app a", "app b", "finish", "speak")
        var orders = listOf(emptyList<String>())
        repeat(8) { orders = orders + orders.filter { one -> one.size == it }.flatMap { one -> events.map { one + it } } }
        for (order in orders) {
            count++
            val field = DictationField(); var now: Int? = null; var number = 0; var spoken: Pair<Int?, Int>? = null; var app: String? = null
            for (event in order) when (event) {
                "speak" -> { spoken = now to field.current; app = if (now == null) null else app }
                "finish" -> { field.finished(); now = null }
                else -> { field.started(event); now = ++number; app = event }
            }
            val (where, heard) = spoken ?: continue
            for (connected in listOf(true, false)) for (secure in listOf(true, false)) {
                val goes = field.takes(heard, connected, secure)
                val should = where != null && where == now && connected && !secure
                if (goes && !should) wrong("A dictation goes into another field", "$order, connected $connected, secure $secure")
                if (!goes && should) wrong("A dictation is kept out of its own field", "$order")
            }
        }
        for (kept in listOf(null, "a", "b")) for (here in listOf(null, "a", "b")) for (secure in listOf(true, false))
            if (DictationField.offersKept(kept, here, secure) != (kept != null && kept == here && !secure)) wrong("A kept dictation is offered in the wrong app", "$kept, $here, $secure")
        return count
    }

    /** Suggestions that wait: at once after a rest, never while keys come faster than the pause, and never longer than the pause. */
    private fun waiting(): Int {
        val gaps = listOf(0L, 1L, 119L, 120L, 121L, 400L)
        var orders = listOf(emptyList<Long>()); repeat(6) { orders = orders + orders.filter { one -> one.size == it }.flatMap { one -> gaps.map { one + it } } }
        for (order in orders) {
            val settling = Settling(); var now = 1000L; var key = 0
            if (settling.after(key, 120, now) != 0L) wrong("The first key waits", "$order")
            for (gap in order) {
                now += gap; key++
                val wait = settling.after(key, 120, now)
                if (wait != (if (gap < 120) 120L else 0L)) wrong("A key waits for the wrong time", "$order: $wait after $gap")
                for (later in listOf(1L, 60L, 119L, 120L, 500L)) if (settling.after(key, 120, now + later) != (wait - later).coerceAtLeast(0)) wrong("The same suggestions wait anew", "$order")
            }
            settling.forget(); if (settling.after(key + 1, 120, now) != 0L) wrong("The first key in another field waits", "$order")
        }
        return orders.size
    }

    /** Naming voices: no name twice, none that isn't clearly closest, none for a voice too far off. */
    private fun voices(): Int {
        fun at(degrees: Int) = Math.toRadians(degrees.toDouble()).let { floatArrayOf(kotlin.math.cos(it).toFloat(), kotlin.math.sin(it).toFloat()) }
        val places = (0..180 step 15).toList(); var count = 0
        fun alike(a: Int, b: Int) = kotlin.math.cos(Math.toRadians((a - b).toDouble()))
        for (one in places) for (two in places) for (a in places) for (b in places + -1) for (c in listOf(-1, 0, 45, 90)) {
            count++
            val known = listOf("Ana" to a, "Ben" to b, "Cy" to c).filter { it.second >= 0 }
            val names = MeetingVoices.match(mapOf(1 to at(one), 2 to at(two)), known.map { MeetingVoices.Known(it.first, at(it.second), 1) })
            val how = "voices at $one and $two, known ${known}: $names"
            if (names.values.distinct().size < names.size) wrong("Two people get one name", how)
            for ((who, name) in names) {
                val here = if (who == 1) one else two; val near = alike(here, known.first { it.first == name }.second)
                if (near < .5499) wrong("A voice that is too far off gets a name", how)
                if (known.any { it.first != name && alike(here, it.second) > near - .0999 }) wrong("A voice as close to another name gets one", how)
            }
        }
        return count
    }

    @JvmStatic fun main(args: Array<String>) {
        assets = File(args[0]); Build.VERSION.SDK_INT = 36
        val most = args[1].toInt(); val only = args.drop(2)
        for ((name, check) in listOf("digits" to { digits(most) }, "next keys" to { nextKeys(most) }, "misspelled words" to { corrections(most) }, "sentences with one" to { spelling(most / 2) },
            "sentences for grammar" to ::grammar, "answers of a model" to ::answers, "words in the middle" to ::middle, "places for a dictation" to ::spacing, "ways to type and wait" to ::waiting,
            "meetings with known voices" to ::voices, "lists of models" to ::ranking, "ways to take fixes" to ::fixes)) {
            if (only.isNotEmpty() && name !in only) continue
            val began = System.nanoTime()
            println("${check()} $name, ${(System.nanoTime() - began) / 1_000_000} ms")
        }
        println("${broken.get()} broken")
        kotlin.system.exitProcess(if (broken.get() == 0) 0 else 1)
    }
}
