package ly.anoma.hex.words

import ly.anoma.hex.speech.WordReplacement
import java.util.Locale

/** A learned dictation fix as the export sees it; [inUse] is applied and not switched off in Settings. */
internal data class LearnedFix(val heard: String, val meant: String, val inUse: Boolean)

internal class WordsWritten(val bytes: ByteArray, val terms: Int, val replacements: Int, val notExported: List<WordsSkip>)

/** Writes a phone's Hex words file (docs/specs/hex-words.md, "Writing"): Custom vocabulary's terms, the Word
 * replacements and, with [includeLearned], the learned fixes in use marked `learned: true`. Text is written
 * cleaned, and every entry a reader would skip is left out by the reader's own rules, in its order, and counted.
 * UTF-8 without a byte order mark, non-ASCII as itself rather than `\u` escapes. */
internal object WordsWriter {
    const val APP = ly.anoma.hex.BuildConfig.APP_TITLE + " for Android"
    val FILE_NAME = ly.anoma.hex.BuildConfig.APP_TITLE.lowercase() + "-words.hexwords"
    const val MIME_TYPE = "application/vnd.anomaly.hex-words+json"

    fun phone(appVersion: String, terms: List<String>, replacements: List<WordReplacement>, learned: List<LearnedFix>,
              includeLearned: Boolean): WordsWritten {
        val notExported = ArrayList<WordsSkip>()
        val vocabulary = ArrayList<String>()
        val termKeys = HashSet<String>()
        for ((index, raw) in terms.withIndex()) {
            val path = "vocabulary[$index]"
            val term = WordsText.line(raw)
            val problem = if (vocabulary.size >= WordsReader.MAX_TERMS) "overLimit"
                else WordsReader.lineProblem(term, WordsReader.MAX_TERM_LENGTH, Int.MAX_VALUE)
            if (problem != null) { notExported += WordsSkip(path, problem); continue }
            if (!termKeys.add(WordsText.key(term))) { notExported += WordsSkip(path, "duplicate"); continue }
            vocabulary += term
        }
        val written = ArrayList<WordsReplacement>()
        val heardKeys = HashSet<String>()

        fun writeOne(path: String, rawHeard: String, rawWrite: String, isLearned: Boolean) {
            val heard = WordsText.line(rawHeard)
            val write = WordsText.output(rawWrite)
            val problem = if (written.size >= WordsReader.MAX_REPLACEMENTS) "overLimit"
                else WordsReader.replacementProblem(heard, write)
            if (problem != null) { notExported += WordsSkip(path, problem); return }
            if (!heardKeys.add(WordsText.key(heard))) { notExported += WordsSkip(path, "duplicate"); return }
            written += WordsReplacement(heard, write, isLearned)
        }

        replacements.forEachIndexed { index, entry -> writeOne("replacements[$index]", entry.heard, entry.write, false) }
        if (includeLearned) learned.forEachIndexed { index, fix ->
            if (fix.inUse) writeOne("learnedFixes[$index]", fix.heard, fix.meant, true)
        }
        val version = WordsText.line(appVersion).takeIf {
            it.isNotEmpty() && !WordsText.lineHidden(it) && WordsText.length(it) <= WordsReader.MAX_APP_VERSION_LENGTH
        }
        val json = StringBuilder()
        json.append("{\n  \"format\": \"").append(WordsReader.FORMAT).append("\",\n  \"version\": 1,\n")
        json.append("  \"madeBy\": {\"app\": ").appendQuoted(APP)
        if (version != null) json.append(", \"version\": ").appendQuoted(version)
        json.append("},\n  \"vocabulary\": [")
        vocabulary.forEachIndexed { index, term ->
            json.append(if (index == 0) "\n" else ",\n").append("    {\"term\": ").appendQuoted(term).append('}')
        }
        json.append(if (vocabulary.isEmpty()) "],\n" else "\n  ],\n").append("  \"replacements\": [")
        written.forEachIndexed { index, it ->
            json.append(if (index == 0) "\n" else ",\n").append("    {\"heard\": ").appendQuoted(it.heard)
                .append(", \"write\": ").appendQuoted(it.write)
            if (it.learned) json.append(", \"learned\": true")
            json.append('}')
        }
        json.append(if (written.isEmpty()) "]\n}\n" else "\n  ]\n}\n")
        return WordsWritten(json.toString().toByteArray(Charsets.UTF_8), vocabulary.size, written.size, notExported)
    }

    private fun StringBuilder.appendQuoted(text: String): StringBuilder {
        append('"')
        for (c in text) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c == '\t' -> append("\\t")
            c < ' ' -> append("\\u").append("%04x".format(Locale.ROOT, c.code))
            else -> append(c)
        }
        return append('"')
    }
}
