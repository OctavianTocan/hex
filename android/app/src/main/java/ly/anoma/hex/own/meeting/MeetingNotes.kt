package ly.anoma.hex.own

import android.content.Context
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** A title and a short summary of a finished meeting, by the writing model somebody chose for Rewrite, on this phone. A long
 * meeting is read in parts, and the summary is made of theirs. */
internal class MeetingNotes(val title: String, val summary: String, /** Only some parts of a very long one were read. */ val partly: Boolean) {
    companion object {
        /** As much as the writer reads at once with room to spare ([Rewriter.LONGEST]). */
        const val PART = 3_600
        const val MOST_PARTS = 12
        private const val TITLE_WORDS = 10
        private const val SOME = "Summarize this part of a meeting transcript in at most three plain sentences, in the transcript's language. Say only what it says."
        private const val ALL = "Write a title of at most eight words on the first line, and below it a summary of at most four plain sentences, in the same language. Say only what the text says."

        /** Whole lines together up to [most] letters; a longer line is cut. */
        fun parts(lines: List<String>, most: Int = PART): List<String> {
            val out = ArrayList<String>()
            val now = StringBuilder()
            for (piece in lines.flatMap { it.trim().chunked(most) }) {
                if (piece.isEmpty()) continue
                if (now.isNotEmpty() && now.length + 1 + piece.length > most) { out += now.toString(); now.clear() }
                if (now.isNotEmpty()) now.append('\n')
                now.append(piece)
            }
            if (now.isNotEmpty()) out += now.toString()
            return out
        }
        /** At most [most] of [count] parts, spread over all of it, the first and the last among them. */
        fun spread(count: Int, most: Int = MOST_PARTS): List<Int> =
            if (count <= most) (0 until count).toList() else List(most) { (it.toLong() * (count - 1) / (most - 1)).toInt() }

        fun read(answer: String, partly: Boolean): MeetingNotes? {
            val lines = answer.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val title = lines.firstOrNull()?.trim('#', '*', '"', '“', '”', ' ')?.removePrefix("Title:")?.trim('*', ' ')?.removeSuffix(".").orEmpty()
            val summary = lines.drop(1).joinToString(" ") { it.trim('*', ' ') }.removePrefix("Summary:").trim()
            // One paragraph without a title is still a summary.
            if (title.split(' ').size > TITLE_WORDS || summary.isEmpty()) return lines.joinToString(" ").takeIf { it.isNotBlank() }?.let { MeetingNotes("", it, partly) }
            return MeetingNotes(title, summary, partly)
        }

        /** Null when no model could, or something newer was asked of it. [step] hears how far it is, from 0 to 1. */
        suspend fun write(context: Context, lines: List<String>, step: (Float) -> Unit): MeetingNotes? {
            val all = parts(lines)
            if (all.isEmpty()) return null
            val chosen = spread(all.size)
            var texts = chosen.map(all::get)
            val partly = chosen.size < all.size
            if (texts.size > 1) {
                texts = texts.mapIndexed { i, text -> (ask(context, SOME, text) ?: return null).also { step((i + 1f) / (chosen.size + 1)) } }
                // Twelve short answers fit together; one that rambled is cut.
                texts = listOf(texts.joinToString("\n") { it.take(PART / texts.size - 1) })
            }
            return ask(context, ALL, texts.single())?.let { read(it, partly) }
        }
        private suspend fun ask(context: Context, task: String, text: String): String? = suspendCancellableCoroutine { waiting ->
            var said = ""
            val turn = Rewriter.start(context, task, text, longer = .5f, tell = { said = it }) { end ->
                if (waiting.isActive) waiting.resume(said.trim().takeIf { end == Rewriter.End.Done && it.isNotEmpty() })
            }
            waiting.invokeOnCancellation { Rewriter.cancelIfCurrent(turn) }
        }
    }
}
