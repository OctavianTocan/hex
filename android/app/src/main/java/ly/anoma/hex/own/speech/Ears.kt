package ly.anoma.hex.own

import android.content.Context
import android.content.res.AssetManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.speech.SpeechModel
import java.io.File
import java.util.zip.GZIPInputStream

/** Blood STT through libhexears.so: what turns speech into text, for Hex's own models and the downloaded ones. For now the engine
 * a model had before, whisper.cpp or transcribe.cpp, steps in where this one can't ([Instead]); those go once nothing needs them.
 * TinyASR's have no other.
 * [OwnSpeech] and SpeechModel call it, under the speech model's lock, and only one of them has a session at a time. */
internal object Ears {
    private const val ON = "on"
    /** What the files of TinyASR's packs end with. */
    const val TINY = "tzf.gz"
    /** What one of them needs beside [OwnSpeech]'s own room: its weights, the listener for languages and a decode. */
    const val TINY_MEMORY = 170_000_000L
    /** Times it was at work when the app ended, one after another. */
    private const val LOST = "lost ${BuildConfig.VERSION_CODE}"
    /** Free memory below which a long recording is heard piece after piece, not four at a time, which takes up to 450 MB more. */
    private const val PLENTY = 500_000_000L
    /** Models it couldn't run, in this version of the app. */
    private const val REFUSED = "refused"
    private const val LOST_VERSION = "lost-version"
    /** It wrote something since the app started, so it won't end the app at its first step. */
    private var proved = false
    private var shown by mutableStateOf<Boolean?>(null)

    private fun kept(context: Context) = context.getSharedPreferences("own-ears", Context.MODE_PRIVATE)

    /** The app has it (scripts/own/ears.sh) and the processor can run it. */
    val offered get() = BuildConfig.EARS && Language.able
    fun on(context: Context) = shown ?: kept(context).getBoolean(ON, true).also { shown = it }
    fun choose(context: Context, on: Boolean) {
        kept(context).edit { clear(); putBoolean(ON, on) }
        shown = on
    }
    /** After two such ends in a row it is left alone until the next version, or until somebody switches it on again. */
    fun broken(context: Context) = ends(kept(context)) >= 2
    private fun ends(saved: android.content.SharedPreferences) =
        ly.anoma.hex.speech.Recovery.ends(BuildConfig.VERSION_CODE, saved.getInt(LOST_VERSION, -1), saved.getInt(LOST, 0))

    /** [model]: its id, or the name of one of Hex's own files. */
    fun runs(context: Context, model: String) = offered && instead(context, model) == null
    /** Why the older engine has [model] now, null while this one does. */
    fun instead(context: Context, model: String) = when {
        !BuildConfig.EARS -> Instead.NotIncluded
        !Language.able -> Instead.Unsupported
        !on(context) -> Instead.Off
        broken(context) -> Instead.Ended
        mark(model) in refused(context) -> Instead.Failed
        else -> null
    }
    /** After the name of a model that an older engine has. */
    fun older(context: Context, model: String) = " · older engine: " + (instead(context, model) ?: Instead.Failed).why
    private fun refused(context: Context) = kept(context).getStringSet(REFUSED, null).orEmpty()
    private fun mark(model: String) = "${BuildConfig.VERSION_CODE} $model"
    fun refuse(context: Context, model: String) = kept(context).edit { putStringSet(REFUSED, refused(context).filter { it.startsWith("${BuildConfig.VERSION_CODE} ") }.toSet() + mark(model)) }

    /** Marks it as being at work, so that an end of the app on the way is noticed the next time. */
    private inline fun <T> watched(context: Context, work: () -> T): T {
        val kept = kept(context)
        val before = ends(kept)
        // A terminated process cannot finish this marker. A caught load/decode failure can.
        kept.edit(commit = !proved) { putInt(LOST_VERSION, BuildConfig.VERSION_CODE); putInt(LOST, minOf(2, before + 1)) }
        var decoded = false
        try {
            return work().also { if (it is String) { proved = true; decoded = true } }
        } finally {
            kept.edit { if (decoded || before == 0) remove(LOST) else putInt(LOST, before) }
        }
    }

    /** A session, 0 when it can't run this file. */
    fun open(context: Context, file: File, threads: Int) = open(context, file.path, null, threads)
    /** Whisper Tiny, which comes with the app. */
    fun openBundled(context: Context, threads: Int) = open(context, "whisper-tiny.bin", context.assets, threads)

    /** [assets]: where the file [path] is, or null for one that isn't in the app. */
    private fun open(context: Context, path: String, assets: AssetManager?, threads: Int): Long = watched(context) {
        fun unpacked(name: String) = context.assets.open("tinyasr/$name.gz.bin").use { from -> GZIPInputStream(from.buffered()).use { it.readBytes() } }
        // TinyASR hears one language at a time, so it asks which one is spoken. The larger models ask whether it is a voice or music, for
        // which a Whisper makes words up.
        val more = if (path.endsWith(TINY)) unpacked("tinylid.bin") else context.assets.open("ears/firered-vad.gguf").use { it.readBytes() }
        Native.open(path.encodeToByteArray(), assets, unpacked("silero_vad.onnx"), more, threads, SpeechModel.poolMask)
    }

    /** [among]: the languages to choose among when [language] is not given, the likeliest first. [english]: the one to write in
     * English, "*" for any. [times]: when each word was said comes after the text, as from Parakeet.decode. */
    fun decode(context: Context, session: Long, pcm: ShortArray, count: Int, language: String?, among: List<String>, words: List<String>, job: Long,
               english: String = "", times: Boolean = false): String? {
        val how = listOfNotNull("times".takeIf { times }, "spare".takeIf { !OwnSpeech.roomFor(context, PLENTY) }).joinToString(" ")
        val told = listOf(language.orEmpty(), among.joinToString(","), english, how) + words.map { it.replace('\n', ' ') }
        return watched(context) { Native.decode(session, pcm, count, told.joinToString("\n").encodeToByteArray(), job)?.decodeToString()?.trim() }
    }

    fun abort(job: Long) = Native.cancel(job)
    fun free(session: Long) = Native.close(session)

    private object Native {
        init { System.loadLibrary("hexears") }
        external fun open(path: ByteArray, assets: AssetManager?, vad: ByteArray, more: ByteArray, threads: Int, cores: Long): Long
        external fun close(session: Long)
        external fun cancel(job: Long)
        external fun decode(session: Long, pcm: ShortArray, count: Int, told: ByteArray, job: Long): ByteArray?
    }
}

/** Why an older engine wrote a dictation, or would. */
internal enum class Instead(val why: String) {
    NotIncluded("Blood STT is not included in this build"), Unsupported("this processor cannot run Blood STT"),
    Off("Blood STT is off"), Ended("Blood STT ended the app twice"),
    Failed("Blood STT failed with this model")
}
