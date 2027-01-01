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
                         /** Visible Settings trial: no provider fallback. */ private val trial: Boolean = false,
                         /** Explicit sample-only choice; cannot replace a production reading voice. */ audition: Audition? = null) {
    sealed interface Audition {
        data object Phone : Audition
        data class Downloaded(val model: VoiceModel, val speaker: Speaker) : Audition
    }
    init { require(audition == null || trial) }
    enum class State { Starting, Reading, Paused, Over, NoVoice, Failed, Blocked, Stalled }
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
        .setOnAudioFocusChangeListener({ if (it < 0) pause() }, Handler(Looper.getMainLooper())).build()
    private val said = pieces.map { text.substring(it.first, it.last + 1) }
    private val spoken = Locale.forLanguageTag(language).language
    private var voice: Voicing = when (audition) {
        Audition.Phone -> PhoneVoicing(context, said, spoken, sound)
        is Audition.Downloaded -> {
            require(Voices.able && audition.model.speaks(spoken) && audition.speaker.speaks(spoken))
            MadeVoicing(context, said, spoken, sound, audition.model, audition.speaker)
        }
        null -> Voices.picked(context, spoken)?.let { (model, speaker) -> MadeVoicing(context, said, spoken, sound, model, speaker) }
            ?: PhoneVoicing(context, said, spoken, sound)
    }
    private val main = Handler(Looper.getMainLooper())
    private var ticket = 0L
    private var begun = false
    private var prepared = false
    private var preparing = false
    var fallback = false; private set
    val canPause get() = state == State.Reading || state == State.Starting && begun

    private val hears = object : Voicing.Hears {
        override fun ready() { if (!over) { prepared = true; if (state == State.Starting && !begun) go() } }
        override fun started() { if (state == State.Starting && begun) { state = State.Reading; tell(this@ReadAloud) } }
        override fun at(piece: Int, letter: Int, word: Boolean) {
            if (state != State.Reading) return
            this@ReadAloud.piece = piece
            at = pieces[piece].first + letter
            if (word) this@ReadAloud.word()
            tell(this@ReadAloud)
        }
        override fun over() { if (state == State.Reading || state == State.Starting && begun) { at = text.length; end(State.Over) } }
        override fun failed(none: Boolean) { if (!replace()) end(if (none) State.NoVoice else State.Failed) }
        override fun stalled() { end(State.Stalled) }
    }
    // Give the caller ownership of its bar before any immediate failure or service callback can report a result.
    init { main.post {
        if (over) return@post
        if (pieces.isEmpty()) { end(State.Over); return@post }
        authorized { prepare() }
    } }
    private fun authorized(action: () -> Unit) {
        if (trial) action()
        else ticket = Playback.start(context, ready = { if (state == State.Starting) action() }, ended = { failed -> end(if (failed) State.Blocked else State.Over) })
    }
    private fun prepare() { preparing = true; runCatching { voice.prepare(hears) }.onFailure { end(State.Failed) } }

    /** The phone's own voice goes on where a downloaded one can't, as when memory runs short. */
    private fun replace(): Boolean {
        if (trial || over || voice is PhoneVoicing) return false
        runCatching { voice.close() }
        voice = PhoneVoicing(context, said, spoken, sound)
        begun = false; prepared = false; fallback = true
        if (state == State.Reading) state = State.Starting
        tell(this)
        prepare()
        return true
    }

    private fun go() {
        if (!prepared) { state = State.Starting; tell(this); return }
        if (!trial && !Playback.started(ticket)) return
        if (runCatching { audio.requestAudioFocus(focus) }.getOrNull() != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return end(State.Blocked)
        // Synthesis can take time. Do not impersonate spoken words until playback reports actual progress.
        state = State.Starting
        // From the word it was at. A voice that never said where it was starts its sentence again.
        val whole = pieces[piece]
        val letter = if (at in whole) at - whole.first else 0
        if (begun) voice.resume(piece, letter) else { begun = true; voice.go(piece, letter) }
        tell(this)
    }
    fun pause() {
        if (!canPause) return
        state = State.Paused
        voice.pause(); runCatching { audio.abandonAudioFocusRequest(focus) }
        Playback.close(ticket); ticket = 0
        tell(this)
    }
    fun resume() {
        if (state != State.Paused) return
        state = State.Starting; tell(this)
        authorized { go() }
    }
    /** Ends it for good, from any state. Nothing is told after it. */
    fun stop() { if (!over) { state = State.Over; close() } }
    private val over get() = state in setOf(State.Over, State.NoVoice, State.Failed, State.Blocked, State.Stalled)
    private fun end(how: State) { if (over) return; state = how; close(); tell(this) }
    private fun close() {
        if (preparing) runCatching { voice.close() }
        runCatching { audio.abandonAudioFocusRequest(focus) }
        Playback.close(ticket); ticket = 0
    }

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
                if (out.isEmpty() || (start until end).any { text[it].isLetterOrDigit() }) out += start until end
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
