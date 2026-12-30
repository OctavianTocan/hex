package ly.anoma.hex.own

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import ly.anoma.hex.speech.LocalSpeech
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechModel
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.SpokenText

/** Tells the people of a finished meeting apart, on this phone, when somebody asks: NVIDIA's Nemotron 3 Diarization says who
 * speaks when, then every turn is written down by itself. It knows voices only within one recording and keeps nothing of them:
 * the numbers mean nothing in another meeting. */
internal object MeetingSpeakers {
    /** OpenMDW 1.1, as handy-computer converted it for transcribe.cpp. */
    val store = ModelStore("nemotron-3-diarization", 108_664_384L, "8bb6dbb3de10c94f2b413e83e0219f6a7c4a86e3a9be3074e2b46e17b9770028",
        "https://huggingface.co/handy-computer/Nemotron-3-Diarization-gguf/resolve/dfb4385f5adcd8a108821404b787dbf3835b4590/Nemotron-3-Diarization-Q8_0.gguf",
        "gguf", wifiFirst = true)
    private const val PIECE = MeetingRules.RATE * 10

    /** The turns with their words, or null when it didn't work. [step] hears how far it is, 0 to 1. Leaving the screen ends it. */
    suspend fun label(context: Context, sound: File, step: (Float) -> Unit): List<MeetingRules.Turn>? = withContext(Dispatchers.IO) {
        val model = store.verified(context) ?: return@withContext null
        val job = coroutineContext.job
        val made = File(context.cacheDir, "meeting-sound.wav")
        try {
            val wav = if (sound.extension == "wav") sound else made.takeIf { MeetingSound.expand(sound, it) { job.isActive } } ?: return@withContext null
            RandomAccessFile(wav, "r").use { file ->
                val samples = (file.length() - MeetingRules.HEADER) / 2
                // Its memory is needed twice over otherwise.
                SpeechModel.releaseNow()
                val found = find(file, samples, model) { if (job.isActive) { step(it * FINDING); true } else false } ?: return@withContext null
                val speech = LocalSpeech(context.applicationContext)
                val options = SpeechPreferences(context).options(false)
                val turns = MeetingRules.turns(found)
                turns.mapIndexedNotNull { i, turn ->
                    if (!isActive) return@withContext null
                    val from = (turn.from * MeetingRules.RATE / 1000).coerceIn(0, samples); val to = (turn.to * MeetingRules.RATE / 1000).coerceIn(from, samples)
                    if (to == from) return@mapIndexedNotNull null
                    val pcm = read(file, from, to).let { if (it.size < MeetingRules.RATE) it.copyOf(MeetingRules.RATE) else it }
                    val heard = runCatching { speech.decode(pcm, pcm.size, options) }.getOrElse { return@withContext null }
                    val text = SpokenText.format(heard.text ?: return@withContext null, heard.spoken?.let(options::writtenIn) ?: options)
                    step(FINDING + (1 - FINDING) * (i + 1) / turns.size)
                    turn.copy(text = text)
                }.filter { !it.text.isNullOrBlank() }
            }
        } catch (_: java.io.IOException) { null
        } finally { made.delete(); SpeechModel.releaseSoon() }
    }

    private fun find(file: RandomAccessFile, samples: Long, model: File, go: (Float) -> Boolean): List<MeetingRules.Turn>? {
        val handle = try { Native.open(model.absolutePath, SpeechModel.threads) } catch (_: LinkageError) { 0L }
        if (handle == 0L) return null
        try {
            var at = 0L
            while (at < samples) {
                if (!go(at.toFloat() / samples)) return null
                val to = minOf(samples, at + PIECE)
                val pcm = read(file, at, to)
                if (!Native.feed(handle, pcm, pcm.size)) return null
                at = to
            }
            val said = Native.turns(handle) ?: return null
            return said.toList().chunked(3).map { (from, to, who) -> MeetingRules.Turn(from, to, who.toInt()) }
        } finally { Native.free(handle) }
    }
    private fun read(file: RandomAccessFile, from: Long, to: Long): ShortArray {
        val bytes = ByteArray(((to - from) * 2).toInt())
        file.seek(MeetingRules.HEADER + from * 2); file.readFully(bytes)
        return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }
    private const val FINDING = .3f

    private object Native {
        init { System.loadLibrary("hexenglish") }
        external fun open(file: String, threads: Int): Long
        external fun feed(handle: Long, pcm: ShortArray, count: Int): Boolean
        external fun turns(handle: Long): LongArray?
        external fun free(handle: Long)
    }
}
