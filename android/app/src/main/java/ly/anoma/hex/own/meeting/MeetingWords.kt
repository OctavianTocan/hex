package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.RandomAccessFile
import ly.anoma.hex.own.MeetingRules.RATE
import ly.anoma.hex.speech.LocalSpeech
import ly.anoma.hex.speech.OutcomeWords
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.SpokenText
import ly.anoma.hex.speech.VoiceTrack
import ly.anoma.hex.speech.nextDecodeJob
import ly.anoma.hex.speech.speechSpan

/** The words of a recording that is a file, piece by piece, for a meeting and for an annotation. All places are in samples. */
internal class MeetingWords(context: Context) {
    class Said(val from: Long, val to: Long, val text: String,val model:String="",val language:String="",val metrics:Map<String,Long> = emptyMap())
    private val speech = LocalSpeech(context.applicationContext)
    private val options = SpeechPreferences(context).options(false)
    @Volatile private var job = 0L
    /** Ends the piece that is being written, from any thread. [write] fails then. */
    fun stop() = speech.abort(job)

    /** What was said between two places, and from where to where; null where nobody spoke. */
    fun write(file: RandomAccessFile, from: Long, to: Long, measure:Boolean=false): Said? {
        val pcm = MeetingSound.read(file, from, to)
        val track = VoiceTrack(quietInput = false)
        for (at in 0 until pcm.size - 639 step 640) track.observe(pcm, at, 640)
        if (track.edges.first < 0) return null
        val span = speechSpan(track.edges.first, track.edges.last, pcm.size)
        val part = MeetingRules.speechSamples(pcm,span.first,span.last+1)
        job = nextDecodeJob()
        val heard = speech.decode(part, part.size, options, job)
        val raw=checkNotNull(heard.text)
        val written=heard.spoken?.let(options::writtenIn)?:options
        val text=SpokenText.format(raw,written)
        if(!measure)return Said(from+span.first,from+span.last+1,text)
        val spent=speech.spent(job)
        return Said(from+span.first,from+span.last+1,text,spent?.modelUsed.orEmpty(),written.spoken.code,
            mapOf("recognizedWords" to OutcomeWords.count(raw),"formattedWords" to OutcomeWords.count(text),
                "decodeMs" to (spent?.let{(it.endedAt-it.startedAt)/1_000_000L}?:-1L))+
                OutcomeWords.compare(raw,text)?.fields("format").orEmpty())
    }

    companion object {
        /** The middle of the quietest 200 ms. */
        fun quietest(file: RandomAccessFile, from: Long, to: Long): Long =
            from+MeetingRules.quietest(MeetingSound.read(file,from,to))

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
