package ly.anoma.hex.keyboard

import android.os.Build
import android.view.KeyEvent
import android.view.ViewConfiguration
import ly.anoma.hex.speech.SpeechPhase

/** Retains ownership of physical keys from down to up within one input session. */
internal class HardwareKeyHandler(
    private val ime: HexKeyboard,
    private val view: () -> KeyboardView?,
    private val hasBar: () -> Boolean,
    private val phase: () -> SpeechPhase,
) {
    /** Keys handled by [down] also send their matching key-up event here. */
    private val taken = HashSet<Int>()
    // Labs › Keyboard › Hardware keyboard: the dictation shortcut's Space is down, so its repeats are swallowed even
    // once the modifier is let go first, and whether this press started a dictation that its release finishes (Hold
    // the shortcut to talk).
    private var shortcutDown = false
    private var shortcutHolds = false

    fun reset() {
        taken.clear()
        // The chord's Space may lift elsewhere: a later plain Space must neither be swallowed nor finish a dictation.
        shortcutDown = false; shortcutHolds = false
    }

    // Labs › Keyboard › Emoji search: Back while it is open leaves the search and the panel for the letters, typing into
    // the field again, instead of hiding the keyboard. Android 13 and later deliver Back to the keyboard's window as a
    // back callback, held only while the search is open; Android 12 sends the key.
    private fun leaveEmojiSearch() { if (view()?.leaveAsk() == true) return; view()?.closeEmoji(); ime.engine.letters() }
    private val searchBack: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        android.window.OnBackInvokedCallback { leaveEmojiSearch() } else null
    internal fun emojiSearchOpen(open: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val callback = searchBack as android.window.OnBackInvokedCallback
        val dispatcher = ime.window?.onBackInvokedDispatcher ?: return
        if (open) dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        else dispatcher.unregisterOnBackInvokedCallback(callback)
    }
    fun down(keyCode: Int, event: KeyEvent): Boolean {
        if (ime.editorPreview.active && (keyCode != KeyEvent.KEYCODE_SPACE || !event.hasNoModifiers() ||
                !keysOfHardwareKeyboard() || !typesHardwareKeys())) view()?.clearPreviews()
        if (keyCode == KeyEvent.KEYCODE_BACK && view()?.searchingEmoji == true) { event.startTracking(); return true }
        // Labs › Keyboard › Hardware keyboard: Ctrl+Space (or the shortcut picked) dictates and, in a field Hex can
        // correct, letters, spaces and marks are typed through its own model; every other key stays the app's. The
        // lab off, no key is looked at.
        if (keysOfHardwareKeyboard()) {
            // Search owns text input until it closes. Never send a query or a held
            // Return through to the underlying app, including in an exact field.
            if (keyCode in taken && event.repeatCount > 0 &&
                (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) return true
            ime.engine.emojiQuery?.let { query ->
                when {
                    keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> query.enter()
                    keyCode == KeyEvent.KEYCODE_DEL -> query.delete()
                    keyCode == KeyEvent.KEYCODE_ESCAPE -> leaveEmojiSearch()
                    HardwareKeyboard.dictates(keyCode, event.metaState, ime.feedback.hardwareShortcut) -> return@let
                    event.unicodeChar >= 32 && event.unicodeChar != 127 && Character.isValidCodePoint(event.unicodeChar) ->
                        query.type(String(Character.toChars(event.unicodeChar)))
                    else -> return@let
                }
                taken.add(keyCode)
                return true
            }
            if (shortcutDown && keyCode == KeyEvent.KEYCODE_SPACE && event.repeatCount > 0) return true
            when (HardwareKeyboard.action(keyCode, event.metaState, event.unicodeChar, ime.feedback.hardwareShortcut)) {
                HardwareKeyboard.Action.Dictate -> {
                    if (event.repeatCount == 0) {
                        shortcutDown = true
                        shortcutHolds = when (phase()) {
                            SpeechPhase.Idle, SpeechPhase.Transcribing -> ime.beginSpeech() && ime.feedback.hardwareShortcutHold
                            SpeechPhase.Opening, SpeechPhase.Listening -> { ime.finishSpeech(); false }
                        }
                    }
                    taken.add(keyCode); return true
                }
                HardwareKeyboard.Action.Delete -> if (typesHardwareKeys()) {
                    ime.engine.hardwareBackspace()
                    taken.add(keyCode); return true
                }
                HardwareKeyboard.Action.Finish -> ime.engine.hardwareFinish()
                HardwareKeyboard.Action.Type -> if (typesHardwareKeys()) {
                    val char = event.unicodeChar.toChar()
                    val typed = when {
                        char.isLetter() -> ime.engine.hardwareLetter(char.toString())
                        // A quote inside a word joins it, as the keys' own quote does.
                        char == '\'' || char == '"' -> { ime.engine.quote(char); true }
                        else -> { ime.engine.type(char.toString(), physical = true); true }
                    }
                    if (typed) { taken.add(keyCode); return true }
                }
                HardwareKeyboard.Action.Pass -> Unit
            }
        }
        return false
    }
    fun up(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && view()?.searchingEmoji == true) {
            if (event.isTracking && !event.isCanceled) leaveEmojiSearch()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_SPACE && shortcutDown) {
            shortcutDown = false
            // Hold the shortcut to talk: held past the hold delay, letting go finishes; a tap stays hands-free.
            if (!event.isCanceled && shortcutHolds && HardwareShortcut.held(event.eventTime - event.downTime,
                    ime.feedback.holdSpaceMillis(ViewConfiguration.getLongPressTimeout().toLong()))) ime.finishSpeech()
            shortcutHolds = false
        }
        return taken.remove(keyCode)
    }
    /** A physical keyboard is attached and Labs › Keyboard › Hardware keyboard is on: its keys are Hex's to read. */
    private fun keysOfHardwareKeyboard(): Boolean = ime.feedback.hardwareKeyboard &&
        HardwareKeyboard.attached(ime.resources.configuration.keyboard)
    /** Whether Hex types a physical key into the editor itself: a field the model reads words and corrections for, and
     * never under the voice bar, which has no text to type into. */
    private fun typesHardwareKeys() = !hasBar() && ime.engine.hardwareTyping
}
