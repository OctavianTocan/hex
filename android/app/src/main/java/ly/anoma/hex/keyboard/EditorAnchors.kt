package ly.anoma.hex.keyboard

internal class EditorAnchors {
    // Spaces, each remembered with the text before the cursor it left, so anything else in between
    // (another key, a tap in the text) cancels it: a space for double-space, a picked suggestion's
    // own space, and a space a pick held because the text after the cursor already separates it.
    var spaceAnchor: String? = null
    var spaceAt = 0L
    var pickedAnchor: String? = null
    var crossedAnchor: String? = null
    // With Labs › Keyboard › Punctuation after autocorrect on, the space an autocorrection or a text replacement typed
    // with its fix on space: a clause mark takes it as it takes a pick's ("keyboadr", space, "." gives "keyboard.").
    // A space typed after an unchanged word keeps it. Off, it is never set, so nothing changes.
    var fixedAnchor: String? = null
    var heldAfterMark = false
    var heldAnchor: String? = null
        set(value) {
            field = value
            heldAfterMark = false
        }

    fun holdAfterMark(after: String) {
        heldAnchor = after
        heldAfterMark = true
    }
    /** A mark that just went against the word past a space typed by hand: Delete puts it back after that space. */
    var pulledAnchor: String? = null
    // The text before the cursor right after a swiped word: a letter, digit or opening mark tapped next goes in after
    // a space, as Gboard keeps one pending; closing marks go against the word (SpaceRules.JOINERS).
    var swipeAnchor: String? = null
    fun sameAnchor(anchor: String?, current: String) = sameEditorAnchor(anchor, current)

    fun reset() { crossedAnchor = null; pulledAnchor = null; spaceAnchor = null; pickedAnchor = null; fixedAnchor = null; heldAnchor = null; swipeAnchor = null }

    enum class Press { Reserve, Insert, Consume, Period, Continue }

    fun press(before: String, now: Long, deliberate: Boolean, allowPeriod: Boolean) = when {
        sameAnchor(heldAnchor, before) -> if (sameAnchor(spaceAnchor, before)) Press.Insert else Press.Reserve
        sameAnchor(pickedAnchor, before) || sameAnchor(crossedAnchor, before) -> Press.Consume
        allowPeriod && sameAnchor(spaceAnchor, before) && deliberate &&
            now - spaceAt <= SpaceRules.DOUBLE_SPACE_MS && SpaceRules.periodFits(before) -> Press.Period
        else -> Press.Continue
    }
}

/** Both typed-space and swipe undo ownership use the same bounded editor suffix. */
internal fun sameEditorAnchor(anchor: String?, current: String): Boolean {
    if (anchor == null) return false
    return if (anchor.length >= 64 && current.length >= 64 && (anchor.length > 64 || current.length > 64))
        anchor.regionMatches(anchor.length - 64, current, current.length - 64, 64)
    else anchor == current
}
