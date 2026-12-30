package ly.anoma.hex.own

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.RandomAccessFile

/** Makes a finished meeting's sound about eight times smaller: AAC in an .m4a, which every phone and computer plays. */
internal object MeetingSound {
    private const val BITS = 32_000
    private const val WAIT_US = 10_000L

    /** Writes [to] from [wav] and returns whether all of it is there. [wav] is never touched, and [to] only exists once it is
     * whole. [go] says whether there is still time. */
    fun shrink(wav: File, to: File, go: () -> Boolean): Boolean {
        val part = File(to.path + ".part")
        part.delete()
        val samples = (wav.length() - MeetingRules.HEADER) / 2
        if (samples <= 0) return false
        val whole = try { encode(wav, part, samples, go) } catch (_: Exception) { false }
        if (whole && part.renameTo(to)) return true
        part.delete()
        return false
    }

    private fun encode(wav: File, part: File, samples: Long, go: () -> Boolean): Boolean {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, MeetingRules.RATE, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, BITS)
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        var started = false
        var last = -1L
        var ended = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val out = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            RandomAccessFile(wav, "r").use { file ->
                file.seek(MeetingRules.HEADER)
                val info = MediaCodec.BufferInfo()
                var read = 0L
                var fed = false
                var track = -1
                while (!ended) {
                    if (!go()) return false
                    if (!fed) {
                        val slot = codec.dequeueInputBuffer(WAIT_US)
                        if (slot >= 0) {
                            val buffer = codec.getInputBuffer(slot)!!
                            val bytes = minOf(buffer.remaining().toLong() / 2, samples - read).toInt() * 2
                            val time = read * 1_000_000 / MeetingRules.RATE
                            if (bytes > 0) { val some = ByteArray(bytes); file.readFully(some); buffer.put(some); read += bytes / 2 }
                            fed = read >= samples
                            codec.queueInputBuffer(slot, 0, bytes, time, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        }
                    }
                    val slot = codec.dequeueOutputBuffer(info, WAIT_US)
                    if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = out.addTrack(codec.outputFormat); out.start(); started = true }
                    else if (slot >= 0) {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            out.writeSampleData(track, codec.getOutputBuffer(slot)!!, info)
                            last = info.presentationTimeUs
                        }
                        codec.releaseOutputBuffer(slot, false)
                        ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    }
                }
            }
            // Writes what a player needs to find its way; it throws when that fails.
            if (started) { started = false; out.stop() }
        } finally {
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { codec.stop() }
            codec.release()
        }
        // The last piece of sound starts less than a second before the end.
        return ended && last >= samples * 1_000_000 / MeetingRules.RATE - 1_000_000
    }
}
