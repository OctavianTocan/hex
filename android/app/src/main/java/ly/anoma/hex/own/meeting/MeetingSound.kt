package ly.anoma.hex.own

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
        // On the disk before the large one may go.
        if (whole && runCatching { RandomAccessFile(part, "rw").use { it.fd.sync() } }.isSuccess && part.renameTo(to)) return true
        part.delete()
        return false
    }

    /** The other way, for reading any part of it again: 16 kHz, one channel, 16 bits. Whether all of it came. */
    fun expand(from: File, to: File, go: () -> Boolean): Boolean {
        val source = android.media.MediaExtractor()
        var codec: MediaCodec? = null
        try {
            source.setDataSource(from.path)
            val track = (0 until source.trackCount).firstOrNull { source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return false
            val format = source.getTrackFormat(track)
            if (format.getInteger(MediaFormat.KEY_SAMPLE_RATE) != MeetingRules.RATE || format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) != 1) return false
            source.selectTrack(track)
            val reader = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            reader.configure(format, null, null, 0); reader.start()
            val info = MediaCodec.BufferInfo()
            var fed = false
            RandomAccessFile(to, "rw").use { file ->
                file.setLength(0); file.write(ByteArray(MeetingRules.HEADER.toInt()))
                while (true) {
                    if (!go()) return false
                    if (!fed) reader.dequeueInputBuffer(WAIT_US).takeIf { it >= 0 }?.let { slot ->
                        val size = source.readSampleData(reader.getInputBuffer(slot)!!, 0)
                        fed = size < 0
                        reader.queueInputBuffer(slot, 0, maxOf(size, 0), if (fed) 0 else source.sampleTime, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!fed) source.advance()
                    }
                    val slot = reader.dequeueOutputBuffer(info, WAIT_US)
                    if (slot < 0) continue
                    val some = ByteArray(info.size)
                    reader.getOutputBuffer(slot)!!.apply { position(info.offset); get(some) }
                    file.write(some)
                    reader.releaseOutputBuffer(slot, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                val bytes = file.length() - MeetingRules.HEADER
                file.seek(0); file.write(MeetingRules.header(bytes))
                return bytes > 0
            }
        } catch (_: Exception) { return false
        } finally { runCatching { codec?.stop() }; codec?.release(); source.release() }
    }

    /** [work] with the sound as it was recorded, however it is kept now. Null when it can't be read. */
    inline fun <T> plain(context: Context, sound: File, noinline go: () -> Boolean, work: (RandomAccessFile) -> T?): T? {
        val made = File(context.cacheDir, "meeting-sound.wav")
        return try {
            val wav = if (sound.extension == "wav") sound else made.takeIf { expand(sound, it, go) } ?: return null
            RandomAccessFile(wav, "r").use(work)
        } catch (_: IOException) { null } finally { made.delete() }
    }
    fun read(file: RandomAccessFile, from: Long, to: Long): ShortArray {
        val size=((to-from)*2).toInt()
        // Decode the same little-endian samples directly into the result in
        // bounded chunks. A 30-second segment no longer needs a second full
        // segment-sized byte array alongside the model's sample array.
        val bytes=ByteArray(minOf(size,64*1024))
        file.seek(MeetingRules.HEADER+from*2)
        val result=ShortArray(size/2)
        val samples=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        var at=0
        while(at<result.size){
            val count=minOf(bytes.size/2,result.size-at)
            file.readFully(bytes,0,count*2)
            samples.position(0);samples.get(result,at,count)
            at+=count
        }
        return result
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
