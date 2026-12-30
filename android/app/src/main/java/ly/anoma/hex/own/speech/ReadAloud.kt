package ly.anoma.hex.own

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import java.text.BreakIterator
import java.util.Locale

/** Reads a text aloud with a voice that is on the phone: Android's own, or one that was downloaded and picked for the language
 * ([Voices]). Nothing is kept, and a voice that needs a connection is never used. */
internal class ReadAloud(private val context: Context, private val text: String, language: String,
                         private val tell: (ReadAloud) -> Unit, /** A word begins at this place. */ private val word: () -> Unit,
                         /** Only with the voice that was picked: somebody is trying it. */ private val trial: Boolean = false) {
    enum class State { Starting, Reading, Paused, Over, NoVoice, Failed }
    var state = State.Starting
        private set
    /** Where in the text the voice is, and what it is saying. */
    var at = 0
        private set
    val pieces = pieces(text)
    private var piece = 0
    val now get() = pieces.getOrNull(piece)?.let { text.substring(it.first, it.last + 1).trim() }.orEmpty()
    val progress get() = if (text.isEmpty()) 0f else (at.toFloat() / text.length).coerceIn(0f, 1f)

    private val audio = context.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound)
        .setOnAudioFocusChangeListener({ if (it <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause() }, Handler(Looper.getMainLooper())).build()
    private val said = pieces.map { text.substring(it.first, it.last + 1) }
    private val spoken = Locale.forLanguageTag(language).language
    private var voice: Voicing = Voices.picked(context, spoken)?.let { (model, speaker) -> MadeVoicing(context, said, spoken, sound, model, speaker) }
        ?: PhoneVoicing(context, said, spoken, sound)
    private var begun = false

    private val hears = object : Voicing.Hears {
        override fun ready() { if (state == State.Starting) go() }
        override fun at(piece: Int, letter: Int, word: Boolean) {
            if (state != State.Reading) return
            this@ReadAloud.piece = piece
            at = pieces[piece].first + letter
            if (word) this@ReadAloud.word()
            tell(this@ReadAloud)
        }
        override fun over() { if (state == State.Reading) { at = text.length; end(State.Over) } }
        override fun failed(none: Boolean) { if (!replace()) end(if (none) State.NoVoice else State.Failed) }
    }
    init { voice.prepare(hears) }

    /** The phone's own voice goes on where a downloaded one can't, as when memory runs short. */
    private fun replace(): Boolean {
        if (trial || over || voice is PhoneVoicing) return false
        voice.close()
        voice = PhoneVoicing(context, said, spoken, sound)
        begun = false
        if (state == State.Reading) state = State.Starting
        voice.prepare(hears)
        return true
    }

    private fun go() {
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { state = State.Paused; return tell(this) }
        state = State.Reading
        // From the word it was at. A voice that never said where it was starts its sentence again.
        val whole = pieces[piece]
        val letter = if (at in whole) at - whole.first else 0
        if (begun) voice.resume(piece, letter) else { begun = true; voice.go(piece, letter) }
        tell(this)
    }
    fun pause() {
        if (state != State.Reading) return
        state = State.Paused
        voice.pause(); audio.abandonAudioFocusRequest(focus)
        tell(this)
    }
    fun resume() { if (state == State.Paused) go() }
    /** Ends it for good, from any state. Nothing is told after it. */
    fun stop() { if (!over) { state = State.Over; close() } }
    private val over get() = state in setOf(State.Over, State.NoVoice, State.Failed)
    private fun end(how: State) { if (over) return; state = how; close(); tell(this) }
    private fun close() { voice.close(); audio.abandonAudioFocusRequest(focus) }

    companion object {
        const val MOST = 50_000
        private const val PIECE = 400

        /** The text's sentences, long ones cut at a space: together they are all of it, each once, in order. */
        fun pieces(text: String): List<IntRange> {
            val out = ArrayList<IntRange>()
            val ends = BreakIterator.getSentenceInstance().apply { setText(text) }
            var start = 0
            while (start < text.length) {
                var end = ends.following(start).let { if (it == BreakIterator.DONE) text.length else it }
                if (end - start > PIECE) {
                    val space = text.lastIndexOf(' ', start + PIECE)
                    end = if (space > start) space + 1 else start + PIECE
                    if (end < text.length && text[end].isLowSurrogate()) end++
                }
                if (text.substring(start, end).any { it.isLetterOrDigit() } || out.isEmpty()) out += start until end
                else out[out.lastIndex] = out.last().first until end
                start = end
            }
            return out
        }
    }
}

/** What there is to read in a field: the selection, else all of it. */
internal sealed interface Readable {
    class Text(val text: String) : Readable
    data object Empty : Readable
    /** The app doesn't give its text, or not all of it: somebody has to select what to read. */
    data object Unknown : Readable
}
