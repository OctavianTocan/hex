package ly.anoma.hex.keyboard

/** A single deliberate conversational turn. Generations belong to one attached editor; there is no auto-send or next take.
 * The only external side effect this kernel permits is the caller's explicit commitDraft, which inserts text into the editor. */
internal class WalkieTurn(val editor: Int) {
    enum class State { Idle, Recording, Decoding, Review, Reading, Closed }
    var state = State.Idle; private set
    var draft: String? = null; private set
    var generation = 0L; private set
    private var committing = false
    private fun valid(owner: Int) = owner == editor && state != State.Closed
    fun begin(owner: Int): Long? {
        if (!valid(owner) || state != State.Idle) return null
        state = State.Recording; return ++generation
    }
    fun finish(owner: Int): Boolean {
        if (!valid(owner) || state != State.Recording) return false
        state = State.Decoding; return true
    }
    fun heard(owner: Int, take: Long, text: String): Boolean {
        if (!valid(owner) || take != generation || state !in setOf(State.Recording, State.Decoding) || text.isBlank()) return false
        draft = text; state = State.Review; return true
    }
    fun settled(owner: Int) { if (valid(owner) && state in setOf(State.Recording, State.Decoding)) { generation++; state = State.Idle } }
    fun discard() {
        if (state == State.Closed) return
        generation++; draft = null; state = State.Idle
    }
    fun insert(owner: Int, commitDraft: (String) -> Boolean): Boolean {
        if (!valid(owner) || state != State.Review || committing) return false
        val text = draft ?: return false
        val before = generation
        committing = true
        val done = try { commitDraft(text) } finally { committing = false }
        // A field restart during synchronous commit cannot reopen a closed conversation.
        if (done && before == generation && state == State.Review) discard()
        return done
    }
    fun read(owner: Int): Boolean { if (!valid(owner) || state != State.Idle) return false; state = State.Reading; return true }
    fun readEnded() { if (state == State.Reading) state = State.Idle }
    fun close() { generation++; draft = null; state = State.Closed }
}
