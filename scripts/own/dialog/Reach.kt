package ly.anoma.hex.own

import ly.anoma.hex.typing.TypingModel
import java.io.File

/**
 * Generous replay upper bound. Even a predictor that knows the future must use
 * pass the same dictionary, grammar and repetition gates as the context model.
 * Ignore all uncertainty, timing and competition between alternatives. Optimize
 * completed characters and saved taps independently for a generous bound.
 */
fun main(args: Array<String>) {
    val (lang, path, dir) = args
    val model = TypingModel.file(File(dir, "typing/$lang.hextm"), lang)
    val gate = PhraseGate(model)
    var total = 0L
    var eligible = 0L
    val chars = LongArray(6)
    val net = LongArray(6)
    File(path).forEachLine { row ->
        val words = row.split(' ')
        total += row.length
        eligible += row.length - words.first().length - 1
        var start = words.first().length + 1
        val allowed = Array(words.size) { BooleanArray(6) }
        for (i in 1 until words.size) {
            val prefix = row.take(start)
            for (end in i+1..minOf(i+5, words.size)) {
                val parts = words.subList(i, end)
                val safe = gate.validate(prefix, parts, false, allowSingle = true) ?: continue
                allowed[i][end - i] = safe.lowercase() == parts.joinToString(" ")
            }
            start += words[i].length + 1
        }
        for (limit in 2..5) {
            val text = IntArray(words.size + 1)
            val keys = IntArray(words.size + 1)
            for (i in words.lastIndex downTo 1) {
                text[i] = text[i+1]
                keys[i] = keys[i+1]
                var n = -1
                for (j in i until minOf(i + limit, words.size)) {
                    n += 1 + words[j].length
                    if (n < 3 || !allowed[i][j-i+1]) continue
                    text[i] = maxOf(text[i], n + text[j+1])
                    keys[i] = maxOf(keys[i], n - 1 + keys[j+1])
                }
            }
            chars[limit] += text[1].toLong()
            net[limit] += keys[1].toLong()
        }
    }
    for (limit in 2..5) println(listOf(lang, limit, total, eligible, chars[limit], net[limit]).joinToString("\t"))
}
