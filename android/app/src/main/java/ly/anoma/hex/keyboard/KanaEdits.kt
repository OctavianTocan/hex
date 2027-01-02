package ly.anoma.hex.keyboard

/** Tracks only edits owned by this connection while Android catches up with consecutive flicks. */
internal class KanaEdits(private val target: KeyboardTextTarget) {
    var romanTail = ""
    var romanCarryN = false // explicit Japanese: nn displays ん yet may start the next n-syllable
    var romanCaret = -1
    var flickUndo = ""
    var flickCaret = -1
    var ownedConnection: Any? = null
        private set
    private val ownedMoves = ArrayDeque<Pair<Int,Int>>()
    fun clear() {
        ownedMoves.clear()
        ownedConnection = null
        romanTail = ""; romanCarryN = false; flickUndo = ""
    }
    fun record(connection: Any, from: Int, selStart: Int) {
        if (ownedConnection !== connection) ownedMoves.clear()
        ownedConnection = connection
        if (from != selStart) ownedMoves.addLast(from to selStart)
        if (ownedMoves.size > 32) ownedMoves.removeFirst()
    }

    fun acknowledgesEarlier(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, selStart: Int): Boolean {
        if (ownedConnection != null) {
            val collapsed = newSelStart == newSelEnd && newSelStart >= 0
            val queued = ownedMoves.indexOfFirst { it.first == oldSelStart && it.second == newSelStart }
            when {
                !collapsed || ownedConnection !== target.connectionToken -> clear()
                newSelStart == selStart -> ownedMoves.clear()
                oldSelStart == oldSelEnd && queued >= 0 -> {
                    // This acknowledges an earlier commit. Keep the latest predicted caret
                    // until its callback arrives, and check live text before any replacement.
                    repeat(queued+1) { ownedMoves.removeFirst() }
                    return true
                }
                else -> clear()
            }
        }
        return false
    }
}
