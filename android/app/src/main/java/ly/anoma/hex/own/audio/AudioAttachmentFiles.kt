package ly.anoma.hex.own

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.nio.ByteBuffer
import ly.anoma.hex.R

/** Completed local AAC segments survive a pause, failed join, or review after the editor closes. Only a deliberate
 * handoff copies them into FileProvider's exported cache directory. No raw microphone or draft path is shared. */
internal object AudioAttachmentFiles {
    const val MIME = "audio/mp4"
    private const val KEEP_MS = 24 * 60 * 60 * 1000L
    private val filename = Regex("voice-([0-9a-f-]{36})(?:-part-[0-9]+)?\\.m4a")
    private fun draftRoot(context: Context) = File(context.cacheDir, "voice-attachment-drafts").apply { mkdirs() }
    private fun outputRoot(context: Context) = File(context.cacheDir, "voice-attachments").apply { mkdirs() }
    fun part(context: Context, id: String, index: Int) = File(draftRoot(context), "voice-$id-part-$index.partial")
    fun completed(part: File): File? = File(part.parentFile, part.name.removeSuffix(".partial") + ".m4a")
        .takeIf { part.length() > 0 && part.renameTo(it) }
    fun sweep(context: Context) {
        val older = System.currentTimeMillis() - KEEP_MS
        for (root in listOf(draftRoot(context), outputRoot(context))) root.listFiles()?.filter { it.isFile && it.lastModified() < older }?.forEach(File::delete)
    }
    fun recover(context: Context): List<File> {
        sweep(context)
        val groups = draftRoot(context).listFiles().orEmpty().filter { it.isFile && it.length() > 0 && filename.matches(it.name) }
            .groupBy { filename.matchEntire(it.name)!!.groupValues[1] }
        val latest = groups.values.maxByOrNull { list -> list.maxOf { it.lastModified() } }.orEmpty()
        val joined = latest.firstOrNull { !it.name.contains("-part-") }
        return if (joined != null) { latest.filter { it != joined }.forEach(File::delete); listOf(joined) } else latest.sortedBy { it.name.substringAfterLast("-part-").substringBefore('.').toIntOrNull() ?: 0 }
    }
    fun join(context: Context, id: String, parts: List<File>): List<File> {
        if (parts.size < 2) return parts
        val pending = File(draftRoot(context), "voice-$id-joined.partial")
        val final = File(draftRoot(context), "voice-$id.m4a")
        val result = runCatching {
            var muxer: MediaMuxer? = null; var begun = false; var track = -1; var offset = 0L; var last = -1L
            val buffer = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            try {
                muxer = MediaMuxer(pending.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                for (part in parts) {
                    val extractor = MediaExtractor()
                    try {
                        extractor.setDataSource(part.absolutePath)
                        val selected = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                        val format = extractor.getTrackFormat(selected)
                        check(format.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC)
                        check(format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == 44100 && format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1)
                        if (!begun) { track = muxer.addTrack(format); muxer.start(); begun = true }
                        extractor.selectTrack(selected)
                        var first = -1L
                        while (extractor.sampleTrackIndex >= 0) {
                            buffer.clear(); val bytes = extractor.readSampleData(buffer, 0)
                            if (bytes < 0) break
                            val raw = extractor.sampleTime; if (first < 0) first = raw
                            val pts = (offset + (raw - first).coerceAtLeast(0)).coerceAtLeast(last + 1)
                            val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                            info.set(0, bytes, pts, flags)
                            muxer.writeSampleData(track, buffer, info); last = pts
                            if (!extractor.advance()) break
                        }
                        check(first >= 0); offset = last + 1_024_000_000L / 44100L
                    } finally { extractor.release() }
                }
                check(begun && last >= 0); muxer.stop(); begun = false
            } finally { if (begun) runCatching { muxer?.stop() }; muxer?.release() }
            check(pending.length() > 0 && pending.renameTo(final)); final
        }.getOrNull()
        if (result == null) { pending.delete(); return parts }
        parts.forEach(File::delete); return listOf(result)
    }
    data class Export(val files: List<File>, val uris: List<Uri>) {
        fun drop() = files.forEach(File::delete)
        fun shareIntent(context: Context): Intent {
            val label = context.getString(R.string.audio_attachment)
            return Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(MIME).apply {
                if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.first()) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                clipData = ClipData.newUri(context.contentResolver, label, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
    fun export(context: Context, take: AudioAttachmentLink.Take): Export? {
        if (take.files.isEmpty()) return null
        val copies = mutableListOf<File>()
        return runCatching {
            val root = outputRoot(context)
            for (file in take.files) { check(filename.matches(file.name) && file.parentFile == draftRoot(context));
                val copy = File(root, "${java.util.UUID.randomUUID()}-${file.name}"); file.copyTo(copy); copies += copy }
            Export(copies, copies.map { FileProvider.getUriForFile(context, "${context.packageName}.words", it) })
        }.getOrElse { copies.forEach(File::delete); null }
    }
}
