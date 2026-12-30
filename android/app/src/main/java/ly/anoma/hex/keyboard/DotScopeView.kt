package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import ly.anoma.hex.R
import ly.anoma.hex.own.Heard
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.RadianceScene
import ly.anoma.hex.own.Scene
import ly.anoma.hex.own.Stage

/** The recording bar's picture of what is heard, in the chosen [Scene]. It moves only while a dictation runs. */
internal class DotScopeView(context: Context, /** Uncovers what comes after it as it leaves. */ private val veil: ly.anoma.hex.own.Unveil? = null,
                            private val onExitEnd: () -> Unit = {}) : View(context) {
    private val moves = Moves.of(context)
    private val heard = Heard()
    private val stage = Stage(resources.displayMetrics.density)
    private var scene = Scene.Dots
    val fillsWell get() = scene == Scene.Radiance
    /** Whether it needs the whole field, behind the controls too. */
    val fills get() = scene.fills
    /** Radiance draws its own contour in Standard, open at the top. Pills still need the round clip. */
    var open = false
    private var gain = 1f
    private var running = false

    /** Radiance's lower corners in pixels, where the field is rounder than the strip's. */
    var corner by stage::corner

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
    fun run(thinking: Boolean) { finish?.cancel(); running = true; heard.thinking = thinking; invalidate() }
    fun push(rms: Float) { if (!running || heard.thinking) return; heard.push(Heard.loudness(rms) * gain, SystemClock.uptimeMillis()); invalidate() }

    private var finish: ValueAnimator? = null
    val exiting get() = finish != null
    /** The light of a cancelled dictation is folding away. */
    var folding = false
        private set

    /** The input view is immediately reusable. Only the scene (never words)
     * finishes in the overlay, and a new take or detachment removes it. */
    fun completed(host: android.view.ViewGroup) {
        if (heard.thinking) exit(host, success = true)
    }

    fun dismiss(host: android.view.ViewGroup) {
        if (running && finish == null) exit(host, success = false)
    }

    private fun exit(host: android.view.ViewGroup, success: Boolean) {
        if (!isShown || !ValueAnimator.areAnimatorsEnabled() || width <= 0 || height <= 0) return
        finish?.cancel()
        val bounds = android.graphics.Rect(0,0,width,height)
        host.offsetDescendantRectToMyCoords(this,bounds)
        val radiance = fillsWell
        val frame = object : View(context) {
            private val motif = scene
            private val last = heard.still()
            var sweep = 0f
            override fun onDraw(canvas: Canvas) {
                stage.wide = width.toFloat(); stage.high = height.toFloat()
                motif.leave(canvas, stage, last, sweep, cancelled = !success)
            }
        }
        frame.layout(bounds.left,bounds.top,bounds.right,bounds.bottom)
        // The overlay no longer inherits the recording field’s rounded outline.
        if (fills && !open) {
            frame.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
                }
            }
            frame.clipToOutline = true
        }
        val overlay = if (host is StripView) host.sceneExit.overlay else host.overlay
        overlay.add(frame)
        folding = !success
        val leaving = scene
        veil?.follow(leaving, 0f, !success)
        val animation = ValueAnimator.ofFloat(0f,1f)
        finish = animation
        animation.duration = if (success) RadianceScene.SWEEP_MS else RadianceScene.CANCEL_MS
        animation.interpolator = android.view.animation.LinearInterpolator()
        animation.addUpdateListener {
            frame.sweep = it.animatedValue as Float
            // Gboard's light dims as it closes. The other scenes go by their own shapes.
            if (!success && radiance) frame.alpha = 1f - RadianceScene.smooth((frame.sweep - .82f) / .18f)
            frame.invalidate()
            veil?.follow(leaving, frame.sweep, !success)
        }
        animation.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                overlay.remove(frame)
                finish = null; folding = false; veil?.done()
                onExitEnd()
            }
        })
        animation.start()
    }

    override fun onDetachedFromWindow() {
        finish?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (!running) return
        heard.step(SystemClock.uptimeMillis())
        stage.wide = width.toFloat(); stage.high = height.toFloat()
        scene.render(canvas, stage, heard)
        if (running && isShown && ValueAnimator.areAnimatorsEnabled()) postInvalidateOnAnimation()
    }
    override fun onVisibilityAggregated(visible: Boolean) { super.onVisibilityAggregated(visible); if (visible) invalidate() }
}
