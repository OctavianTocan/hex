package ly.anoma.hex.keyboard

import android.graphics.Canvas
import android.os.SystemClock
import ly.anoma.hex.own.BuddyPainter
import ly.anoma.hex.own.SceneMotionSetting
import ly.anoma.hex.own.TypingBuddy

/** A purely visual observer of down events. The key's existing dispatcher keeps all input ownership. */
internal class BuddyAnimation(private val plane: KeyPlaneView, private val buddy: TypingBuddy) {
    private val painter = BuddyPainter()
    private val origin = IntArray(2)
    private val target = IntArray(2)
    private var x = 0f
    private var y = 0f
    private var began = 0L
    private var scheduled = false
    private var lastFrame = 0L
    private val frame = Runnable { scheduled = false; if (plane.isShown && plane.isAttachedToWindow) plane.invalidate() else clear() }
    private fun allowed() = plane.isShown && plane.isAttachedToWindow && !plane.emojiOpen && !plane.searching && plane.ime.engine.measureField()
    private fun schedule(delay: Long) {
        if (scheduled) return
        scheduled = true; plane.postDelayed(frame,delay.coerceAtLeast(0L))
    }
    fun touch(key: KeyCap) {
        if (!allowed() || !SceneMotionSetting.enabled(plane.context)) { clear(); return }
        plane.getLocationInWindow(origin);key.getLocationInWindow(target)
        // Aim at the lower key edge, so the glyph and hint remain easy to see during a reaction.
        x=target[0]-origin[0]+key.width*.5f;y=target[1]-origin[1]+key.height*.77f
        began=SystemClock.uptimeMillis();schedule((lastFrame+BuddyPainter.FRAME-began).coerceAtLeast(0L))
    }
    fun draw(canvas: Canvas) {
        if (!allowed()) { clear(); return }
        val now=SystemClock.uptimeMillis();lastFrame=now
        val moving=began!=0L && now-began<BuddyPainter.DURATION && SceneMotionSetting.enabled(plane.context)
        val progress=if(moving)(now-began)/BuddyPainter.DURATION.toFloat() else 1f
        val half=minOf(plane.metrics.density*12f, plane.width*.034f)
        painter.draw(canvas,buddy,plane.width.toFloat(),plane.height.toFloat(),half,x,y,progress)
        if(moving)schedule(BuddyPainter.FRAME) else clear()
    }
    fun clear() { began=0L;x=0f;y=0f;if(scheduled)plane.removeCallbacks(frame);scheduled=false }
}
