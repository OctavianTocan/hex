package ly.anoma.hex.own

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/** Something that can read [ReadAloud]'s pieces, from one of them to the last. Everything here is on the main thread. */
internal interface Voicing {
    interface Hears {
        /** It can begin. */
        fun ready()
        /** Player reports audio has begun, not just synthesized. */
        fun started()
        /** It is at this letter of this piece. [word]: a word begins there. */
        fun at(piece: Int, letter: Int, word: Boolean)
        fun over()
        /** [none]: there is no voice for the language. */
        fun failed(none: Boolean)
        fun stalled()
    }
    fun prepare(hears: Hears)
    /** Begins at this letter of this piece. */
    fun go(piece: Int, letter: Int)
    fun pause()
    /** Goes on after [pause]. [piece] and [letter] are where it was, for a voice that can't hold its place. */
    fun resume(piece: Int, letter: Int)
    fun close()
}

/** Android's own voice, one that needs no connection. It can't be paused: it is stopped, and starts again at the word that was being said. */
internal class PhoneVoicing(context: Context, private val pieces: List<String>, private val language: String, private val sound: AudioAttributes) : Voicing {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var hears: Voicing.Hears
    /** Every start has a number, and only the newest one's answers count: Android still reports the one before. */
    private var turn = 0
    private var piece = 0
    private var from = 0
    private var closed = false
    private val app = context.applicationContext
    private lateinit var speech: TextToSpeech

    override fun prepare(hears: Voicing.Hears) {
        this.hears = hears
        val said = TextToSpeech.OnInitListener { said -> main.post { if (!closed) ready(said) } }
        // h4x is an engine for other apps (TtsService). Where it is the phone's chosen one, ask another, never itself.
        if (Settings.Secure.getString(app.contentResolver, Settings.Secure.TTS_DEFAULT_SYNTH) != app.packageName) speech = TextToSpeech(app, said)
        else {
            val other = app.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0)
                .map { it.serviceInfo }.filter { it.packageName != app.packageName }
                .maxByOrNull { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM }?.packageName
            if (other == null) main.post { if (!closed) hears.failed(true) } else speech = TextToSpeech(app, said, other)
        }
    }
    private fun ready(said: Int) {
        if (said != TextToSpeech.SUCCESS) return hears.failed(false)
        val voice = voice() ?: return hears.failed(true)
        speech.setAudioAttributes(sound)
        if (speech.setVoice(voice) != TextToSpeech.SUCCESS) return hears.failed(true)
        speech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = mine(id) { hears.started() }
            override fun onDone(id: String) = mine(id) { if (++piece < pieces.size) { from = 0; hears.at(piece, 0, false); say() } else hears.over() }
            @Deprecated("Deprecated in Java") override fun onError(id: String) = mine(id) { hears.failed(false) }
            override fun onError(id: String, code: Int) = mine(id) { hears.failed(false) }
            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) = mine(id) { hears.started(); hears.at(piece, from + start, true) }
        })
        hears.ready()
    }
    private fun mine(id: String, act: () -> Unit) { main.post { if (!closed && id == turn.toString()) act() } }

    private fun voice(): Voice? {
        val here = runCatching { speech.voices }.getOrNull().orEmpty().filter {
            it.locale.language == language && !it.name.startsWith(TtsService.PREFIX) && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }
        val usual = runCatching { speech.defaultVoice }.getOrNull()
        // The one chosen in Android's settings, else one of the phone's own country, else the best.
        return here.firstOrNull { it.name == usual?.name } ?: here.sortedWith(compareByDescending<Voice> { it.locale.country == Locale.getDefault().country }
            .thenByDescending { it.quality }.thenBy { it.latency }.thenBy { it.name }).firstOrNull()
    }
    override fun go(piece: Int, letter: Int) { this.piece = piece; from = letter; say() }
    private fun say() {
        val part = pieces[piece].substring(from.coerceIn(0, pieces[piece].length))
        turn++
        if (speech.speak(part, TextToSpeech.QUEUE_FLUSH, Bundle(), turn.toString()) != TextToSpeech.SUCCESS) hears.failed(false)
    }
    override fun pause() { turn++; speech.stop() }
    override fun resume(piece: Int, letter: Int) = go(piece, letter)
    override fun close() { closed = true; turn++; if (::speech.isInitialized) runCatching { speech.stop(); speech.shutdown() } }
}

/** A downloaded voice. The next sentence is made while one plays, as far ahead as the player has room, and a pause holds its place. */
internal class MadeVoicing(context: Context, private val pieces: List<String>, private val language: String, private val sound: AudioAttributes,
                           private val model: VoiceModel, private val speaker: Speaker) : Voicing {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private lateinit var hears: Voicing.Hears

    /** Where a piece begins in the sound, and how long it is once that is known. */
    private class Mark(val piece: Int, val letter: Int, val from: Long) { @Volatile var frames = 0L }
    private val lock = Object()
    @Volatile private var closed = false
    @Volatile private var paused = false
    // Written by the voice's thread, read by the main one, under [lock].
    private var track: AudioTrack? = null
    private val marks = ArrayList<Mark>()
    private var written = 0L
    /** Where the last word ends, once everything is made. */
    private var end = -1L
    private var place = -1
    /** Actual first nonzero PCM sample offset, guarded by [lock]; silence alone never starts the reading UI. */
    private var firstVoiceFrame = -1L
    private var reportedHead = 0L
    private val progress = PlaybackWatch()

    override fun prepare(hears: Voicing.Hears) {
        this.hears = hears
        Voices.run(::fail) {
            if (closed) return@run
            val open = Voices.open(app,model,current={!closed})
            main.post { if (!closed) if (open) hears.ready() else hears.failed(false) }
        }
    }

    override fun go(piece: Int, letter: Int) {
        Voices.run(::fail) { make(piece, letter) }
        main.post(watch)
    }

    /** The voice's thread. */
    private fun make(first: Int, letter: Int) {
        // Another reading may have opened its own voice since.
        if (closed || !Voices.open(app,model,current={!closed})) return fail()
        for (i in first until pieces.size) {
            val from = if (i == first) letter.coerceIn(0, pieces[i].length) else 0
            val text = pieces[i].substring(from).replace(Regex("\\s+"), " ").trim()
            if (text.none { it.isLetterOrDigit() }) continue
            val mark = synchronized(lock) { Mark(i, from, written).also { marks += it } }
            if (model.inOneGo) { if (!inParts(model.parts(text).filter { part -> part.any { it.isLetterOrDigit() } })) return fail() }
            else if (Voices.say(app, text, language, speaker) { samples, rate -> play(samples, rate) } != Voices.Said.Done) return fail()
            synchronized(lock) { mark.frames = written - mark.from }
        }
        if (synchronized(lock) { !PlaybackWatch.spoken(written, firstVoiceFrame) }) return stall()
        val out = synchronized(lock) { end = written; track } ?: return fail()
        // A little silence, so that a short text is enough to begin with and the last word comes out whole. Android's stop()
        // would do that too, but after it nothing can be paused.
        if (!play(ShortArray(out.sampleRate * 3 / 10), out.sampleRate)) fail()
    }
    /** A sentence in several parts. The voice is silent for almost half a second around each, which stays only around the sentence. */
    private fun inParts(parts: List<String>) = parts.withIndex().all { (i, part) ->
        var all = ShortArray(0); var rate = 0
        if (Voices.say(app, part, language, speaker) { samples, its -> all += samples; rate = its; !closed } != Voices.Said.Done) return false
        play(Voices.trimmed(all, rate, part, i == 0, i == parts.lastIndex), rate)
    }
    private fun fail() { main.post { if (!closed) hears.failed(false) } }

    private fun play(samples: ShortArray, rate: Int): Boolean {
        if (samples.isEmpty()) return !closed
        if (synchronized(lock) { firstVoiceFrame < 0L }) {
            val first = samples.indexOfFirst { it != 0.toShort() }
            if (first >= 0) synchronized(lock) { firstVoiceFrame = written + first }
        }
        val out = synchronized(lock) { if (closed) return false; track ?: (runCatching { open(rate) }.getOrNull() ?: return false).also { track = it } }
        if (out.sampleRate != rate) return false
        var at = 0
        val writes = PlaybackWatch()
        while (at < samples.size) {
            synchronized(lock) {
                // A user pause waits without consuming a deadline or busy-looping on a full track.
                while (paused && !closed) { writes.reset(); lock.wait() }
                if (closed) return false
            }
            val took = runCatching { out.write(samples, at, samples.size - at, AudioTrack.WRITE_NON_BLOCKING) }.getOrDefault(AudioTrack.ERROR)
            if (took < 0) return false
            at += took
            if (writes.stalled(SystemClock.elapsedRealtime(), at.toLong(), took == 0)) { stall(); return false }
            synchronized(lock) {
                written += took
                // Full: far enough ahead for now. A pause or close wakes the writer directly.
                if (at < samples.size && !closed) lock.wait(FULL_MS)
            }
        }
        return true
    }
    private fun open(rate: Int): AudioTrack {
        val out = AudioTrack.Builder().setAudioAttributes(sound)
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(rate * 2 * AHEAD).build()
        try {
            check(out.state == AudioTrack.STATE_INITIALIZED)
            out.setStartThresholdInFrames(rate / 4)
            if (!paused) out.play()
            return out
        } catch (e: RuntimeException) { runCatching { out.release() }; throw e }
    }
    private fun stall() { main.post { if (!closed) hears.stalled() } }

    /** Says where the sound is while it actually progresses. While no frames have sounded, do not draw a spoken sentence. */
    private val watch = object : Runnable {
        override fun run() {
            if (closed || paused) return
            var over = false
            var stalled = false
            synchronized(lock) {
                val out = track
                if (out != null) {
                    val head = runCatching { out.playbackHeadPosition.toLong() and 0xffffffffL }.getOrNull()
                    if (head == null) { stalled = true }
                    else {
                        val moved = head > reportedHead
                        if (moved) {
                            reportedHead = head
                            if (PlaybackWatch.spoken(head, firstVoiceFrame)) { hears.started(); marks.lastOrNull { it.from <= head }?.let { tell(it, head) } }
                        }
                        over = end in 0..head
                        val waiting = written > head && (head > 0L || written >= runCatching { out.startThresholdInFrames }.getOrDefault(1) || end >= 0)
                        stalled = !over && progress.stalled(SystemClock.elapsedRealtime(), head, waiting)
                    }
                }
            }
            if (stalled) hears.stalled() else if (over) hears.over() else main.postDelayed(this, WATCH_MS)
        }
    }
    /** The word it is at, going by how much of the sentence has sounded: these voices don't say where they are. */
    private fun tell(mark: Mark, head: Long) {
        val text = pieces[mark.piece]
        val letters = text.length - mark.letter
        val frames = if (mark.frames > 0) mark.frames else maxOf(written - mark.from, letters * (track?.sampleRate ?: 24000).toLong() / LETTERS)
        val about = mark.letter + (letters * (head - mark.from) / frames.coerceAtLeast(1)).toInt().coerceIn(0, letters)
        var word = about.coerceAtMost(text.length)
        while (word > mark.letter && !text[word - 1].isWhitespace()) word--
        val now = mark.piece * 100_000 + word
        if (now == place) return
        place = now
        hears.at(mark.piece, word, true)
    }

    override fun pause() {
        paused = true; main.removeCallbacks(watch); progress.reset()
        synchronized(lock) { runCatching { track?.pause() }; lock.notifyAll() }
    }
    override fun resume(piece: Int, letter: Int) {
        paused = false
        val playing = synchronized(lock) { runCatching { track?.play() }.isSuccess.also { lock.notifyAll() } }
        if (playing) main.post(watch) else stall()
    }
    override fun close() {
        if (closed) return
        closed = true
        main.removeCallbacks(watch)
        synchronized(lock) { track?.let { runCatching { it.pause(); it.flush() }; runCatching { it.release() } }; track = null; lock.notifyAll() }
        Voices.rest()
    }
    private companion object {
        /** Seconds of sound made ahead at most. */
        const val AHEAD = 12
        const val FULL_MS = 60L
        const val WATCH_MS = 40L
        /** Letters said in a second, about, until a sentence's length is known. */
        const val LETTERS = 15
    }
}
