package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import ly.anoma.hex.keyboard.KeyPaints
import ly.anoma.hex.keyboard.KeyShape

/** A key's drawn background in [KeyLook]'s way. Pressed it changes at once, and lifted it fades back. Android's own list of
 * states can fade too, but it divides by the fade's length: with none for a press, a key pressed again while it still
 * faded took the whole keyboard down. */
internal class KeyFace private constructor(private val pressed: Drawable, private val resting: Drawable) : Drawable() {
    private var down = false
    private var liftedAt = -FADE

    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val now = android.R.attr.state_pressed in state
        if (now == down) return false
        down = now
        liftedAt = if (now || !ValueAnimator.areAnimatorsEnabled()) -FADE else SystemClock.uptimeMillis()
        invalidateSelf()
        return true
    }
    override fun jumpToCurrentState() { liftedAt = -FADE; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val left = if (down) FADE else (FADE - (SystemClock.uptimeMillis() - liftedAt)).coerceIn(0, FADE)
        if (left < FADE) resting.draw(canvas)
        if (left > 0) { pressed.alpha = (255 * left / FADE).toInt(); pressed.draw(canvas) }
        if (left in 1 until FADE || !down && left == FADE) invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) { pressed.bounds = bounds; resting.bounds = bounds }
    override fun getOutline(outline: Outline) = resting.getOutline(outline)
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    /** As tall as it may be and in the middle of its key. */
    private class Pill(private val most: Int) : GradientDrawable() {
        override fun setBounds(left: Int, top: Int, right: Int, bottom: Int) {
            val spare = ((bottom - top - most) / 2).coerceAtLeast(0)
            super.setBounds(left, top + spare, right, bottom - spare)
            cornerRadius = (bottom - top - 2 * spare) / 2f
        }
    }

    companion object {
        private const val FADE = 90L
        private const val PILL = 36f

        fun of(paints: KeyPaints, shape: KeyShape, colour: Int, pressed: Int, density: Float): KeyFace {
            val own = paints.borders || shape == KeyShape.Round
            val (letter, space, spacePressed) = paints.bareFill
            fun drawn(colour: Int) = when {
                !paints.borders && shape != KeyShape.Plain -> Pill((PILL * density).toInt())
                paints.round && shape == KeyShape.Round -> Pill(Int.MAX_VALUE)
                else -> GradientDrawable().apply { cornerRadius = paints.corner * density }
            }.apply { setColor(colour) }
            return when {
                own -> KeyFace(drawn(pressed), drawn(colour))
                shape == KeyShape.Space -> KeyFace(drawn(spacePressed), drawn(space))
                else -> KeyFace(drawn(letter), drawn(Color.TRANSPARENT))
            }
        }
    }
}
