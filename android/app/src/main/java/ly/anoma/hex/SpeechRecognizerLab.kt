package ly.anoma.hex

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import kotlin.math.log10
import ly.anoma.hex.speech.MIC_MUTED_NOTE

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
