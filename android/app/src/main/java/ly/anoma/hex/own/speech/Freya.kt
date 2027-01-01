package ly.anoma.hex.own

import android.content.Context
import java.io.File
import java.io.IOException
import ly.anoma.hex.speech.SpokenNumbers

/** Freya's Miskal, a very small model for English, through libhexfreya.so, loaded the first time it is used. [OwnSpeech] calls it,
 * under the speech model's lock. Its word pieces and its language model are in the app. */
internal object Freya {
    /** Its three files, unpacked, and what a decode needs, beside [OwnSpeech]'s own room. */
    const val MEMORY = 60_000_000L

    /** A session, 0 when a file can't be read. */
    fun open(context: Context, file: File): Long {
        val (pieces, language) = try { beside(context, LeanSpeechAssets.pieces) to beside(context, LeanSpeechAssets.language) } catch (_: IOException) { return 0 }
        return Native.load(file.path.encodeToByteArray(), pieces, language)
    }

    /** Its engine reads files, so the ones in the app are written out once for each version of it. */
    private fun beside(context:Context,asset:LeanSpeechAssets.Asset):ByteArray{
        if(!asset.bundled(context))return asset.local(context)?.path?.encodeToByteArray()?:throw IOException("Speech support file missing")
        val name=asset.path.substringAfterLast('/')
        val folder = File(context.noBackupFilesDir, "freya").apply { mkdirs() }
        val file = File(folder, "${context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode}-$name")
        if (!file.isFile) {
            folder.listFiles().orEmpty().filter { it.name.endsWith(name) || it.name.endsWith(".part") }.forEach(File::delete)
            val part = File(folder, "$name.part")
            context.assets.open("freya/$name").use { from -> part.outputStream().use(from::copyTo) }
            if (!part.renameTo(file)) throw IOException()
        }
        return file.path.encodeToByteArray()
    }

    /** It writes small letters and every number as a word; capitals and the last full stop come with Hex's formatting. */
    fun decode(session: Long, pcm: ShortArray, count: Int, words: List<String>, job: Long): String? =
        Native.decode(session, pcm, count, job)?.decodeToString()?.trim()?.let { SpokenNumbers.digits(it, words) }

    fun abort(job: Long) = Native.abort(job)
    fun free(session: Long) = Native.free(session)

    private object Native {
        init { System.loadLibrary("hexfreya") }
        external fun load(model: ByteArray, pieces: ByteArray, language: ByteArray): Long
        external fun free(session: Long)
        external fun abort(job: Long)
        external fun decode(session: Long, pcm: ShortArray, count: Int, job: Long): ByteArray?
    }
}
