package ly.anoma.hex.own

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import kotlin.math.pow

/** How loud the keyboard may be. Android plays its sounds at the system volume, which the phone's volume buttons mostly
 * leave alone, so they are turned down here by the media volume as well: silent with it at zero. */
internal object Loudness {
    /** The dictation sounds at full media volume. */
    const val DICTATION = 0.35f
    private const val KEEP_MS = 500L
    private var share = 1f
    private var readAt = -KEEP_MS

    /** The media volume as an amplitude from 0 to 1, read again at most twice a second. */
    fun share(context: Context): Float {
        val now = SystemClock.elapsedRealtime()
        if (now - readAt < KEEP_MS) return share
        readAt = now
        val audio = context.getSystemService(AudioManager::class.java) ?: return share
        val stream = AudioManager.STREAM_MUSIC
        val at = audio.getStreamVolume(stream)
        val most = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        share = if (at <= 0) 0f else runCatching {
            10f.pow(audio.getStreamVolumeDb(stream, at, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) / 20f)
        }.getOrDefault((at.toFloat() / most).pow(2)).coerceIn(0f, 1f)
        return share
    }

    fun previewAllowed(context: Context, problem: Int = 0): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        val message = when {
            problem != 0 -> problem
            audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL || share(context) <= 0f ||
                audio.getStreamVolume(AudioManager.STREAM_SYSTEM) == 0 -> ly.anoma.hex.R.string.need_volume
            else -> return true
        }
        android.widget.Toast.makeText(context,message,android.widget.Toast.LENGTH_SHORT).show()
        return false
    }

    /** Buttons play Android's own click, whose level an app cannot set, so those in [view] play none. */
    fun hush(view: View) {
        view.isSoundEffectsEnabled = false
        if (view is ViewGroup) view.children.forEach(::hush)
    }
}
