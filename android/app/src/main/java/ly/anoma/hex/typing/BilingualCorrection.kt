package ly.anoma.hex.typing

/** Resolve the language before looking up or keeping a replacement. */
internal fun corrector(w: TypingWord): TypingWord {
    val twin = w.twin?.takeIf { it.token == w.token } ?: return w
    if (w.shortcut || w.owned || w.slang) return w
    if (twin.shortcut || twin.owned) return twin
    if (twin.slang && (w.token.length > 2 || w.token.equals("ok", ignoreCase = true)) &&
        !ly.anoma.hex.own.TwoLanguages.has(w.decoder.model, w.token)) return twin
    return if (twin.fit(unfinished = false, near = true) + JointStrip.OTHER < w.fit(unfinished = false, near = true)) twin else w
}

internal fun exerciseCopy(source: TypingWord): TypingWord {
    fun copy(w: TypingWord) = TypingWord(w.decoder,w.spatial).also {
        it.retainContext = false
        it.addsCapitals = w.addsCapitals
        it.suggestSwearWords = w.suggestSwearWords
        it.letterSpaces = w.letterSpaces
        it.exercise = true
    }
    return copy(source).also { it.twin = source.twin?.let(::copy) }
}
