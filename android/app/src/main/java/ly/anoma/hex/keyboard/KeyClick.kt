package ly.anoma.hex.keyboard

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.KeySounds
import ly.anoma.hex.own.Loudness
import ly.anoma.hex.own.Pressed
import ly.anoma.hex.own.Sounds
import kotlin.math.pow

/** The key click each key plays as it goes down. With Labs › Keyboard › Key click volume off ([percent] null) it is
 * Android's own level-less click, which itself follows Touch sounds. On, it is played at [scalar]'s level; Android's
 * volume overload doesn't check Touch sounds, so Hex checks it here first. The system volume still scales both.
 * Labs › Keyboard › Silent keys ([SILENT]) plays nothing at all (#4357). */
internal object KeyClick {
    /** The percent that stands for Labs › Keyboard › Silent keys: no click, whatever Touch sounds or the volume say. */
    const val SILENT = 0
    const val MIN = 5
    const val MAX = 100
    const val STEP = 5
    const val DEFAULT = 50
    /** Each 10% below 100 is this many dB quieter, so 50% is -15 dB and 5% is -28.5 dB. */
    private const val DB_PER_TEN = 3f
    /** Hex's own sounds are recorded softer than the phone's click, so a low level lowers them less. */
    private const val OWN = 0.6f

    fun clamp(percent: Int) = percent.coerceIn(MIN, MAX)

    /** The raw amplitude scalar [AudioManager.playSoundEffect] takes for [percent]: 1 at 100%, 3 dB less per 10%. */
    fun scalar(percent: Int): Float = 10f.pow((clamp(percent) - MAX) / 10f * DB_PER_TEN / 20f)

    /** Whether a key plays any click at [percent]: everything but [SILENT]. */
    fun audible(percent: Int?) = percent != SILENT

    /** Whether anything would be heard now, so that the sounds are read only then. */
    fun heard(context: Context, percent: Int?) = audible(percent) && Loudness.share(context) > 0f && touchSounds(context)

    fun play(context: Context, sound: Int, percent: Int?, kind: Pressed = Pressed.of(sound), late: Boolean = false) {
        if (!audible(percent)) return
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        // Ours follow the media volume too, and without a level of one's own they have the slider's middle one.
        // Its square root: the system volume turns them down once more.
        val share = kotlin.math.sqrt(Loudness.share(context))
        if (share <= 0f || !touchSounds(context)) return
        val chosen = KeyLook(context).sounds
        if (chosen != Sounds.Phone || ly.anoma.hex.own.Tonette.prefs(context).contains(kind.file)) {
            val customOrBase = KeySounds.play(context, chosen, kind, scalar(percent ?: DEFAULT).pow(OWN) * share, late)
            if (customOrBase || chosen != Sounds.Phone) return
            // Missing saved Tonette override on the Phone family: its real
            // base click is still available, subject to all the same gates.
        }
        val mix = KeySounds.pref(context).getInt(kind.file, 100).coerceIn(0, 100)
        if (mix > 0) audio.playSoundEffect(sound, scalar(percent ?: DEFAULT) * share * mix / 100f)
    }

    /** Labs › Key click volume's slider: one standard click at the level shown, through the same gate as the keys, so
     * it sounds exactly as they will (nothing with Touch sounds off). */
    fun preview(context: Context, percent: Int?, kind: Pressed = Pressed.Letter,
                sample: ly.anoma.hex.own.Tonette.Effect? = null) {
        KeySounds.cancelPreview()
        val problem = when {
            !audible(percent) -> ly.anoma.hex.R.string.need_audio
            !touchSounds(context) -> ly.anoma.hex.R.string.need_touch
            KeySounds.pref(context).getInt(kind.file,100) <= 0 -> ly.anoma.hex.R.string.need_mix
            else -> 0
        }
        if (!Loudness.previewAllowed(context,problem)) return
        if (sample == null) play(context,kind.systemEffect,percent,kind,late = true)
        else KeySounds.play(context,KeyLook(context).sounds,kind,
            scalar(percent ?: DEFAULT).pow(OWN) * kotlin.math.sqrt(Loudness.share(context)),true,sample)
    }

    /** Android's Touch sounds (Sound & vibration › Touch sounds), on unless the phone says off. */
    private fun touchSounds(context: Context) =
        Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) != 0
}
