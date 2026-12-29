package ly.anoma.hex.keyboard

import android.content.Context
import android.media.AudioManager
import android.view.View
import android.view.ViewGroup
import ly.anoma.hex.R
import ly.anoma.hex.own.Pressed
import ly.anoma.hex.typing.TypingPreferences

/** What a button outside the keys feels and sounds like as the finger lands: the full keyboard's strips and pages, and
 * both voice bars. The Haptics, vibration, key click and Touch sounds settings all apply here and nowhere else. */
internal object ButtonFeel {
    fun press(view: View, settings: TypingPreferences, kind: Pressed = Pressed.Button, sound: Boolean = true) {
        tap(view.context, settings.haptics, Tap.Press, settings.vibrationPercent, view)
        if (sound) KeyClick.play(view.context, AudioManager.FX_KEYPRESS_STANDARD, settings.clickPercent, kind)
    }

    /** A held button doing its second thing, as a held key opening its symbols. */
    fun hold(context: Context) {
        val settings = TypingPreferences(context)
        if (settings.holdClick) tap(context, settings.haptics, Tap.Press, settings.vibrationPercent)
    }

    /** The enabled button at [x], [y] in [group], unless it feels itself (own_felt) or lies in [except]. */
    fun under(group: ViewGroup, x: Float, y: Float, except: View? = null): View? {
        for (i in group.childCount - 1 downTo 0) {
            val view = group.getChildAt(i)
            val inX = x - view.left - view.translationX; val inY = y - view.top - view.translationY
            if (view.visibility != View.VISIBLE || view === except || inX < 0 || inY < 0 || inX >= view.width || inY >= view.height) continue
            if (view.getTag(R.id.own_felt) != null) return null
            (view as? ViewGroup)?.let { under(it, inX + it.scrollX, inY + it.scrollY, except) }?.let { return it }
            if (view.isClickable && view.isEnabled) return view
        }
        return null
    }
}
