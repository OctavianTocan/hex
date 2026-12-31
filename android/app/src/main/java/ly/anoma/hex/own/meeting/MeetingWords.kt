package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import ly.anoma.hex.own.MeetingRules.RATE
import ly.anoma.hex.speech.LocalSpeech
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.SpokenText
import ly.anoma.hex.speech.VoiceTrack
import ly.anoma.hex.speech.speechSpan

/** The words of a recording that is a file, piece by piece, for a meeting and for an annotation. All places are in samples. */
internal class MeetingWords(context: Context) {
    class Said(val from: Long, val to: Long, val text: String)
    private val speech = LocalSpeech(context.applicationContext)
    private val options = SpeechPreferences(context).options(false)

    /** What was said between two places, and from where to where; null where nobody spoke. */
    fun write(file: RandomAccessFile, from: Long, to: Long): Said? {
        val pcm = read(file, from, to)
        val track = VoiceTrack(quietInput = false)
        for (at in 0 until pcm.size - 639 step 640) track.observe(pcm, at, 640)
        if (track.edges.first < 0) return null
        val span = speechSpan(track.edges.first, track.edges.last, pcm.size)
        val part = pcm.copyOfRange(span.first, span.last + 1).let { if (it.size < RATE) it.copyOf(RATE) else it }
        val heard = speech.decode(part, part.size, options)
        return Said(from + span.first, from + span.last + 1, SpokenText.format(checkNotNull(heard.text), heard.spoken?.let(options::writtenIn) ?: options))
    }

    companion object {
        /** The middle of the quietest 200 ms. */
        fun quietest(file: RandomAccessFile, from: Long, to: Long): Long {
            val pcm = read(file, from, to)
            val wide = RATE / 5
            var best = Long.MAX_VALUE; var at = 0
            for (i in 0..pcm.size - wide step RATE / 50) {
                var sum = 0L
                for (k in i until i + wide) sum += Math.abs(pcm[k].toInt())
                if (sum < best) { best = sum; at = i }
            }
            return from + at + wide / 2
        }
        private fun read(file: RandomAccessFile, from: Long, to: Long): ShortArray {
            val bytes = ByteArray(((to - from) * 2).toInt())
            file.seek(MeetingRules.HEADER + from * 2); file.readFully(bytes)
            return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        }

        /** The microphone, already listening, or null while something else keeps it. */
        @SuppressLint("MissingPermission")
        fun listen(): AudioRecord? {
            val least = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = try {
                AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    // Five seconds, for a phone that is busy with something else.
                    .setBufferSizeInBytes(maxOf(least, RATE * 2 * 5)).build()
            } catch (_: UnsupportedOperationException) { return null }
            try {
                if (record.state == AudioRecord.STATE_INITIALIZED) record.startRecording()
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) return record
            } catch (_: IllegalStateException) {}
            record.release()
            return null
        }
        fun close(record: AudioRecord) { runCatching { record.stop() }; record.release() }
    }
}
