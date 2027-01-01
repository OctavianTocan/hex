package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexLightBars

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import ly.anoma.hex.R

/** An upward pull from Delete previews an entire, bounded, unchanged field. Nothing is selected during preview. */
internal class WholeFieldSwipe(private val plane: KeyPlaneView, private val key: KeyCap, private var commit: FieldWipe?, contactY: Float) {
    private val d = plane.metrics.density
    private var amount = 0f
    private var armed = false
    private val at = Rect().also { key.getDrawingRect(it); plane.offsetDescendantRectToMyCoords(key,it) }
    private val travel = WipeTravel.at(at.top.toFloat(),key.height.toFloat(),d,contactY)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun move(rise: Float) {
        amount = (rise / travel.distance).coerceIn(0f,1f)
        val next = commit != null && if (armed) amount > .82f else amount == 1f
        if (next != armed) { armed = next; plane.slideTick(); if (next) plane.announceForAccessibility(plane.context.getString(R.string.swipe_clear_lift)) }
        plane.invalidate()
    }
    fun unavailable() { commit = null; move(0f) }
    fun owns(start: Int, end: Int) = commit?.owns(start, end) != false
    fun lift() {
        if (!armed) return
        val cleared = commit?.invoke() == true
        plane.announceForAccessibility(plane.context.getString(if (cleared) R.string.swipe_clear_done else R.string.swipe_clear_unavailable))
    }
    fun draw(canvas: Canvas) {
        key.getDrawingRect(at); plane.offsetDescendantRectToMyCoords(key,at)
        val red = if (plane.context.hexLightBars()) 0xffb3261e.toInt() else 0xfff2b8b5.toInt()
        val x = at.exactCenterX(); val y = at.exactCenterY(); val top = travel.top
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND; paint.strokeWidth = 9*d
        paint.color = plane.caps.paints.popup; canvas.drawLine(x,top,x,y,paint)
        val handle = y - (y-top)*amount
        paint.color = if (commit == null) plane.caps.paints.quiet else red; canvas.drawLine(x,handle,x,y,paint); paint.style = Paint.Style.FILL; canvas.drawCircle(x,handle,7*d,paint)
        val label = plane.context.getString(when { commit == null -> R.string.swipe_clear_unavailable; armed -> R.string.swipe_clear_lift; else -> R.string.swipe_clear_pull })
        paint.textSize = 14*d; val w = minOf(paint.measureText(label)+24*d,plane.width-8*d)
        val left = (x-w/2).coerceIn(4*d, maxOf(4*d,plane.width-w-4*d)); val base = maxOf(34*d,top-5*d)
        paint.color = plane.caps.paints.popup; canvas.drawRoundRect(left,base-30*d,left+w,base,15*d,15*d,paint)
        paint.color = plane.ink; paint.textAlign = Paint.Align.CENTER
        canvas.drawText(label,left+w/2,base-15*d-(paint.ascent()+paint.descent())/2,paint)
    }
}
