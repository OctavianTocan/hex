package ly.anoma.hex.own

import java.nio.ByteBuffer
import java.nio.ByteOrder
import ly.anoma.hex.typing.TypingModel

/** Memory-mapped variable-order word model. Only aggregate counts go into the file.
 * The short model remains one of the candidates, never the limit on the draft we can use. */
internal class ContextModel(data: ByteBuffer, private val model: TypingModel,
                            private val network: DraftNetwork, weights: ByteBuffer? = null) {
    private val map = data.order(ByteOrder.LITTLE_ENDIAN).apply { require(int == 0x48345831) }
    private val vocab = map.int
    private val size = map.int
    private val links = map.int
    private val topics = map.int
    private val words = Array(vocab) { ByteArray(map.int).also { map.get(it) }.decodeToString() }
    private val offsets = map.position()
    private val pairs = offsets + (vocab + 1) * 4
    private val rows = pairs + topics * 8
    private val arcs = rows + size * 16
    private val wordFloor = weights?.int ?: 1000
    private val draftFloor = weights?.int ?: 1000
    private val draftWordFloor = weights?.int ?: 1000
    private val forest = weights?.let { PhraseForest(it) }

    init { require(map.limit() == arcs + 8 * links) }

    private fun row(hash: Long): Int {
        var l = 0
        var r = size
        while (l < r) {
            val m = (l + r) ushr 1
            val h = map.getLong(rows + 16 * m)
            when {
                h < hash -> l = m + 1
                h > hash -> r = m
                else -> return rows + 16 * m
            }
        }
        return -1
    }

    private fun lower(base: Int, start: Int, end: Int, id: Int): Int {
        var l = start
        var r = end
        while (l < r) {
            val m = (l + r) ushr 1
            if (map.getInt(base + 8 * m) < id) l = m + 1 else r = m
        }
        return l
    }
    private fun topic(a: Int, b: Int): Int {
        if (a < 1 || b < 1) return 0
        val end = map.getInt(offsets + 4 * (a + 1))
        val at = lower(pairs, map.getInt(offsets + 4 * a), end, b)
        return if (at < end && map.getInt(pairs + 8 * at) == b) map.getInt(pairs + 8 * at + 4) else 0
    }

    private class History(val ids: IntArray, val depth: Int)
    private fun history(text: String): History {
        val ids = IntArray(128)
        var used = 0
        var depth = -1
        var i = text.length
        while (used < ids.size && i > 0) {
            while (i > 0 && !text[i - 1].isLetter()) {
                if (depth < 0 && text[i - 1] !in " \t") depth = used
                i--
            }
            if (i == 0) break
            val end = i
            while (i > 0 && (text[i - 1].isLetter() || text[i - 1] in "'’")) i--
            ids[used++] = words.binarySearch(text.substring(i, end).lowercase().replace('’', '\''))
        }
        return History(ids.copyOf(used), minOf(24, if (depth < 0) used else depth))
    }

    private class Next(val id: Int, val depth: Int, val hits: Int, val total: Int, val rival: Int) {
        val share get() = hits.toFloat() / total
        val strength get() = (hits - 1f) / (total + 3f)
    }
    private fun lookup(history: History, prefix: String): List<Next> {
        val low = if (prefix.isEmpty()) 1 else words.binarySearch(prefix).let { if (it < 0) it.inv() else it }
        val high = if (prefix.isEmpty()) words.size else words.binarySearch(prefix + '\uffff').inv()
        if (low >= high) return emptyList()
        val found = ArrayList<Next>(6)
        var key = 1469598103934665603L
        for (n in 0..history.depth) {
            if (n > 0) {
                val id = history.ids[n - 1]
                if (id < 1) break
                key = (key xor id.toLong()) * 1099511628211L
            } else if (prefix.length < 2) continue
            val at = row(key)
            if (at < 0) break
            val stop = map.getInt(at + 8)
            val first = stop + map.getInt(arcs + 8 * stop)
            val start = if (prefix.isEmpty()) first else lower(arcs, first, stop, low)
            val end = if (prefix.isEmpty()) stop else lower(arcs, start, stop, high)
            if (end == start) break
            var total = 0
            var hits = 0
            var rival = 0
            var winner = 0
            if (prefix.isEmpty() && end - start > 100) {
                val best = arcs + 8 * map.getInt(arcs + 8 * stop + 4)
                winner = map.getInt(best)
                hits = map.getInt(best + 4)
            } else {
                if (end - start > 384) continue
                for (j in start until end) {
                    val count = map.getInt(arcs + 8 * j + 4)
                    total += count
                    if (count > hits) {
                        rival = hits
                        hits = count
                        winner = map.getInt(arcs + j * 8)
                    } else if (count > rival) rival = count
                }
            }
            if (prefix.isEmpty()) total = map.getInt(at + 12)
            if (hits * 6 >= total && words[winner].length > prefix.length)
                found.add(Next(winner, n, hits, total, rival))
        }
        return found
    }

class Candidate(val suffix: String, val features: FloatArray)

    fun forget() = network.forget()

    /** Produce alternatives and score them with the same evidence in training and on the phone.
     * Partial words condition the entire distribution, not just its most popular continuation. */
    @Synchronized
    fun options(gate: PhraseGate, context: String, typed: String, limit: Int, swears: Boolean,
                legacy: String?, alternatives: List<Conversation.Option> = emptyList(), current:()->Boolean={true}, probe:PhraseProbe?=null): List<Candidate> {
        val token = typed.lowercase().replace('’', '\'')
        fun obsolete():Boolean{if(current())return false;probe?.note(PhraseProbe.Step.Cancelled);return true}
        if(obsolete())return emptyList()
        if (token.length > 16 || token.any { !it.isLetter() && it != '\'' }) {probe?.note(PhraseProbe.Step.ContextUnsupportedToken);return emptyList()}
        if (token.isNotEmpty() && (model.index(token) >= 0 || model.known(token))) {probe?.note(PhraseProbe.Step.ContextKnownToken);return emptyList()}
        val history = history(context)
        val rows = lookup(history, token)
        probe?.note(PhraseProbe.Step.ContextRows,rows.size)
        if(obsolete())return emptyList()
        val recalled = DraftRecall.find(context, token, limit)
        probe?.note(PhraseProbe.Step.ContextRecall,recalled.size)
        if(obsolete())return emptyList()
        val reading = network.read(context)
        if(obsolete())return emptyList()
        val neural = reading.choice(token)
        val candidates = ArrayList<Candidate>(6)
        val prior = legacy?.let { (token + it).lowercase().replace('’', '\'') }
        val deepest = rows.lastOrNull()?.depth ?: 0
        val seen = HashSet<String>()
        val previous = history.ids.firstOrNull()?.takeIf { it > 0 }?.let { model.index(words[it]) } ?: -1
        val beginnings = LinkedHashSet<String>()
        fun add(parts: List<String>, tail: Float) {
            if (parts.isEmpty() || parts.size > limit || parts.first().length <= token.length) return
            val remaining = parts.sumOf { it.length + 1 } - 1 - token.length
            if (remaining < 3 || remaining > 72) return
            val key = parts.joinToString(" ")
            if (!key.startsWith(token) || !seen.add(key)) return
            val safe = gate.validate(context, parts, swears, allowSingle = true) ?: run{probe?.note(PhraseProbe.Step.ContextGateRejected);return}
            if (safe.length != key.length || !safe.startsWith(token, true)) return
            val first = words.binarySearch(parts.first())
            val agree = rows.filter { it.id == first }
            val best = agree.maxByOrNull { it.strength }
            val far = agree.lastOrNull()
            val nearest = agree.firstOrNull()
            val suffix = safe.drop(token.length)
            var affinity = 0
            var mentions = 0
            var distance = 129
            val last = words.binarySearch(parts.last())
            for (i in history.ids.indices) {
                val id = history.ids[i]
                if (id > 0 && (first == id || last == id)) {
                    mentions++
                    if (i < distance) distance = i
                }
                if (i >= 2 && id > 0) affinity = maxOf(affinity, topic(id, first), if (last == first) 0 else topic(id, last))
            }
            val vocabulary = model.index(parts.first())
            val cost = model.unigramCost(vocabulary).toFloat()
            val pair = if (previous < 0) -1f else model.pairCost(previous, vocabulary).toFloat()
            val p = reading.probability(parts.first())
            val conditioned = if (neural.mass > 0f) p / neural.mass else 0f
            var joint = 1f
            var weakest = 1f
            var current = reading
            for (i in 1 until parts.size) {
                current = current.after(parts[i - 1])
                val q = current.probability(parts[i])
                joint *= q
                weakest = minOf(weakest, q)
            }
            val matches = recalled.filter { it.words.take(parts.size) == parts }
            // Keep the evidence for the entire phrase. A popular first word is
            // poor evidence that the next two words belong in this sentence.
            val jointRow = alternatives.firstOrNull { it.words == parts }?.features
            val f = floatArrayOf(
                token.length.toFloat(), history.depth.toFloat(), deepest.toFloat(), parts.size.toFloat(),
                remaining.toFloat(), (parts.first().length - token.length).toFloat(), parts.last().length.toFloat(),
                if (key == prior) 1f else 0f, if (prior?.startsWith(parts.first() + " ") == true) 1f else 0f,
                agree.size.toFloat(), rows.size.toFloat(), best?.strength ?: 0f, best?.share ?: 0f, best?.hits?.toFloat() ?: 0f,
                best?.depth?.toFloat() ?: 0f, far?.depth?.toFloat() ?: 0f, far?.share ?: 0f, far?.hits?.toFloat() ?: 0f,
                far?.rival?.toFloat() ?: 0f, nearest?.share ?: 0f, nearest?.hits?.toFloat() ?: 0f,
                affinity.toFloat(), mentions.toFloat(), distance.toFloat(), cost, tail,
                if (history.depth == history.ids.size) 1f else 0f,
                p, conditioned, neural.best, neural.second, neural.mass, reading.unknown, reading.ending, joint,
                conditioned * joint, weakest, if (neural.word == parts.first()) 1f else 0f, pair,
                matches.sumOf { it.uses }.toFloat(), matches.maxOfOrNull { it.lead }?.toFloat() ?: 0f,
                matches.minOfOrNull { it.distance }?.toFloat() ?: 129f, recalled.size.toFloat(),
                history.ids.size.toFloat(), if (history.depth == 0) 1f else 0f,
                jointRow?.get(1) ?: -1f, jointRow?.get(7) ?: 0f, jointRow?.get(8) ?: 0f,
                jointRow?.get(9) ?: 0f, jointRow?.get(10) ?: 0f, jointRow?.get(11) ?: 0f,
                jointRow?.get(12) ?: 0f, jointRow?.get(13) ?: 0f, jointRow?.get(14) ?: 0f,
                jointRow?.get(15) ?: 0f, jointRow?.get(16) ?: 0f, jointRow?.get(17) ?: 0f,
                jointRow?.get(18) ?: 0f, jointRow?.get(19) ?: 0f, jointRow?.get(20) ?: 0f,
                model.unigramCost(model.index(parts.last())).toFloat(),
                if (parts.size == 1) -1f else model.pairCost(vocabulary, model.index(parts[1])).toFloat(),
            )
            candidates.add(Candidate(suffix, f))
        }
        if (prior != null) {
            add(prior.split(' '), 0f)
            beginnings.add(prior.substringBefore(' '))
        }
        for (first in rows.asReversed().distinctBy { it.id }.take(3)) {
            if(obsolete())return emptyList()
            val parts = mutableListOf(words[first.id])
            beginnings.add(parts.first())
            add(parts, 1f)
            if (first.strength < .08f && rows.none { it.id == first.id && it.strength >= .08f }) continue
            var prefix = history
            var next = first
            var joint = 1f
            while (parts.size < limit) {
                if(obsolete())return emptyList()
                prefix = History(intArrayOf(next.id) + prefix.ids, minOf(prefix.depth + 1, 24))
                next = lookup(prefix, "").maxByOrNull { it.strength * (1f + it.depth * .15f) } ?: break
                joint *= next.share
                if (joint < .15 || words[next.id] in parts) break
                parts.add(words[next.id])
                add(parts, joint)
            }
        }
        for (alternate in alternatives) {if(obsolete())return emptyList();add(alternate.words,0f)}
        if (neural.word.length > token.length && neural.share > .085f) beginnings.add(neural.word)
        for (match in recalled) {
            if(obsolete())return emptyList()
            for (n in 1..match.words.size) add(match.words.take(n), 0f)
        }
        for (word in beginnings) {
            if(obsolete())return emptyList()
            if (word.length <= token.length) continue
            val parts = mutableListOf(word)
            add(parts, 0f)
            var state = reading
            var joint = 1f
            while (parts.size < limit) {
                if(obsolete())return emptyList()
                state = state.after(parts.last())
                val next = state.choice("")
                joint *= next.best
                if (joint < .14f || next.word in parts || next.best < state.ending) break
                parts.add(next.word)
                add(parts, 0f)
            }
        }
        probe?.note(PhraseProbe.Step.ContextCandidates,candidates.size)
        return candidates
    }

    fun suggest(gate: PhraseGate, context: String, typed: String, limit: Int, threshold: Int,
                swears: Boolean, legacy: String?, alternatives: List<Conversation.Option> = emptyList(), current:()->Boolean={true}, probe:PhraseProbe?=null): String? {
        if(!current()){probe?.note(PhraseProbe.Step.Cancelled);return null}
        if (forest == null){probe?.note(PhraseProbe.Step.ContextRankerUnavailable);return legacy}
        return choose(options(gate, context, typed, limit, swears, legacy, alternatives,current,probe), threshold,current,probe).also{if(it!=null)probe?.note(PhraseProbe.Step.ContextModelAccepted)}
    }

    /** The offline replay also inspects unchosen alternatives to bound the possible savings. */
    fun choose(candidates: List<Candidate>, threshold: Int,current:()->Boolean={true},probe:PhraseProbe?=null): String? {
        val ranker = forest ?: return null
        var best = 0.0
        var result: String? = null
        for (candidate in candidates) {
            if(!current()){probe?.note(PhraseProbe.Step.Cancelled);return null}
            val f = candidate.features
            val phrase = f[3] > 1f
            val draft = f[26] == 0f
            val floor = when {
                f[44] != 0f -> if (phrase) 590 else 790
                phrase -> if (draft) draftFloor else ranker.normal
                else -> if (draft) draftWordFloor else wordFloor
            }
            val minimum = when (threshold) {
                0 -> floor * .82
                1 -> floor.toDouble()
                else -> minOf(965.0, floor + 150.0)
            }
            val probability = ranker.probability(f)
            val n = candidate.suffix.length
            if (probability * minOf(1000, 720 + 40 * n) < minimum) {probe?.note(PhraseProbe.Step.ContextBelowFloor);continue}
            val saving = probability * (n - 1) * if (phrase) 1.16 else 1.0
            if (saving > best) { result = candidate.suffix; best = saving }
        }
        return result
    }
}
