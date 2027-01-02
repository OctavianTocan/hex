package ly.anoma.hex.own

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** h4x's downloaded voices for other apps, as one of Android's speech engines. Only a voice that is wholly on the phone is
 * offered, and nothing here ever asks another engine: the phone's chosen engine may be this one. */
class TtsService : TextToSpeechService() {
    private class Offer(val name: String, val model: VoiceModel, val speaker: Speaker, val language: String)
    private class Job { @Volatile var stopped = false; @Volatile var begun = false }
    private sealed interface Part {
        /** Sound for the letters of the request from [from] until [to]. */
        class Sound(val samples: ShortArray, val rate: Int, val from: Int, val to: Int) : Part
        class End(val failed: Boolean) : Part
    }
    @Volatile private var current: Job? = null

    private fun offers(): List<Offer> = if (!Voices.able) emptyList() else Voices.all(this).flatMap { model ->
        model.speakers.filter { Voices.here(this, model, it) }.flatMap { speaker ->
            model.languages.filter(speaker::speaks).map { Offer("$PREFIX$it-${model.id}-${speaker.id}", model, speaker, it) }
        }
    }
    /** Android names a language by three letters, our list by two. */
    private fun matches(language: String, asked: String?) =
        language == asked || runCatching { Locale(language).isO3Language == asked }.getOrDefault(false)
    /** The one picked in h4x for this language, else the first that is here. */
    private fun usual(language: String?): Offer? {
        val here = offers().filter { matches(it.language, language) }
        val picked = here.firstOrNull()?.let { Voices.picked(this, it.language) }
        return here.firstOrNull { it.model.id == picked?.first?.id && it.speaker.id == picked.second.id } ?: here.firstOrNull()
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?) =
        if (usual(lang) != null) TextToSpeech.LANG_AVAILABLE else TextToSpeech.LANG_NOT_SUPPORTED
    override fun onLoadLanguage(lang: String?, country: String?, variant: String?) = onIsLanguageAvailable(lang, country, variant)
    override fun onGetLanguage(): Array<String> {
        val mine = Locale.getDefault()
        val language = if (usual(mine.language) != null) mine else Locale.ENGLISH
        return arrayOf(runCatching { language.isO3Language }.getOrDefault("eng"), "", "")
    }
    override fun onGetVoices(): MutableList<Voice> = offers().map {
        Voice(it.name, Locale(it.language), Voice.QUALITY_HIGH, Voice.LATENCY_HIGH, false, emptySet())
    }.toMutableList()
    override fun onIsValidVoiceName(name: String?) = if (offers().any { it.name == name }) TextToSpeech.SUCCESS else TextToSpeech.ERROR
    override fun onLoadVoice(name: String?) = onIsValidVoiceName(name)
    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? = usual(lang)?.name

    override fun onStop() { current?.stopped = true }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        val job = Job().also { current = it }
        val offer = offers().firstOrNull { it.name == request.voiceName } ?: usual(request.language)
            ?: return fail(callback, TextToSpeech.ERROR_NOT_INSTALLED_YET)
        val text = request.charSequenceText.toString()
        val made = LinkedBlockingQueue<Part>()
        Voices.run({ made.put(Part.End(true)) }) { make(job, offer, text, request.speechRate / 100f, made) }
        var rate = 0
        var frames = 0
        var waited = 0L
        while (!job.stopped) {
            val part = made.poll(WAIT_MS, TimeUnit.MILLISECONDS)
            if (part == null) {
                // The voice's one thread can be held by h4x's own paused reading: don't keep the caller forever.
                waited += WAIT_MS
                if (!job.begun && waited >= BUSY_MS) { job.stopped = true; return fail(callback, TextToSpeech.ERROR_SERVICE) }
                continue
            }
            if (part is Part.End) {
                if (part.failed) return fail(callback, TextToSpeech.ERROR_SYNTHESIS)
                break
            }
            part as Part.Sound
            if (rate == 0) {
                rate = part.rate
                if (callback.start(rate, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) break
            } else if (rate != part.rate) return fail(callback, TextToSpeech.ERROR_SYNTHESIS)
            // These voices don't say where they are, so a word's time is its share of the letters, as in h4x's own reading.
            for (word in WORD.findAll(text.substring(part.from, part.to))) {
                val at = frames + (part.samples.size.toLong() * word.range.first / (part.to - part.from)).toInt()
                callback.rangeStart(at, part.from + word.range.first, part.from + word.range.last + 1)
            }
            if (!send(part.samples, callback)) break
            frames += part.samples.size
        }
        // Whatever ended the loop, a voice still being made stops.
        val stopped = job.stopped
        job.stopped = true
        if (rate == 0 && !stopped) callback.start(SILENT_RATE, AudioFormat.ENCODING_PCM_16BIT, 1)
        callback.done()
    }

    /** Android tells the caller of an error only once the request is also done. */
    private fun fail(callback: SynthesisCallback, error: Int) { callback.error(error); callback.done() }

    private fun send(samples: ShortArray, callback: SynthesisCallback): Boolean {
        val bytes = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(samples) }.array()
        var at = 0
        while (at < bytes.size) {
            val size = minOf(bytes.size - at, callback.maxBufferSize)
            if (callback.audioAvailable(bytes, at, size) != TextToSpeech.SUCCESS) return false
            at += size
        }
        return true
    }

    /** The voice's thread. A sentence at a time, or a breath at a time for a voice that makes it in one go. */
    private fun make(job: Job, offer: Offer, text: String, speed: Float, made: LinkedBlockingQueue<Part>) {
        job.begun = true
        if (job.stopped) return
        try {
            val model = offer.model
            if (!Voices.open(applicationContext,model,current={!job.stopped})) { made.put(Part.End(true)); return }
            // Only these families can be told how fast to talk. Supertonic's own pace is 1.05.
            val pace = if (speed == 1f || model.family !in PACED) 0f else if (model.family == "supertonic") speed * 1.05f else speed
            for (piece in ReadAloud.pieces(text)) {
                // Line breaks become spaces, letter for letter, so that places stay those of the request.
                val sentence = text.substring(piece.first, piece.last + 1).replace(SPACE, " ")
                var next = 0
                val parts = model.parts(sentence.trim())
                for ((i, part) in parts.withIndex()) {
                    val from = sentence.indexOf(part, next).coerceAtLeast(next)
                    next = from + part.length
                    if (part.none { it.isLetterOrDigit() }) continue
                    var all = ShortArray(0)
                    var rate = 0
                    val said = Voices.say(applicationContext, part.replace(SPACES, " "), offer.language, offer.speaker, pace) { samples, its ->
                        all += samples; rate = its; !job.stopped
                    }
                    if (job.stopped) return
                    if (said != Voices.Said.Done) { made.put(Part.End(true)); return }
                    if (model.inOneGo) all = Voices.trimmed(all, rate, part, i == 0, i == parts.lastIndex)
                    if (all.isNotEmpty()) made.put(Part.Sound(all, rate, piece.first + from, piece.first + next))
                }
            }
            made.put(Part.End(false))
        } finally {
            Voices.rest()
        }
    }

    internal companion object {
        /** Every voice's name begins with this, so that h4x's own reading can tell them from another engine's. */
        const val PREFIX = "h4x-"
        private const val WAIT_MS = 100L
        private const val BUSY_MS = 10_000L
        private const val SILENT_RATE = 24_000
        private val PACED = setOf("kokoro_tts", "kitten_tts", "supertonic", "tiny_voca", "sanotts")
        private val WORD = Regex("\\S+")
        private val SPACE = Regex("\\s")
        private val SPACES = Regex(" +")
    }
}
