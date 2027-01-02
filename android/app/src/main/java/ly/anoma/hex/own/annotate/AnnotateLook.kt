package ly.anoma.hex.own

import android.content.Context
import android.graphics.Color

/** A stroke keeps the style it began with. Changing the tool never retroactively changes previous marks. */
internal enum class InkMode { Permanent, Fade, Laser, Pin }
internal data class InkStyle(val mode: InkMode = InkMode.Permanent, val color: Int = RED, val thickness: Int = 4) {
    companion object {
        const val RED = -50384 // #ffff3b30
        val COLORS = intArrayOf(Color.rgb(255, 59, 48), Color.rgb(0, 122, 255), Color.rgb(52, 199, 89),
            Color.rgb(255, 204, 0), Color.rgb(175, 82, 222), Color.WHITE)
        val WIDTHS = intArrayOf(2, 4, 6, 9, 12)
    }
}
internal object InkMotion {
    const val HOLD_MS = 650L
    const val FADE_MS = 650L
    const val LASER_MS = 420L
    fun opacity(mode: InkMode, age: Long): Float = when (mode) {
        InkMode.Permanent, InkMode.Pin -> 1f
        InkMode.Fade -> (1f - ((age - HOLD_MS).coerceAtLeast(0L).toFloat() / FADE_MS).coerceAtMost(1f)).let { it * it }
        InkMode.Laser -> (1f - age.coerceAtLeast(0L).toFloat() / LASER_MS).coerceIn(0f,1f)
    }
    fun animated(mode: InkMode, age: Long) = when(mode) {
        InkMode.Fade -> age < HOLD_MS + FADE_MS
        InkMode.Laser -> age < LASER_MS
        else -> false
    }
}

internal class AnnotateLook(context: Context) {
    private val saved = context.getSharedPreferences("annotations",Context.MODE_PRIVATE)
    var style: InkStyle
        get() = InkStyle(InkMode.entries.firstOrNull { it.name==saved.getString("inkMode",null) } ?: InkMode.Permanent,
            saved.getInt("inkColor", InkStyle.COLORS.first()).takeIf { it in InkStyle.COLORS } ?: InkStyle.COLORS.first(),
            saved.getInt("inkThickness",4).takeIf { it in InkStyle.WIDTHS } ?: 4)
        set(value) { saved.edit().putString("inkMode",value.mode.name).putInt("inkColor",value.color).putInt("inkThickness",value.thickness).apply() }
    /** Default for a new annotation only; the live mute is per session. */
    var microphone: Boolean
        get() = saved.getBoolean("microphone",true)
        set(value) { saved.edit().putBoolean("microphone",value).apply() }
    /** Optional actual screen video uses the same explicit projection session. */
    var video:Boolean
        get()=saved.getBoolean("video",false)
        set(value){saved.edit().putBoolean("video",value).apply()}
    var subtitles: Boolean
        get() = saved.getBoolean("subtitles",false)
        set(value) { saved.edit().putBoolean("subtitles",value).apply() }
}
