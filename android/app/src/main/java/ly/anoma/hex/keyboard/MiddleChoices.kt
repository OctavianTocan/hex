package ly.anoma.hex.keyboard

import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingWord

/** Only the neighboring intact words affect the score. Never feed the future to Sentence as history. */
internal object MiddleChoices {
    private fun letter(c: Char) = c.isLetter() || c in "'’"
    private fun timeBridges(language: String, next: String): Map<String,List<String>> = when {
        language == "en" && next in setOf("today","tomorrow","tonight","later","soon","monday","tuesday",
            "wednesday","thursday","friday","saturday","sunday") ->
            listOf("can","will","could","should").associateWith { listOf("meet","talk","start","leave") }
        language == "es" && next in setOf("hoy","mañana","pronto","lunes","martes","miércoles","jueves",
            "viernes","sábado","domingo") ->
            listOf("podemos","podríamos","deberíamos").associateWith { listOf("hablar","quedar","salir") }
        else -> emptyMap()
    }
    private data class Offer(val text: String, val cost: Double)

    fun choices(range: EditorWord, models: List<TypingModel>, swears: Boolean, current: () -> Boolean): List<String> {
        val split = range.caret - range.start
        if (split !in 0..range.spelling.length || range.right.isEmpty() && split == range.spelling.length) return emptyList()
        val prefix = range.spelling.take(split)
        val suffix = range.spelling.drop(split)
        // Use the ordinary typing lookup: a smart apostrophe is one UTF-16 unit, as is its lookup key.
        // Keep the original fragments and absolute editor offsets when composing the chosen result.
        val keyedPrefix = TypingWord.lookup(prefix)
        val keyedSuffix = TypingWord.lookup(suffix)
        val leftText = range.left.trimEnd(' ')
        val previous = TypingWord.lookup(leftText.takeLastWhile(::letter).lowercase()).takeUnless {
            leftText.length == it.length && range.start > range.left.length
        }.orEmpty()
        val tail = range.right.trimStart(' ')
        val next = TypingWord.lookup(tail.takeWhile(::letter).lowercase()).takeUnless {
            it.isEmpty() || it.length == tail.length && range.right.length == 48 ||
                tail.getOrNull(it.length)?.let { c -> c.isDigit() || c in "_/@-" || c.category == CharCategory.NON_SPACING_MARK } == true
        }.orEmpty()
        if (range.spelling.isEmpty() && (next.isEmpty() || previous.isEmpty())) return emptyList()
        val offers = ArrayList<Offer>()
        val bridges = ArrayList<Offer>()
        for ((order, model) in models.withIndex()) {
            if (!current()) return emptyList()
            val left = model.context(previous)
            val right = model.index(next)
            if (range.spelling.isEmpty() && (left < 0 || right < 0)) continue
            val heads = if (prefix.isEmpty()) model.nextWords(left, swears, fill = false)
                .map { model.index(it) }.filter { it >= 0 } else emptyList()
            // Sparse pairs often omit event verbs before dates. Expand only attested
            // two-word bridges for a time expression in this model's own language.
            if (heads.isNotEmpty()) for ((auxiliary, verbs) in timeBridges(model.language, next)) {
                val head = model.index(auxiliary)
                if (head !in heads) continue
                for (verb in verbs) {
                    val id = model.index(verb)
                    if (id < 0 || model.pairCost(head,id) < 0 || model.neverSuggest.blocks(id,swears,head)) continue
                    bridges.add(Offer("$auxiliary $verb",order.toDouble()))
                    break
                }
            }
            fun keep(list: MutableList<Offer>, value: Offer) {
                val at = list.indexOfFirst { value.cost < it.cost }
                if (at >= 0) list.add(at,value) else if (list.size < 6) list.add(value)
                if (list.size > 6) list.removeAt(6)
            }
            // Traverse the prefix interval, including predecessors absent from the left model's top three.
            // At a gap, also join a likely left continuation to an attested right predecessor.
            val ids = model.prefixIds(keyedPrefix.lowercase())
            for (id in ids) {
                if (id and 127 == 0 && !current()) return emptyList()
                if (model.length(id) !in range.spelling.length+1..range.spelling.length+10 || id == right) continue
                val following = if (right < 0) -1.0 else model.pairCost(id,right)
                if (prefix.isEmpty() && (following < 0 || left == id)) continue
                if (model.neverSuggest.blocks(id,swears,left)) continue
                val word = model.text(id)
                if (word.equals(next,true)) continue
                if (!word.startsWith(keyedPrefix,true) || !word.endsWith(keyedSuffix,true)) continue
                val bonus = if (following < 0) 0.0 else (model.unigramCost(right)-following).coerceIn(-1.0,4.0)
                val cost = model.languageCost(left,id) - bonus + order * .65
                if (prefix.isNotEmpty() || model.pairCost(left,id) >= 0) {
                    val text = prefix + word.substring(prefix.length, word.length-suffix.length) + suffix
                    keep(offers,Offer(text,cost))
                }
                for (head in heads) {
                    val link = model.pairCost(head,id)
                    if (link < 0 || bonus <= 0 || head == right || head == id || head == left ||
                        model.neverSuggest.blocks(id,swears,head)) continue
                    keep(bridges,Offer(model.text(head)+" "+word, model.languageCost(left,head)+link-bonus+order*.65))
                }
            }
        }
        val single = offers.map { it.text }.distinct()
        return (single.take(2) + bridges.map { it.text }.distinct() + single.drop(2)).take(3)
    }
}
