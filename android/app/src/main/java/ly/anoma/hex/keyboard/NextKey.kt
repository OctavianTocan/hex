package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import ly.anoma.hex.R
import ly.anoma.hex.own.SceneMotionSetting
import ly.anoma.hex.own.Silhouette

/** Purely a visible cue. It never changes touch geometry or chooses or types a key. */
internal class NextKey(private val plane: KeyPlaneView) {
    private var letter: Char? = null
    private var look = HintLook()
    private var since = 0L
    private var seen = false
    private val at = Rect()
    private val bounds = RectF()
    private val renderer = NextKeyRenderer()
    private val accent = plane.context.hexColor(R.color.accent)
    private val keyboard = plane.context.hexColor(R.color.keyboard)
    private var moving = false
    private val policy = SceneMotionSetting(plane.context) { moving = SceneMotionSetting.enabled(plane.context); plane.invalidate() }

    fun show(next: Char?) {
        val wanted = next?.let { plane.ime.feedback.nextKeyLook } ?: look
        if (next == letter && wanted == look) return
        // The one before goes at once: a ring that lingers would point at the wrong key.
        letter = next; look = wanted; since = SystemClock.uptimeMillis(); seen = false
        if (next != null && plane.isAttachedToWindow) policy.start()
        plane.invalidate()
    }
    fun attached() { if (plane.ime.feedback.nextKey) policy.start() }
    fun detached() { policy.stop(); letter = null; seen = false }

    fun draw(canvas: Canvas) {
        val next = letter ?: return
        if (!plane.ime.feedback.nextKey || !plane.isShown || plane.emojiOpen || plane.searching || plane.current?.symbols != false) return
        val frame = HintFrame.at(look.motion, SystemClock.uptimeMillis() - since, moving)
        val first = paint(canvas, if (next == ' ') plane.spaceKey else plane.letters[next], frame)
        val twin = if (next == ' ') paint(canvas, plane.spaceTwin, frame) else false
        if (!first && !twin) return
        if (!seen) { seen = true; plane.ime.engine.nextKeyDrawn(next) }
        if (!frame.done) plane.postInvalidateDelayed(HintLook.FRAME_MS)
    }

    private fun paint(canvas: Canvas, key: KeyCap?, frame: HintFrame): Boolean {
        if (key == null || !key.isShown || key.width <= 0 || key.height <= 0) return false
        key.getDrawingRect(at); plane.offsetDescendantRectToMyCoords(key, at)
        bounds.set(at.left + key.paddingLeft.toFloat(), at.top + key.paddingTop.toFloat(),
            at.right - key.paddingRight.toFloat(), at.bottom - key.paddingBottom.toFloat())
        val paints = plane.caps.paints; val density = plane.metrics.density
        if (!paints.borders && key.shape == KeyShape.Space && bounds.height() > 36f * density) {
            val center = bounds.centerY(); bounds.top = center - 18f * density; bounds.bottom = center + 18f * density
        }
        if (bounds.width() <= 0f || bounds.height() <= 0f) return false
        val shape = when {
            key.shape == KeyShape.Honey -> Silhouette.Hexagon
            key.shape == KeyShape.Round && paints.round || key.shape == KeyShape.Space && !paints.borders -> Silhouette.Capsule
            paints.borders -> paints.silhouette
            else -> Silhouette.Classic
        }
        val detail = if (key.shape == KeyShape.Honey) -1 else if (shape == Silhouette.Capsule) 100 else paints.detail
        renderer.draw(canvas, bounds, density, shape, detail, if (paints.borders) paints.corner * density else 10f * density,
            look, frame, accent, key.hintFill, key.label?.currentTextColor ?: paints.letterInk, keyboard)
        return true
    }
}
