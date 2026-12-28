package ly.anoma.hex.own

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.tanh

/**
 * Word GRU trained on public messages. The head scores common words and ranges
 * of rarer words. Only expand ranges that match the letters being typed.
 * Keep just one verified prefix on the prediction worker. No editor text on disk.
 */
internal class DraftNetwork(data: ByteBuffer) {
    private val input = data.order(ByteOrder.LITTLE_ENDIAN).apply { require(int == 0x314D5848) }
    private val common = input.int
    private val groups = input.int
    private val width = input.int
    private val embedding = input.int
    private val hidden = input.int
    private val leaf = input.int
    private val words = Array(common + groups * width) {
        ByteArray(input.get().toInt() and 255).also(input::get).decodeToString()
    }
    private val index = HashMap<String, Int>(words.size * 2).apply {
        words.forEachIndexed { id, word -> put(word, id) }
    }

    private fun vector(size: Int) = FloatArray(size) { input.float }
    private fun matrix(rows: Int, cols: Int): FloatArray {
        val scales = vector(rows)
        val weights = FloatArray(rows * cols)
        for (i in 0 until rows) {
            val scale = scales[i]
            for (j in 0 until cols) weights[i * cols + j] = input.get() * scale
        }
        return weights
    }
    private val lookup = matrix(words.size, embedding)
    private val embed = matrix(3 * hidden, embedding)
    private val embedBias = vector(3 * hidden)
    private val recurrent = matrix(3 * hidden, hidden)
    private val recurrentBias = vector(3 * hidden)
    private val head = matrix(common + groups, hidden)
    private val bias = vector(common + groups)
    private val narrow = matrix(leaf, hidden)
    private val shift = vector(leaf)
    private val tails = matrix(groups * width, leaf)
    private val tailBias = vector(groups * width)

    init { require(!input.hasRemaining() && words[1] == ".") }

    private fun project(weights: FloatArray, offset: FloatArray, x: FloatArray, out: FloatArray,
                        row: Int = 0, start: Int = 0, n: Int = x.size) {
        var p = row * n
        for (i in out.indices) {
            var v = offset[row + i]
            for (j in start until start + n) v += weights[p++] * x[j]
            out[i] = v
        }
    }

    private fun sigmoid(x: Float) = (1.0 / (1.0 + exp(-x.toDouble()))).toFloat()

    // Same reset, update, and candidate ordering as torch.nn.GRU.
    private fun step(h: FloatArray, id: Int, x: FloatArray, y: FloatArray) {
        project(embed, embedBias, lookup, x, start = id * embedding, n = embedding)
        project(recurrent, recurrentBias, h, y)
        for (i in 0 until hidden) {
            val r = sigmoid(x[i] + y[i])
            val z = sigmoid(x[i + hidden] + y[i + hidden])
            val j = i + hidden * 2
            val v = tanh(x[j] + r * y[j])
            h[i] = v + z * (h[i] - v)
        }
    }

    private fun distribution(values: FloatArray, total: Float = 1f) {
        val peak = values.max()
        var sum = 0f
        for (i in values.indices) {
            val value = exp((values[i] - peak).toDouble()).toFloat()
            sum += value
            values[i] = value
        }
        val scale = total / sum
        for (i in values.indices) values[i] *= scale
    }

    private fun lower(prefix: String): Int {
        var lo = common
        var hi = words.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (words[mid] < prefix) lo = mid + 1 else hi = mid
        }
        return lo
    }

    class Choice(val word: String, val best: Float, val second: Float, val mass: Float) {
        val share get() = if (mass > 0) best / mass else 0f
    }

    inner class Reading internal constructor(internal val h: FloatArray) {
        private val top = FloatArray(bias.size).also {
            project(head, bias, h, it)
            distribution(it)
        }
        private val small = FloatArray(leaf).also { project(narrow, shift, h, it) }
        private val expanded = arrayOfNulls<FloatArray>(groups)
        private val next = HashMap<Int, Reading>()
        private var leading: Choice? = null
        val ending get() = top[1]
        val unknown get() = top[0]

        private fun group(i: Int) = expanded[i] ?: FloatArray(width).also {
            project(tails, tailBias, small, it, row = i * width)
            distribution(it, top[common + i])
            expanded[i] = it
        }

        fun probability(word: String): Float {
            val id = index[word] ?: return 0f
            if (id < common) return top[id]
            val n = id - common
            return group(n / width)[n % width]
        }

        fun after(word: String): Reading {
            val id = index[word] ?: 0
            return next.getOrPut(id) {
                val state = h.copyOf()
                step(state, id, FloatArray(3 * hidden), FloatArray(3 * hidden))
                Reading(state)
            }
        }

        fun choice(prefix: String): Choice {
            if (prefix.isEmpty()) leading?.let { return it }
            var winner = 0
            var best = 0f
            var rival = 0f
            var total = 0f
            fun offer(i: Int, score: Float) {
                total += score
                if (score > best) {
                    rival = best
                    best = score
                    winner = i
                } else if (score > rival) rival = score
            }
            for (i in 2 until common) {
                if (prefix.isEmpty() || words[i].startsWith(prefix)) offer(i, top[i])
            }
            val start = if (prefix.isEmpty()) 0 else lower(prefix) - common
            val end = if (prefix.isEmpty()) groups * width else lower(prefix + '\uffff') - common
            if (end > start) for (i in start / width..(end - 1) / width) {
                // A whole group's probability bounds each of its members.
                val base = i * width
                if (top[common + i] <= rival && start <= base && end >= base + width) {
                    total += top[common + i]
                    continue
                }
                val part = group(i)
                for (j in maxOf(start - base, 0) until minOf(end - base, width))
                    offer(common + base + j, part[j])
            }
            return Choice(if (winner == 0) "" else words[winner], best, rival, if (prefix.isEmpty()) 1f else total)
                .also { if (prefix.isEmpty()) leading = it }
        }
    }

    // Reading the original text again, including earlier sentences, catches a changed
    // word or a relocated cursor. A prediction never advances the actual prefix.
    private class Prefix(val tokens: IntArray, val scores: Reading)
    @Volatile private var previous: Prefix? = null
    fun forget() { previous = null }

    fun read(text: String): Reading {
        val reversed = IntArray(257)
        var used = 0
        var count = 0
        var i = text.length
        while (count < 128 && i > 0) {
            var sentenceEnd = false
            while (i > 0 && !text[i - 1].isLetter()) {
                if (text[--i] in ".!?\n") sentenceEnd = true
            }
            if (sentenceEnd) reversed[used++] = 1
            if (i <= 0) break
            val end = i
            while (i > 0 && (text[i - 1].isLetter() || text[i - 1] in "'’")) i--
            val word = text.substring(i, end).lowercase().replace('’', '\'')
            reversed[used++] = index[word] ?: 0
            count++
        }
        // Keep the left edge stable within a sentence as new words arrive.
        // On very long drafts start at a recent boundary, not mid-clause.
        if (count == 128) {
            var n = used - 1
            var wordsToDrop = 0
            while (n > 0 && reversed[n] != 1 && wordsToDrop < 32) { n--; wordsToDrop++ }
            if (n > 0 && reversed[n] == 1) used = n + 1
        }
        if (used == 0 || reversed[used - 1] != 1) reversed[used++] = 1
        val ids = IntArray(used) { reversed[used - it - 1] }
        val prior = previous?.takeIf { old ->
            ids.size >= old.tokens.size && old.tokens.indices.all { ids[it] == old.tokens[it] }
        }
        if (prior != null && prior.tokens.size == used) return prior.scores
        val h = prior?.scores?.h?.copyOf() ?: FloatArray(hidden)
        val x = FloatArray(3 * hidden)
        val y = FloatArray(3 * hidden)
        for (j in (prior?.tokens?.size ?: 0) until used) step(h, ids[j], x, y)
        val reading = Reading(h)
        previous = Prefix(ids, reading)
        return reading
    }
}
