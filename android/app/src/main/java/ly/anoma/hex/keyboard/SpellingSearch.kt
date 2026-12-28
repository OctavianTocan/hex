package ly.anoma.hex.keyboard

import android.os.Handler
import java.util.concurrent.Executor
import ly.anoma.hex.own.Crashes.guard
import ly.anoma.hex.typing.JointStrip
import ly.anoma.hex.typing.SpellingChoices
import ly.anoma.hex.typing.TypingModel

internal class SpellingSearch<T : SpellingSearch.Owner>(
    private val main: Handler?,
    private val background: Executor,
    private val eligible: () -> Boolean,
    private val pause: () -> Unit,
    private val resume: () -> Unit,
) {
    interface Owner {
        val generation: Long
        fun valid(): Boolean
    }

    private companion object {
        /** The cursor rests this long in a word before others are offered for it. */
        const val REVISIT_MS = 150L
    }

    // A word offer belongs to one connection, field, edit and absolute caret.
    // The generation also invalidates a round trip away from the same caret.
    @Volatile var generation = 0L
        private set
    private var revisit: Runnable? = null
    private var pendingRevisit: T? = null
    val busy get() = pendingRevisit != null

    fun invalidate() {
        generation++
        pendingRevisit = null
        revisit?.let { main?.removeCallbacks(it) }
        revisit = null
    }

    fun begin(owner: T) {
        pendingRevisit = owner
        pause()
    }

    fun schedule(owner: T, lookAgain: (T) -> Boolean) {
        revisit?.let { main?.removeCallbacks(it) }
        // Cancel only idle phrase work. A composing suffix must not become
        // part of the word being inspected just before the 150 ms deadline.
        begin(owner)
        val run = Runnable {
            if (pendingRevisit !== owner) return@Runnable
            revisit = null
            val searching = owner.valid() && eligible() &&
                guard("earlier word",false) { lookAgain(owner) }
            if (!searching) finishRevisit(owner)
        }
        revisit = run
        main?.postDelayed(run,REVISIT_MS) ?: run.run()
    }

    /** Run only the bounded lexicon traversal off the editor thread. Never
     * access a mutable current word or an InputConnection on the worker. */
    fun search(snapshot: JointStrip, owner: T,
                                deliver: (Map<TypingModel,List<SpellingChoices.Choice>>) -> Unit) {
        val requests = snapshot.requests
        if (requests.isEmpty()) return
        val started = owner.generation
        background.execute {
            fun current() = generation == started
            if (!current()) return@execute
            val results = guard("spelling choices",emptyMap<TypingModel,List<SpellingChoices.Choice>>()) {
                requests.associate { it.model to it.find(::current) }.filterValues { it.isNotEmpty() }
            }
            if (!current()) return@execute
            val apply = Runnable {
                try {
                    if (owner.valid() && eligible() && pendingRevisit === owner) guard("word choices",Unit) { deliver(results) }
                } finally { finishRevisit(owner) }
            }
            main?.post(apply) ?: apply.run()
        }
    }

    fun pending(owner: T) = pendingRevisit === owner

    fun finishRevisit(owner: T) {
        if (pendingRevisit !== owner) return
        pendingRevisit = null
        if (owner.valid()) resume()
    }
}
