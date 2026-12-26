package ly.anoma.hex.own

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A net's numbers as scripts/own/nets.py wrote them: half floats in the order they are used, matrices by input first. */
internal class Weights(bytes: ByteArray) {
    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun take(count: Int) = FloatArray(count) { half(data.short.toInt()) }
    fun done() = check(!data.hasRemaining()) { "The net has more numbers than its layers" }

    private fun half(bits: Int): Float {
        val sign = bits and 0x8000 shl 16; val exponent = bits shr 10 and 31; val fraction = bits and 1023
        return when (exponent) {
            0 -> (if (sign != 0) -1f else 1f) * fraction / 16_777_216f
            31 -> error("A number of the net is infinite")
            else -> Float.fromBits(sign or (exponent + 112 shl 23) or (fraction shl 13))
        }
    }
}

/** A dense layer from [from] numbers to [to]. */
internal class Dense(weights: Weights, private val from: Int, private val to: Int) {
    private val matrix = weights.take(from * to)
    private val bias = weights.take(to)

    fun run(input: FloatArray, at: Int, output: FloatArray, into: Int) {
        System.arraycopy(bias, 0, output, into, to)
        add(matrix, 0, input, at, from, output, into, to)
    }

    companion object {
        /** Adds [input] times [matrix] to [output]. Four inputs a round, in loops the phone runs several numbers at a time. */
        fun add(matrix: FloatArray, offset: Int, input: FloatArray, at: Int, from: Int, output: FloatArray, into: Int, to: Int) {
            var i = 0
            while (i + 4 <= from) {
                val a = input[at + i]; val b = input[at + i + 1]; val c = input[at + i + 2]; val d = input[at + i + 3]
                val ra = offset + i * to; val rb = ra + to; val rc = rb + to; val rd = rc + to
                for (o in 0 until to) output[into + o] += a * matrix[ra + o] + b * matrix[rb + o] + c * matrix[rc + o] + d * matrix[rd + o]
                i += 4
            }
            while (i < from) {
                val a = input[at + i]; val ra = offset + i * to
                for (o in 0 until to) output[into + o] += a * matrix[ra + o]
                i++
            }
        }
    }
}

private fun sigmoid(x: Float) = 1f / (1f + exp(-x))
private fun hardSwish(x: Float) = if (x <= -3f) 0f else if (x >= 3f) x else x * (x + 3f) / 6f

/** FUTO Swipe's encoder (assets/licenses/futo-swipe.txt): from a finger's path and where the keys are, how likely each key
 * is meant at each of [STEPS] moments along the path. It knows no language and works for any layout. */
internal class SwipeNet(bytes: ByteArray) {
    private class Block(w: Weights, val spread: Int) {
        val near = w.take(7 * WIDE); val nearBias = w.take(WIDE)
        val open = Dense(w, WIDE, 4 * WIDE)
        val gain = w.take(2 * WIDE); val shift = w.take(2 * WIDE)
        val close = Dense(w, 2 * WIDE, WIDE)
        val squeeze = Dense(w, WIDE, WIDE / 4); val excite = Dense(w, WIDE / 4, WIDE)
    }
    private val slope: FloatArray; private val bend: FloatArray
    private val first: FloatArray; private val firstBias: FloatArray
    private val blocks: List<Block>
    private val pairs: FloatArray; private val pairsBias: FloatArray
    private val meant: Dense; private val waves: Dense
    init {
        val w = Weights(bytes)
        slope = w.take(7); bend = w.take(7)
        first = w.take(7 * 8 * WIDE); firstBias = w.take(WIDE)
        blocks = listOf(1, 2, 3, 5, 8).map { Block(w, it) }
        pairs = w.take(2 * WIDE * 2 * WIDE); pairsBias = w.take(2 * WIDE)
        meant = Dense(w, 2 * WIDE, 1); waves = Dense(w, 2 * WIDE, 64)
        w.done()
    }

    /** What was heard of a path: for each moment the chance of each key and, last, of none, and what [LetterNet] needs besides. */
    class Heard(val chances: Array<DoubleArray>, val waves: Array<FloatArray>, val meant: FloatArray)

    /** The path [xs], [ys] at [times] (seconds; null for even steps), and the keys' centres, all with the keyboard's letters
     * filling 0 to 1 both ways. */
    fun read(xs: DoubleArray, ys: DoubleArray, times: DoubleArray?, count: Int, keysX: DoubleArray, keysY: DoubleArray): Heard {
        val x = FloatArray(POINTS); val y = FloatArray(POINTS)
        even(xs, ys, times, count, x, y)
        var now = features(x, y)
        for (block in blocks) now = run(block, now)
        val keys = keysX.size
        val waveX = Array(keys) { k -> FloatArray(8) { cos(PI * keysX[k] * it).toFloat() } }
        val waveY = Array(keys) { k -> FloatArray(8) { cos(PI * keysY[k] * it).toFloat() } }
        val state = FloatArray(2 * WIDE); val gate = FloatArray(1)
        val all = Array(STEPS) { FloatArray(64) }; val anything = FloatArray(STEPS)
        val each = Array(STEPS) { t ->
            val coefficients = all[t]
            System.arraycopy(pairsBias, 0, state, 0, state.size)
            Dense.add(pairs, 0, now, 2 * t * WIDE, 2 * WIDE, state, 0, 2 * WIDE)
            meant.run(state, 0, gate, 0); waves.run(state, 0, coefficients, 0)
            anything[t] = sigmoid(gate[0])
            val any = anything[t].toDouble()
            val chances = DoubleArray(keys + 1)
            var top = Double.NEGATIVE_INFINITY
            for (k in 0 until keys) {
                var sum = 0f
                for (i in 0 until 8) { var row = 0f; for (j in 0 until 8) row += coefficients[8 * i + j] * waveY[k][j]; sum += row * waveX[k][i] }
                chances[k] = sum.toDouble(); top = max(top, chances[k])
            }
            var total = 0.0
            for (k in 0 until keys) { chances[k] = exp(chances[k] - top); total += chances[k] }
            for (k in 0 until keys) chances[k] = chances[k] / total * any
            chances[keys] = 1 - any
            chances
        }
        return Heard(each, all, anything)
    }

    /** The path as it was at 60 moments a second, then at [POINTS] of those. */
    private fun even(xs: DoubleArray, ys: DoubleArray, times: DoubleArray?, count: Int, x: FloatArray, y: FloatArray) {
        var px = xs; var py = ys; var n = count
        val lasted = if (times != null && times.size >= count) times[count - 1] - times[0] else 0.0
        if (times != null && lasted > 1e-6) {
            n = max(2, (lasted * 60).roundToInt() + 1)
            px = DoubleArray(n); py = DoubleArray(n)
            var i = 0
            for (k in 0 until n) {
                val at = times[0] + lasted * k / (n - 1)
                while (i < count - 2 && times[i + 1] < at) i++
                val step = times[i + 1] - times[i]
                val share = if (step > 0) ((at - times[i]) / step).coerceIn(0.0, 1.0) else 1.0
                px[k] = xs[i] + share * (xs[i + 1] - xs[i]); py[k] = ys[i] + share * (ys[i + 1] - ys[i])
            }
        }
        for (k in 0 until POINTS) {
            val at = (n - 1).toDouble() * k / (POINTS - 1); val i = at.toInt().coerceAtMost(max(0, n - 2)); val share = at - i
            val j = (i + 1).coerceAtMost(n - 1)
            x[k] = (px[i] + share * (px[j] - px[i])).toFloat(); y[k] = (py[i] + share * (py[j] - py[i])).toFloat()
        }
    }

    private fun filter(line: FloatArray, by: FloatArray) = FloatArray(POINTS) { t ->
        var sum = 0f
        for (k in 0 until 7) sum += by[k] * line[(t + k - 3).coerceIn(0, POINTS - 1)]
        sum
    }

    private fun features(x: FloatArray, y: FloatArray): FloatArray {
        val dx = filter(x, slope); val dy = filter(y, slope)
        val heading = FloatArray(POINTS) { atan2(dy[it], dx[it]) }
        val whole = heading.copyOf()
        var turns = 0f
        for (t in 1 until POINTS) {
            val step = heading[t] - heading[t - 1]
            if (step > PI) turns -= (2 * PI).toFloat() else if (step < -PI) turns += (2 * PI).toFloat()
            whole[t] = heading[t] + turns
        }
        val curve = filter(whole, slope)
        val lines = arrayOf(x, y, dx, dy, filter(x, bend), filter(y, bend),
            FloatArray(POINTS) { sqrt(dx[it] * dx[it] + dy[it] * dy[it] + 1e-8f) }, FloatArray(POINTS) { curve[it].coerceIn(-2f, 2f) })
        val out = FloatArray(POINTS * WIDE); val row = FloatArray(8)
        for (t in 0 until POINTS) {
            System.arraycopy(firstBias, 0, out, t * WIDE, WIDE)
            for (k in 0 until 7) {
                val from = t + k - 3
                if (from !in 0 until POINTS) continue
                for (c in 0 until 8) row[c] = lines[c][from]
                Dense.add(first, k * 8 * WIDE, row, 0, 8, out, t * WIDE, WIDE)
            }
        }
        for (i in out.indices) out[i] = hardSwish(out[i])
        return out
    }

    private fun run(block: Block, input: FloatArray): FloatArray {
        val near = FloatArray(WIDE); val open = FloatArray(4 * WIDE); val half = 2 * WIDE
        val gated = FloatArray(POINTS * half); val power = FloatArray(half)
        for (t in 0 until POINTS) {
            System.arraycopy(block.nearBias, 0, near, 0, WIDE)
            for (k in 0 until 7) {
                val from = t + (k - 3) * block.spread
                if (from !in 0 until POINTS) continue
                val a = from * WIDE; val b = k * WIDE
                for (c in 0 until WIDE) near[c] += input[a + c] * block.near[b + c]
            }
            block.open.run(near, 0, open, 0)
            for (c in 0 until half) { val v = sigmoid(open[c]) * open[half + c]; gated[t * half + c] = v; power[c] += v * v }
        }
        var mean = 0f
        for (c in 0 until half) { power[c] = sqrt(power[c] / POINTS + 1e-6f); mean += power[c] }
        mean = mean / half + 1e-6f
        for (c in 0 until half) power[c] = 1 + block.gain[c] * power[c] / mean
        val out = FloatArray(POINTS * WIDE); val average = FloatArray(WIDE)
        for (t in 0 until POINTS) {
            for (c in 0 until half) gated[t * half + c] = gated[t * half + c] * power[c] + block.shift[c]
            block.close.run(gated, t * half, out, t * WIDE)
            for (c in 0 until WIDE) average[c] += out[t * WIDE + c]
        }
        for (c in 0 until WIDE) average[c] /= POINTS.toFloat()
        val few = FloatArray(WIDE / 4); val share = FloatArray(WIDE)
        block.squeeze.run(average, 0, few, 0)
        for (c in few.indices) few[c] = max(0f, few[c])
        block.excite.run(few, 0, share, 0)
        for (c in 0 until WIDE) share[c] = sigmoid(share[c])
        for (t in 0 until POINTS) for (c in 0 until WIDE) { val i = t * WIDE + c; out[i] = out[i] * share[c] + input[i] }
        return out
    }

    companion object {
        const val STEPS = 32
        private const val POINTS = 64
        private const val WIDE = 128

        /** -ln of the chance that the path of [chances] spells the first [n] of [keys], however long the finger is on each: all
         * the ways to spread them over the moments, with nothing meant in between, and between the two of a double letter. */
        fun cost(chances: Array<DoubleArray>, keys: IntArray, n: Int, room: DoubleArray): Double {
            if (n == 0 || n > STEPS) return Double.POSITIVE_INFINITY
            val none = chances[0].size - 1
            // room[2i]: before key i, nothing meant; room[2i + 1]: on key i.
            java.util.Arrays.fill(room, 0, 2 * n + 1, 0.0)
            room[0] = 1.0
            for (t in chances.indices) {
                val now = chances[t]
                for (s in 2 * n downTo 0) {
                    var ways = room[s]
                    if (s > 0) ways += room[s - 1]
                    if (s and 1 == 1) {
                        val i = s shr 1
                        if (i > 0 && keys[i] != keys[i - 1]) ways += room[s - 2]
                        room[s] = ways * now[keys[i]]
                    } else room[s] = ways * now[none]
                }
            }
            return -ln(max(room[2 * n] + room[2 * n - 1], 1e-300))
        }
    }
}

/** FUTO Swipe's English decoder (assets/licenses/futo-swipe.txt): hears the letters again in what [SwipeNet] heard, as someone
 * who has seen many English words swiped on a QWERTY keyboard. For the letters a to z on such a keyboard only. */
internal class LetterNet(bytes: ByteArray) {
    private class Block(w: Weights) { val down = Dense(w, WIDE, MEMORY); val memory = w.take(REACH * MEMORY); val up = Dense(w, MEMORY, WIDE) }
    private val open: Dense
    private val before: Pair<FloatArray, FloatArray>; private val after: Pair<FloatArray, FloatArray>
    private val blocks: List<Block>; private val close: Dense
    init {
        val w = Weights(bytes)
        open = Dense(w, HEARD, WIDE)
        before = w.take(WIDE) to w.take(WIDE)
        blocks = List(8) { Block(w) }
        after = w.take(WIDE) to w.take(WIDE); close = Dense(w, WIDE, LETTERS + 1)
        w.done()
    }

    /** For each moment the chance of each letter, a to z, and, last, of none. */
    fun read(heard: SwipeNet.Heard): Array<DoubleArray> {
        val n = heard.chances.size
        val x = FloatArray(n * WIDE); val memory = FloatArray(n * MEMORY); val now = FloatArray(n * MEMORY); val up = FloatArray(WIDE)
        val first = Array(n) { t -> FloatArray(HEARD).also { row ->
            for (c in 0..LETTERS) row[c] = ln(max(heard.chances[t][c], 1e-30)).toFloat()
            heard.waves[t].copyInto(row, LETTERS + 1)
            row[HEARD - 1] = heard.meant[t]
        } }
        for (t in 0 until n) { open.run(first[t], 0, x, t * WIDE); level(x, t * WIDE, before) }
        for (block in blocks) {
            for (t in 0 until n) block.down.run(x, t * WIDE, now, t * MEMORY)
            for (t in 0 until n) {
                val at = t * MEMORY
                for (c in 0 until MEMORY) memory[at + c] += now[at + c]
                for (k in 0 until REACH) {
                    val from = t + k - REACH / 2
                    if (from !in 0 until n) continue
                    val a = from * MEMORY; val b = k * MEMORY
                    for (c in 0 until MEMORY) memory[at + c] += now[a + c] * block.memory[b + c]
                }
                block.up.run(memory, at, up, 0)
                for (c in 0 until WIDE) x[t * WIDE + c] += hardSwish(up[c])
            }
        }
        val out = FloatArray(LETTERS + 1)
        return Array(n) { t ->
            level(x, t * WIDE, after)
            close.run(x, t * WIDE, out, 0)
            var top = Float.NEGATIVE_INFINITY
            for (c in 0..LETTERS) { out[c] += first[t][c]; top = max(top, out[c]) }
            val chances = DoubleArray(LETTERS + 1) { exp((out[it] - top).toDouble()) }
            val total = chances.sum()
            for (c in 0..LETTERS) chances[c] /= total
            chances
        }
    }

    companion object {
        const val LETTERS = 26
        private const val HEARD = LETTERS + 1 + 64 + 1
        private const val WIDE = 256
        private const val MEMORY = 64
        private const val REACH = 15
    }
}

/** Evens out one row of numbers and scales it as the net learned. */
private fun level(x: FloatArray, at: Int, by: Pair<FloatArray, FloatArray>) {
    val wide = by.first.size
    var mean = 0f; for (c in 0 until wide) mean += x[at + c]
    mean /= wide
    var spread = 0f; for (c in 0 until wide) { val d = x[at + c] - mean; spread += d * d }
    val scale = 1 / sqrt(spread / wide + 1e-5f)
    for (c in 0 until wide) x[at + c] = (x[at + c] - mean) * scale * by.first[c] + by.second[c]
}

/** FUTO Swipe's English sentence model (assets/licenses/futo-swipe.txt): from the words so far, how likely each of its
 * [WORDS] words comes next. */
internal class SentenceNet(bytes: ByteArray) {
    private class Block(w: Weights) { val down = Dense(w, WIDE, MEMORY); val memory = w.take(REACH * MEMORY); val up = Dense(w, MEMORY, WIDE) }
    private val open: Dense; private val places: FloatArray
    private val before: Pair<FloatArray, FloatArray>; private val after: Pair<FloatArray, FloatArray>
    private val blocks: List<Block>; private val close: Dense
    private val stranger: FloatArray; private val meaning: FloatArray; private val common: FloatArray
    init {
        val w = Weights(bytes)
        open = Dense(w, SMALL, WIDE); places = w.take(REACH * WIDE)
        before = w.take(WIDE) to w.take(WIDE)
        blocks = List(12) { Block(w) }
        after = w.take(WIDE) to w.take(WIDE); close = Dense(w, WIDE, SMALL)
        stranger = w.take(SMALL); meaning = w.take(WORDS * SMALL); common = w.take(WORDS)
        w.done()
    }

    /** The chance of each word after [said], the last [REACH] words' numbers, -1 for one it doesn't know. */
    fun next(said: IntArray): FloatArray {
        val n = said.size
        require(n in 1..REACH)
        val x = FloatArray(n * WIDE); val memory = FloatArray(n * MEMORY); val now = FloatArray(n * MEMORY); val up = FloatArray(WIDE)
        for (t in 0 until n) {
            if (said[t] >= 0) open.run(meaning, said[t] * SMALL, x, t * WIDE) else open.run(stranger, 0, x, t * WIDE)
            for (c in 0 until WIDE) x[t * WIDE + c] += places[t * WIDE + c]
            level(x, t * WIDE, before)
        }
        for (block in blocks) {
            for (t in 0 until n) block.down.run(x, t * WIDE, now, t * MEMORY)
            for (t in 0 until n) {
                val at = t * MEMORY
                for (c in 0 until MEMORY) memory[at + c] += now[at + c]
                for (back in 0..t) {
                    val from = (t - back) * MEMORY; val by = (REACH - 1 - back) * MEMORY
                    for (c in 0 until MEMORY) memory[at + c] += now[from + c] * block.memory[by + c]
                }
                block.up.run(memory, at, up, 0)
                for (c in 0 until WIDE) x[t * WIDE + c] += hardSwish(up[c])
            }
        }
        level(x, (n - 1) * WIDE, after)
        val thought = FloatArray(SMALL)
        close.run(x, (n - 1) * WIDE, thought, 0)
        val out = common.copyOf()
        var top = Float.NEGATIVE_INFINITY
        for (word in 0 until WORDS) {
            var sum = out[word]; val at = word * SMALL
            for (c in 0 until SMALL) sum += thought[c] * meaning[at + c]
            out[word] = sum; if (sum > top) top = sum
        }
        var total = 0.0
        for (word in 0 until WORDS) { out[word] = exp(out[word] - top); total += out[word] }
        val share = (1 / total).toFloat()
        for (word in 0 until WORDS) out[word] *= share
        return out
    }

    companion object {
        const val WORDS = 32_768
        const val REACH = 16
        private const val SMALL = 16
        private const val WIDE = 256
        private const val MEMORY = 64
    }
}
