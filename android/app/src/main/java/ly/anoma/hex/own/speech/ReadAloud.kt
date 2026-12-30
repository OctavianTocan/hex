package ly.anoma.hex.own

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.text.BreakIterator
import java.util.Locale

/** Reads a text aloud with a voice that is on the phone. Nothing is kept, and a voice that needs a connection is never used.
 * Android can't pause its speech: a pause stops it, and going on starts again at the word that was being said. */
internal class ReadAloud(context: Context, private val text: String, private val language: String,
                         private val tell: (ReadAloud) -> Unit, /** A word begins at this place. */ private val word: () -> Unit) {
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

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound)
        .setOnAudioFocusChangeListener({ if (it <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause() }, main).build()
    /** Every start has a number, and only the newest one's answers count: Android still reports the one before. */
    private var turn = 0
    private var from = 0
    private val speech: TextToSpeech = TextToSpeech(context.applicationContext) { said -> main.post { ready(said) } }

    private fun ready(said: Int) {
        if (state != State.Starting) return
        if (said != TextToSpeech.SUCCESS) return end(State.Failed)
        val voice = voice() ?: return end(State.NoVoice)
        speech.setAudioAttributes(sound)
        if (speech.setVoice(voice) != TextToSpeech.SUCCESS) return end(State.NoVoice)
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) = mine(id) { piece++; from = 0; if (piece < pieces.size) say() else { at = text.length; end(State.Over) } }
            @Deprecated("Deprecated in Java") override fun onError(id: String) = mine(id) { end(State.Failed) }
            override fun onError(id: String, code: Int) = mine(id) { end(State.Failed) }
            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) = mine(id) {
                at = pieces[piece].first + from + start
                word()
            }
        })
        go()
    }
    private fun mine(id: String, act: () -> Unit) { main.post { if (id == turn.toString() && state == State.Reading) { act(); if (state == State.Reading) tell(this) } } }

    private fun voice(): Voice? {
        val wanted = Locale.forLanguageTag(language).language
        val here = runCatching { speech.voices }.getOrNull().orEmpty().filter {
            it.locale.language == wanted && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }
        val usual = runCatching { speech.defaultVoice }.getOrNull()
        // The one chosen in Android's settings, else one of the phone's own country, else the best.
        return here.firstOrNull { it.name == usual?.name } ?: here.sortedWith(compareByDescending<Voice> { it.locale.country == Locale.getDefault().country }
            .thenByDescending { it.quality }.thenBy { it.latency }.thenBy { it.name }).firstOrNull()
    }

    private fun go() {
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { state = State.Paused; return tell(this) }
        state = State.Reading
        say()
        tell(this)
    }
    private fun say() {
        val whole = pieces.getOrNull(piece) ?: return end(State.Over)
        val part = text.substring(whole.first + from, whole.last + 1)
        turn++
        if (speech.speak(part, TextToSpeech.QUEUE_FLUSH, Bundle(), turn.toString()) != TextToSpeech.SUCCESS) end(State.Failed)
    }

    fun pause() {
        if (state != State.Reading) return
        state = State.Paused; turn++
        speech.stop(); audio.abandonAudioFocusRequest(focus)
        // From the word it was at. A voice that never said where it was starts its sentence again.
        val whole = pieces.getOrNull(piece)
        from = if (whole != null && at in whole) at - whole.first else 0
        tell(this)
    }
    fun resume() { if (state == State.Paused) go() }
    /** Ends it for good, from any state. Nothing is told after it. */
    fun stop() { if (!over) { state = State.Over; close() } }
    private val over get() = state in setOf(State.Over, State.NoVoice, State.Failed)
    private fun end(how: State) { if (over) return; state = how; close(); tell(this) }
    private fun close() { turn++; runCatching { speech.stop(); speech.shutdown() }; audio.abandonAudioFocusRequest(focus) }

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
