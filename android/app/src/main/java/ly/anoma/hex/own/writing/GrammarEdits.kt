package ly.anoma.hex.own

import ly.anoma.hex.R
import ly.anoma.hex.own.Grammar.Issue

/** Align complete tokens. Anchor insertions and deletions to a real word for review and undo. */
internal object GrammarEdits {
    private val pieces = Regex("""[\p{L}\p{M}\d]+(?:[’'][\p{L}\p{M}]+)*|\s+|[^\s]""")
    private val protected = Regex("""\d+|(?<!\S)\S*[@:/#_\\]\S*|\x60[^\x60]*\x60|[\p{So}\p{Cs}]+""")
    private fun protectedParts(text: String) = protected.findAll(text).map { it.value }.toList()

    fun compare(before: String, answer: String): List<Issue>? {
        val after = before.takeWhile { it.isWhitespace() } + answer.trim() + before.takeLastWhile { it.isWhitespace() }
        if (before == after) return emptyList()
        if (answer.trim().startsWith("Here is", true) && !before.trim().startsWith("Here is", true)) return null
        if (answer.contains("<|") || answer.contains("<think>") || answer.contains(WritingPrompt.PROOFREAD) ||
            after.length * 2 < before.length) return null
        if (answer.isBlank() || after.length > minOf(4000, before.length * 2 + 12) ||
            protectedParts(before) != protectedParts(after) || after.count { it == '\n' } != before.count { it == '\n' }) return null
        val a = pieces.findAll(before).toList()
        val b = pieces.findAll(after).toList()
        if (a.size * b.size > 2_000_000) return null
        val scores = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            scores[i][j] = if (a[i].value == b[j].value) scores[i + 1][j + 1] + 1
                else maxOf(scores[i + 1][j], scores[i][j + 1])
        }
        if (maxOf(a.size, b.size) > 5 && scores[0][0] * 2 < maxOf(a.size, b.size)) return null
        /** Which pieces of [before] become which of [after]. */
        class Change(val left: Int, var end: Int, val right: Int, var to: Int)
        val changes = ArrayList<Change>()
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            if (i < a.size && j < b.size && a[i].value == b[j].value) { i++; j++; continue }
            var left = i
            var right = j
            while (i < a.size || j < b.size) {
                if (i < a.size && j < b.size && a[i].value == b[j].value) break
                if (j == b.size || i < a.size && scores[i + 1][j] >= scores[i][j + 1]) i++ else j++
            }
            if (left == i || right == j) {
                if (left > 0 && right > 0) {
                    do { left--; right-- } while (left > 0 && right > 0 && a[left].value.isBlank())
                } else if (i < a.size && j < b.size) { i++; j++ } else return null
            }
            // Two changes that hold on to the same word are one.
            val last = changes.lastOrNull()
            if (last != null && left < last.end) { last.end = i; last.to = j } else changes += Change(left, i, right, j)
        }
        val result = mutableListOf<Issue>()
        for (one in changes) {
            val from = a[one.left].range.first
            val old = before.substring(from, a[one.end - 1].range.last + 1)
            val fix = after.substring(b[one.right].range.first, b[one.to - 1].range.last + 1)
            // Each is offered by itself, so none of them alone may add, drop or change a number either.
            if (protectedParts(old) != protectedParts(fix)) return null
            if (old.length > 64 || fix.length > 64 || old.isBlank() || fix.isBlank() || '\n' in old || '\n' in fix) continue
            result += Issue(from, old, fix, R.string.grammar_model, R.string.grammar_model_why, Grammar.By.Model)
        }
        return result.takeIf { it.isNotEmpty() }
    }
}
