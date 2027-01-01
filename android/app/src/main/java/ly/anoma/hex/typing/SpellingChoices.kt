package ly.anoma.hex.typing

import kotlin.math.abs

/**
 * Suggestion-only search. It must never enter the Space/mark correction path.
 * HXTM is sorted by letter code, so a contiguous range is a trie node. Walk
 * only competitive prefixes and keep a fixed budget even for a nonsense word.
 */
internal object SpellingChoices {
    data class Choice(val text: String, val cost: Double)
    data class Request(val model: TypingModel,val token: String,val previous: Int,val swears: Boolean,val limit: Double) {
        fun find(current: () -> Boolean) = SpellingChoices.find(model,token,previous,swears,current).filter { it.cost <= limit }
    }
    private class Node(val lo: Int, val hi: Int, val costs: IntArray,
                       val prior: IntArray?, val last: Char, val rank: Int)

    private val positions = buildMap {
        listOf("qwertyuiop","asdfghjklñ","zxcvbnm").forEachIndexed { row,line ->
            line.forEachIndexed { i,c -> put(c,(i*2+row) to row) }
        }
    }

    private fun base(c: Char) = when (c) {
        'á','à','â','ä' -> 'a'
        'é','è','ê','ë' -> 'e'
        'í','ì','î','ï' -> 'i'
        'ó','ò','ô','ö' -> 'o'
        'ú','ù','û','ü' -> 'u'
        'ñ' -> 'n'
        else -> c
    }

    private fun substitution(a: Char,b: Char): Int {
        if (a == b) return 0
        if (base(a) == base(b)) return 3
        val x = positions[a] ?: return 10
        val y = positions[b] ?: return 10
        return if (abs(x.second-y.second) <= 1 && abs(x.first-y.first) <= 2) 6 else 10
    }

    // Swaps, neighboring keys and missed double letters are common on touchscreens.
    private fun advance(token: String, c: Char, last: Char, old: IntArray, prior: IntArray?, substitutionCosts: IntArray): IntArray {
        val next = IntArray(old.size)
        next[0] = old[0]+10
        for (i in 1..token.length) {
            val skippedRepeat = last == c && token[i-1] == c
            val extraRepeat = i >= 2 && token[i-1] == c && token[i-2] == c
            var cost = minOf(old[i] + if (skippedRepeat) 5 else 10,
                next[i-1] + if (extraRepeat) 5 else 10,old[i-1]+substitutionCosts[i-1])
            if (prior != null && i >= 2 && token[i-2] == c && token[i-1] == last)
                cost = minOf(cost,prior[i-2]+7)
            next[i] = cost
        }
        return next
    }

    /** The edit beam uses small nonnegative integer ranks. Count their positions and retain
     * at most 64 in stable encounter order, with the original sort for unexpected ranks. */
    internal fun rankedBeamIndices(size: Int, counts: IntArray, rankAt: (Int) -> Int): IntArray {
        val limit = minOf(size, 64)
        if (limit == 0) return IntArray(0)
        counts.fill(0)
        for (i in 0 until size) {
            val rank = rankAt(i)
            if (rank !in counts.indices) return (0 until size).sortedBy { rankAt(it) }.take(limit).toIntArray()
            counts[rank]++
        }
        var total = 0
        var cutoff = 0
        for (rank in counts.indices) {
            val count = counts[rank]
            counts[rank] = total
            total += count
            if (total >= limit) { cutoff = rank; break }
        }
        val result = IntArray(limit)
        for (i in 0 until size) {
            val rank = rankAt(i)
            if (rank > cutoff) continue
            val at = counts[rank]++
            if (at < limit) result[at] = i
        }
        return result
    }

    fun find(model: TypingModel, token: String, previous: Int, swears: Boolean,
             current: () -> Boolean): List<Choice> {
        if (token.length !in 3..24 || !token.all(Char::isLetter) ||
            model.neverSuggest.blocks(token,swears,previous)) return emptyList()
        val limit = when (token.length) {
            3 -> 10
            4,5 -> 13
            in 6..8 -> 20
            else -> 32
        }
        // A substitution row depends only on this token and the current letter, not the trie
        // path or edit history. Reuse it for this search, including rare mapped suffix letters.
        val substitutions = HashMap<Char,IntArray>()
        fun costs(c: Char) = substitutions.getOrPut(c) { IntArray(token.length) { substitution(token[it], c) } }
        val candidates = mutableMapOf<String,Double>()
        fun offer(text: String, distance: Int, frequency: Double) {
            if (text == token || text.startsWith(token) || text.length < 3 || distance > limit || !text.all(Char::isLetter)) return
            // Both strings were validated as letter-only Char sequences. Count the common
            // prefix directly; no surrogate pair can be split and we need no substring.
            var shared = 0
            val common = minOf(token.length, text.length)
            while (shared < common && token[shared] == text[shared]) shared++
            if (distance > 21 && shared < maxOf(5,token.length-4)) return
            if (distance > 14 && shared == 0 && token.length < 7) return
            if (model.neverSuggest.blocks(text,swears,previous)) return
            val score = distance*.38 + frequency*.68 - minOf(shared,8)*.22
            if (score <= 22.0 && score < (candidates[text] ?: Double.MAX_VALUE)) candidates[text] = score
        }
        val first = IntArray(token.length+1) { it*10 }
        var beam = listOf(Node(0,model.size,first,null,' ',0))
        val beamCounts = IntArray(512)
        var budget = 12000
        for (depth in 0 until token.length+minOf(3,limit/5)) {
            if (!current()) return emptyList()
            if (beam.isEmpty() || budget <= 0) break
            val next = ArrayList<Node>()
            for (node in beam) {
                if (!current()) return emptyList()
                var lo = node.lo
                while (lo < node.hi && budget-- > 0) {
                    val code = model.byte(lo,depth)
                    if (code < 1) { lo++; continue }
                    val end = model.bound(lo+1,node.hi,depth,code+1)
                    val c = model.character(code)
                    if (c.isLetter()) {
                        val row = advance(token,c,node.last,node.costs,node.prior,costs(c))
                        val best = row.minOrNull() ?: break
                        if (best <= limit) {
                            val terminal = model.length(lo) == depth+1
                            if (terminal && row.last() <= limit && !model.neverSuggest.blocks(lo,swears,previous)) {
                                val pair = model.pairCost(previous,lo)
                                val cost = model.unigramCost(lo)+.92
                                offer(model.text(lo),row.last(),if (pair >= 0) minOf(pair,cost) else cost)
                            }
                            val start = if (terminal) lo+1 else lo
                            if (start < end) next.add(Node(start,end,row,node.costs,c,
                                best*4+row[minOf(depth+1,token.length)]))
                        }
                    }
                    lo = end
                }
            }
            beam = if (next.size <= 64) { next.sortBy { it.rank }; next }
                else rankedBeamIndices(next.size, beamCounts) { next[it].rank }.map { next[it] }
        }
        // Rare inflections and compounds can live only in the mapped spelling
        // list. A long common stem makes a small, bounded suffix search useful.
        if (token.length >= 8 && current()) {
            val prefix = token.take(maxOf(5,token.length-4))
            model.spellingsStartingWith(prefix,current) { spelling,frequency ->
                if (abs(spelling.length-token.length) <= 3 && current()) {
                    var row = first
                    var prior: IntArray? = null
                    var last = ' '
                    for (c in spelling) {
                        val next = advance(token,c,last,row,prior,costs(c))
                        prior = row; row = next; last = c
                    }
                    offer(spelling,row.last(),frequency)
                }
            }
        }
        if (!current()) return emptyList()
        // For a list already within the visible cap, keep the direct stable sort.
        if (candidates.size <= 6) return candidates.entries.sortedBy { it.value }.map { Choice(it.key,it.value) }
        // A linked candidate map preserves encounter order. Retain the same stable six
        // without sorting or boxing every score in a full result list.
        val best = ArrayList<Map.Entry<String,Double>>(6)
        for (entry in candidates.entries) {
            if (best.size == 6 && entry.value.compareTo(best.last().value) >= 0) continue
            var at = 0
            while (at < best.size && best[at].value.compareTo(entry.value) <= 0) at++
            if (best.size == 6) best.removeAt(5)
            best.add(at, entry)
        }
        return best.map { Choice(it.key,it.value) }
    }
}
