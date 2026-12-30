package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import ly.anoma.hex.BuildConfig
import java.io.File
import java.util.zip.GZIPInputStream

/** Blood STT through libhexears.so, for Hex's own models and those that would run on transcribe.cpp, while its switch is on. A
 * file it can't read and a recording it fails at go to the engine they had before. [OwnSpeech] and SpeechModel call it, under
 * the speech model's lock, and only one of them has a session at a time. */
internal object Ears {
    private const val ON = "on"
    /** Times it was at work when the app ended, one after another. */
    private const val LOST = "lost"
    /** Models it couldn't run, in this version of the app. */
    private const val REFUSED = "refused"
    private var shown by mutableStateOf<Boolean?>(null)

    private fun kept(context: Context) = context.getSharedPreferences("own-ears", Context.MODE_PRIVATE)

    /** The app has it (scripts/own/ears.sh) and the processor can run it. */
    val offered get() = BuildConfig.EARS && Language.able
    fun on(context: Context) = shown ?: kept(context).getBoolean(ON, false).also { shown = it }
    fun choose(context: Context, on: Boolean) {
        kept(context).edit { clear(); putBoolean(ON, on) }
        shown = on
    }
    /** After two such ends in a row it is left alone until somebody switches it on again. */
    fun broken(context: Context) = kept(context).getInt(LOST, 0) >= 2

    /** [model]: its id, or the name of one of Hex's own files. */
    fun runs(context: Context, model: String) = offered && on(context) && !broken(context) && mark(model) !in refused(context)
    private fun refused(context: Context) = kept(context).getStringSet(REFUSED, null).orEmpty()
    private fun mark(model: String) = "${BuildConfig.VERSION_CODE} $model"
    fun refuse(context: Context, model: String) = kept(context).edit { putStringSet(REFUSED, refused(context) + mark(model)) }

    /** Marks it as being at work, so that an end of the app on the way is noticed the next time. */
    private inline fun <T> watched(context: Context, work: () -> T): T {
        val kept = kept(context)
        val before = kept.getInt(LOST, 0)
        kept.edit { putInt(LOST, before + 1) }
        val made = work()
        // Loading proves little; only words do.
        kept.edit { if (made is String) remove(LOST) else putInt(LOST, before) }
        return made
    }

    /** A session, 0 when it can't run this file. */
    fun open(context: Context, file: File, threads: Int): Long = watched(context) {
        val voice = context.assets.open("tinyasr/silero_vad.onnx.gz.bin").use { from -> GZIPInputStream(from.buffered()).use { it.readBytes() } }
        Native.open(file.path.encodeToByteArray(), voice, threads)
    }

    /** [among]: the languages to choose among when [language] is not given, the likeliest first. [english]: the one to write in
     * English, "*" for any. [times]: when each word was said comes after the text, as from Parakeet.decode. */
    fun decode(context: Context, session: Long, pcm: ShortArray, count: Int, language: String?, among: List<String>, words: List<String>, job: Long,
               english: String = "", times: Boolean = false): String? {
        val told = listOf(language.orEmpty(), among.joinToString(","), english, if (times) "times" else "") + words.map { it.replace('\n', ' ') }
        return watched(context) { Native.decode(session, pcm, count, told.joinToString("\n").encodeToByteArray(), job)?.decodeToString()?.trim() }
    }

    fun abort(job: Long) = Native.cancel(job)
    fun free(session: Long) = Native.close(session)

    private object Native {
        init { System.loadLibrary("hexears") }
        external fun open(path: ByteArray, vad: ByteArray, threads: Int): Long
        external fun close(session: Long)
        external fun cancel(job: Long)
        external fun decode(session: Long, pcm: ShortArray, count: Int, told: ByteArray, job: Long): ByteArray?
    }
}
