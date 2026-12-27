package ly.anoma.hex.own

import ly.anoma.hex.typing.TypingModel
import java.io.File
import java.nio.ByteBuffer

/**
 * Replay a natural text one word and letter at a time against the Android classes.
 * Match the first offer at a word, charge one tap, never double-count overlaps.
 * The counterfactual ceiling can use only correct strings the same model generated.
 */
fun main(args: Array<String>) {
    val (lang, corpus, dir, mode) = args
    val assets = File(dir)
    val limit = args.getOrNull(4)?.toInt() ?: 3
    val level = args.getOrNull(5)?.toInt() ?: 1
    val model = TypingModel.file(assets.resolve("typing/$lang.hextm"), lang)
    val gate = PhraseGate(model)
    fun read(name: String) = ByteBuffer.wrap(assets.resolve("nets/$name-$lang.bin").readBytes())
    val base = ConversationRank(read("dialog"), read("rank"), model)
    val net = ContextModel(read("context"), model, DraftNetwork(read("memory")), read("wide"))
    val openers = FirstWords(assets.resolve("nets/start-$lang.tsv").inputStream())
    val times = LongArray(5_000_000)
    var calls = 0
    var chars = 0
    var netSaved = 0
    var hits = 0
    var wrong = 0
    var distinct = 0
    var lines = 0
    var many = 0
    var phrases = 0
    var misses = 0
    var phraseSaved = 0
    var possible = 0
    var earlier = 0
    var late = 0
    var longSaved = 0
    var beforeTyping = 0
    var beforeMiss = 0
    var typedWords = 0
    var opportunities = 0
    val opening = mode.startsWith("open")
    val reference = mode == "base" || mode == "openBase"
    val cap = if (mode == "extended") 16 else 9
    val results = args.getOrNull(6)?.let { File(it).bufferedWriter() }
    File(corpus).forEachLine { line ->
        val past = line.substringBefore('\t', "")
        val row = line.substringAfter('\t')
        val w = row.split(' ')
        var start = 0
        var stop = 0
        val oracle = IntArray(row.length + 1)
        lines++
        chars += row.length
        net.forget()
        for (i in w.indices) {
            if (i > 0) start += w[i - 1].length + 1
            if ((i == 0) != opening) continue
            if (!opening && i == 1) opportunities += row.length - start
            val before = (past + row.take(start)).takeLast(2048)
            val text = when (mode) {
                "short" -> before.trimEnd().split(' ').takeLast(3).joinToString(" ", postfix = " ")
                "clause" -> row.take(start)
                else -> before
            }
            val word = w[i]
            val truth = row.substring(start)
            val seen = hashSetOf<String>()
            var used = false
            typedWords++
            for (n in 0..minOf(word.length, cap)) {
                val typed = word.take(n)
                // The live editor yields to a known completed word. Do not
                // benchmark the table on prefixes that cannot reach it.
                if (opening && n > 0 && (model.index(typed) >= 0 || model.known(typed))) continue
                if (opening && n == 0 && text.isBlank()) continue
                val t = System.nanoTime()
                val alternatives = if (opening) emptyList() else base.alternatives(text, typed, limit)
                val old = if (opening) openers.complete(gate, text, typed, level, false)
                    else base.suggest(gate, text.takeLast(280), typed, minOf(limit, 3), level, false, alternatives)
                val cold = opening && text.isBlank() && old != null
                val choices = if (reference || cold) emptyList() else net.options(gate, text, typed, limit, false, old, alternatives)
                val offer = if (reference || cold) old else net.choose(choices, level)
                times[calls++] = System.nanoTime() - t
                fun correct(s: String) = truth == s || truth.startsWith("$s ")
                if (n == 0 && i > 0) for (a in start - w[i - 1].length..start) oracle[a] = maxOf(oracle[a], oracle[a - 1])
                if (cold && old != null && correct((typed + old).lowercase())) {
                    val end = start + n + old.length
                    oracle[end] = maxOf(oracle[end], oracle[start] + old.length - 1)
                }
                for (choice in choices) {
                    val key = (typed + choice.suffix).lowercase()
                    if (correct(key)) {
                        val end = start + key.length
                        oracle[end] = maxOf(oracle[end], oracle[start] + choice.suffix.length - 1)
                    }
                }
                if (offer == null) continue
                val key = (typed + offer).lowercase()
                val ok = correct(key)
                if (!ok && seen.add(key)) distinct++
                if (used) continue
                used = true
                if (start + n < stop) continue
                if (n == 0) { if (ok) beforeTyping++ else beforeMiss++ }
                if (' ' in key) {
                    if (ok) { phrases++; phraseSaved += offer.length - 1 } else misses++
                }
                results?.write("$lines\t$i\t$n\t$key\t$ok\n")
                if (!ok) { wrong++; continue }
                netSaved += offer.length - 1
                stop = start + key.length
                hits++
                if (i >= 4) earlier++
                if (n > 9) late++
                if (offer.length >= 10) longSaved += offer.length - 1
                if (key.count { it == ' ' } >= 2) many++
            }
        }
        possible += oracle.max()
    }
    results?.close()
    if (calls == 0) return
    java.util.Arrays.sort(times, 0, calls)
    val stats = listOf(lang, mode, lines, chars, netSaved, hits, wrong, distinct, calls, times[calls/2],
        times[calls*95/100], times[calls*99/100], phrases, misses, phraseSaved, many, possible,
        earlier, late, longSaved, beforeTyping, beforeMiss, typedWords, opportunities)
    println(stats.joinToString("\t"))
}
