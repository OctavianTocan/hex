package ly.anoma.hex.own

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import ly.anoma.hex.keyboard.KeyPaints
import ly.anoma.hex.keyboard.KeyShape
import ly.anoma.hex.keyboard.KeyboardMetrics

/** A key's drawn background in [KeyLook]'s way. Pressed it changes at once, and lifted it fades back. */
internal class KeyFace private constructor(pressed: Drawable, resting: Drawable) : StateListDrawable() {
    init {
        addState(PRESSED, pressed)
        addState(intArrayOf(), resting)
    }

    override fun onStateChange(state: IntArray): Boolean {
        setExitFadeDuration(if (PRESSED[0] in state) 0 else FADE)
        return super.onStateChange(state)
    }

    /** As tall as it may be and in the middle of its key. */
    private class Pill(private val most: Int) : GradientDrawable() {
        override fun setBounds(left: Int, top: Int, right: Int, bottom: Int) {
            val spare = ((bottom - top - most) / 2).coerceAtLeast(0)
            super.setBounds(left, top + spare, right, bottom - spare)
            cornerRadius = (bottom - top - 2 * spare) / 2f
        }
    }

    companion object {
        private val PRESSED = intArrayOf(android.R.attr.state_pressed)
        private const val FADE = 90
        private const val PILL = 36f

        fun of(paints: KeyPaints, shape: KeyShape, colour: Int, pressed: Int, density: Float): KeyFace {
            val own = paints.borders || shape == KeyShape.Round
            val (letter, space, spacePressed) = paints.bareFill
            fun drawn(colour: Int) = when {
                !paints.borders && shape != KeyShape.Plain -> Pill((PILL * density).toInt())
                paints.round && shape == KeyShape.Round -> Pill(Int.MAX_VALUE)
                else -> GradientDrawable().apply { cornerRadius = KeyboardMetrics.CORNER * density }
            }.apply { setColor(colour) }
            return when {
                own -> KeyFace(drawn(pressed), drawn(colour))
                shape == KeyShape.Space -> KeyFace(drawn(spacePressed), drawn(space))
                else -> KeyFace(drawn(letter), drawn(Color.TRANSPARENT))
            }
        }
    }
}
