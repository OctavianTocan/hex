package ly.anoma.hex.own

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Telegram's TinyASR through libhextiny.so, loaded the first time one of its models is used. [OwnSpeech] calls it, under
 * the speech model's lock. The voice detector and the language listener every pack shares are in the app. */
internal object TinyAsr {
    /** Unpacked weights, the language listener and what a decode needs, beside [OwnSpeech]'s own room. */
    const val MEMORY = 130_000_000L

    /** A session, 0 when a file can't be read. */
    fun open(context: Context, file: File): Long {
        fun asset(name: String) = context.assets.open("tinyasr/$name").use(::unpack)
        return Native.load(file.inputStream().use(::unpack), asset("silero_vad.onnx.gz.bin"), asset("tinylid.bin.gz.bin"))
    }
    private fun unpack(from: InputStream) = GZIPInputStream(from.buffered()).use { it.readBytes() }

    fun decode(session: Long, pcm: ShortArray, count: Int, languages: String, words: List<String>, job: Long): String? =
        Native.decode(session, pcm, count, languages, words.joinToString(", "), job)?.decodeToString()?.let(::join)

    /** Its words as text: "join" marks one written without a space before it, as Chinese is. */
    private fun join(lines: String) = buildString {
        lines.lineSequence().filter { it.isNotEmpty() }.forEach { line ->
            val words = JSONArray(line)
            for (i in 0 until words.length()) {
                val word = words.getJSONObject(i)
                if (isNotEmpty() && !word.optBoolean("join")) append(' ')
                append(word.getString("text"))
            }
        }
    }.trim()

    fun abort(job: Long) = Native.abort(job)
    fun free(session: Long) = Native.free(session)

    private object Native {
        init { System.loadLibrary("hextiny") }
        external fun load(model: ByteArray, voice: ByteArray, language: ByteArray): Long
        external fun free(session: Long)
        external fun abort(job: Long)
        external fun decode(session: Long, pcm: ShortArray, count: Int, languages: String, words: String, job: Long): ByteArray?
    }
}
