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
import ly.anoma.hex.own.processing

/** The recording bar's picture of what is heard, in the chosen [Scene]. It moves only while a dictation runs. */
internal class DotScopeView(context: Context, private val onExitEnd: () -> Unit = {}) : View(context) {
    private val moves = Moves.of(context)
    private var heard = Heard()
    private val stage = Stage(resources.displayMetrics.density)
    private var scene = Scene.Dots
    val fillsWell get() = scene == Scene.Radiance
    /** Radiance draws its own contour in Standard, open at the top. Pills still need the round clip. */
    var open = false
    private var gain = 1f
    private var running = false

    /** Radiance's lower corners in pixels, where the field is rounder than the strip's. */
    var corner by stage::corner

    /** Go on from [other]'s picture when the keys hide under a dictation, so the light doesn't open again. */
    fun adopt(other: DotScopeView) {
        heard = other.heard; scene = other.scene; gain = other.gain
        stage.ink = other.stage.ink; stage.accent = other.stage.accent
    }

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

    /** The input view is immediately reusable. Only the scene (never words)
     * finishes in the overlay, and a new take or detachment removes it. */
    fun completed(host: android.view.ViewGroup) {
        if (heard.thinking) exit(host, success = true)
    }

    fun dismiss(host: android.view.ViewGroup) {
        if (running && fillsWell && finish == null) exit(host, success = false)
    }

    private fun exit(host: android.view.ViewGroup, success: Boolean) {
        if (!isShown || !ValueAnimator.areAnimatorsEnabled() || width <= 0 || height <= 0) return
        finish?.cancel()
        val bounds = android.graphics.Rect(0,0,width,height)
        host.offsetDescendantRectToMyCoords(this,bounds)
        val radiance = fillsWell
        val frame = object : View(context) {
            private val motif = scene
            private val elapsed = heard.processingMs
            var sweep = 0f
            override fun onDraw(canvas: Canvas) {
                if (radiance) return stage.radiance.draw(canvas, stage, sweep, cancelled = !success)
                canvas.scale(1f,if (heard.mirror) -heard.scale else heard.scale,width/2f,height/2f)
                motif.processing(canvas,stage,elapsed,1f,true)
            }
        }
        frame.layout(bounds.left,bounds.top,bounds.right,bounds.bottom)
        // The overlay no longer inherits the recording field’s rounded outline.
        if (radiance && !open) {
            frame.outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
                }
            }
            frame.clipToOutline = true
        }
        val overlay = if (radiance && host is StripView) host.sceneExit.overlay else host.overlay
        overlay.add(frame)
        val animation = ValueAnimator.ofFloat(1f,0f)
        finish = animation
        animation.duration = when {
            !radiance -> 120L
            success -> RadianceScene.SWEEP_MS
            else -> RadianceScene.CANCEL_MS
        }
        if (radiance) animation.interpolator = android.view.animation.LinearInterpolator()
        animation.addUpdateListener {
            val a = it.animatedValue as Float
            when {
                radiance -> {
                    frame.sweep = 1f - a
                    if (!success) frame.alpha = 1f - RadianceScene.smooth((frame.sweep - .6f) / .4f)
                    frame.invalidate()
                }
                else -> {
                    frame.alpha = a
                    frame.scaleX = .58f + .42f*a
                    frame.scaleY = a
                }
            }
        }
        animation.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                overlay.remove(frame)
                finish = null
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
