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
                            private val keyboardPalette:Boolean=false,private val onExitEnd: () -> Unit = {}) : View(context) {
    private val moves = Moves.of(context)
    private val heard = Heard()
    private val stage = Stage(resources.displayMetrics.density)
    private var scene = Scene.Dots
    /** Only Radiance brightens and fades in its own way. Tide shares its bounds, not its choreography. */
    val isRadiance get() = scene == Scene.Radiance
    private var bar: View? = null
    private var before: View? = null
    private var after: View? = null
    // Where the scene stands in this view, from left to right.
    private var from = 0f
    private var to = 0f
    private val point = FloatArray(2)

    /** Every other scene stays between the faces [before] and [after], wherever [bar] around them all has put them. */
    fun between(bar: View, before: View, after: View) { this.bar = bar; this.before = before; this.after = after; invalidate() }

    /** Asked with every picture: a control can come, go and move while a dictation runs. */
    private fun place() {
        from = 0f; to = width.toFloat()
        val bar = bar
        if (bar == null || scene.fills) return
        val left = across(this, bar, 0f)
        before?.let { from = (across(it, bar, it.width.toFloat()) - left + GAP * stage.dp).coerceIn(0f, to) }
        after?.let { to = minOf(to, across(it, bar, 0f) - left - GAP * stage.dp) }
        to = maxOf(from, to)
    }

    /** [x] of [view] as it is drawn, in the coordinates of [bar] around it. */
    private fun across(view: View, bar: View, x: Float): Float {
        point[0] = x
        var at: View? = view
        while (at != null && at !== bar) {
            point[1] = 0f
            if (!at.matrix.isIdentity) at.matrix.mapPoints(point)
            point[0] += at.left
            at = at.parent as? View
        }
        return point[0]
    }

    /** Radiance draws its own contour in Standard, open at the top. Pills still need the round clip. */
    var open = false
    private var gain = 1f
    private var running = false

    /** Radiance's lower corners in pixels, where the field is rounder than the strip's. */
    var corner by stage::corner

    fun clear() {
        running = false; heard.clear()
        appearance()
        invalidate()
    }
    /** A recording theme/scene may change without resetting the incoming speech or scene history. */
    fun appearance() {
        fun tone(id:Int)=if(keyboardPalette)ly.anoma.hex.own.PhoneLook.keyboardColor(context,id)else ly.anoma.hex.own.PhoneLook.color(context,id)
        val next=moves.scene;val ink=tone(R.color.ink)
        val accent=if(moves.sceneAccent)tone(R.color.accent) else ink
        val themeChanged=next!=scene||stage.ink!=ink||stage.accent!=accent
        scene = next; gain = moves.sceneGain / 100f
        heard.speed = moves.sceneSpeed / 100f; heard.decay = moves.sceneDecay / 100f
        heard.scale = moves.sceneScale / 100f; heard.mirror = moves.sceneMirror
        stage.ink = ink;stage.accent = accent
        if(themeChanged)invalidate()
    }
    /** A different visible recording surface is authoritative. Retire our pixels AND the exit animation. */
    fun suspendDrawing() { finish?.cancel(); animate().cancel(); alpha = 1f; clear() }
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
        val radiance = isRadiance
        // The controls change at once. The scene leaves where it stood.
        place()
        val start = from
        val span = to - from
        if (span <= 0f) return // no room between moving controls; never render a zero-width scene
        val frame = object : View(context) {
            private val motif = scene
            private val last = heard.still()
            var sweep = 0f
            override fun onDraw(canvas: Canvas) {
                stage.wide = span; stage.high = height.toFloat()
                canvas.translate(start, 0f)
                motif.leave(canvas, stage, last, sweep, cancelled = !success)
            }
        }
        frame.layout(bounds.left,bounds.top,bounds.right,bounds.bottom)
        // The overlay no longer inherits the recording field’s rounded outline.
        if (scene.fills && !open) {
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
        if (leaving.fills) veil?.across() else veil?.across(bounds.left + start, bounds.left + start + span)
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
        place()
        if (to > from) {
            stage.wide = to - from; stage.high = height.toFloat()
            canvas.translate(from, 0f)
            scene.render(canvas, stage, heard)
        }
        if (running && isShown && ValueAnimator.areAnimatorsEnabled()) postInvalidateOnAnimation()
    }
    override fun onVisibilityAggregated(visible: Boolean) { super.onVisibilityAggregated(visible); if (visible) invalidate() }

    companion object {
        /** From a control's face to the scene in dp, as far as Cancel and Hide keys are from each other. */
        const val GAP = 10f
    }
}
