package ly.anoma.hex.keyboard

/** Labs › Keyboard › Offer what I just copied (#3188): the text copied in the last 5 minutes, as chips in the strip until
 * something is typed, before the tools and the next words, with a link or a number in it beside it (own/keyboard/Copied.kt). It reads only what Clipboard history already kept, never the clipboard, so
 * every copy Clipboard history skips (sensitive, Hex's own, a password or no-learning field) is never offered. */
internal object JustCopied {
    /** How long after its copy a text is offered, as Gboard's suggestion row does. */
    const val FRESH_MS = 5 * 60 * 1000L

    /** The newest kept text when it was copied in the last [FRESH_MS] before [now], and after [offered], the newest copy
     * already tapped, dismissed or typed past: each copy is offered once. A clock set back offers nothing. */
    fun fresh(items: List<CopiedText>, now: Long, offered: Long): CopiedText? =
        items.maxByOrNull { it.copiedAt }?.takeIf { it.copiedAt > offered && now - it.copiedAt in 0 until FRESH_MS }

    /** Whether the strip offers a copy now: the lab and Clipboard history on, nothing being typed or shown
     * that matters more ([busy] false) and not a password field. The field and the kept texts are read only once all of that holds,
     * so with the lab off nothing but the settings is read. */
    fun offer(enabled: Boolean, history: Boolean, busy: Boolean, secure: () -> Boolean, fresh: () -> CopiedText?): CopiedText? =
        if (!enabled || !history || busy || secure()) null else fresh()

    /** The chip's words: the text's first line that isn't blank, trimmed. */
    fun label(text: String) = ClipboardRules.preview(text).lineSequence().first()
}
