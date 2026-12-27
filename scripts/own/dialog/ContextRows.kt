package ly.anoma.hex.own

import ly.anoma.hex.typing.TypingModel
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer

/** Emit candidate features only on the development split. Group by clause to separate calibration. */
fun main(args: Array<String>) {
    val (lang, corpus, dir, out) = args
    val assets = File(dir)
    val model = TypingModel.file(assets.resolve("typing/$lang.hextm"), lang)
    val gate = PhraseGate(model)
    fun read(name: String) = ByteBuffer.wrap(assets.resolve("nets/$name-$lang.bin").readBytes())
    val base = ConversationRank(read("dialog"), read("rank"), model)
    val net = ContextModel(read("context"), model, DraftNetwork(read("memory")))
    val openers = FirstWords(assets.resolve("nets/start-$lang.tsv").inputStream())
    val drafts = File(out).resolveSibling("$lang.dev.drafts").useLines { lines ->
        lines.associate { line -> line.substringAfter('\t') to line.substringBefore('\t') }
    }
    var offset = 0
    var line = 0
    var count = 0L
    val took = System.nanoTime()
    DataOutputStream(File(out).outputStream().buffered(131072)).use { log ->
        File(corpus).forEachLine { row ->
            val past = drafts[row].orEmpty()
            val w = row.split(' ')
            var start = 0
            net.forget()
            for (i in w.indices) {
                val before = (past + row.take(start)).takeLast(2048)
                val word = w[i]
                val truth = row.substring(start)
                for (n in 0..minOf(word.length, 16)) {
                    val typed = word.take(n)
                    if (n != 0 && (model.index(typed) >= 0 || model.known(typed))) continue
                    val choices = if (i == 0) emptyList() else base.alternatives(before, typed, 3)
                    val old = if (i == 0) openers.complete(gate, before, typed, 1, false)
                        else base.suggest(gate, before.takeLast(280), typed, 3, 1, false, choices)
                    for (c in net.options(gate, before, typed, 3, false, old, choices)) {
                        val s = (typed + c.suffix).lowercase()
                        log.writeInt(line)
                        log.writeInt(offset + start)
                        log.writeInt(s.hashCode())
                        log.writeInt(if (truth == s || truth.startsWith("$s ")) 1 else 0)
                        check(c.features.size == 62)
                        c.features.forEach(log::writeFloat)
                        count++
                    }
                }
                start += word.length + 1
            }
            offset += row.length + 1
            line++
            if (line % 10000 == 0) println("$lang $line rows=$count elapsedMs=${(System.nanoTime() - took) / 1000000}")
        }
    }
    println("$lang clauses=$line rows=$count elapsedMs=${(System.nanoTime() - took) / 1000000}")
}
