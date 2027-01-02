package ly.anoma.hex.keyboard

import ly.anoma.hex.typing.Suggestion

/** What the engine shows: the keys' page and the strip's slots. */
internal interface KeyboardSurface {
    fun showPage(page: KeyboardPage)
    /** The strip, in the typing model's order: what was typed first when it shows, then the fix or the
     * likeliest word, then the rest. Next words after a space are [Suggestion.Kind.Next]. */
    fun suggestions(slots: List<Suggestion>) = shown(Suggestion.place(slots))
    /** The strip's slots as shown, left to right ([Suggestion.SLOTS], null for an empty one). [typed] is the word so far,
     * whose letters are underlined in them. */
    fun shown(slots: List<Suggestion?>, typed: String = "")
    /** Only the current next-word chips that have actually been painted, best first. */
    fun drawnNextWords():List<String> = emptyList()
    /** The letter that likely comes next, or none. */
    fun nextLetter(letter: Char?) {}
    /** Offer Undo dictation, or stop offering it. */
    fun undoDictation(shown: Boolean)
    /** The strip's tools changed (Labs › Keyboard › Keyboard tools): Undo follows the last autocorrection. */
    fun toolsChanged() {}
    fun clearEditFeedback() {}
    val composingPreview: Boolean get() = false
    val correctionAllowed: Boolean get() = true
    fun pauseIdlePrediction() {}
    fun resumeIdlePrediction() {}
    fun beforePredictionKey(letter: String?) {}
    fun acceptPrediction(): Boolean = false
    /** The fixes for the marked [word] that starts at [start] in the field, likeliest first; none when it isn't marked. */
    fun spellingFixes(start: Int, word: String): List<String> = emptyList()
    /** The marked [word] at [start] stays as it is. */
    fun keepSpelling(start: Int, word: String) {}
    /** [fix] was picked for [word], a spelling no active dictionary has. True when the spelling check counts it and asks
     * before it is made by itself, so it isn't also learned as a change made by hand. */
    fun acceptedSpelling(word: String, fix: String): Boolean = false
}
