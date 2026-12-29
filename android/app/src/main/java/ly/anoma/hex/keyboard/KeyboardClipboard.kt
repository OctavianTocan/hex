package ly.anoma.hex.keyboard

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.ExtractedTextRequest
import ly.anoma.hex.R
import ly.anoma.hex.own.Crashes
import ly.anoma.hex.own.PrivateTyping

/** The visible tools and opt-in history have independent listener lifetimes. */
internal class KeyboardClipboard(
    private val ime: HexKeyboard,
    private val inField: () -> Boolean,
    private val toolsChanged: () -> Unit,
) {
    // The strip's Paste tool comes and goes with the clipboard (Labs › Keyboard › Keyboard tools): the
    // listener exists only while the lab is on and the input view is shown.
    private val clipboard by lazy { ime.getSystemService(ClipboardManager::class.java) }
    @Volatile private var hasClip = false
    private val clipboardChanged = ClipboardManager.OnPrimaryClipChangedListener {
        hasClip = clipboard?.hasPrimaryClip() == true
        ime.engine.clipboardChanged()
    }
    private var watchingClipboard = false
    fun watch(watch: Boolean) {
        if (watch == watchingClipboard) return
        watchingClipboard = watch
        if (watch) {
            hasClip = clipboard?.hasPrimaryClip() == true
            clipboard?.addPrimaryClipChangedListener(clipboardChanged)
        } else clipboard?.removePrimaryClipChangedListener(clipboardChanged)
    }
    internal fun hasClipboard(): Boolean {
        if (!watchingClipboard) hasClip = clipboard?.hasPrimaryClip() == true
        return hasClip
    }
    // Labs › Keyboard › Clipboard history: while the lab is on, every copy is looked at as Android announces it,
    // with the keyboard shown or not (Android lets the default keyboard read the clipboard and shows it no notice).
    // Off, the listener is gone and nothing is read.
    private val clipCopied: ClipboardManager.OnPrimaryClipChangedListener =
        ClipboardManager.OnPrimaryClipChangedListener { clipKeeper.copied() }
    private val clipKeeper: ClipboardKeeper = ClipboardKeeper(enabled = { ime.feedback.clipboardHistory },
        listen = { on -> if (on) clipboard.addPrimaryClipChangedListener(clipCopied) else clipboard.removePrimaryClipChangedListener(clipCopied) },
        read = ::keepClip, forget = { ClipboardHistory.deleteAll(ime) })
    private fun keepClip() = ly.anoma.hex.own.Crashes.guard("clipboard", Unit) {
        ClipboardHistory.copied(ime, clipboard.primaryClipDescription, { clipboard.primaryClip },
            secureField = inField() && ime.engine.secure, noLearning = PrivateTyping.on(ime) || inField() && !ime.engine.learnsTyping)
    }
    // Expired texts leave the file when they expire, not when someone next looks: a timer for the earliest expiry while
    // this process lives (none while nothing unpinned is kept), and a purge as the keyboard starts and each time it
    // shows. The timer counts only while the phone is awake and never sees a clock moved on, so the screen coming on and
    // a clock change purge too, listened for only while a text waits to expire. No alarm, no permission, nothing that
    // keeps Hex running; if Android has stopped Hex, the next start purges.
    private val expiry = Handler(Looper.getMainLooper())
    private val expire = Runnable { expireClips() }
    private val wakeOrClock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = expireClips()
    }
    private var awaitingExpiry = false
    fun expireClips() {
        expiry.removeCallbacks(expire)
        val next = if (ime.feedback.clipboardHistory) ClipboardHistory.purge(ime) else null
        if (next != null) expiry.postDelayed(expire, (next - System.currentTimeMillis()).coerceAtLeast(0))
        awaitExpiry(next != null)
        // Labs › Keyboard › Offer what I just copied: a new copy, or one gone, shows in an open strip at once.
        if (ime.feedback.offerCopied) toolsChanged()
    }
    private fun awaitExpiry(await: Boolean) {
        if (await == awaitingExpiry) return
        awaitingExpiry = await
        if (!await) return ime.unregisterReceiver(wakeOrClock)
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_TIME_CHANGED) }
        // Registered directly, not through ContextCompat: before Android 13 that needs the
        // DYNAMIC_RECEIVER_NOT_EXPORTED permission the manifest removes, and throws without it. Both actions are
        // protected system broadcasts, so no other app can send them on Android 12 either.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ime.registerReceiver(wakeOrClock, filter, Context.RECEIVER_NOT_EXPORTED)
        else ime.registerReceiver(wakeOrClock, filter)
    }
    /** A text from the Hex menu's Clipboard page goes in as typed; never in a password field. */
    internal fun pasteCopied(text: String) {
        if (ime.engine.secure) return
        ime.engine.unmark()
        if (ime.currentInputConnection?.commitText(text, 1) == true) ime.engine.pasted()
    }
    /** The strip's Paste tool: the editor's own paste, so Hex never reads the clipboard itself. */
    internal fun pasteClipboard() {
        ime.engine.unmark()
        if (!ime.engine.secure && ime.currentInputConnection?.performContextMenuAction(android.R.id.paste) == true) ime.engine.pasted()
    }
    /** Labs › Keyboard › Clipboard keys' Copy: the selection, or the whole field when nothing is selected, as an ordinary
     * copy (Android 13 and later show their own copied preview), so Clipboard history keeps it by its usual rules.
     * Never in a password field; a field whose text Hex can't read (a terminal's `TYPE_NULL` editor) copies nothing. */
    internal fun copyField() {
        if (ime.engine.secure) return
        val ic = ime.currentInputConnection ?: return
        val text = ClipboardKeys.copied(ic.getSelectedText(0)) {
            ic.getExtractedText(ExtractedTextRequest(), 0)?.text
                ?: "${ic.getTextBeforeCursor(COPY_FALLBACK_CHARS, 0) ?: ""}${ic.getTextAfterCursor(COPY_FALLBACK_CHARS, 0) ?: ""}"
        } ?: return
        clipboard?.setPrimaryClip(ClipData.newPlainText(null, text))
    }

    fun start() {
        sync()
        ClipboardHistory.changed = { expiry.post(expire) }
        expireClips()
    }

    fun sync() = clipKeeper.sync()

    fun close() {
        clipKeeper.stop()
        ClipboardHistory.changed = null
        expiry.removeCallbacks(expire)
        awaitExpiry(false)
    }

    private companion object {
        /** Clipboard keys' Copy reads this much either side of the cursor from an editor with no extracted text. */
        const val COPY_FALLBACK_CHARS = 10_000
    }
}
