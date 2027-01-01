package ly.anoma.hex.speech

import android.content.Context
import java.util.Locale

/** A learned dictation fix: words the speech model keeps getting wrong, what the person meant, how often they
 * fixed it that way, and how often they kept it or fixed it back. iPhone Hex's TypingJournalDictationFix. */
internal data class DictationFix(val heard: String, val meant: String, val count: Int, val contradictions: Int,
                                 val lastAt: Long = 0) {
    val id get() = DictationFixes.id(heard, meant)
}

/** Labs › Learn from my fixes: the rules that decide when a fixed word pair is applied, and the text rules that
 * apply it. Pure except [encode]/[decode], which keep the list in one escaped line per fix. */
internal object DictationFixes {
    const val maxRecords = 1000
    private const val minimumCount = 2
    private val joiners = setOf('-', '_', '/', '\\', '@', '#', '&', '+', '=', '~', '*', '.')

    fun id(heard: String, meant: String) = DictationText.phraseKey(heard) + " → " + DictationText.phraseKey(meant)

    // These keys are scoped to this merge only: never retain transcript or fix material.
    private data class FixKeys(val heard: String, val meant: String) {
        val id get() = heard + " → " + meant
    }

    private fun keys(fix: DictationFix) = FixKeys(DictationText.phraseKey(fix.heard), DictationText.phraseKey(fix.meant))

    private class PairKeys(val pair: DictationEditPair) {
        val heard = DictationText.phraseKey(pair.heard)
        val inserted = DictationText.phraseKey(pair.inserted)
        val meant = DictationText.phraseKey(pair.meant)
    }

    /** Folds one dictation into the records: a count for each plausible fix, then a contradiction for every fix
     * whose heard words were kept, changed to something else, or fixed the other way round. [disabled] fixes
     * are switched off in Settings and take no contradiction, so untouched dictations never retire them. */
    fun merge(records: List<DictationFix>, edit: DictationEdit, at: Long, disabled: Set<String> = emptySet()): List<DictationFix> {
        val out = records.toMutableList()
        if (edit.pairs.isEmpty()) {
            if (edit.keptHeard.isNotEmpty()) for (index in out.indices) {
                val fix = out[index]
                val heard = DictationText.phraseKey(fix.heard)
                val meant = DictationText.phraseKey(fix.meant)
                if (heard != meant && (disabled.isEmpty() || heard + " → " + meant !in disabled) &&
                    keptContains(edit.keptHeard, heard)) out[index] = fix.copy(contradictions = fix.contradictions + 1)
            }
        } else mergePairs(out, edit, at, disabled)
        if (out.size > maxRecords) {
            val drop = out.indices.sortedWith(compareBy({ out[it].count }, { out[it].lastAt }))
                .take(out.size - maxRecords).sortedDescending()
            for (index in drop) out.removeAt(index)
        }
        return out
    }

    private fun mergePairs(out: MutableList<DictationFix>, edit: DictationEdit, at: Long, disabled: Set<String>) {
        val pairKeys = edit.pairs.map(::PairKeys)
        val recordKeys = ArrayList<FixKeys>(out.size)
        for (record in out) recordKeys += keys(record)
        val firstIndex = HashMap<FixKeys, Int>()
        fun indexRecords() {
            firstIndex.clear()
            for (index in recordKeys.indices) firstIndex.putIfAbsent(recordKeys[index], index)
        }
        indexRecords()
        for (signal in pairKeys) {
            val pair = signal.pair
            val heardKey = signal.heard
            val meantKey = signal.meant
            if (heardKey.isEmpty() || meantKey.isEmpty() || pair.meant.isBlank()) continue
            if (pair.meant == pair.heard) continue
            // A case change is not a fix, unless the capital is part of the spelling.
            if (heardKey == meantKey && pair.meant.none(Char::isUpperCase)) continue
            // A folded long phrase (a spoken number) is no fix; the classifier already leaves these out.
            if (DictationText.wordCount(heardKey, DictationEdits.maxPairWords + 1) > DictationEdits.maxPairWords ||
                DictationText.wordCount(meantKey, DictationEdits.maxPairWords + 1) > DictationEdits.maxPairWords) continue
            // The meant side matches regardless of case, so "claude" and "Claude" stay one record.
            val key = FixKeys(heardKey, meantKey)
            val index = firstIndex[key] ?: -1
            if (index >= 0) {
                val old = out[index]
                // The latest spelling wins, as it is the one the person last typed.
                val updated = DictationFix(old.heard, pair.meant.trim(), old.count + 1, old.contradictions, at)
                out[index] = updated
                // Don't assume that normalizing an unusual Unicode key or trimming a value
                // is idempotent. Index the value actually stored, retaining first-match order.
                val stored = keys(updated)
                if (stored != recordKeys[index]) {
                    recordKeys[index] = stored
                    indexRecords()
                }
            } else {
                val added = DictationFix(heardKey, pair.meant.trim(), 1, 0, at)
                val stored = keys(added)
                firstIndex.putIfAbsent(stored, out.size)
                recordKeys += stored
                out += added
            }
        }
        for (index in out.indices) {
            val fix = out[index]
            val key = recordKeys[index]
            if (disabled.isNotEmpty() && key.id in disabled) continue
            if (contradicts(edit.keptHeard, pairKeys, fix, key)) out[index] = DictationFix(fix.heard, fix.meant, fix.count, fix.contradictions + 1, fix.lastAt)
        }
    }

    /** Fixes seen at least twice, never contradicted, and the only meaning for those heard words. */
    fun learned(records: List<DictationFix>): List<DictationFix> {
        class Group(val heard: String, var meant: String, var count: Int = 0, var contradictions: Int = 0,
                    var lastAt: Long = 0)
        val groups = LinkedHashMap<String, Group>()
        for (record in records) {
            val heardKey = DictationText.phraseKey(record.heard)
            val meantKey = DictationText.phraseKey(record.meant)
            if (heardKey.isEmpty() || meantKey.isEmpty()) continue
            if (DictationText.wordCount(heardKey, DictationEdits.maxPairWords + 1) > DictationEdits.maxPairWords ||
                DictationText.wordCount(meantKey, DictationEdits.maxPairWords + 1) > DictationEdits.maxPairWords) continue
            val group = groups.getOrPut(heardKey + " → " + meantKey) { Group(heardKey, record.meant) }
            group.count += record.count
            group.contradictions += record.contradictions
            group.lastAt = maxOf(group.lastAt, record.lastAt)
            if (record.meant.any(Char::isUpperCase)) group.meant = record.meant
        }
        val meanings = HashMap<String, Int>()
        for (group in groups.values) meanings[group.heard] = (meanings[group.heard] ?: 0) + 1
        return groups.values.mapNotNull { group ->
            if (group.count < minimumCount || group.contradictions != 0 || meanings[group.heard] != 1) null
            else DictationFix(group.heard, group.meant, group.count, 0, group.lastAt)
        }
    }

    /** The fixes Hex applies, with the ones switched off in Settings left out. */
    fun active(fixes: List<DictationFix>, disabled: Set<String>) = fixes.filter { it.id !in disabled }

    /** Learned spellings with capitals ("Claude", "OpenCode"), which formatting must not undo. */
    fun spellings(fixes: List<DictationFix>) = fixes.map { it.meant.trim() }.filter { it.any(Char::isUpperCase) }

    /** Replaces each heard word or phrase, whole words only and never inside a longer token. The meant spelling
     * is kept when it has capitals; otherwise it follows the original's case. */
    fun apply(fixes: List<DictationFix>, text: String): String {
        if (fixes.isEmpty() || text.isEmpty()) return text
        val table = HashMap<List<String>, String>()
        for (fix in fixes) {
            val keys = DictationText.words(fix.heard).map { DictationText.key(it.text) }
            val meant = fix.meant.trim()
            if (keys.isEmpty() || keys.size > DictationEdits.maxPairWords ||
                DictationText.wordCount(meant, DictationEdits.maxPairWords + 1) > DictationEdits.maxPairWords || meant.isEmpty() || table.containsKey(keys)) continue
            table[keys] = meant
        }
        return replace(table, text)
    }

    /** Replaces each run of words whose keys are a key of [table] (longest first) with its value, by [apply]'s
     * whole-word and case rules. Word replacements share it. */
    fun replace(table: Map<List<String>, String>, text: String): String {
        if (table.isEmpty() || text.isEmpty()) return text
        val longest = table.keys.maxOf { it.size }
        if (longest == 0) return text
        val words = DictationText.words(text)
        if (words.isEmpty()) return text
        // Every normalized word and space-only gap is computed at most once.
        // The mutable key is used only for synchronous lookups (never installed in the table).
        val normalized = arrayOfNulls<String>(words.size)
        val spaces = BooleanArray(words.size)
        for (index in 1 until words.size) spaces[index] = joinedBySpaces(text, words[index - 1].end, words[index].start)
        val keys = ArrayList<String>(minOf(longest, words.size))
        var out: StringBuilder? = null
        var copied = 0
        var index = 0
        while (index < words.size) {
            keys.clear()
            val limit = minOf(longest, words.size - index)
            var length = 0
            while (length < limit && (length == 0 || spaces[index + length])) {
                val at = index + length
                val key = normalized[at] ?: DictationText.key(words[at].text).also { normalized[at] = it }
                keys += key
                length++
            }
            var matched = 0
            val start = words[index].start
            while (length > 0) {
                val meant = table[keys]
                val end = words[index + length - 1].end
                if (meant != null && bounded(start, end, text)) {
                    val result = out ?: StringBuilder(text.length).also { out = it }
                    result.append(text, copied, start)
                    result.append(matchCase(meant, text.substring(start, end)))
                    copied = end
                    matched = length
                    break
                }
                keys.removeAt(--length)
            }
            index += maxOf(1, matched)
        }
        return out?.append(text, copied, text.length)?.toString() ?: text
    }

    /** The custom vocabulary first, then the meant words of learned fixes, under the vocabulary's own rules:
     * trimmed, at least two characters, at most 64, deduplicated and capped at 100. Either list alone still
     * gives hints. */
    fun hints(vocabulary: List<String>, fixes: List<DictationFix>) =
        VocabularySpelling.sanitize(vocabulary + fixes.map { it.meant })

    /** One fix a line, tab-separated: heard, meant, count, contradictions, lastAt. Backslashes, tabs and newlines
     * in a word are escaped, so the list survives a SharedPreferences string. */
    fun encode(records: List<DictationFix>) = buildString {
        for ((index, fix) in records.withIndex()) {
            if (index != 0) append('\n')
            appendEscaped(this, fix.heard); append('\t')
            appendEscaped(this, fix.meant); append('\t')
            append(fix.count); append('\t')
            append(fix.contradictions); append('\t')
            append(fix.lastAt)
        }
    }

    fun decode(text: String): List<DictationFix> {
        val records = ArrayList<DictationFix>()
        var start = 0
        while (start < text.length) {
            val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
            decodeRecord(text, start, end)?.let(records::add)
            if (end == text.length) break
            start = end + 1
        }
        return records
    }

    /** Parse the five existing fields without allocating a line list or per-line split list. */
    private fun decodeRecord(text: String, start: Int, end: Int): DictationFix? {
        // Keep delimiter searches inside this line so a malformed line cannot
        // repeatedly scan the rest of the persisted store.
        val line = text.substring(start, end)
        val heardEnd = line.indexOf('\t')
        if (heardEnd < 0) return null
        val meantEnd = line.indexOf('\t', heardEnd + 1)
        if (meantEnd < 0) return null
        val countEnd = line.indexOf('\t', meantEnd + 1)
        if (countEnd < 0) return null
        val contradictionsEnd = line.indexOf('\t', countEnd + 1)
        if (contradictionsEnd < 0 || line.indexOf('\t', contradictionsEnd + 1) >= 0) return null
        val count = line.substring(meantEnd + 1, countEnd).toIntOrNull() ?: return null
        val contradictions = line.substring(countEnd + 1, contradictionsEnd).toIntOrNull() ?: return null
        val at = line.substring(contradictionsEnd + 1).toLongOrNull() ?: return null
        if (count < 1 || contradictions < 0) return null
        val heard = unescape(line.substring(0, heardEnd))
        val meant = unescape(line.substring(heardEnd + 1, meantEnd))
        return if (heard.isBlank() || meant.isBlank()) null else DictationFix(heard, meant, count, contradictions, at)
    }

    private fun contradicts(kept: List<List<String>>, pairs: List<PairKeys>, fix: DictationFix, key: FixKeys): Boolean {
        if (key.heard != key.meant && kept.isNotEmpty() && keptContains(kept, key.heard)) return true
        for (signal in pairs) {
            if (signal.meant == key.heard && signal.meant != key.meant &&
                (signal.inserted == key.meant || signal.heard == key.meant)) return true
            if (signal.heard == key.heard && signal.inserted == key.meant && signal.pair.meant != fix.meant) {
                val pairLetters = DictationText.letters(signal.pair.meant)
                val fixLetters = DictationText.letters(fix.meant)
                val extended = pairLetters.length > fixLetters.length && pairLetters.startsWith(fixLetters)
                if (!extended) return true
            }
        }
        return false
    }

    private fun keptContains(kept: List<List<String>>, heard: String): Boolean {
        if (' ' !in heard) return kept.any { heard in it }
        val run = heard.split(' ')
        return kept.any { containsRun(it, run) }
    }

    private fun containsRun(run: List<String>, phrase: List<String>): Boolean {
        if (phrase.isEmpty() || phrase.size > run.size) return false
        for (start in 0..(run.size - phrase.size)) {
            var offset = 0
            while (offset < phrase.size && run[start + offset] == phrase[offset]) offset++
            if (offset == phrase.size) return true
        }
        return false
    }

    private fun joinedBySpaces(text: String, start: Int, end: Int): Boolean {
        if (start >= end) return false
        for (index in start until end) if (text[index] != ' ' && text[index] != '\t') return false
        return true
    }

    /** Not part of a longer token: no joiner right before, and none right after except a sentence-ending
     * period. */
    private fun bounded(start: Int, end: Int, text: String): Boolean {
        if (start > 0 && (text[start - 1] in joiners || DictationText.isMark(text[start - 1]))) return false
        if (end >= text.length) return true
        val next = text[end]
        // A combining mark after the match makes it part of a longer word ("cafe" in "cafe" + U+0301).
        if (next !in joiners && !DictationText.isMark(next)) return true
        if (next != '.') return false
        if (end + 1 >= text.length) return true
        val following = text[end + 1]
        return following.isWhitespace() || following == '.' || following in "\"”’')]"
    }

    private fun matchCase(meant: String, like: String): String {
        val letters = like.filter(Char::isLetter)
        if (letters.length >= 2 && letters == letters.uppercase(Locale.ROOT) && letters != letters.lowercase(Locale.ROOT))
            return meant.uppercase(Locale.ROOT)
        if (meant.any(Char::isUpperCase)) return meant
        val first = like.firstOrNull(Char::isLetter)
        return if (first?.isUpperCase() == true) meant.replaceFirstChar { it.uppercaseChar() } else meant
    }

    /** Appends one field of the shared tab-separated preference codec. */
    fun appendEscaped(out: StringBuilder, value: String): StringBuilder {
        for (c in value) when (c) {
            '\\' -> out.append("\\\\")
            '\n' -> out.append("\\n")
            '\t' -> out.append("\\t")
            '\r' -> out.append("\\r")
            else -> out.append(c)
        }
        return out
    }

    fun escape(value: String) = value.replace("\\", "\\\\").replace("\n", "\\n")
        .replace("\t", "\\t").replace("\r", "\\r")

    fun unescape(value: String): String {
        val first = value.indexOf('\\')
        if (first < 0 || first == value.lastIndex) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c != '\\' || i + 1 >= value.length) { out.append(c); i++; continue }
            when (value[i + 1]) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'r' -> out.append('\r')
                '\\' -> out.append('\\')
                else -> out.append(value[i + 1])
            }
            i += 2
        }
        return out.toString()
    }
}

/** The fixes on this phone: one SharedPreferences string, plus the ids turned off in Settings. */
internal class DictationFixStore(context: Context) {
    private val prefs = context.getSharedPreferences("speech", Context.MODE_PRIVATE)
    private val records get() = DictationFixes.decode(prefs.getString(FIXES, null).orEmpty())

    fun learned() = DictationFixes.learned(records)

    /** Whether this phone keeps any fix at all, learned or still below the threshold. */
    fun hasRecords() = records.isNotEmpty()

    fun disabled(): Set<String> = prefs.getString(DISABLED, null).orEmpty().split('\n')
        .filter(String::isNotEmpty).toSet()

    /** The fixes Hex applies, with the ones turned off in Settings left out. */
    fun active() = DictationFixes.active(learned(), disabled())

    fun record(edit: DictationEdit) {
        val merged = DictationFixes.merge(records, edit, System.currentTimeMillis(), disabled())
        prefs.edit().putString(FIXES, DictationFixes.encode(merged)).apply()
    }

    fun disable(id: String, off: Boolean) {
        val ids = disabled().toMutableSet()
        if (off) ids += id else ids -= id
        val text = ids.joinToString("\n")
        val editor = prefs.edit()
        if (text.isEmpty()) editor.remove(DISABLED) else editor.putString(DISABLED, text)
        editor.apply()
    }

    fun clear() { prefs.edit().remove(FIXES).remove(DISABLED).apply() }

    private companion object {
        const val FIXES = "dictationFixes"
        const val DISABLED = "dictationFixesOff"
    }
}
