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
    /** What the files of the models with a language model in them call their design. */
    private val LARGE = listOf("qwen3_asr", "canary_qwen", "granite_speech", "voxtral")
    /** Models it couldn't run, in this version of the app. */
    private const val REFUSED = "refused"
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
    fun broken(context: Context) = kept(context).getInt(LOST, 0) >= 2

    /** [model]: its id, or the name of one of Hex's own files. */
    fun runs(context: Context, model: String) = offered && instead(context, model) == null
    /** Why the older engine has [model] now, null while this one does. Whether there is the memory only shows when it opens. */
    fun instead(context: Context, model: String) = when {
        !on(context) -> Instead.Off
        broken(context) -> Instead.Ended
        mark(model) in refused(context) -> Instead.Failed
        else -> null
    }
    /** After the name of a model that an older engine has. */
    fun older(context: Context, model: String, short: Boolean) = if (!offered) "" else " · older engine: " +
        (instead(context, model) ?: if (short) Instead.Memory else Instead.Failed).why
    private fun refused(context: Context) = kept(context).getStringSet(REFUSED, null).orEmpty()
    private fun mark(model: String) = "${BuildConfig.VERSION_CODE} $model"
    fun refuse(context: Context, model: String) = kept(context).edit { putStringSet(REFUSED, refused(context).filter { it.startsWith("${BuildConfig.VERSION_CODE} ") }.toSet() + mark(model)) }

    /** Marks it as being at work, so that an end of the app on the way is noticed the next time. */
    private inline fun <T> watched(context: Context, work: () -> T): T {
        val kept = kept(context)
        val before = kept.getInt(LOST, 0)
        // An end at its very first step would come before Android has written this on its own.
        kept.edit(commit = !proved) { putInt(LOST, before + 1) }
        val made = work()
        // Loading proves little; only words do.
        if (made is String) proved = true
        kept.edit { if (made is String) remove(LOST) else putInt(LOST, before) }
        return made
    }

    /** Whether there is the memory to open [file] now. For Whisper it takes more than whisper.cpp does, 649 MB for Whisper Small
     * against 380, and for the models with a language model in them, which transcribe.cpp leaves in their file, up to 1.3 times the file;
     * the others take about as much as before, and what they need is asked before this. */
    fun room(context: Context, file: File): Boolean {
        val start = ByteArray(4096).also { bytes -> file.inputStream().use { it.read(bytes) } }.toString(Charsets.ISO_8859_1)
        return when {
            start.startsWith("lmgg") || "whisper" in start -> OwnSpeech.roomFor(context, file.length() * 11 / 5 + 230_000_000)
            LARGE.any { it in start } -> OwnSpeech.roomFor(context, file.length() * 13 / 10 + 250_000_000)
            else -> true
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
        val told = listOf(language.orEmpty(), among.joinToString(","), english, if (times) "times" else "") + words.map { it.replace('\n', ' ') }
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
    Off("Blood STT is off"), Ended("Blood STT ended the app twice"),
    Failed("Blood STT failed with this model"), Memory("too little memory for Blood STT")
}
