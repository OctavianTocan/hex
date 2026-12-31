package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator

/**
 * Moves the keyboard's pop-ups. A letter's comes and goes in one of the ways of [Motion] and stays a moment after its key lifts,
 * so that a quick tap can be read. A held key's list grows out of its key without any of that, as it is there to be aimed at.
 * With Android's animations off nothing moves, and everything is there or gone at once.
 */
internal object PopMotion : Choreographer.FrameCallback {
    private const val OPEN = 90L
    private const val SHUT = 53L
    private const val FOLDED = 0.86f
    private const val SMALLER = 0.94f
    /** However short the tap, a letter shows this long, unless it stays for [HELD] after it anyway. */
    private const val READ = 110L
    private const val HELD = 70L

    private class Run(val view: View, val motion: Motion, moves: Moves, val fromX: Float, val fromY: Float) {
        val began = SystemClock.uptimeMillis()
        val pace = moves.speed / 100f
        val strength = moves.strength / 100f
        val stay = moves.stay.toLong()
        /** When it starts to go, once that is known. */
        var goes = Long.MAX_VALUE
        var gone: (() -> Unit)? = null
    }
    private val runs = ArrayList<Run>()
    private var ticking = false
    private val pose = Pose()
    private val before = Pose()

    /** The letter's [popup] comes. [fromX] and [fromY] lead to the last one, in shares of its height, or are 0. */
    fun enter(popup: View, fromX: Float = 0f, fromY: Float = 0f) {
        halt(popup)
        if (!ValueAnimator.areAnimatorsEnabled()) { settle(popup, 1f); return }
        val moves = Moves.of(popup.context)
        popup.cameraDistance = 6000 * popup.resources.displayMetrics.density
        val run = Run(popup, moves.popup, moves, fromX, fromY)
        runs += run
        show(run, run.began + FIRST)
        tick()
    }

    /** It goes, once it could be read. */
    fun leave(popup: View, gone: () -> Unit) {
        val run = runs.firstOrNull { it.view === popup }
        if (run == null || !ValueAnimator.areAnimatorsEnabled()) { halt(popup); gone(); return }
        run.gone = gone
        val goes = SystemClock.uptimeMillis() + run.stay
        run.goes = if (run.stay >= HELD) goes else maxOf(goes, run.began + READ)
        tick()
    }

    /** A held key's list opens. */
    fun unfold(list: View) {
        halt(list)
        if (!ValueAnimator.areAnimatorsEnabled()) { settle(list, 1f); return }
        list.scaleX = FOLDED; list.scaleY = FOLDED; list.translationY = 0f; list.alpha = 0f
        list.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(0).setDuration(OPEN).setInterpolator(DecelerateInterpolator()).start()
    }
    /** The list, or the keys' fading behind it, goes. */
    fun fold(view: View, gone: () -> Unit) {
        halt(view)
        if (!ValueAnimator.areAnimatorsEnabled()) { gone(); return }
        view.animate().scaleX(SMALLER).scaleY(SMALLER).alpha(0f).setStartDelay(0).setDuration(SHUT)
            .setInterpolator(AccelerateInterpolator()).withEndAction(gone).start()
    }

    /** Ends whatever [popup] is doing or was about to do. */
    fun halt(popup: View) { runs.removeAll { it.view === popup }; popup.animate().cancel() }

    /** The keys behind a held key's list fade back to `strength`. */
    fun dim(cover: View, strength: Float) {
        halt(cover)
        if (!ValueAnimator.areAnimatorsEnabled()) { settle(cover, strength); return }
        settle(cover, 0f)
        cover.animate().alpha(strength).setStartDelay(0).setDuration(OPEN).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun tick() {
        if (ticking || runs.isEmpty()) return
        ticking = true
        Choreographer.getInstance().postFrameCallback(this)
    }
    override fun doFrame(nanos: Long) {
        ticking = false
        val now = nanos / 1_000_000
        // What ends takes itself out of the list.
        for (run in runs.toList()) if (run in runs) show(run, now)
        // One that only waits for its key to lift asks for no frames.
        if (runs.any { it.goes != Long.MAX_VALUE || now < it.began + it.motion.come / it.pace }) tick()
    }

    private fun show(run: Run, now: Long) {
        val arrived = ((now - run.began) * run.pace / run.motion.come).coerceIn(0f, 1f)
        pose.rest()
        if (arrived < 1f) run.motion.coming(arrived, run.strength, pose, run.fromX, run.fromY)
        if (now >= run.goes) {
            val left = (now - run.goes) * run.pace / run.motion.go
            if (left >= 1f) { val gone = run.gone; runs.remove(run); gone?.invoke(); return }
            before.rest(); before.after(pose); pose.rest()
            run.motion.going(left, run.strength, pose); pose.after(before)
        }
        put(run.view, pose)
    }

    private val part = Rect()
    private fun put(view: View, pose: Pose) {
        val high = view.height
        view.scaleX = pose.wide; view.scaleY = pose.high
        view.translationX = pose.x * high; view.translationY = pose.y * high
        view.rotation = pose.turn; view.rotationX = pose.lean; view.rotationY = pose.spin
        view.alpha = pose.alpha.coerceIn(0f, 1f)
        blur(view, pose.blur)
        if (pose.cut > 0f) { part.set(0, -high, view.width, (high * (1 - pose.cut)).toInt()); view.clipBounds = part } else if (view.clipBounds != null) view.clipBounds = null
    }
    /** [amount] in dp. */
    fun blur(view: View, amount: Float) {
        val by = amount * view.resources.displayMetrics.density
        view.setRenderEffect(if (by < 0.5f) null else RenderEffect.createBlurEffect(by, by, Shader.TileMode.DECAL))
    }

    private fun settle(view: View, alpha: Float) { put(view, pose.rest()); view.alpha = alpha }
    /** What the first picture already shows of the movement, in milliseconds. */
    private const val FIRST = 8L
}
