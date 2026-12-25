package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator

/**
 * How a key's pop-up comes and goes. The times are the ones of Android's own keyboard, which Google's grew out of: a
 * letter is there within a frame, stays a moment after its key lifts, and shrinks a little as it fades. A held key's list
 * grows out of its key. With Android's animations off nothing moves, and everything is there or gone at once.
 */
internal object PopMotion {
    private const val ENTER = 17L
    private const val OPEN = 90L
    private const val LINGER = 70L
    private const val LEAVE = 53L
    private const val SMALL = 0.98f
    private const val SMALLER = 0.94f
    private const val FOLDED = 0.86f

    fun enter(popup: View, list: Boolean) {
        popup.animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) { settle(popup, 1f); return }
        val from = if (list) FOLDED else SMALL
        popup.scaleX = from; popup.scaleY = from
        popup.alpha = if (list) 0f else 1f
        popup.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(0).setDuration(if (list) OPEN else ENTER)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    fun leave(popup: View, lingers: Boolean, gone: () -> Unit) {
        popup.animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) { gone(); return }
        popup.animate().scaleX(SMALLER).scaleY(SMALLER).alpha(0f).setStartDelay(if (lingers) LINGER else 0).setDuration(LEAVE)
            .setInterpolator(AccelerateInterpolator()).withEndAction(gone).start()
    }

    /** The keys behind a held key's list fade back to `strength`. */
    fun dim(cover: View, strength: Float) {
        cover.animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) { settle(cover, strength); return }
        settle(cover, 0f)
        cover.animate().alpha(strength).setStartDelay(0).setDuration(OPEN).start()
    }

    private fun settle(view: View, alpha: Float) { view.scaleX = 1f; view.scaleY = 1f; view.alpha = alpha }
}
