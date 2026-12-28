package ly.anoma.hex

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ContextParams
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Bundle
import android.os.Build
import android.os.ParcelFileDescriptor
import android.speech.RecognitionSupport
import ly.anoma.hex.own.Models
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.ModelStore
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlin.math.log10
import ly.anoma.hex.speech.DictationPlace
import ly.anoma.hex.speech.LocalSpeech
import ly.anoma.hex.speech.MIC_MUTED_NOTE
import ly.anoma.hex.speech.MicCapture
import ly.anoma.hex.speech.SpeechEnd
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.speech.SpeechPreferences

/** Labs › Dictation › Speech recognizer for apps: Hex answers apps that use Android's `SpeechRecognizer` with
 * [HexRecognitionService]. The lab follows the component override or build default. While off Android never
 * lists Hex as a speech recognizer, and no setting can disagree with what Android offers. */
internal object SpeechRecognizerLab {
    private fun component(context: Context) = ComponentName(context, HexRecognitionService::class.java)

    fun enabled(context: Context) =
        when (val state = context.packageManager.getComponentEnabledSetting(component(context))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> enabledByDefault(context)
            else -> state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }

    fun enabledByDefault(context: Context) = context.packageName == "com.octaviantocan.hex"

    fun setEnabled(context: Context, on: Boolean) {
        context.packageManager.setComponentEnabledSetting(component(context),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP)
    }

    /** Quiet after the speech that ends a recording, unless the app asks for another length. */
    const val QUIET_MS = 1_500
    /** How long a recording waits for speech to begin. */
    const val WAIT_MS = 8_000

    /** The quiet that ends a recording: the app's `EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS` ([asked], 0 for
     * none), kept between 300 ms and 10 s, else [QUIET_MS]. */
    fun quietMs(asked: Long) = if (asked <= 0L) QUIET_MS else asked.coerceIn(300L, 10_000L).toInt()

    /** Android's error for a dictation that ended with [note] and no text. */
    fun error(note: String?) = when (note) {
        "No speech heard" -> SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        "Allow the microphone in " + ly.anoma.hex.BuildConfig.APP_TITLE -> SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
        "Microphone unavailable. Try again.", MIC_MUTED_NOTE -> SpeechRecognizer.ERROR_AUDIO
        else -> SpeechRecognizer.ERROR_CLIENT
    }

    /** The level [rms] (0–1 of full scale) as `onRmsChanged`'s dB, which callers draw from about -2 to 10:
     * Hex's voiced test (−48 dBFS) reads 0.4 and full scale 10. */
    fun rmsDb(rms: Float) = ((20 * log10(rms.coerceAtLeast(1e-5f)) + 50) / 5).coerceIn(-2f, 10f)
}

/**
 * Android's speech recognizer service: an app (a voice assistant, the companion app of a headset or smart glasses)
 * calls `startListening` and Hex records with the keyboard's dictation (the same language, style, models, custom words
 * and 1-minute stop), through a connected Bluetooth headset when there is one, as every dictation does. The recording
 * stops when the app calls `stopListening`, or by itself once the speech has ended ([SpeechEnd]); the text goes back as
 * the one result. It has no window, so it runs as the app that called it does, the screen off included; the
 * microphone is opened for that app ([ContextParams.Builder.setNextAttributionSource]), so Android's microphone rules
 * and indicator count it, and the app must hold the microphone permission too. It makes no network request.
 */
class HexRecognitionService : RecognitionService() {
    private val speech by lazy { SpeechPreferences(this) }
    private lateinit var capture: MicCapture
    /** The app's callback for the recording in progress; null once it was answered or cancelled. */
    private var listener: Callback? = null
    private var ready = false
    private var ended = false
    private var recording: Recording? = null

    // Android removes the session ID from other apps' recording configurations.
    // The calling app is expected to be recording. Only Hex's own mic sessions
    // (Home, keyboard, Quick Settings) compete with the shared local model.
    private fun ownMicActive() = getSystemService(AudioManager::class.java)
        ?.activeRecordingConfigurations?.any { it.clientAudioSessionId > 0 } == true

    private fun languages(): List<String> {
        val options = speech.options(null)
        if (options.modelId.isNotEmpty()) {
            val selected = Models.pinned(this,options) ?: return emptyList()
            if (Models.problem(this,options) != null) return emptyList()
            return DictationLanguage.entries.filter { selected.writes(it) }.map { it.code }
        }
        return if (ModelStore.small.installed(this) != null) DictationLanguage.entries.map { it.code }
        else if (ModelStore.english.installed(this) != null && options.languages.all { it.code == "en" })
            listOf("en")
        else emptyList()
    }

    @android.annotation.TargetApi(33)
    override fun onCheckRecognitionSupport(intent: Intent, callback: SupportCallback) {
        if (!SpeechRecognizerLab.enabled(this)) return callback.onError(SpeechRecognizer.ERROR_CLIENT)
        callback.onSupportResult(RecognitionSupport.Builder().setInstalledOnDeviceLanguages(languages()).build())
    }

    private class EmptySegment : Exception()

    private inner class Recording(val pipe: ParcelFileDescriptor, val to: Callback, val partial: Boolean,
                                  val options: ly.anoma.hex.speech.SpeechOptions) {
        val decoder = LocalSpeech(applicationContext)
        val job = -android.os.SystemClock.elapsedRealtimeNanos()
        @Volatile var cancelled = false

        fun cancel() {
            cancelled = true
            runCatching { pipe.close() }
            runCatching { decoder.abort(job) }
        }

        fun finish(text: String, error: Int) = mainExecutor.execute {
            if (recording !== this) return@execute
            recording = null
            if (text.isBlank()) {
                listener = null
                to.send { it.error(error) }
            } else answer(text)
        }

        fun read() {
            try {
                val words = StringBuilder()
                ParcelFileDescriptor.AutoCloseInputStream(pipe).use { input ->
                    val bytes = ByteArray(6400)
                    val pcm = ShortArray(16000 * 15)
                    var count = 0
                    var low = -1
                    var quiet = 0
                    var voiced = 0
                    var previewAt = 48000
                    fun preview(text: String) {
                        if (!partial || text.isBlank() || cancelled) return
                        mainExecutor.execute {
                            if (recording === this) to.send { it.partialResults(Bundle().apply {
                                putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                            }) }
                        }
                    }
                    fun flush(last: Boolean) {
                        if (cancelled) return
                        if (voiced > 160) {
                            val text = decoder.decode(pcm,count,options,job).text.orEmpty().trim()
                            // A failed voiced segment invalidates the whole pipe. Never
                            // return the first part of a recording as a final answer.
                            if (options.modelId.isNotEmpty() && text.isEmpty()) throw EmptySegment()
                            if (text.isNotEmpty()) {
                                if (words.isNotEmpty()) words.append(' ')
                                words.append(text)
                                if (!last) preview(words.toString())
                            }
                        }
                        count = 0
                        quiet = 0
                        voiced = 0
                        previewAt = 48000
                    }
                    while (!cancelled) {
                        val n = input.read(bytes)
                        if (n < 0) break
                        for (i in 0 until n) {
                            if (cancelled) return
                            if (low < 0) low = bytes[i].toInt() and 255
                            else {
                                val sample = (low or (bytes[i].toInt() shl 8)).toShort()
                                low = -1
                                pcm[count++] = sample
                                if (kotlin.math.abs(sample.toInt()) > 130) { voiced++; quiet = 0 } else quiet++
                                if (count == pcm.size || (count >= 32000 && quiet >= 4800)) flush(false)
                                else if (partial && count >= previewAt && voiced > 160) {
                                    // Tentative words never enter the final transcript. Re-decode
                                    // this short window once the speaker reaches a pause.
                                    previewAt += 96000
                                    val draft = decoder.decode(pcm, count, options, job).text.orEmpty().trim()
                                    if (draft.isNotEmpty()) preview("$words $draft".trim())
                                }
                            }
                        }
                    }
                    if (cancelled) return
                    require(low < 0)
                    flush(true)
                }
                finish(words.toString(), SpeechRecognizer.ERROR_NO_MATCH)
            } catch (_: EmptySegment) {
                finish("",SpeechRecognizer.ERROR_NO_MATCH)
            } catch (_: ly.anoma.hex.own.SpeechUnavailable) {
                finish("",SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
            } catch (_: UnsatisfiedLinkError) {
                finish("",SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
            } catch (_: Exception) {
                finish("", SpeechRecognizer.ERROR_AUDIO)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        capture = MicCapture(applicationContext, LocalSpeech(applicationContext), DictationPlace.Recognizer,
            update = ::status, meter = { rms -> tell { it.rmsChanged(SpeechRecognizerLab.rmsDb(rms)) } },
            insert = { text, _, _, _ -> answer(text) }, speaking = { tell { it.beginningOfSpeech() } })
    }

    override fun onStartListening(intent: Intent?, callback: Callback) {
        if (Build.VERSION.SDK_INT >= 33 && intent?.hasExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE) == true) {
            val pipe = intent.getParcelableExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, ParcelFileDescriptor::class.java)
            val error = when {
                pipe == null || !SpeechRecognizerLab.enabled(this) -> SpeechRecognizer.ERROR_CLIENT
                listener != null || capture.phase != SpeechPhase.Idle || ownMicActive() -> SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                intent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000) != 16000 ||
                    intent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1) != 1 ||
                    intent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT) !=
                        AudioFormat.ENCODING_PCM_16BIT -> SpeechRecognizer.ERROR_AUDIO
                languages().isEmpty() -> SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                else -> null
            }
            if (error != null) {
                pipe?.close()
                callback.send { it.error(error) }
                return
            }
            val options = try { Models.resolve(this,speech.options(null)) } catch (_: ly.anoma.hex.own.SpeechUnavailable) {
                pipe?.close()
                callback.send { it.error(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) }
                return
            }
            listener = callback
            ended = false
            val session = Recording(requireNotNull(pipe), callback,
                intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false),options)
            recording = session
            callback.send { it.readyForSpeech(Bundle()) }
            Thread(session::read, "Hex recording").start()
            return
        }
        when {
            // The lab turned off while the app was bound: nothing to answer.
            !SpeechRecognizerLab.enabled(this) -> callback.send { it.error(SpeechRecognizer.ERROR_CLIENT) }
            listener != null || capture.phase != SpeechPhase.Idle ->
                callback.send { it.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY) }
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                callback.send { it.error(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
            Models.problem(this,speech.options(null)) != null -> callback.send { it.error(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) }
            else -> {
                listener = callback
                ready = false
                ended = false
                val asked = intent?.getLongExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 0L) ?: 0L
                val audio = runCatching {
                    createContext(ContextParams.Builder().setNextAttributionSource(callback.callingAttributionSource).build())
                }.getOrNull()
                capture.start(speech.options(null), end = SpeechEnd(SpeechRecognizerLab.quietMs(asked), SpeechRecognizerLab.WAIT_MS),
                    audio = audio)
            }
        }
    }

    override fun onStopListening(callback: Callback) {
        if (listener != null && recording == null) capture.finish()
    }

    override fun onCancel(callback: Callback) {
        if (listener == null) return
        listener = null
        val current = recording
        recording = null
        if (current != null) current.cancel() else capture.cancel()
    }

    override fun onDestroy() {
        recording?.cancel()
        recording = null
        listener = null
        if (::capture.isInitialized) capture.close()
        super.onDestroy()
    }

    private fun status(next: SpeechPhase, note: String?) {
        val to = listener ?: return
        when (next) {
            SpeechPhase.Opening -> Unit
            SpeechPhase.Listening -> if (!ready) { ready = true; to.send { it.readyForSpeech(Bundle()) } }
            SpeechPhase.Transcribing -> if (!ended) { ended = true; to.send { it.endOfSpeech() } }
            // Idle with the recording still unanswered: it ended with a note and no text.
            SpeechPhase.Idle -> {
                listener = null
                val code = if (capture.modelUnavailable) SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE else SpeechRecognizerLab.error(note)
                to.send { it.error(code) }
            }
        }
    }

    private fun answer(text: String) {
        val to = listener ?: return
        listener = null
        if (!ended) { ended = true; to.send { it.endOfSpeech() } }
        to.send {
            it.results(Bundle().apply {
                putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, floatArrayOf(1f))
            })
        }
    }

    private fun tell(say: (Callback) -> Unit) { listener?.send(say) }

    /** The app may have gone: its callback then throws, and there is nobody left to answer. */
    private fun Callback.send(say: (Callback) -> Unit) { try { say(this) } catch (_: Exception) {} }
}
