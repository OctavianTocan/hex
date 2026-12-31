package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R

/** Suggestions › Show the likely next key: a visible but quiet ring around a confident next key: a letter, or
 * space when the word is whole. It is only drawn: no touch lands differently and nothing is typed ([TypingWord.nextKey]). */
internal class NextKey(private val plane: KeyPlaneView) {
    private var letter: Char? = null
    private var since = 0L
    private val at = Rect()
    private val accent = plane.context.getColor(R.color.accent)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * plane.metrics.density }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    fun show(next: Char?) {
        if (next == letter) return
        // The one before goes at once: a ring that lingers would point at the wrong key.
        letter = next; since = SystemClock.uptimeMillis()
        plane.invalidate()
    }

    fun draw(canvas: Canvas) {
        val next = letter ?: return
        val key = (if (next == ' ') plane.spaceKey else plane.letters[next])?.takeIf { it.isShown && it.width > 0 } ?: return
        if (plane.emojiOpen || plane.searching) return
        val open = if (ValueAnimator.areAnimatorsEnabled()) ((SystemClock.uptimeMillis() - since) / OPEN_MS).coerceIn(0f, 1f) else 1f
        key.getDrawingRect(at); plane.offsetDescendantRectToMyCoords(key, at)
        val density = plane.metrics.density
        // From a little outside the keycap onto its edge.
        val out = (1 - open) * 2 * density
        val left = at.left + key.paddingLeft - out; val top = at.top + key.paddingTop - out
        val right = at.right - key.paddingRight + out; val bottom = at.bottom - key.paddingBottom + out
        val round = 10 * density
        fill.color = ColorUtils.setAlphaComponent(accent, (24 + 14 * open).toInt())
        canvas.drawRoundRect(left, top, right, bottom, round, round, fill)
        val edge = if (ColorUtils.calculateContrast(accent,ColorUtils.setAlphaComponent(plane.caps.paints.key,255)) >= 2.5) accent else plane.ink
        ring.color = ColorUtils.setAlphaComponent(edge, (145 + 50 * open).toInt())
        canvas.drawRoundRect(left, top, right, bottom, round, round, ring)
        if (open < 1f) plane.postInvalidateOnAnimation()
    }
    private companion object { const val OPEN_MS = 95f }
}
