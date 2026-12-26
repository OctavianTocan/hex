package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import ly.anoma.hex.R
import ly.anoma.hex.own.Heard
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.Scene
import ly.anoma.hex.own.Stage

/** The recording bar's picture of what is heard, in the chosen [Scene]. It moves only while a dictation runs. */
internal class DotScopeView(context: Context) : View(context) {
    private val moves = Moves.of(context)
    private val heard = Heard()
    private val stage = Stage(resources.displayMetrics.density)
    private var scene = Scene.Dots
    private var gain = 1f
    private var running = false

    fun clear() {
        running = false; heard.clear()
        scene = moves.scene; gain = moves.sceneGain / 100f
        heard.speed = moves.sceneSpeed / 100f; heard.decay = moves.sceneDecay / 100f
        heard.scale = moves.sceneScale / 100f; heard.mirror = moves.sceneMirror
        stage.ink = context.getColor(R.color.ink)
        stage.accent = if (moves.sceneAccent) context.getColor(R.color.accent) else stage.ink
        invalidate()
    }
    /** A dictation runs. With [thinking] it is being written down. */
    fun run(thinking: Boolean) { running = true; heard.thinking = thinking; invalidate() }
    fun push(rms: Float) { heard.push(Heard.loudness(rms) * gain, SystemClock.uptimeMillis()); invalidate() }

    override fun onDraw(canvas: Canvas) {
        heard.step(SystemClock.uptimeMillis())
        stage.wide = width.toFloat(); stage.high = height.toFloat()
        scene.render(canvas, stage, heard)
        if (running && isShown && ValueAnimator.areAnimatorsEnabled()) postInvalidateOnAnimation()
    }
    override fun onVisibilityAggregated(visible: Boolean) { super.onVisibilityAggregated(visible); if (visible) invalidate() }
}
