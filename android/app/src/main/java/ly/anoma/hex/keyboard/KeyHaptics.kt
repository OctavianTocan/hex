package ly.anoma.hex.keyboard

import ly.anoma.hex.phoneVibrator
import ly.anoma.hex.effectSupport
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import java.util.concurrent.atomic.AtomicInteger

/** Hex's taps, Android's own keyboard pair (HapticFeedbackVibrationProvider: a key press is EFFECT_CLICK, a
 * release EFFECT_TICK). Each plays the phone's predefined effect where its vibrator says it has one, or a
 * short pulse at the phone's default strength where it doesn't. */
internal enum class Tap(private val predefined: Int, private val millis: Long, val typing: Boolean) {
    /** A key going down, or an emoji picked: a click. */
    Press(VibrationEffect.EFFECT_CLICK, 20, typing = true),
    /** A key held [KeyboardMetrics.RELEASE_TICK_MS] or more lifting: Gboard's second tick. */
    Release(VibrationEffect.EFFECT_TICK, 12, typing = true),
    /** Dictation starting: a click. */
    Start(VibrationEffect.EFFECT_CLICK, 20, typing = false),
    /** Dictation ending (done, cancelled or failed): a tick. */
    End(VibrationEffect.EFFECT_TICK, 12, typing = false),
    /** Labs › Keyboard › Delete words when held: each word a held Delete removes, so the words can be counted by feel. */
    Word(VibrationEffect.EFFECT_HEAVY_CLICK, 30, typing = false);

    /** What this tap plays; with Labs › Keyboard › Keypress vibration strength on ([strength] a percent), a typing
     * tap on a vibrator with amplitude control is this tap's pulse at [KeyVibration.amplitude] instead. Dictation's
     * cues, held Delete's words and a vibrator without amplitude control keep their usual tap. */
    fun effect(vibrator: Vibrator, strength: Int? = null): VibrationEffect {
        val amplitude = KeyVibration.amplitude(this, strength, vibrator.hasAmplitudeControl())
        if (amplitude != null) return VibrationEffect.createOneShot(millis, amplitude)
        return when (val play = plays(vibrator)) {
            is TapPlay.Predefined -> VibrationEffect.createPredefined(play.effect)
            is TapPlay.Pulse -> VibrationEffect.createOneShot(play.millis, play.amplitude)
        }
    }

    fun plays(vibrator: Vibrator) = plays(vibrator.effectSupport(predefined) == Vibrator.VIBRATION_EFFECT_SUPPORT_YES)

    /** What this tap plays on a vibrator that does or doesn't offer its predefined effect; also what Labs › Diagnostics
     * names. */
    fun plays(offered: Boolean): TapPlay =
        if (offered) TapPlay.Predefined(predefined) else TapPlay.Pulse(millis, VibrationEffect.DEFAULT_AMPLITUDE, predefined)
}

internal sealed interface TapPlay {
    /** Android's predefined [effect] (VibrationEffect.EFFECT_*). */
    data class Predefined(val effect: Int) : TapPlay
    /** A one-shot pulse of [millis] at [amplitude] (1–255, or DEFAULT_AMPLITUDE), because the vibrator doesn't offer [missing]. */
    data class Pulse(val millis: Long, val amplitude: Int, val missing: Int) : TapPlay
}

/** Hex asks for a tap whenever its own Haptics switch is on. It doesn't read Android's Keyboard vibration
 * value: a Galaxy S23 (One UI 9) stores 0 there with touch vibration on, which silenced Hex. The phone's touch
 * feedback setting, strength and Do Not Disturb still apply, through the taps' touch usage. */
internal fun vibrates(haptics: Boolean) = haptics

/** Whether the phone's own keyboard feedback is felt: not where its setting for that is off, which One UI writes for its own
 * keyboard only. There, and where it can't be read on a Samsung, Hex plays the taps itself. */
private fun phoneTaps(context: Context): Boolean {
    val on = runCatching { Settings.System.getInt(context.contentResolver, "keyboard_vibration_enabled", -1) }.getOrDefault(-1)
    return if (on >= 0) on != 0 else !Build.MANUFACTURER.equals("samsung", ignoreCase = true)
}

/** Without a view that can ask the phone for its keyboard feedback, plays [tap] on the vibrator itself rather than through View.performHapticFeedback, whose keyboard
 * effects each phone maker may tie to its own keyboard's settings (One UI does), so the Haptics switch is
 * felt on every phone; only this path plays, so a press is never felt twice. The taps are touch feedback
 * (USAGE_TOUCH; before Android 13, sonification audio attributes, which Android maps to it), so the
 * system's touch vibration setting and Do Not Disturb apply to them as to Android's own. */
internal fun tap(context: Context, haptics: Boolean, tap: Tap, strength: Int? = null, view: View? = null) {
    if (!vibrates(haptics)) { TapCounts.stopped.incrementAndGet(); return }
    // As it comes, a key feels as the phone's maker tuned it for keyboards: the same feedback Android's own keyboard asks for.
    val style = context.getSharedPreferences("own.haptics", 0).getInt(tap.name, 0)
    if (style == 5) return
    if (style == 0 && view != null && strength == null && tap.typing && phoneTaps(context) && view.performHapticFeedback(
            if (tap == Tap.Release) HapticFeedbackConstants.KEYBOARD_RELEASE else HapticFeedbackConstants.KEYBOARD_PRESS)) {
        TapCounts.asked.incrementAndGet(); return
    }
    val vibrator = context.phoneVibrator() ?: return
    if (!vibrator.hasVibrator()) return
    val primitive = if (style == 1) VibrationEffect.Composition.PRIMITIVE_TICK else VibrationEffect.Composition.PRIMITIVE_CLICK
    val effect = when {
        style == 0 -> tap.effect(vibrator, strength)
        Build.VERSION.SDK_INT >= 31 && vibrator.areAllPrimitivesSupported(primitive) -> {
            val scale = (if (style == 1) .48f else if (style == 3) 1f else .78f) *
                (if (tap.typing && strength != null) KeyVibration.clamp(strength) / 100f else 1f)
            val composition = VibrationEffect.startComposition().addPrimitive(primitive, scale)
            if (style == 4) composition.addPrimitive(primitive, scale * .6f, 35)
            composition.compose()
        }
        else -> VibrationEffect.createPredefined(when (style) {
            1 -> VibrationEffect.EFFECT_TICK
            3 -> VibrationEffect.EFFECT_HEAVY_CLICK
            4 -> VibrationEffect.EFFECT_DOUBLE_CLICK
            else -> VibrationEffect.EFFECT_CLICK
        })
    }
    TapCounts.asked.incrementAndGet()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
    else @Suppress("DEPRECATION") vibrator.vibrate(effect, AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
}

/** Labs › Keyboard › Keypress vibration strength (#3319): the slider's percent as a vibration amplitude. */
internal object KeyVibration {
    const val MIN = 5
    const val MAX = 100
    const val STEP = 5
    const val DEFAULT = 50

    fun clamp(percent: Int) = percent.coerceIn(MIN, MAX)

    /** The amplitude (1–255) [tap] plays at for [percent], or null where it keeps its usual tap: the lab off
     * ([percent] null), a tap that isn't typing, or a vibrator without [hasAmplitudeControl]. */
    fun amplitude(tap: Tap, percent: Int?, hasAmplitudeControl: Boolean): Int? {
        if (percent == null || !tap.typing || !hasAmplitudeControl) return null
        return (clamp(percent) * 255 + MAX / 2) / MAX
    }
}

/** Labs › Diagnostics' haptics counts, in memory only: taps that reached the vibrator, and taps Hex's settings stopped. */
internal object TapCounts {
    val asked = AtomicInteger()
    val stopped = AtomicInteger()
}
