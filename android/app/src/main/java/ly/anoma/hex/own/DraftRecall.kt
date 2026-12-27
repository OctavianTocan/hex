package ly.anoma.hex.own

/**
 * Reuse a term only if the user has started it, or a lead-in they wrote
 * earlier repeats. Keep a phrase intact. Do not copy across punctuation,
 * identifiers, numbers or links. PhraseGate still checks every candidate.
 */
internal object DraftRecall {
    class Match(val words: List<String>, val lead: Int, val distance: Int, var uses: Int = 1)

    fun find(text: String, prefix: String, limit: Int): List<Match> {
        if (text.length < 24 || text.lastOrNull()?.isWhitespace() != true) return emptyList()
        val out = ArrayList<Match>(3)
        val lower = text.lowercase().replace('’', '\'')
        var i = lower.length
        var distance = 0
        val recent = ArrayList<String>(6)
        var contiguous = true
        while (i > 0 && distance < 384) {
            while (i > 0 && !lower[i - 1].isLetter()) {
                if (!lower[--i].isWhitespace() || lower[i] == '\n') contiguous = false
            }
            val end = i
            while (i > 0 && (lower[i - 1].isLetter() || lower[i - 1] == '\'')) i--
            if (i == end) break
            distance++
            if (contiguous && recent.size < 6) recent.add(lower.substring(i, end))
            if (distance == 1 || end - i !in prefix.length + 1..30 ||
                !lower.regionMatches(i, prefix, 0, prefix.length)) continue
            if (i > 0 && !lower[i - 1].isWhitespace()) continue
            var lead = 0
            var left = i
            while (lead < recent.size && left > 0 && lower[left - 1] == ' ') {
                val last = recent[lead]
                val start = left - 1 - last.length
                if (start < 0 || !lower.regionMatches(start, last, 0, last.length) ||
                    start > 0 && !lower[start - 1].isWhitespace()) break
                lead++
                left = start
            }
            if (lead < 2 && prefix.length < 2 || lead < 1 && prefix.length < 3) continue
            if (lead >= distance - 1) continue
            val parts = ArrayList<String>(limit)
            var cursor = i
            while (parts.size < minOf(limit, distance - 1 - lead)) {
                val from = cursor
                while (cursor < lower.length && (lower[cursor].isLetter() || lower[cursor] == '\'')) cursor++
                if (cursor == from || cursor - from > 30) break
                val next = lower.getOrNull(cursor)
                if (next != null && !next.isWhitespace() && next !in ",.!?") break
                if (next == '.' && lower.getOrNull(cursor + 1)?.isWhitespace() == false) break
                parts.add(lower.substring(from, cursor))
                if (next != ' ') break
                cursor++
            }
            if (parts.isEmpty()) continue
            val same = out.firstOrNull { it.words == parts }
            if (same != null) same.uses++
            else if (out.size < 4) out.add(Match(parts, lead, distance))
            else if (lead > out.minOf { it.lead }) {
                out.remove(out.minBy { it.lead })
                out.add(Match(parts, lead, distance))
            }
        }
        return out
    }
}
