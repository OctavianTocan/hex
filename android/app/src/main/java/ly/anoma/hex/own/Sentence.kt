package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.typing.TypingModel
import java.util.concurrent.Executors
import kotlin.math.exp
import kotlin.math.ln

/** What is likely next by the whole sentence so far, where the typing model knows only the word before. [SentenceNet] works
 * it out beside the typing once for each word that ends; until it has, the typing model speaks alone. English only. */
internal class Sentence(private val net: SentenceNet, vocabulary: List<String>, private val model: TypingModel) {
    private class Heard(val text: String, val previous: Int, val chances: FloatArray, val likeliest: List<Int>)
    private val numbers = HashMap<String, Int>(vocabulary.size * 2).apply { vocabulary.forEachIndexed { i, word -> put(word, i) } }
    /** The typing model's number of each of the net's words. */
    private val known = IntArray(vocabulary.size) { model.index(vocabulary[it].lowercase()) }
    @Volatile private var heard: Heard? = null
    @Volatile private var asked: String? = null

    /** What [word] costs after [previous] when the word pairs say [cost], in nats: both believed alike. */
    fun cost(previous: Int, word: Int, cost: Double): Double {
        val now = heard ?: return cost
        if (previous < 0 || previous != now.previous) return cost
        return -ln(0.5 * exp(-cost) + 0.5 * now.chances[word])
    }

    fun next(previous: Int): List<Int> = heard?.takeIf { it.previous == previous }?.likeliest.orEmpty()

    /** [text] now stands before the cursor and [previous] is its last word. [ready] is called, on another thread, once what
     * comes next is known, unless it already was or the text went on meanwhile. */
    fun follow(text: String, previous: Int, ready: () -> Unit) {
        val said = WORD.findAll(text.substring(text.trimEnd().indexOfLast { it in ".!?\n" } + 1)).map { it.value.replace('’', '\'') }
            .toList().takeLast(SentenceNet.REACH)
        if (previous < 0 || said.isEmpty()) { asked = null; heard = null; return }
        val key = said.joinToString(" ")
        if (key == asked) return
        asked = key
        worker.execute {
            if (asked != key) return@execute
            val chances = net.next(IntArray(said.size) { numbers[said[it]] ?: numbers[said[it].lowercase()] ?: -1 })
            val byWord = FloatArray(model.words)
            for (i in chances.indices) if (known[i] >= 0) byWord[known[i]] += chances[i]
            val best = ArrayList<Int>(LIKELIEST + 1)
            for (word in byWord.indices) {
                if (best.size == LIKELIEST && byWord[word] <= byWord[best.last()]) continue
                if (byWord[word] == 0f) continue
                val at = best.indexOfFirst { byWord[it] < byWord[word] }
                best.add(if (at < 0) best.size else at, word)
                if (best.size > LIKELIEST) best.removeAt(LIKELIEST)
            }
            if (asked != key) return@execute
            heard = Heard(key, previous, byWord, best)
            ready()
        }
    }

    companion object {
        private const val LIKELIEST = 8
        private val WORD = Regex("\\p{L}[\\p{L}'’]*")
        private val worker = Executors.newSingleThreadExecutor { Thread(it, "Hex sentence").apply { isDaemon = true } }

        /** [model] knows the sentence from soon on, if there is a net for its language. */
        fun join(context: Context, model: TypingModel): TypingModel {
            if (model.language != "en" || model.sentence != null) return model
            val assets = context.applicationContext.assets
            worker.execute {
                if (model.sentence == null) runCatching {
                    model.sentence = Sentence(SentenceNet(assets.open("nets/sentence.f16").use { it.readBytes() }),
                        assets.open("nets/sentence.txt").bufferedReader().readLines().filter { it.isNotEmpty() }, model)
                }
            }
            return model
        }

        @Volatile private var swipe: SwipeNet? = null
        /** The net that reads swipes, or null until it is loaded. */
        fun swipeNet() = swipe
        fun loadSwipeNet(context: Context) {
            if (swipe != null) return
            val assets = context.applicationContext.assets
            worker.execute { if (swipe == null) runCatching { swipe = SwipeNet(assets.open("nets/swipe.f16").use { it.readBytes() }) } }
        }
    }
}
