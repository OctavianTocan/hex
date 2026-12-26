package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator

/**
 * How a key's pop-up comes and goes. The bubble rises out of its key and swells a touch past its size, stays a moment after
 * the key lifts so that a quick tap can be read, and sinks back as it fades. A held key's list grows out of its key without
 * the swell. With Android's animations off nothing moves, and everything is there or gone at once.
 */
internal object PopMotion {
    private const val RISE = 110L
    private const val OPEN = 90L
    private const val LINGER = 50L
    private const val SINK = 90L
    private const val SHUT = 53L
    /** How large a bubble starts and ends, as a share of itself, and how far down it starts, as a share of its height. */
    private const val SEED = 0.55f
    private const val HUSK = 0.75f
    private const val BELOW = 0.45f
    private const val FOLDED = 0.86f
    private const val SMALLER = 0.94f
    /** Quick off the key, a little over, and back. */
    private val SWELL = PathInterpolator(0.2f, 1.1f, 0.35f, 1.12f)
    private val main = Handler(Looper.getMainLooper())

    fun enter(popup: View, list: Boolean) {
        halt(popup)
        if (!ValueAnimator.areAnimatorsEnabled()) { settle(popup, 1f); return }
        val from = if (list) FOLDED else SEED
        popup.scaleX = from; popup.scaleY = from
        popup.translationY = if (list) 0f else popup.height * BELOW
        popup.alpha = if (list) 0f else 1f
        popup.tag = SystemClock.uptimeMillis()
        popup.animate().scaleX(1f).scaleY(1f).translationY(0f).alpha(1f).setStartDelay(0).setDuration(if (list) OPEN else RISE)
            .setInterpolator(if (list) DecelerateInterpolator() else SWELL).start()
    }

    /** With [lingers] a bubble first gets to its full size, however short the tap was. */
    fun leave(popup: View, lingers: Boolean, gone: () -> Unit) {
        if (!ValueAnimator.areAnimatorsEnabled()) { halt(popup); gone(); return }
        if (!lingers) { halt(popup); fade(popup, SMALLER, 0f, SHUT, gone); return }
        val risen = (popup.tag as? Long ?: 0L) + RISE - SystemClock.uptimeMillis()
        main.removeCallbacksAndMessages(popup)
        main.postDelayed({ fade(popup, HUSK, popup.height * BELOW / 2, SINK, gone) }, popup, maxOf(LINGER, risen))
    }

    private fun fade(popup: View, to: Float, down: Float, millis: Long, gone: () -> Unit) {
        popup.animate().scaleX(to).scaleY(to).translationY(down).alpha(0f).setStartDelay(0).setDuration(millis)
            .setInterpolator(AccelerateInterpolator()).withEndAction(gone).start()
    }

    /** Ends whatever [popup] is doing or was about to do. */
    fun halt(popup: View) { main.removeCallbacksAndMessages(popup); popup.animate().cancel() }

    /** The keys behind a held key's list fade back to `strength`. */
    fun dim(cover: View, strength: Float) {
        halt(cover)
        if (!ValueAnimator.areAnimatorsEnabled()) { settle(cover, strength); return }
        settle(cover, 0f)
        cover.animate().alpha(strength).setStartDelay(0).setDuration(OPEN).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun settle(view: View, alpha: Float) { view.scaleX = 1f; view.scaleY = 1f; view.translationY = 0f; view.alpha = alpha }
}
