package ly.anoma.hex.typing

import java.util.Locale

/** What a space or closing mark does to the text before the cursor: [original], which that text
 * ends with, becomes [replacement]; the space or mark goes in after it. [original] may hold the
 * word before too ("well se" ... "well see" -> "we'll see"). */
internal data class Correction(val original: String, val replacement: String)

/** One slot of the suggestion strip. [Kind.Typed] keeps what was typed as typed; [Kind.Fix] is what
 * space will put in its place (shown highlighted); [Kind.Word] a completion or another reading;
 * [Kind.Next] a word that may follow, offered after a space; [Kind.Emoji] the word's own emoji
 * (Labs › Keyboard › Emoji suggestions), kept in the last slot. */
internal data class Suggestion(val text: String, val kind: Kind, val pack:Boolean=false) {
    enum class Kind { Typed, Fix, Word, Next, Emoji }

    companion object {
        /** The strip shows three slots. */
        const val SLOTS = 3
        /** [slots] with [emoji] appended, dropping the least likely word to make room. A null
         * [emoji] leaves [slots] exactly as they were. */
        fun withEmoji(slots: List<Suggestion>, emoji: String?): List<Suggestion> =
            if (emoji == null || slots.getOrNull(SLOTS-1)?.kind == Kind.Fix) slots else slots.take(SLOTS - 1) + Suggestion(emoji, Kind.Emoji)

        /** The strip's [SLOTS] slots in display order. With a [Kind.Typed] slot they show as given,
         * except that the emoji is padded into the last slot (so `[Typed]` plus an emoji leaves the
         * middle empty rather than putting it there). Without one, the likeliest word takes the
         * middle and the next the left, as Gboard and iPhone place them; the emoji keeps the last. */
        fun place(slots: List<Suggestion>): List<Suggestion?> {
            val shown = arrayOfNulls<Suggestion>(SLOTS)
            val emoji = slots.firstOrNull { it.kind == Kind.Emoji }
            val words = slots.filter { it.kind != Kind.Emoji }
            if (slots.any { it.kind == Kind.Typed }) {
                words.take(if (emoji == null) SLOTS else SLOTS - 1).forEachIndexed { i, slot -> shown[i] = slot }
            } else {
                shown[1] = words.getOrNull(0); shown[0] = words.getOrNull(1)
                shown[2] = words.getOrNull(2)
            }
            if (emoji != null) shown[2] = emoji
            return shown.toList()
        }
    }
}

/** The current word, and the one a space just finished while the next is typed. Both the keyboard
 * and replay feed the real tap at each letter. */
internal class TypingWord(val decoder: SpatialDecoder, val spatial: Boolean) {
    private val model = decoder.model
    var token = ""
        private set
    /** The same word read in the other of two languages (own/keyboard/TwoLanguages.kt), or null. It hears every letter this one does. */
    var twin: TypingWord? = null
    /** Where in [token] digits stand that may be slips: the finger was meant for the letters under the number row, or held one
     * too long. Two next to each other, or as many as that in a short word, make it a number or a code. */
    private val slips = ArrayList<Pair<Int, Char>>(MOST_SLIPS)
    /** [token] with those digits as the letters under them: what the dictionary is asked about. The text keeps the digits. */
    private val read: String get() {
        if (slips.isEmpty()) return token
        val capitals = token.count { it.isUpperCase() } > 1 && token.none { it.isLowerCase() }
        return StringBuilder(token).also { for ((at, letter) in slips) it[at] = if (capitals) letter.uppercaseChar() else letter }.toString()
    }
    val slipped get() = slips.isNotEmpty()
    private var previous = -1
    private var literalOnly = false
    private val taps = ArrayList<SpatialDecoder.Tap>()
    // The same taps read on the drawn keys. Labs › Keyboard › Adaptive touch reads [taps] on your own centres once it
    // has them ([personalized]); these decide which of its corrections space may make, and every join.
    private val drawn = ArrayList<SpatialDecoder.Tap>()
    private var personalized = false
    // Only the first redirect matters. Backspace removes from the end.
    private var firstRedirect = Int.MAX_VALUE
    // Where each of [drawn] landed, on [pointGrid] (the drawn keys), and how loosely it was read: Labs › Keyboard › Whole
    // word one key off reads them again moved by one key.
    private val points = ArrayList<KeyPoint>()
    private val loosening = ArrayList<Double>()
    private var pointGrid: KeyGrid? = null
    // How fast each of [taps] came (FastTaps.fast), while Labs › Keyboard › Looser fast taps is on.
    private val speeds = ArrayList<Double>()
    private var decision: SpatialDecoder.Decision? = null
    // The text before the word, the word before it (lowercase, null after punctuation) and
    // whether the word starts a sentence.
    private var before = ""
    private var previousText: String? = null
    private var sentenceStart = true
    /** The word a space finished, as it reads and as typed, with its taps and its space tap, while the
     * next word may still revise or join it; [anchor] is the text before the cursor right after its space. */
    private class Finished(val text: String, val typed: String, val taps: List<SpatialDecoder.Tap>?,
                           val space: SpatialDecoder.Tap?, val reach: Double, val anchor: String)
    private var pending: Finished? = null
    private var finished: Finished? = null
    var suggestSwearWords = false
        set(value) {
            twin?.suggestSwearWords = value
            if (value != field) { field = value; decision = null }
        }
    /** Labs › Keyboard › Letters over the space bar as spaces (#3233): several bottom-row taps over the space bar in one
     * word, and one ending it, read as the spaces the thumb missed. */
    var letterSpaces = false
        set(value) {
            twin?.letterSpaces = value
            if (value != field) { field = value; decision = null }
        }
    /** Labs › Keyboard › Whole word one key off (#3378): a spelling no dictionary knows is also read with all its taps
     * moved by one key ([ShiftedHand]). */
    var shiftedWords = false
        set(value) {
            twin?.shiftedWords = value
            if (value != field) { field = value; decision = null }
        }
    /** Settings › Keyboard › Auto-capitalisation (iOS AutocorrectEngine.addsCapitals). Off, nothing adds a
     * capital you didn't type: "i" stays "i", "monday" "monday", German nouns as typed, the strip and its
     * predictions lowercase; your own words and shortcuts keep theirs. */
    var addsCapitals = true
        set(value) { twin?.addsCapitals = value; field = value }
    /** English's word list standing in for a dictation language with no layout or typing model of its own
     * (Nederlands, Polski, Русский): the keys' geometry and your personal dictionary still work,
     * but the model's completions, next words, autocorrection, tap correction and emoji keywords are English's
     * and stay off. */
    var standIn = false
    // No-learning editors can consult the dictionary without caching their prefixes.
    var retainContext = true
    internal var exercise = false
    /** Labs › Keyboard › Adaptive touch while it is on: taps are read on your own key centres once it has them. */
    var adaptive: AdaptiveTouch? = null
        set(value) {
            twin?.adaptive = value
            field = value
            if (personalized) {
                taps.clear()
                taps.addAll(drawn)
                personalized = false
                decision = null
            }
        }
    /** Labs › Keyboard › Looser fast taps while it is on: a fast tap is read with a wider spread. Null reads every tap
     * as always. */
    var fastTaps: FastTaps? = null
        set(value) { twin?.fastTaps = value; field = value }
    /** How fast the word's taps came on average (0…1), while Looser fast taps is on; 0 without taps. */
    val speed get() = if (speeds.isEmpty()) 0.0 else speeds.average()
    /** Labs › Keyboard › Hardware keyboard: the letters came from a physical keyboard, so there are no taps to read and
     * space corrects the spelling alone ([HardwareFixes]). */
    private var physical = false
    /** What [HardwareFixes] last read for [token], once per word: the strip and space ask again and again. */
    private var physicalFix: Pair<String, String?>? = null
    /** Starts a word after `before`. The word a space just finished stays revisable only when
     * `before` is still the text it left; an empty `before` keeps it for the next call. */
    fun reset(before: String = "") {
        twin?.reset(before)
        token = ""; taps.clear(); drawn.clear(); points.clear(); loosening.clear(); speeds.clear(); personalized = false; decision = null; literalOnly = false
        firstRedirect = Int.MAX_VALUE
        slips.clear()
        physical = false; physicalFix = null
        this.before = before
        previousText = previousWord(before).takeIf { it.isNotEmpty() }
        previous = model.context(previousText.orEmpty())
        sentenceStart = startsSentence(before)
        if (retainContext) model.habits?.stand(before)
        finished = null
        if (before.isEmpty()) return
        finished = pending?.takeIf { sameText(before, it.anchor) }
        pending = null
    }
    /** Read a committed word and its context without advancing habits or
     * creating synthetic taps. This instance is never used to commit Space. */
    fun inspect(text: String, rest: String) {
        twin?.inspect(text,rest)
        token = text
        before = rest
        previousText = previousWord(rest).takeIf { it.isNotEmpty() }
        previous = model.context(previousText.orEmpty())
        sentenceStart = startsSentence(rest)
        // The worker searches spelling candidates. Reopening a word never
        // runs the hardware autocorrect search on the UI thread.
        physical = false
    }

    fun restored(text: String, before: String) { reset(before); explicit(text) } // No taps: space keeps the undone spelling.
    /** Up to three words for the strip between words (iOS #2125): at a sentence's start three common
     * first words, after a comma or other mid-sentence mark words that start a clause, after a word
     * the likeliest next words from the word pairs with the language's commonest words filling the
     * rest; nothing after a handle, path, number or a second space, or before a space is typed.
     * `before` is the text before the cursor; a bare word counts as one just finished. Capitalised
     * as shift would be, by default at a sentence's start. */
    fun predictions(before: String, capitalize: Boolean? = null, onRanked: (String) -> Unit = {}): List<String> {
        if (standIn) return emptyList()
        val text = if (endsBareWord(before)) "$before " else before
        val words = when {
            startsSentence(text) -> sentenceStarters[model.language]
            !text.last().isWhitespace() -> return emptyList()
            text.dropLast(1).lastOrNull()?.let { it in midSentenceMarks } == true -> clauseStarters[model.language]
            else -> {
                val finished = currentToken(text.dropLast(1)) ?: return emptyList()
                val previous = lookup(finished.lowercase())
                val index = model.context(previous)
                if (retainContext) model.habits?.stand(text)
                val next = if (index >= 0) model.nextWords(index, suggestSwearWords, fill = false, onRanked = onRanked) else emptyList()
                (next + commonWords[model.language].orEmpty()).filter {
                    it.lowercase() != previous && !model.neverSuggest.blocks(it.lowercase(), suggestSwearWords, index)
                }
            }
        }.orEmpty()
        val upper = addsCapitals && (capitalize ?: startsSentence(text))
        val out = ArrayList<String>(3)
        for (w in words) {
            val shown = if (upper) w.replaceFirstChar { it.uppercase() } else if (addsCapitals) displayed(w) else w.lowercase()
            if (out.none { it.equals(shown, ignoreCase = true) }) out.add(shown)
            if (out.size == 3) break
        }
        return out
    }

    /** Additional next candidates on explicit chooser open, not another per-key rank.
     * The editor supplies the exact current front; this uses the same language,
     * existing word pairs, local context and exclusion policy. */
    fun morePredictions(before:String,capitalize:Boolean,limit:Int=24):List<String>{
        if(standIn)return emptyList()
        val text=if(endsBareWord(before))"$before " else before
        val words=when{
            startsSentence(text)->sentenceStarters[model.language].orEmpty()+commonWords[model.language].orEmpty()
            !text.last().isWhitespace()->return emptyList()
            text.dropLast(1).lastOrNull()?.let{it in midSentenceMarks}==true->
                clauseStarters[model.language].orEmpty()+commonWords[model.language].orEmpty()
            else->{
                val finished=currentToken(text.dropLast(1))?:return emptyList()
                val previous=lookup(finished.lowercase())
                val index=model.context(previous)
                (model.moreNextWords(index,suggestSwearWords,limit)+commonWords[model.language].orEmpty()).filter{
                    !it.equals(previous,true)&&!model.neverSuggest.blocks(it.lowercase(),suggestSwearWords,index)
                }
            }
        }
        val upper=addsCapitals&&capitalize
        return words.map{if(upper)it.replaceFirstChar{c->c.uppercase()}else if(addsCapitals)displayed(it)else it.lowercase()}
            .distinctBy{lookup(it.lowercase(Locale.ROOT))}.take(limit)
    }

    // A model word as the strip shows it: English "i" and its contractions with their capital, own
    // spellings ("ChatGPT", "iPhone"), and a name the books nearly always capitalise ("monday" -> "Monday").
    private fun displayed(word: String): String = modelCased(word, allowDeterminer = false) ?: word

    // An Italian or French elision typed without its apostrophe, joined back up ("laltro" ->
    // "l'altro", "dellanno" -> "dell'anno", "lheure" -> "l'heure"), or null. The longest elision the
    // language has whose remainder is a reasonably common word of its own of two letters or more
    // ("dellanno" gives "dell'anno", never "d'ellanno"); a spelling only the books have as typed is
    // read as an elision only when the word after it is much likelier than it. A word of the model's
    // own word list, and your own words, are no elision ("lago", "della"). The straight apostrophe is
    // the strip's spelling, as suggestOnly's contractions are: shown() and smartWord (KeyboardEngine)
    // make it ’ when Labs › Keyboard › Smart quotes is on. A suggestion only, like those: space never
    // applies it.
    private fun elided(word: String): String? {
        val elisions = ELISIONS[model.language] ?: return null
        if (model.index(word) >= 0 || (decoder.personal?.index(word) ?: -1) >= 0) return null
        // What the books charge for the spelling as typed, in nats, or null when they have no such word.
        val typed = model.validCost(word)
        for (cut in word.length - 2 downTo 1) {
            val prefix = word.substring(0, cut)
            if (prefix !in elisions) continue
            val rest = word.substring(cut)
            if (!elidesInto(model.language, rest)) continue
            if (truncated("$prefix'$rest")) continue
            val index = model.index(rest)
            if (index < 0 || model.frequencyCost(index) > ELISION_REST_COST) continue
            // "laltro" and "lanno" are the books' run-together spellings too, so a known spelling alone
            // can't rule the elision out: the word after it must be much likelier than it is
            // ("allodio" -> "all'odio" and "noh" -> "n'oh" are not that much likelier).
            if (typed != null && typed - model.unigramCost(index) < ELISION_MARGIN) continue
            // A listed slur or swear stays out of an elision too (your own words are yours to offer).
            if (model.neverSuggest.blocks(rest, suggestSwearWords, -1) && decoder.personal?.owns(rest) != true) continue
            return prefix + "'" + rest
        }
        return null
    }
    // Whether [word] is an Italian truncation written as an elision ("un'anno", "un'altro", "buon'anno"):
    // "un", "nessun" and "buon" take no apostrophe before a masculine word ("un anno"). An elided spelling
    // counts only where the model has it, and is dropped when the two words apart, as a stored pair, are
    // TRUNCATION_MARGIN nats cheaper than it: "un'altro" 13.6 against "un" + "altro" 8.4. A word of either
    // gender stays ("un'importante" 12.0 against 11.25, "un'ulteriore" 11.25 against 10.75), as do "un'ora",
    // "un'idea" and "nessun'altra", with no masculine pair. Your own words are yours.
    private fun truncated(word: String): Boolean {
        val lower = word.lowercase(Locale.ROOT)
        val cut = lower.indexOf('\'')
        if (cut <= 0 || lower.substring(0, cut) !in TRUNCATIONS[model.language].orEmpty()) return false
        if (decoder.personal?.owns(word) == true) return false
        val elided = model.index(lower)
        if (elided < 0) return true
        val prefix = model.index(lower.substring(0, cut))
        val pair = model.pairCost(prefix, model.index(lower.substring(cut + 1)))
        return pair >= 0 && model.unigramCost(prefix) + pair + TRUNCATION_MARGIN < model.unigramCost(elided)
    }
    // Whether an elision runs into [rest]: a vowel, accents and ligatures included ("un'altra",
    // "l'uomo", "l'heure"), and an h. Italian elides the h of the avere forms alone (l'ho, l'hai,
    // l'ha, l'hanno), never another ("l'hotel" is no elision); French elides h generally ("l'homme").
    private fun elidesInto(language: String, rest: String): Boolean {
        val c = rest[0].lowercaseChar()
        if (c in "aeiouàèéìíîòóùúâêëïôûüÿœæ") return true
        return c == 'h' && (language != "it" || rest in ITALIAN_AVERE)
    }

    /** Each entry gets exactly one snapshot of the mutable sentence model.
     * Both the single-language and bilingual strips sort these same scores. */
    internal data class Ranked(val slot: Suggestion, val cost: Double, val alternative: Boolean = false,
                               val completion:Boolean=false,val carryRank:Int=Int.MAX_VALUE,
                               val protectedChoice:Boolean=false,val reserveOnly:Boolean=false)

    /** A main-dictionary word, name, personal entry or shortcut is protected
     * in either language. An uncommon validation-only form may have a much
     * more likely neighbor, but that remains an explicit choice only. */
    internal fun spellingLimit(): Double? {
        if (standIn || shortcut || protected() || token.length !in 3..24 || !read.all(Char::isLetter) ||
            owned || blocked(read)) return null
        val lower = lookup(read.lowercase(Locale.ROOT))
        if (model.index(lower) >= 0 || (model.capitals?.percent(lower) ?: -1) >= 95 ||
            model.spellings?.of(lower) != null || slang) return null
        val rare = model.validCost(lower)
        if (knows(lower) && (rare == null || rare < 14.0)) return null
        // Don't crowd out a good continuation of an unfinished word.
        val continuation = model.completions(lower,suggestSwearWords,previous,retainContext).any {
            model.begins(it,lower) && model.languageCost(previous,it) <= 8.0
        }
        if (continuation || decoder.personal?.completions(lower,1)?.isNotEmpty() == true) return null
        return if (rare == null) 22.0 else rare-4.0
    }

    internal fun spellingRequest(limit: Double) =
        SpellingChoices.Request(model,read.lowercase(Locale.ROOT),previous,suggestSwearWords,limit)

    internal fun spellingSlot(text: String): Suggestion? {
        if (blocked(text) || text.equals(token,true)) return null
        val display = if (addsCapitals) shown(text) else matchCase(token,text)
        return Suggestion(display,Suggestion.Kind.Word)
    }

    /** In a Spanish sentence the other dictionary can recognize an unaccented
     * spelling. Keep general fuzzy matching off for known words. A single acute
     * accent is still useful if the Spanish lexicon strongly favors it. */
    fun accentAlternative(): Suggestion? {
        if (model.language != "es" || standIn || protected() || owned || shortcut ||
            twin?.owned == true || twin?.shortcut == true || token.length !in 3..24 ||
            !token.all(Char::isLetter) || blocked(token)) return null
        val lower = token.lowercase(Locale.ROOT)
        if (lower.any { it in "áéíóú" } || (model.capitals?.percent(lower) ?: -1) >= 95) return null
        val original = model.index(lower)
        var best = if (original >= 0) model.unigramCost(original) - 2.0 else 13.0
        var choice: Suggestion? = null
        for (i in lower.indices) {
            val vowel = "aeiou".indexOf(lower[i])
            if (vowel < 0) continue
            val candidate = lower.replaceRange(i, i + 1, "áéíóú"[vowel].toString())
            val index = model.index(candidate)
            if (index < 0 || model.unigramCost(index) >= best) continue
            choice = spellingSlot(candidate) ?: continue
            best = model.unigramCost(index)
        }
        return choice
    }

    /** Standalone synchronous caller. The IME only sends requests to its
     * existing words executor and ranks their answers on the input thread. */
    @JvmOverloads
    fun strip(autocorrect: Boolean = true, nearWords: Boolean = autocorrect, carried: String? = null): List<Suggestion> {
        val snapshot = JointStrip.prepare(this,autocorrect,nearWords,carried) { one,_ -> one === this }
        return snapshot.rank(snapshot.requests.associate { it.model to it.find { true } })
    }

    internal fun rankedStrip(autocorrect: Boolean, nearWords: Boolean, carried: String?,
                             packTrace: ((Map<String,Long>)->Unit)? = null,nextCarried:List<String> = emptyList(),
                             keepPrefix:Boolean=false,expanded:Boolean=false,allowFix: (String) -> Boolean): List<Ranked> {
        if (token.length !in 1..MAX_LENGTH) {packTrace?.invoke(mapOf("ineligibleLength" to 1L));return emptyList()}
        val typed = Ranked(Suggestion(token,Suggestion.Kind.Typed),0.0)
        decoder.personal?.shortcut(lookup(token))?.let {
            packTrace?.invoke(mapOf("personalShortcut" to 1L))
            val kind = if (allowFix(it)) Suggestion.Kind.Fix else Suggestion.Kind.Word
            return listOf(typed,Ranked(Suggestion(it,kind),if (kind == Suggestion.Kind.Fix) -40.0 else 0.0,protectedChoice=keepPrefix))
        }
        val fix = if (autocorrect && !standIn) replacement() else null
        val near = if (!autocorrect && nearWords && !standIn) replacement() else null
        val pool = ArrayList<String>(4)
        val lower = lookup(read.lowercase())
        val showTyped = standIn || slipped || fix != null || near != null || blocked(token) || knows(lower)
        // Rank a bounded set before truncating. A late prefix match deserves
        // to compete with an early spelling guess on either language pass.
        val size = 14
        val lowered = !addsCapitals && token.none { it.isUpperCase() }
        fun displayCandidate(word:String):String {
            val personal=decoder.personal?.owns(word)==true
            return when {
                personal -> word
                lowered -> word.lowercase(Locale.ROOT)
                !sentenceStart && token.none(Char::isUpperCase) && word.firstOrNull()?.isUpperCase() == true ->
                    displayed(word.lowercase(Locale.ROOT))
                else -> word
            }
        }
        fun add(word: String) {
            val s=displayCandidate(word)
            if (pool.size < size && !s.equals(token, ignoreCase = true) && pool.none { it.equals(s, ignoreCase = true) } &&
                !blocked(s)) pool.add(s)
        }
        fix?.let { pool.add(it) }
        near?.let {
            val s = if (lowered && decoder.personal?.owns(it) != true) it.lowercase(Locale.ROOT) else it
            if (pool.size < size && s != token && pool.none { p -> p.equals(s, ignoreCase = true) } && !blocked(s)) pool.add(s)
        }
        if (slipped && !standIn) {
            // As finished as it is, then as the beginning of a longer word, for the letters around the digit.
            unslipped().take(2).forEach { add(shown(it)) }
            val (at, _) = slips.last()
            slipTap(at)?.choices?.take(3)?.forEach { code ->
                model.completionsAfter(lower.replaceRange(at, at + 1, model.character(code).toString()), previous, suggestSwearWords)
                    .take(2).forEach { add(shown(model.text(it))) }
            }
            if (token.length >= 4) unslipped(any = true).take(2).forEach { add(shown(it)) }
        }
        if (nearWords && fix == null && !standIn && model.language == "en") suggestOnly[lower]?.let { add(matchCase(token, it)) }
        if (!standIn && !literalOnly) meant()?.let { add(it.first) }
        if (!standIn && token.length >= 2) ly.anoma.hex.own.Nearby.completions(lower).forEach { add(it) }
        // An elision typed without its apostrophe ("laltro", "dellanno"): Italian and French write the
        // article against the word, so the strip offers the two joined up, as English's contractions are.
        // A whole-word decoder fix already reads the token ("diro" -> "dirò"), so the elision would only
        // be a second guess at it. A fix that splits the token must be the elision's own two words
        // ("l ho" for "l'ho", "lho"); another reading of the letters ("non c'è" for "nonce", "la e" for
        // "lae") is no elision at all.
        val elision = if (nearWords && !standIn && '\'' !in lower) elided(lower) else null
        if (elision != null && (fix == null || fix.equals(elision.replace('\'', ' '), ignoreCase = true)))
            add(matchCase(token, elision))
        // Your own word, completed once two letters match, before the dictionary's: a word you added is
        // likelier what you mean than a reading's runner-up ("zor" offers "Zorbex" beside the fix "or").
        val personalCompletions = decoder.personal?.completions(lookup(read)).orEmpty()
        if (token.length >= 2) personalCompletions.firstOrNull()?.let { add(yours(it)) }
        val short = if (!standIn) model.completionsAfter(lower, previous, suggestSwearWords).map { shown(model.text(it)) } else emptyList()
        // Keep a still-valid completion eligible even if it just slipped out
        // of a small dictionary shortlist. Never bring a removed word back.
        if (!standIn && carried != null && completesToken(carried) && knows(carried) && !blocked(carried)) add(carried)
        // A displayed next word may not be in the model's small prefix shortlist.
        // Confirm it against this language's *current* dictionary and prefix before it may be carried.
        val continuationAllowed=keepPrefix&&!standIn&&!slipped&&!literalOnly&&!protected()
        val previousOffers=if(continuationAllowed)nextCarried.take(Suggestion.SLOTS).filter{
            completesToken(it)&&knows(it)&&!blocked(it)
        }else emptyList()
        if (fix == null) short.firstOrNull { s -> pool.none { it.equals(s, ignoreCase = true) } }?.let(::add)
        // Most ordinary prefixes have no technical match. Avoid a candidate
        // map allocation entirely on that common path, including no packs.
        var packOffers:HashMap<String,ly.anoma.hex.speech.VocabularyPacks.TypingTerms.Offer>?=null
        val evidence=if(packTrace!=null)LinkedHashMap<String,Long>()else null
        fun measured(name:String,n:Long=1){if(evidence!=null)evidence[name]=(evidence[name]?:0)+n}
        val packIndex=decoder.packTerms
        fun packStage(text:String,stage:String){
            if(evidence==null||packIndex==null)return
            val ids=packIndex.sourcePacks(text)
            // All production IDs are from the immutable, built-in pack asset.
            for(id in ids)if(PACK_ID.matches(id))measured("pack_${id}_$stage")
            for(group in packIndex.groupsForSources(ids))measured("group_${group}_$stage")
        }
        if(standIn||literalOnly)measured(if(standIn)"standIn" else "literalOnly")
        else if(packIndex==null)measured("indexUnavailable")
        else if(token.length>=4||evidence!=null){
            val report:((ly.anoma.hex.speech.VocabularyPacks.TypingTerms.PrefixEvidence)->Unit)?=evidence?.let{seen->{query->seen.putAll(query.counts)}}
            packIndex.offers(lower,before,report).forEach{offer->
            val term=offer.text;val count=pool.size;add(term)
            if(pool.size>count){val accepted=packOffers?:HashMap<String,ly.anoma.hex.speech.VocabularyPacks.TypingTerms.Offer>(2).also{packOffers=it};accepted[pool.last().lowercase(Locale.ROOT)]=offer;measured("poolAccepted");packStage(term,"pooled")}
            else if(evidence!=null){measured("poolRejected");measured(if(count>=size)"poolFull" else if(pool.any{it.equals(term,true)})"poolDuplicate" else "poolFiltered");packStage(term,"pool_rejected")}
            }
        }
        val personalCompletion=personalCompletions.isNotEmpty()
        val readings = nearWords && !standIn && spatial && token.length >= 2 && !protected()
        fun reading(text: String) = if (decoder.personal?.owns(text) == true) yours(text) else shown(text)
        // Keep the literal token available beside a neighboring reading even
        // when that alternative falls short of the automatic correction margin.
        val alternatives = mutableSetOf<String>()
        fun read() {
            for (r in decision().readings) {
                if ('\'' !in lower && truncated(r.text)) continue
                val alternative = reading(r.text)
                add(alternative)
                if (token.length >= 3 && alternative.length == token.length &&
                    token.indices.count { !token[it].equals(alternative[it],ignoreCase = true) } == 1)
                    alternatives.add(alternative.lowercase(Locale.ROOT))
            }
        }
        for (s in short) add(s)
        if (readings && token.length >= 3) read()
        // Your own words before the rest of the dictionary's (iOS lists UILexicon terms with them).
        for (w in personalCompletions) add(yours(w))
        if (!standIn) for (w in model.completions(lower, suggestSwearWords, previous,retainContext)) add(shown(model.text(w)))
        if (readings && token.length < 3) read()
        if (pool.isEmpty()) {if(evidence!=null)packTrace?.invoke(evidence);return listOf(typed)}
        val words = pool.map { text ->
            val kind = if (text == fix && allowFix(text)) Suggestion.Kind.Fix else Suggestion.Kind.Word
            val key = text.lowercase(Locale.ROOT)
            val offer=packOffers?.get(key)
            val slot = Suggestion(text,kind,pack=offer!=null)
            // Never make an optional pack a correction or outrank protected personal completions by a new bonus.
            val priority=if(kind==Suggestion.Kind.Word)offer?.priority(personalCompletion)?:0.0 else 0.0
            val completion=continuationAllowed&&completesToken(text)&&knows(text)&&!blocked(text)
            val carryRank=if(completion)previousOffers.indexOfFirst{lookup(it).equals(lookup(text),true)}.takeIf{it>=0}?:Int.MAX_VALUE else Int.MAX_VALUE
            Ranked(slot,rank(slot,carried)-priority,text == near || key in alternatives,completion,carryRank,
                protectedChoice=keepPrefix&&(decoder.personal?.owns(text)==true||slot.pack))
        }.sortedBy { it.cost }
        // Reserve a literal only for a neighboring reading that actually made
        // the shortlist. A third-place possibility cannot evict itself.
        val reserve = showTyped || words.take(2).any { it.alternative }
        val top = words.take(if (reserve) 2 else 3).toMutableList()
        val correction = words.firstOrNull { it.slot.kind == Suggestion.Kind.Fix }
        if (correction != null && correction !in top) top[top.lastIndex] = correction
        if(evidence!=null){
            measured("rankedCandidates",words.size.toLong());measured("localRankedPack",top.count{it.slot.pack}.toLong())
            measured("rankDroppedPack",(words.count{it.slot.pack}-top.count{it.slot.pack}).toLong())
            for(entry in words)if(entry.slot.pack)packStage(entry.slot.text,if(entry in top)"local_ranked" else "rank_dropped")
            packTrace?.invoke(evidence)
        }
        val selected=if(reserve)listOf(typed)+top else top
        // Explicit chooser only: return the already ranked bounded pool, not
        // a second model or a larger ordinary strip. Space's actual fix is unchanged.
        if(expanded)return listOf(typed)+words
        if(!continuationAllowed)return selected
        // Keep at most two reserve-only witnesses; ordinary rank and the Space fix
        // remain exactly the old shortlist. The joint visible strip chooses a safe slot.
        val extra=(previousOffers+short.take(1)).mapNotNull{offer->
            val text=displayCandidate(offer)
            if(!completesToken(text)||!knows(text)||blocked(text)||words.any{lookup(it.slot.text).equals(lookup(text),true)})return@mapNotNull null
            val rank=previousOffers.indexOfFirst{lookup(it).equals(lookup(text),true)}.takeIf{it>=0}?:Int.MAX_VALUE
            val slot=Suggestion(text,Suggestion.Kind.Word)
            Ranked(slot,this.rank(slot,carried),completion=true,carryRank=rank,protectedChoice=decoder.personal?.owns(text)==true)
        }.distinctBy{lookup(it.slot.text.lowercase(Locale.ROOT))}
        val choices=words+extra
        val remembered=choices.filter{it.completion&&it.carryRank!=Int.MAX_VALUE}.minByOrNull{it.carryRank}
        val prefix=choices.filter{it.completion}.minByOrNull{it.cost}
        return selected+listOfNotNull(remembered,prefix).distinct().filter{it !in selected}.map{it.copy(reserveOnly=true)}
    }

    private fun completesToken(text: String) = text.length > token.length &&
        lookup(text).startsWith(lookup(read),ignoreCase = true)

    /** Lower is better. Context, habits and the dictionary all use the same
     * language cost. Keep a modest lead while the next letter supports it.
     * So does every letter typed for a word that only misses its apostrophe
     * ("well" for "we'll", "laltro" for "l'altro"). */
    private fun rank(slot: Suggestion, carried: String?): Double {
        val text = slot.text
        val apostrophe = text.indexOf('\'')
        val whole = apostrophe > 0 && '\'' !in lookup(read) && text.removeRange(apostrophe,apostrophe + 1).equals(read,true)
        val completes = completesToken(text)
        val fix = slot.kind == Suggestion.Kind.Fix
        if (fix && (shortcut || owned || text.equals(token,true))) return -40.0
        val index = model.index(lookup(text.lowercase(Locale.ROOT)))
        val cost = when {
            // Your own words, and an imported list can hold thousands, need letters that point at them: after one or two an
            // everyday word is far likelier than a name.
            decoder.personal?.owns(text) == true -> minOf(
                if (completes) (14.0 - 3.0 * token.length).coerceIn(2.0,SpatialDecoder.USER_WORD_COST) else 2.0,
                if (index >= 0) model.languageCost(previous,index).coerceAtLeast(0.0) else SpatialDecoder.USER_WORD_COST)
            index >= 0 -> model.languageCost(previous,index).coerceIn(0.0,18.0)
            // Few elisions are in the word list. They are as likely as the word after the apostrophe.
            whole && model.index(text.substring(apostrophe + 1).lowercase(Locale.ROOT)) >= 0 -> model.languageCost(
                model.context(text.substring(0,apostrophe).lowercase(Locale.ROOT)),
                model.index(text.substring(apostrophe + 1).lowercase(Locale.ROOT))).coerceIn(0.0,18.0)
            else -> 11.0
        }
        // Continuing to type a prefix is positive evidence at every length.
        // Taper the extra caution on very short fragments smoothly. A common
        // correction can still beat a rare completion or an implausible guess.
        val continuity = if (completes && text.equals(carried,true)) 2.4 else 0.0
        val caution = 5.0 / token.length.coerceAtLeast(1)
        val adjustment = when {
            completes || whole -> -3.0 - caution
            fix -> 1.0 + caution
            else -> 4.0 + caution
        }
        return cost + adjustment - continuity
    }

    /** Whether the word is one you added. No other language's reading changes it. */
    val owned get() = !slipped && (decoder.personal?.index(lookup(read.lowercase())) ?: -1) >= 0
    /** English shorthand ("lol"): a word only where English is what is written. */
    val slang get() = !slipped && model.language == "en" && lookup(read.lowercase()) in shorthand
    /** A text replacement of yours. */
    val shortcut get() = decoder.personal?.shortcut(lookup(token)) != null
    /** How well the word fits this language, in nats, less being better: as it is typed, as what its taps may mean ([near]), and as
     * the beginning of a longer one ([unfinished]). */
    fun fit(unfinished: Boolean, near: Boolean): Double {
        if (standIn || token.isEmpty()) return Double.POSITIVE_INFINITY
        val lower = lookup(read.lowercase())
        val id = model.index(lower)
        var best = when {
            id >= 0 -> model.languageCost(previous, id)
            model.known(lower) -> model.validCost(lower) ?: 14.0
            else -> Double.POSITIVE_INFINITY
        }
        if (owned) best = minOf(best, SpatialDecoder.USER_WORD_COST)
        if (slang) best = minOf(best, 8.0)
        if (model.language == "en" && lower in englishFixes) best = minOf(best, 6.0)
        if (near && spatial && !protected()) decision().readings.firstOrNull()?.let { best = minOf(best, decoder.nats(it, previous)) }
        if (unfinished) model.completions(lower, suggestSwearWords, previous,retainContext).forEach { best = minOf(best, model.languageCost(previous, it) + UNFINISHED) }
        return best
    }

    // A candidate cased as the word was typed, with the capital the strip shows for names and brand spellings.
    private fun shown(word: String) = matchCase(read, displayed(word))
    /** A letter tapped at (x, y); [fast] is how fast it came after the last key (FastTaps.fast), read only while
     * Labs › Keyboard › Looser fast taps is on. */
    @JvmOverloads
    fun letter(text: String, x: Double, y: Double, grid: KeyGrid, fast: Double = 0.0, calibrated: Boolean = false) {
        twin?.letter(text, x, y, grid, fast, calibrated)
        token += text; decision = null
        if (spatial && !literalOnly && taps.size < MAX_LENGTH) {
            val loose = fastTaps?.loosening(fast) ?: 1.0
            val tap = decoder.score(grid, x, y, loose)
            // Thumb fitting already resolved this hit. Score its raw point
            // once on the drawn grid, including fast and shifted alternatives.
            val personal = if (calibrated) null else adaptive?.personal(grid)
            if (calibrated) firstRedirect = minOf(firstRedirect,taps.size)
            taps.add(if (personal != null) decoder.score(personal, x, y, loose) else tap)
            drawn.add(tap)
            if (pointGrid !== grid) { pointGrid = grid; points.clear(); loosening.clear() }
            if (!exercise) { points.add(KeyPoint(x, y)); loosening.add(loose) }
            if (fastTaps != null) speeds.add(fast)
            if (personal != null) personalized = true
        }
    }
    /** A digit typed in the word. False when it can't be a slip: a number or a code, or a word that was not tapped here. */
    fun digit(text: Char): Boolean {
        val grid = pointGrid ?: return false
        val letters = token.count { it != '\'' && it != '\u2019' }
        if (text !in '0'..'9' || !spatial || standIn || literalOnly || letters == 0 || taps.size != letters || token.length >= MAX_LENGTH ||
            slipped && (slips.size >= MOST_SLIPS || token.last().isDigit() || letters < LETTERS_FOR_TWO)) return false
        // The number row's ten keys stand over the whole of the first letter row, however many keys that has.
        val top = grid.centres.values.minOf { it.y }
        val row = grid.centres.values.filter { it.y < top + grid.pitchY / 2 }
        val from = row.minOf { it.x } - grid.pitchX / 2
        val x = from + ((if (text == '0') 9 else text - '1') + .5) / 10 * (row.maxOf { it.x } + grid.pitchX / 2 - from)
        val tap = decoder.score(grid, x, top)
        val under = tap.choices.firstOrNull() ?: return false
        twin?.digit(text)
        slips += token.length to model.character(under)
        token += text; decision = null
        taps.add(tap); drawn.add(tap)
        if (!exercise) { points.add(KeyPoint(x, top)); loosening.add(1.0) }
        if (fastTaps != null) speeds.add(0.0)
        return true
    }
    private fun slipTap(at: Int) = taps.getOrNull(token.take(at).count { it != '\'' && it != '\u2019' })
    /** The word with each digit as a letter it may stand for, likeliest first, or without it where the finger caught the digit
     * beside the letter it was meant for ("wo0rd"). [any]: one digit as every letter, which is for offering only. */
    private fun unslipped(any: Boolean = false): List<String> {
        if (any && slips.size != 1) return emptyList()
        val lower = lookup(read.lowercase(Locale.ROOT))
        var ways = listOf(lower to 0.0)
        // From the last digit, so that leaving one out moves none of the others.
        for ((at, _) in slips.asReversed()) {
            val tap = slipTap(at) ?: return emptyList()
            val near = tap.choices.map { model.character(it) }
            val double = any || listOfNotNull(lower.getOrNull(at - 1), lower.getOrNull(at + 1)).any { it in near }
            ways = ways.flatMap { (word, cost) ->
                val letters = (if (any) (1..model.alphabet).toList() else tap.choices.toList()).filter { model.character(it).isLetter() }
                    .map { word.replaceRange(at, at + 1, model.character(it).toString()) to cost + minOf(tap.cost[it], FAR) }
                if (double) letters + (word.removeRange(at, at + 1) to cost + CAUGHT) else letters
            }
        }
        return ways.mapNotNull { (word, cost) ->
            val id = model.index(word)
            val yours = (decoder.personal?.index(word) ?: -1) >= 0
            if (id < 0 && !yours || blocked(word)) null
            else word to cost + if (yours) SpatialDecoder.USER_WORD_COST else model.languageCost(previous, id)
        }.sortedBy { it.second }.map { it.first }.distinct()
    }
    /** What space makes of a word with digits in it. Only they may change, only with letters on both sides and three or more of
     * them, so that "mp3", "covid19", "b2b" and "log4j" stay as they are. */
    private fun unslip(): String? {
        if (standIn || literalOnly || slips.any { it.first !in 1 until token.length - 1 } || token.length < 4 ||
            token.lowercase(Locale.ROOT) in digitWords || token.drop(1).any { it.isUpperCase() } && !read.all { it.isUpperCase() }) return null
        return unslipped().firstOrNull()?.let(::shown)
    }
    /** An apostrophe typed inside a contraction ("don't", "o'clock") keeps the word and its earlier letter taps. */
    fun apostrophe(mark: String) {
        twin?.apostrophe(mark)
        token += mark; decision = null; physicalFix = null
    }
    /** Labs › Keyboard › Hardware keyboard: [text] as the physical keyboard made it (a capital, an accent). No tap says
     * which key was meant, so space and the closing marks read the spelling ([HardwareFixes]). */
    fun hardwareLetter(text: String) {
        twin?.hardwareLetter(text)
        physical = true; physicalFix = null
        token += text; decision = null
    }
    fun explicit(text: String) {
        twin?.explicit(text)
        token += text; taps.clear(); drawn.clear(); points.clear(); loosening.clear(); speeds.clear(); decision = null; literalOnly = true; physicalFix = null
    }
    fun pop() {
        if (token.isEmpty()) return
        twin?.pop()
        physicalFix = null
        val last = token.last()
        val letterCount = token.count { it != '\'' && it != '\u2019' }
        if (last != '\'' && last != '\u2019' && taps.size == letterCount) {
            taps.removeAt(taps.lastIndex); drawn.removeAt(drawn.lastIndex)
            if (taps.size <= firstRedirect) firstRedirect = Int.MAX_VALUE
            if (points.isNotEmpty()) { points.removeAt(points.lastIndex); loosening.removeAt(loosening.lastIndex) }
            if (speeds.size > taps.size) speeds.removeAt(speeds.lastIndex)
        }
        token = token.dropLast(1); decision = null
        slips.removeAll { it.first >= token.length }
    }
    private fun decision() = decision ?: guarded(decoder.decide(lookup(read.lowercase()), taps, previous, suggestSwearWords,
        letterSpaces, shifted())).also { decision = it }
    // The word's taps moved by one key, read on the drawn keys whether or not Adaptive touch reads [taps] on your own, made
    // only when the decoder asks; null while Whole word one key off is off or a tap's place on the keys isn't known.
    private fun shifted(): (() -> List<List<SpatialDecoder.Tap>>)? {
        val grid = pointGrid
        if (!shiftedWords || grid == null || points.size != drawn.size || drawn.size != token.length) return null
        var made: List<List<SpatialDecoder.Tap>>? = null
        return { made ?: ShiftedHand.taps(decoder, grid, points, loosening).also { made = it } }
    }
    // Adaptive touch's centres rank the readings, but space corrects a word only when the drawn centres would correct it
    // too, and puts in their reading unless yours also clears their margin: never a correction the keyboard wouldn't make
    // without them. Stricter than iPhone's AutocorrectEngine.decoderBaselineKeys, whose margin check alone let a reading
    // the drawn centres never consider change a word they leave ("sun" to "su", "Mary" to "Matt" in the gate).
    private fun guarded(personal: SpatialDecoder.Decision): SpatialDecoder.Decision {
        val replace = personal.replace
        if (!personalized || adaptive?.guards == false || replace == null && firstRedirect >= taps.size) return personal
        val typed = lookup(read.lowercase())
        val baseline = decoder.decide(typed, drawn, previous, suggestSwearWords, letterSpaces, shifted())
        // Offsets on the other letters must not veto a drawn-grid correction
        // that would have recovered a redirected tap.
        if (replace == null) return if (baseline.replace != null) baseline else personal
        val own = baseline.replace
        val kept = when {
            own == null -> null
            own.equals(replace, ignoreCase = true) -> replace
            decoder.replaces(replace, typed, drawn, previous, suggestSwearWords) == true -> replace
            else -> own
        }
        return if (kept == replace) personal else SpatialDecoder.Decision(kept, personal.readings)
    }
    // Your own words are always yours to offer, as iOS offers UILexicon terms.
    private fun blocked(spelling: String) = model.neverSuggest.blocks(lookup(spelling.lowercase()), suggestSwearWords, previous) &&
        decoder.personal?.owns(spelling) != true
    /** The key a touch near a key's edge presses (iOS FullKeyboardEngine.key(at:), #2091): the key it
     * landed on ([hit]), or a neighbouring letter whose touch area is within [REACH] of it and which
     * is enough likelier to come next in the word, by the word list ("th" then a touch on the e/d
     * border types e). [near] gives each neighbouring letter's distance from the touch to its touch
     * area, in dp (iOS's points), only those under [REACH]; [keys] is every letter on the keyboard,
     * so a letter without a key of its own counts as its base letter's (é as e). Only while
     * autocorrect is on in a word field, never with caps lock; the keyboard decides that. */
    fun likelierKey(before: String, hit: Char, near: Map<Char, Double>, keys: Collection<Char>): Char {
        if (standIn || near.isEmpty()) return hit
        val token = currentToken(before)
        if (token == null && before.lastOrNull()?.let { it.isLetterOrDigit() || it == '\'' || it == '\u2019' } == true) return hit
        return likelierKey(token, if (token == null) before else before.dropLast(token.length), hit, near, keys)
    }
    /** [likelierKey]'s letter from the word this keyboard is already typing ([token]) and the text before it ([before],
     * as [reset] was given it), so the app's field is never read for it: getTextBeforeCursor waits on the app's main
     * thread, up to 2 s on a busy app. The keyboard resets the word whenever the caret moves where it did not expect it
     * ([KeyboardEngine.updateSelection]), so it is the field's word whenever this is asked. */
    fun likelierKey(hit: Char, near: Map<Char, Double>, keys: Collection<Char>): Char {
        if (standIn || near.isEmpty()) return hit
        val typed = token.takeIf { it.isNotEmpty() }
        if (typed == null && before.lastOrNull()?.let { it.isLetterOrDigit() || it == '\'' || it == '\u2019' } == true) return hit
        return likelierKey(typed, before, hit, near, keys)
    }
    /** Probability mass across actual continuations. A short common prefix may have no useful hint.
     * Capture every mutable input before the worker starts; no text is saved or sent. */
    data class KeyHint(val letter: Char, val confidence: Double)
    enum class KeyHintReason { NoMass, LowConfidence, WeakMargin, Unsupported, Cancelled, Candidate }
    fun nextKey(cancelled:()->Boolean={false}): (()->KeyHint?)? = nextKeyMeasured(cancelled,null)
    fun nextKeyMeasured(cancelled:()->Boolean,observe:((KeyHintReason,Double?)->Unit)?): (()->KeyHint?)? {
        if (standIn || token.length !in 1 until MAX_LENGTH || !token.all { it.isLetter() }) return null
        val prefix = lookup(token.lowercase(Locale.ROOT)); val context = previous
        val minimum = if (token.length == 1) .78 else .58
        return predict@{
            val mass=model.nextKeyMass(prefix,context,cancelled)?:run{observe?.invoke(KeyHintReason.Cancelled,null);return@predict null}
            if(cancelled()){observe?.invoke(KeyHintReason.Cancelled,null);return@predict null}
            var first = 0; var second = 0.0; var total = 0.0
            for (i in mass.indices) {
                total += mass[i]
                if (i != first && mass[i] > mass[first]) { second = mass[first]; first = i }
                else if (i != first) second = maxOf(second,mass[i])
            }
            val confidence = if (total > 0) mass[first] / total else 0.0
            if(total<=0){observe?.invoke(KeyHintReason.NoMass,confidence);null}
            else if(confidence<minimum){observe?.invoke(KeyHintReason.LowConfidence,confidence);null}
            else if(mass[first] < second * 1.8){observe?.invoke(KeyHintReason.WeakMargin,confidence);null}
            else (if(first==0)' ' else model.character(first).takeIf{it.isLetter()})?.let{observe?.invoke(KeyHintReason.Candidate,confidence);KeyHint(it,confidence)}
                ?:run{observe?.invoke(KeyHintReason.Unsupported,confidence);null}
        }
    }
    // [token] is the word right before the cursor, or null; [rest] is the text before it.
    private fun likelierKey(token: String?, rest: String, hit: Char, near: Map<Char, Double>,
                            keys: Collection<Char>): Char {
        val continuations = model.continuations(lookup((token ?: "").lowercase())) ?: return hit
        val keyed = keys.mapTo(HashSet()) { model.code(it.lowercaseChar()) }
        val mass = DoubleArray(continuations.size)
        for (code in 1 until continuations.size) if (continuations[code] > 0)
            mass[if (code in keyed) code else model.bases[code]] += continuations[code]
        val total = mass.sum()
        // Right after an elided article or pronoun ("l", "qu"), the apostrophe key is the likeliest: the
        // books split the commonest elisions off ("l'", "d'"), so the word list can't say so itself.
        val elided = token != null && lookup(token.lowercase()) in ELISIONS[model.language].orEmpty() &&
            rest.lastOrNull().let { boundary(it) }
        if (elided && model.apostrophe != 0) mass[model.apostrophe] = maxOf(mass[model.apostrophe], total)
        fun odds(c: Char) = model.code(c.lowercaseChar()).takeIf { it != 0 }?.let { kotlin.math.ln(mass[it] + total * 1e-4) }
        var best = hit
        var bestScore = odds(hit) ?: return hit
        for ((c, distance) in near) {
            if (distance >= REACH) continue
            val score = (odds(c) ?: continue) - ODDS_PER_DP * distance
            if (score > bestScore) { best = c; bestScore = score }
        }
        return if (hit.isUpperCase()) best.uppercaseChar() else best
    }

    /** Whether a letter typed after `before` starts a word the keyboard should read: after a space or
     * an opening mark (`boundary`), and in French and Italian also right after an elided article
     * or pronoun ("l'", "qu'", "dell'"), so "l'hpmme" is read as "homme" after "l'". */
    fun startsWord(before: String): Boolean {
        val last = before.lastOrNull()
        if (last == '\'' || last == '\u2019') {
            val prev = before.getOrNull(before.length - 2)
            if (prev == null || !prev.isLetterOrDigit()) return true
            val elisions = ELISIONS[model.language] ?: return false
            val prefix = before.dropLast(1).takeLastWhile { it.isLetter() }.lowercase(Locale.ROOT)
            return prefix in elisions && before.dropLast(1 + prefix.length).lastOrNull().let { boundary(it) }
        }
        return boundary(last)
    }

    /** Your text replacement whose shortcut ends `before` (the text before the cursor), from the personal
     * dictionary: on space, a closing mark or return, put it in before anything else, autocorrect on
     * or off (iOS #2152, #2173). Null when no shortcut ends the text. */
    fun textReplacement(before: String): Correction? = decoder.personal?.replacement(before)
    // A capitalised word of yours that is also an ordinary lowercase word ("Will", "Bill") stays
    // lowercase when typed so, as iOS's withoutStrayCapital.
    private fun ordinary(word: String) = word.lowercase().let { model.index(it) >= 0 && (model.capitals?.percent(it) ?: -1) < 95 }
    private fun yours(word: String): String =
        if (token.firstOrNull()?.isUpperCase() != true && word.drop(1).none { it.isUpperCase() } && ordinary(word)) word.lowercase()
        else matchCase(token, word)
    fun literalChip(suggestions: List<String>) = token.takeIf { it.isNotEmpty() && (suggestions.isEmpty() || blocked(it)) }
    private fun protected() = token.drop(1).any { it.isUpperCase() } ||
        (model.language == "en" && token.lowercase() in shorthand)
    private fun cased(s: String) =
        if (token.firstOrNull()?.isUpperCase() == true && s.drop(1).none { it.isUpperCase() })
            s.replaceFirstChar { it.uppercase(Locale.ROOT) }
        else s
    /** What space puts in place of the word alone, or null. */
    var correctionSource="decoder";private set
    fun replacement(): String? {
        correctionSource="decoder"
        val fix = (if (slipped) unslip() else withCapitals()) ?: return null
        if (addsCapitals || token.any { it.isUpperCase() } || decoder.personal?.owns(fix) == true) return fix
        return fix.lowercase(Locale.ROOT).takeIf { it != token }
    }
    private fun withCapitals(): String? {
        // A stand-in changes nothing on space or a mark: English's fixes and your own spellings alike wait
        // for a layout or a language with a model. Your shortcuts go in through textReplacement before it.
        if (standIn || token.isEmpty()) return null
        val personal = decoder.personal
        personal?.shortcut(lookup(read))?.let { correctionSource="shortcut";return it }
        // Your own word: never corrected into another, and spelled your way ("github" -> "GitHub").
        personal?.index(lookup(read))?.takeIf { it >= 0 }?.let { correctionSource="personal_word";return yours(personal.text(it)).takeIf { s -> s != token } }
        if (literalOnly || blocked(token)) return null
        val lower = lookup(read.lowercase(Locale.ROOT))
        val allCaps = token.length >= 2 && token.all { it.isUpperCase() }
        if (token.drop(1).any { it.isUpperCase() } && !allCaps) return null
        if (model.language == "en" && lower in shorthand) return null
        // What you changed this very spelling into before, more than once.
        meant()?.takeIf { it.second && !allCaps }?.let { correctionSource="learned_fix";return it.first }
        // A Portuguese verb after a word that says a verb follows stays the verb ("ela pratica", not "prática").
        if (ContextWords.keepsVerb(model.language, lower, previousText)) return null
        // A word the same letters spell with an apostrophe or an accent, or one that sounds alike,
        // chosen by the word before when it says so clearly ("yes id" -> "yes I'd", "the id" stays).
        if (!allCaps && '\'' !in token && '\u2019' !in token) ContextWords.choice(model, token, previousText, null, sentenceStart)
            ?.takeUnless(::blocked)?.let { correctionSource="context_rule";return it }
        if (model.language == "en") {
            englishFixes[lower]?.takeUnless(::blocked)?.let { correctionSource="common_rule";return if (allCaps) {
                if (token.length >= 3) it.uppercase(Locale.ROOT) else null
            } else cased(it) }
        }
        if (allCaps) return null
        // A name that stands in the field or on the screen, as it is spelled there.
        if (!knows(lower)) ly.anoma.hex.own.Nearby.spelling(lower)?.let { correctionSource="nearby";return it.takeIf { s -> s != token } }
        // A word typed on a physical keyboard has no taps to read: its spelling, the word before and the lists decide,
        // never the keys (Labs › Keyboard › Hardware keyboard).
        if (physical && taps.isEmpty()) return spellingFix() ?: capitalised(token)
        if (!spatial) return capitalised(token)
        // A name, day or place typed in lowercase takes its capital ("mary" -> "Mary", "paros" -> "Paris"),
        // a German noun takes its capital ("haus" -> "Haus"), English "i'm"/"i'll" take "I", and a word with
        // a spelling of its own takes it ("github" -> "GitHub", "Chatgpt" -> "ChatGPT").
        val fix = decision().replace?.let { if (decoder.personal?.owns(it) == true) yours(it) else cased(it) } ?: return capitalised(token)
        if (' ' in fix) {
            val words = fix.split(' ')
            return words.mapIndexed { i, w ->
                val prev = if (i == 0) previousText else words[i - 1].lowercase(Locale.ROOT)
                val allowDet = letterSpaces && model.language == "de"
                modelCased(w, prev, allowDeterminer = allowDet) ?: w
            }.joinToString(" ")
        }
        return capitalised(fix) ?: fix
    }

    /** Whether [replacement] is one that lists or your own changes settle, not a guess from the letters. */
    val settled get() = !slipped && model.language == "en" && lookup(read.lowercase(Locale.ROOT)) in englishFixes || meant()?.second == true

    /** What this spelling was changed into by hand before, and whether often enough to do it unasked. */
    private fun meant(): Pair<String, Boolean>? {
        val lower = lookup(read.lowercase(Locale.ROOT))
        if (lower.length < 3 || knows(lower)) return null
        val (word, sure) = model.habits?.meant(lower) ?: return null
        if (blocked(word)) return null
        return (capitalised(word) ?: cased(word)) to sure
    }

    /** Labs › Keyboard › Hardware keyboard: the word as space should spell it ([HardwareFixes]), cased as the strip shows
     * it — a name or a brand with its own spelling, a capital typed kept — or null to leave it exactly as typed. */
    private fun spellingFix(): String? {
        physicalFix?.let { if (it.first == token) return it.second }
        val now = HardwareFixes.fix(model, decoder.personal, lookup(read.lowercase(Locale.ROOT)), previousText,
            suggestSwearWords) { blocked(it) }?.let { capitalised(it) ?: cased(it) }
        physicalFix = token to now
        return now
    }

    /** A swiped reading ([SwipeReader]'s: the model's lowercase spelling, a contraction such as "I'm", or your own
     * word) as it goes in mid-sentence after [previous] (lowercase, or null), iPhone Hex's swipeCased: "i" and its
     * contractions, names the books nearly always capitalise and German nouns take their capital (as the tap decoder
     * gives them), your own words keep your spelling unless that is an ordinary word with a stray capital ("Will").
     * With Auto-capitalisation off, no capital you didn't type, your own spellings aside. */
    fun swiped(reading: String, previous: String?): String {
        val own = decoder.personal?.owns(reading) == true
        if (!addsCapitals) return if (own) reading else reading.lowercase(Locale.ROOT)
        if (own) return if (reading.drop(1).none { it.isUpperCase() } && ordinary(reading)) reading.lowercase(Locale.ROOT) else reading
        val lower = reading.lowercase(Locale.ROOT)
        return modelCased(lower, previous, allowDeterminer = true) ?: lower
    }

    // Canonical mid-sentence model casing across display, tap autocorrect, multi-word splits and swipes.
    private fun modelCased(word: String, before: String? = previousText, allowDeterminer: Boolean = true): String? {
        val lower = lookup(word.lowercase(Locale.ROOT))
        if (model.language == "en" && (lower == "i" || lower.startsWith("i'")))
            return ("I" + word.drop(1)).takeIf { it != word }
        if (lower.length < 2) return null
        model.spellings?.of(lower)?.let { return it.takeIf { s -> s != word } }
        if (word != word.lowercase(Locale.ROOT)) return null
        val share = model.capitals?.percent(lower) ?: return null
        if (share < 95 && !(allowDeterminer && model.language == "de" && share >= 50 && before in germanDeterminers)) return null
        val first = word.first().uppercase(Locale.ROOT)
        return if (first.length == 1) (first + word.drop(1)).takeIf { it != word } else null
    }

    private fun capitalised(word: String, before: String? = previousText): String? =
        modelCased(word, before, allowDeterminer = true)

    /** What a space (or a closing mark, [ending]) does as it finishes the word: the word's own fix,
     * the word before revised now that this one follows ("well see" -> "we'll see"), or both words
     * joined when the space between them was tapped for a letter ("deli ate" -> "delicate"). Null
     * leaves the text as typed. [space] is where the space bar was tapped, in [grid]'s coordinates.
     * [commit] spells a replacement as it will actually go in (Labs › Keyboard › Smart quotes turns
     * its apostrophes into ’), so the word kept for the next word's revision is the one inserted.
     * Call it once per space or mark, then `reset` with the text after it. */
    @JvmOverloads
    fun finish(ending: Char = ' ', space: KeyPoint? = null, grid: KeyGrid? = null,
               commit: (String) -> String = { it },
               blocked: (String, String) -> Boolean = { _, _ -> false }): Correction? {
        correctionSource="decoder"
        val word = finished
        finished = null; pending = null
        if (standIn || token.isEmpty() || (ending == '.' && token.lowercase(Locale.ROOT) in abbreviations)) return null
        var result: Correction? = null
        // Joins read the taps on the drawn keys alone: Adaptive touch never joins two words its own way.
        if (word?.taps != null && word.space != null && spatial && !literalOnly && drawn.size == token.length &&
            listOf(word.typed, token).none { it.lowercase(Locale.ROOT) in shorthand || decoder.personal?.owns(it) == true }) {
            val prev = previousWord(before.dropLast(word.text.length + 1)).takeIf { it.isNotEmpty() }
            decoder.merge(word.typed.lowercase(Locale.ROOT), word.taps, word.space, word.reach, token.lowercase(Locale.ROOT), drawn,
                model.context(prev.orEmpty()), knows(word.typed), knows(token), suggestSwearWords)?.let { merged ->
                val joined = Correction(word.text + " " + token, matchCase(word.typed, merged))
                if (!blocked(joined.original, commit(joined.replacement))) {result = joined;correctionSource="merge"}
            }
        }
        if (result == null) {
            val fix = replacement()?.takeUnless { blocked(token, commit(it)) }
            val now = fix ?: token
            // A word typed or corrected with an apostrophe is left as it is, whether that apostrophe
            // is straight or the smart ’ (Labs › Keyboard › Smart quotes), and so is a Portuguese word
            // typed with an accent held for it.
            val revised = if (word != null && '\'' !in lookup(word.typed) &&
                !ContextWords.keepsTypedAccent(model.language, word.typed))
                revision(word.text, now)?.takeUnless { blocked(word.text + " " + token, commit("$it $now")) }
            else null
            if(revised!=null)correctionSource="context_revision"
            if (fix != null || revised != null)
                result = Correction((if (revised != null) word!!.text + " " else "") + token, (revised?.let { "$it " } ?: "") + now)
        }
        result = result?.let { Correction(it.original, commit(it.replacement)) }
            ?.takeUnless { blocked(it.original, it.replacement) }
        if (ending == ' ') remember(result, space, grid)
        return result
    }

    // The word before, revised now that `next` follows it, or null: words the context decides
    // (`ContextWords`); a word typed with its own apostrophe never gets here.
    private fun revision(text: String, next: String): String? {
        if (!ContextWords.decides(model.language) || text.isEmpty() || (model.language == "en" && text.length < 2)) return null
        // ContextWords knows the straight spellings, so a word inserted with a smart apostrophe
        // ("it’s") is looked up by the straight one ("it's").
        val key = lookup(text)
        // Typed in capitals, left alone; one capital letter is a sentence's start ("E andato" -> "È andato").
        if (text.length >= 2 && text == text.uppercase() && text != text.lowercase() && !key.startsWith("I'")) return null
        val rest = before.dropLast(text.length + 1)
        val prev = previousWord(rest).takeIf { it.isNotEmpty() }
        val choice = ContextWords.choice(model, key, prev, next.substringBefore(' ').lowercase(), startsSentence(rest)) ?: return null
        if (model.neverSuggest.blocks(choice.lowercase(), suggestSwearWords, model.context(prev.orEmpty()))) return null
        return if (addsCapitals || text.first().isUpperCase()) choice else choice.lowercase().takeIf { it != key }
    }

    /** Whether a dictionary has this spelling: the model's words, its spellings list, its shorthand or your own words. */
    fun knows(spelling: String) = lookup(spelling.lowercase()).let {
        model.index(it) >= 0 || model.known(it) || it in shorthand || (decoder.personal?.index(it) ?: -1) >= 0
    }

    // Keeps the word this space finished for the next word's revision or join. After a split or a
    // join it reads other letters than were typed: kept as it reads, without taps.
    private fun remember(result: Correction?, space: KeyPoint?, grid: KeyGrid?) {
        // Kept with its digit: only the letters after it would be taken for the word.
        if (slipped && result == null) return
        val full = before + token
        val after = (if (result == null) full else full.dropLast(result.original.length) + result.replacement) + " "
        val text = after.dropLast(1).takeLastWhile { it.isLetter() || it == '\'' || it == '\u2019' }
        if (text.isEmpty()) return
        val sameLetters = text.count { it != '\'' && it != '\u2019' } == token.length
        val wordTaps = if (sameLetters && spatial && !literalOnly && drawn.size == token.length) ArrayList(drawn) else null
        val spaceTap = if (wordTaps != null && space != null && grid != null) decoder.score(grid, space.x, space.y) else null
        val reach = if (spaceTap != null) decoder.rowCost(grid!!, space!!.x, space.y) else Double.POSITIVE_INFINITY
        pending = Finished(text, if (sameLetters) token else text, wordTaps, spaceTap, reach, after)
    }
    fun suggestions(): List<String> {
        if (standIn || token.length !in 1..MAX_LENGTH) return emptyList()
        val options = LinkedHashMap<String, Int>()
        for (w in model.completions(lookup(read.lowercase()), suggestSwearWords, previous,retainContext)) options[model.text(w)] = model.frequencyCost(w)
        if (spatial && options.size < 3 && token.length >= 2 && !protected()) for (r in decision().readings)
            options.putIfAbsent(r.text, r.frequency)
        return options.entries.sortedWith(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(3).map { cased(it.key) }
    }
    companion object {
        private val PACK_ID=Regex("[a-z0-9_]{1,48}")
        const val MAX_LENGTH = 32
        /** What a digit costs as a letter nowhere near it, and as no letter at all, in nats. */
        private const val FAR = 8.0
        private const val MOST_SLIPS = 2
        private const val LETTERS_FOR_TWO = 4
        private const val CAUGHT = 4.0
        // Written so on purpose.
        private val digitWords = setOf("gr8t", "gr8est", "h8er", "h8ers", "h8ing", "w8ing", "sk8er", "sk8ers", "sk8ing", "l8er", "m8ey", "b4hand")
        /** What it costs a word, in nats, that it is only begun. */
        private const val UNFINISHED = 1.0
        /** How far past its own touch area a likelier letter may reach, in dp, and the nats of odds
         * (ln of how many times likelier) it needs for each dp it claims (iOS letterReach, letterOddsPerPoint). */
        const val REACH = 5.0
        const val ODDS_PER_DP = .8
        // Words the strip offers in place of these, but space never puts in: each is a word too.
        val suggestOnly = mapOf("ill" to "I'll", "id" to "I'd", "were" to "we're", "wed" to "we'd",
            "well" to "we'll", "its" to "it's", "lets" to "let's", "hell" to "he'll", "shell" to "she'll")
        // Hex's own short lists, as iOS: a sentence's common first words, a clause's after a comma, and
        // the commonest words for next-word slots the model can't fill.
        private val sentenceStarters = mapOf("en" to listOf("I", "the", "I'm"), "es" to listOf("yo", "el", "la"),
            "de" to listOf("ich", "das", "die"), "nb" to listOf("jeg", "det", "vi"), "fr" to listOf("je", "le", "la"),
            "it" to listOf("io", "il", "la"), "pt" to listOf("eu", "o", "a"))
        private val clauseStarters = mapOf("en" to listOf("I", "but", "and"), "es" to listOf("que", "pero", "y"),
            "de" to listOf("und", "aber", "ich"), "nb" to listOf("og", "men", "jeg"), "fr" to listOf("et", "mais", "je"),
            "it" to listOf("e", "ma", "che"), "pt" to listOf("e", "mas", "que"))
        private val commonWords = mapOf("en" to listOf("the", "to", "and", "a", "I", "of"),
            "es" to listOf("de", "que", "y", "la", "el", "en"), "de" to listOf("und", "die", "der", "ich", "ist", "das"),
            "nb" to listOf("og", "i", "det", "er", "på", "som"), "fr" to listOf("de", "la", "et", "le", "je", "à"),
            "it" to listOf("di", "e", "che", "la", "il", "a"), "pt" to listOf("de", "a", "o", "que", "e", "em"))
        private val midSentenceMarks = ",;:)\"'\u201D\u2019\u2014"
        /** The word right before the cursor, or null inside a handle, path, address or number. */
        fun currentToken(before: CharSequence): String? {
            var start = before.length
            while (start > 0) {
                val c = before[start - 1]
                if (c.isLetter() || ((c == '\'' || c == '\u2019') && start < before.length && start >= 2 &&
                        before[start - 2].isLetter())) start-- else break
            }
            if (start == before.length) return null
            if (start > 0 && before[start - 1].let { it in "@/.#_-:" || it.isDigit() }) return null
            return before.substring(start).takeIf { it.first().isLetter() }
        }
        /** Marks that close a word and correct it as space does. */
        fun endsWord(c: Char) = c in ",.!?;:)\"\u201D"
        // A period after these makes an abbreviation ("approx.", "etc."), never a typo.
        private val abbreviations = ("approx appt apt assn asst ave blvd cf co corp dept dr eg est etc fig govt ie inc jr lb " +
            "lbs ltd misc mr mrs ms mt no nr oz pp prof pt rd sr st vol vs wk yr").split(' ').toSet()
        // Whether the next word starts a sentence: the start, a new line, or . ! ? (and closing quotes
        // or brackets) and a space.
        fun startsSentence(before: String): Boolean {
            val last = before.lastOrNull() ?: return true
            if (last == '\n') return true
            if (!last.isWhitespace()) return false
            // Read only the suffix; don't copy the editor window when trimming spaces or quotes.
            var end = before.length
            while (end > 0 && before[end - 1].isWhitespace() && before[end - 1] != '\n') end--
            if (end == 0 || before[end - 1] == '\n') return true
            while (end > 0 && before[end - 1] in "\"')]\u201D\u2019") end--
            return end > 0 && before[end - 1] in ".!?"
        }
        // After these German writes the noun with a capital ("das Haus", "im Haus", "mein Haus"), so
        // a word the books write both ways is a noun here (iOS GermanCapitals.determiners).
        private val germanDeterminers = ("der die das den dem des ein eine einen einem einer eines kein keine keinen keinem " +
            "keiner keines mein meine meinen meinem meiner meines dein deine deinen deinem deiner deines sein seine " +
            "seinen seinem seiner seines ihre ihren ihrem ihrer ihres unser unsere unseren unserem unserer unseres euer " +
            "eure euren eurem eurer eures dies dieser diese dieses diesem diesen jeder jede jedes jedem jeden im in am " +
            "zum zur vom beim ins ans").split(' ').toSet()
        // Hosts give a window of the text: compare its last 64 characters once both are that long.
        private fun sameText(a: String, b: String) =
            if (a.length >= 64 && b.length >= 64) a.regionMatches(a.length - 64, b, b.length - 64, 64) else a == b
        // `target` cased as `typed` was: all capitals, or a capital first letter unless `target` has internal capitals ("iPhone").
        private fun matchCase(typed: String, target: String) = when {
            typed.length >= 2 && typed.all { it.isUpperCase() } -> target.uppercase(Locale.ROOT)
            typed.firstOrNull()?.isUpperCase() == true && target.drop(1).none { it.isUpperCase() } ->
                target.replaceFirstChar { it.uppercase(Locale.ROOT) }
            else -> target
        }
        private val shorthand = "ok okay ty thx pls plz tmrw tbh idk imo imho lol lmao omg brb btw afaik fyi nvm rn irl jk np yw smh ikr ngl fr gg dm pr prs ci ui ux ios macos api apis url urls json sql ssh cli gpu cpu ram sdk hex wisp seer rune kit gonna wanna gotta kinda sorta yeah yep nope nah hey yo".split(' ').toSet()
        /** Whether [word], lowercase, is English shorthand ("lol") that no word list has. */
        internal fun isShorthand(word: String) = word in shorthand
        /** [text] with a smart apostrophe as the straight one the model and the personal dictionary store, so
         * a word typed with ’ completes and corrects as the same word typed with '. */
        internal fun lookup(text: String) = text.replace('\u2019', '\'')
        // The word before the cursor, lowercase; an elided one without its apostrophe ("l'" as "l").
        fun previousWord(before: String): String {
            var end = before.length
            while (end > 0 && before[end - 1].isWhitespace()) end--
            var start = end
            while (start > 0) {
                val c = before[start - 1]
                if (!c.isLetter() && c != '\'' && c != '\u2019') break
                start--
            }
            return before.substring(start, end).lowercase(Locale.ROOT).replace('\u2019', '\'').trimEnd('\'')
        }
        // The remainder of an elision must be one of the model's reasonably common words: its unigram
        // cost in eighths of a nat at most this. "uva" (93) and "insalata" (98) fit; the junk report's
        // "om" (99), "ae" (100), "ol" (104) and the rest (114 to 120) do not.
        private const val ELISION_REST_COST = 98
        // A run-together spelling the books list ("laltro", "lanno") is read as an elision only when the
        // word after it is much likelier: at least this many nats, about 1,450 times, since a books cost
        // already includes a 0.92-nat backoff. It sits between the lowest wanted case ("lanno", 8.55
        // nats) and the highest unwanted one ("noh", 8.05).
        private const val ELISION_MARGIN = 8.2
        // The only Italian words whose h an elision takes.
        private val ITALIAN_AVERE = setOf("ho", "hai", "ha", "hanno")
        // The articles and pronouns French and Italian elide before a vowel; a word starts after them.
        private val ELISIONS = mapOf(
            "fr" to setOf("c", "d", "j", "l", "m", "n", "s", "t", "qu", "jusqu", "lorsqu", "puisqu", "quoiqu", "presqu"),
            "it" to setOf("c", "d", "l", "m", "n", "s", "t", "v", "un", "all", "dall", "dell", "nell", "sull", "coll",
                "quest", "quell", "bell", "sant", "tutt", "nessun", "buon"))
        // Elisions that are also a masculine truncation, which takes no apostrophe ("un amico").
        private val TRUNCATIONS = mapOf("it" to setOf("un", "nessun", "buon"))
        // How much cheaper, in nats, the two words apart must be than an elided spelling to drop it
        // ("un'altro" by 5.25); words of either gender stay under it (the most, "un'ex", by 2.5).
        private const val TRUNCATION_MARGIN = 3.0
        fun boundary(c: Char?) = c == null || c.isWhitespace() || c in "([{“‘'«‹„¿¡\",;!?—–"
        /** Whether [before] ends in a word with no space after it yet ("up to", "you'll"): next words
         * follow it as if the space were typed, and a next word picked there puts that space in first. */
        fun endsBareWord(before: String) = before.lastOrNull()?.let { it.isLetter() || it == '\'' || it == '\u2019' } == true
    }
}
