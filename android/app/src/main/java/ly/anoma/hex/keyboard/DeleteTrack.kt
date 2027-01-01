package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexLightBars

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import kotlin.math.floor
import ly.anoma.hex.R

/** Where the finger is on a [DeleteTrack], in marks: letters [step] wide, then words [WORD] times as wide. */
internal class TrackScale(private val step: Float, private val letters: Int = DeleteSlide.LETTERS) {
    /** The mark a finger [distance] from where it was held is on, given the one it was on. Going back takes a little more than
     * going on, so that a finger resting on an edge doesn't flicker. */
    fun mark(distance: Float, was: Int): Int {
        val at = when {
            distance <= 0 -> 0f
            distance <= letters * step -> distance / step
            else -> letters + (distance - letters * step) / (step * WORD)
        }
        return if (at >= was + 1 || at < was - BACK) floor(at).toInt() else was
    }
    fun distance(mark: Int) = minOf(mark, letters) * step + maxOf(0, mark - letters) * step * WORD

    companion object {
        const val WORD = 2.5f
        private const val BACK = 0.25f
        const val MIN = 5
        const val MAX = 16
        const val DEFAULT = 9
        fun clamp(dp: Int) = dp.coerceIn(MIN, MAX)
    }
}

/** Gestures › Hold and slide to delete: a ruler over Delete's row. Sliding away from Delete marks the text before the cursor,
 * selected in the field and struck through here; sliding back restores it. Only lifting deletes, and only what is still there
 * as it was marked ([DeleteSlide.intact]). */
internal class DeleteTrack(private val plane: KeyPlaneView, private val key: KeyCap, private val slide: DeleteSlide, private val origin: Float) {
    private val density = plane.metrics.density
    // Red for what is about to go, whatever the theme: Material's error colours.
    private val light = plane.context.hexLightBars()
    private val red = if (light) 0xFFB3261E.toInt() else 0xFFF2B8B5.toInt()
    private val onRed = if (light) 0xFFFFFFFF.toInt() else 0xFF601410.toInt()
    private val snap = plane.ime.feedback.slideWordSnap
    private val scale = TrackScale(plane.ime.feedback.slideDeleteStep * density, if (snap) 0 else DeleteSlide.LETTERS)
    private var fromMark = 0f
    private var toMark = 0f
    private var changedAt = 0L
    private fun displayed(now: Long): Float {
        if (!moves || !snap) return toMark
        val t = ((now-changedAt)/76f).coerceIn(0f,1f)
        return fromMark+(toMark-fromMark)*(1-(1-t)*(1-t))
    }
    private val began = SystemClock.uptimeMillis()
    private val moves = ValueAnimator.areAnimatorsEnabled()
    private var finger = 0f
    private val at = Rect().also { key.getDrawingRect(it); plane.offsetDescendantRectToMyCoords(key, it) }
    /** Delete is on the left for some layouts: then away from it is to the right. */
    private val way = if (at.centerX() < plane.width / 2) 1 else -1
    private val paints = plane.caps.paints
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    val marks get() = slide.words

    /** The finger is at [x] on the key. True when it marks more or less than before. */
    fun move(x: Float): Boolean {
        finger = maxOf(0f, (x - origin) * way)
        val changed = slide.select(scale.mark(finger, slide.words))
        // In word mode the handle belongs to the selected mark; finger jitter inside it changed nothing to draw.
        if (changed || !snap) plane.invalidate()
        if (changed) {
            val now = SystemClock.uptimeMillis()
            fromMark = displayed(now); toMark = scale.distance(slide.words); changedAt = now
        }
        return changed
    }
    fun restore(): Boolean {
        val changed = slide.select(0)
        if (changed) { fromMark = 0f; toMark = 0f; finger = 0f; plane.invalidate() }
        return slide.words == 0
    }
    /** The field changed its selection. False: somebody else did, and nothing here holds any more. */
    fun owns(start: Int, end: Int) = slide.owns(start, end)
    /** Lifted: what is marked goes. */
    fun lift() {
        if (slide.words == 0) return
        val count = DeleteSlide.characters(slide.marked)
        if (plane.ime.engine.deleteMarked(slide))
            plane.announceForAccessibility(plane.resources.getQuantityString(R.plurals.slide_delete_done, count, count))
    }

    fun draw(canvas: Canvas) {
        val gap = 4 * density
        val top = at.top + key.paddingTop + 0f
        val bottom = at.bottom - key.paddingBottom - 0f
        val near = if (way < 0) at.left - gap else at.right + gap
        val far = if (way < 0) plane.metrics.side + gap else plane.width - plane.metrics.side - gap
        if (bottom <= top || (far - near) * way <= 0) return
        val open = if (moves) ((SystemClock.uptimeMillis() - began) / OPEN_MS).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) } else 1f
        val edge = near + (far - near) * (.5f + .5f * open)
        fun span(from: Float, to: Float) = box.set(minOf(from, to), top, maxOf(from, to), bottom)
        canvas.save()
        span(near, edge)
        val round = (bottom - top) / 2
        // The keys below are covered: they can't be typed while Delete is held.
        paint.style = Paint.Style.FILL; paint.color = paints.popup
        canvas.drawRoundRect(box, round, round, paint)
        canvas.clipRect(box)
        val middle = (top + bottom) / 2
        val room = (far - near) * way
        fun place(distance: Float) = near + way * (START * density + distance)
        val handle = place(if (snap) displayed(SystemClock.uptimeMillis()) else minOf(finger, scale.distance(slide.most))).let { if (way < 0) maxOf(it, far + gap) else minOf(it, far - gap) }
        // A line for each mark: long ones every five letters and for words, faint past the beginning of the text.
        paint.strokeWidth = 1.5f * density; paint.strokeCap = Paint.Cap.ROUND; paint.color = paints.quiet
        var mark = 1
        while (START * density + scale.distance(mark) < room) {
            val x = place(scale.distance(mark))
            val half = (if (snap || mark % 5 == 0 || mark > DeleteSlide.LETTERS) 9 else 5) * density
            paint.alpha = if (mark <= slide.most) 255 else 60
            canvas.drawLine(x, middle - half, x, middle + half, paint)
            mark++
        }
        if (slide.words > 0) {
            span(near, handle)
            val inner = 8 * density
            paint.color = red
            canvas.drawRoundRect(box, inner, inner, paint)
            canvas.clipRect(box)
            paint.color = onRed; paint.textSize = 15 * density
            paint.isStrikeThruText = true
            // The end of the text stands next to the cursor's side, and more of it shows as the finger goes on.
            val text = slide.marked.replace('\n', ' ').takeLast(SHOWN)
            val wide = paint.measureText(text)
            val x = if (way < 0) near - 12 * density - wide else maxOf(handle - 12 * density - wide, near + 12 * density)
            canvas.drawText(text, x, middle - (paint.ascent() + paint.descent()) / 2, paint)
            paint.isStrikeThruText = false
        }
        canvas.restore()
        // The handle of an expressive slider: a thin upright bar, taller than its track.
        paint.color = if (slide.words > 0) red else paints.quiet
        val half = 2 * density
        canvas.drawRoundRect(handle - half, top - half, handle + half, bottom + half, half, half, paint)
        if (open < 1f || moves && snap && SystemClock.uptimeMillis()-changedAt < 76L) plane.postInvalidateOnAnimation()
    }

    companion object {
        fun direction(plane: KeyPlaneView,key: KeyCap): Int {
            val pos = Rect(); key.getDrawingRect(pos); plane.offsetDescendantRectToMyCoords(key,pos)
            return if (pos.centerX() < plane.width/2) 1 else -1
        }
        private const val OPEN_MS = 100f
        /** From Delete's edge to the first mark. */
        const val START = 14f
        const val SHOWN = 60
    }
}
