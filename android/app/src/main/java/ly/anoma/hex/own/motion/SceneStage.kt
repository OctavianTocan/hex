package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import ly.anoma.hex.own.RadianceScene.Companion.smooth
import kotlin.math.sin

/** How every scene but Radiance, which draws all of this itself, comes, moves and goes. It opens from the middle in
 * colour. A crest wanders along the bar with a soft light and a fainter, later echo behind the scene. While words are
 * written down it turns to colour again. Then it flicks away to the right, or folds inwards when cancelled.
 * The scenes keep their own shapes. Nothing here allocates while it runs. */
internal class SceneStage {
    private val matrix = Matrix()
    private val colour = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private val spectrum = LinearGradient(0f, 0f, 1f, 0f,
        intArrayOf(BLUE, 0xffff4f4a.toInt(), 0xffffc814.toInt(), 0xff21c96e.toInt(), BLUE),
        floatArrayOf(.1f, .34f, .5f, .66f, .9f), Shader.TileMode.CLAMP).also { colour.shader = it }
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val window = LinearGradient(0f, 0f, 1f, 0f, intArrayOf(0, OPAQUE, OPAQUE, 0),
        floatArrayOf(0f, .24f, .76f, 1f), Shader.TileMode.CLAMP).also { mask.shader = it }
    private val glow = Paint()
    private var glowColour = 0
    private var light: RadialGradient? = null

    fun render(canvas: Canvas, stage: Stage, scene: Scene, heard: Heard) {
        if (stage.wide <= 0f || stage.high <= 0f) return
        if (!ValueAnimator.areAnimatorsEnabled()) {
            if (heard.thinking) scene.processing(canvas, stage, 400L, 1f, false) else scene.draw(canvas, stage, heard)
            return
        }
        if (heard.thinking && stage.previewSweep > 0f) return leave(canvas, stage, scene, heard, stage.previewSweep, false)
        val open = smooth(heard.time / .42f)
        val settled = smooth((heard.time - .25f) / .5f)
        val release = if (heard.thinking) smooth(heard.processingMs / 240f) else 0f
        val shimmer = .05f + heard.level * (.2f + .1f * sin(heard.time * 3.3f))
        val rainbow = 1f - (1f - shimmer) * settled * (1f - release)
        // A small overshoot as it opens.
        val rise = .45f + .55f * open + .16f * sin(open * PI) * (1f - settled)
        on(canvas, stage, .12f + .88f * open, .5f, rainbow) {
            canvas.scale(.8f + .2f * open, rise, stage.wide / 2f, stage.middle)
            layers(canvas, stage, scene, heard, release)
        }
    }

    /** [sweep] runs from 0 to 1 as [heard], the last picture, leaves. */
    fun leave(canvas: Canvas, stage: Stage, scene: Scene, heard: Heard, sweep: Float, cancelled: Boolean) {
        if (stage.wide <= 0f || stage.high <= 0f) return
        if (cancelled) {
            on(canvas, stage, minOf(1f, 1.5f * RadianceScene.folded(sweep)), .5f, smooth((sweep - .2f) / .35f)) {
                canvas.scale(1f - .3f * sweep, 1f - .45f * smooth(sweep), stage.wide / 2f, stage.middle)
                layers(canvas, stage, scene, heard, if (heard.thinking) 1f else 0f)
            }
            return
        }
        val travel = smooth((sweep - .2f) / .8f)
        val wiggle = sin(sweep * 12.57f) * (1f - sweep)
        val bend = sin(sweep * 13f) * sin(sweep * PI)
        on(canvas, stage, 1f - .56f * smooth(sweep / .32f), .5f + .98f * travel - .075f * wiggle, 1f) {
            canvas.translate(stage.wide * (.3f * travel - .04f * wiggle), 0f)
            canvas.scale(1f + .12f * travel, 1f + .28f * bend, stage.wide / 2f, stage.middle)
            layers(canvas, stage, scene, heard, 1f, (sweep * RadianceScene.SWEEP_MS).toLong())
        }
    }

    /** Light, echo, scene. [release] of 1 is the finishing picture. */
    private fun layers(canvas: Canvas, stage: Stage, scene: Scene, heard: Heard, release: Float, later: Long = 0L) = with(stage) {
        val ms = ((heard.processingMs + later) * heard.speed).toLong()
        val at = if (release > 0f) .5f + .42f * sin(ms / 1000f * 3.93f) * release else RadianceScene.crest(heard.time)
        if (light == null || glowColour != accent) {
            glowColour = accent
            light = RadialGradient(0f, 0f, 1f, intArrayOf(accent, accent and 0x55ffffff, accent and 0xffffff),
                floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
            glow.shader = light
        }
        matrix.setScale(wide * .34f, high * .72f); matrix.postTranslate(at * wide, middle)
        light?.setLocalMatrix(matrix)
        glow.alpha = (255 * (.09f + .2f * heard.level + .1f * release)).toInt()
        canvas.drawRect(0f, 0f, wide, high, glow)
        if (release < 1f) {
            if (!plain && scene !in ALREADY_DEEP) {
                val echo = canvas.saveLayerAlpha(0f, 0f, wide, high, (76 * (1f - release)).toInt())
                canvas.scale(1.04f, .74f, wide / 2f, middle)
                scene.draw(canvas, stage, heard, back = 5f)
                canvas.restoreToCount(echo)
            }
            if (release > 0f) {
                val last = canvas.saveLayerAlpha(0f, 0f, wide, high, (255 * (1f - release)).toInt())
                scene.draw(canvas, stage, heard)
                canvas.restoreToCount(last)
            } else scene.draw(canvas, stage, heard)
        }
        if (release > 0f) scene.processing(canvas, stage, ms, release, true)
    }

    /** [block] in a layer of its own, tinted by the spectrum and seen only within [reach] of [center], both shares of the width. */
    private inline fun on(canvas: Canvas, stage: Stage, reach: Float, center: Float, rainbow: Float, block: () -> Unit) {
        if (reach <= 0f) return
        val wide = stage.wide; val high = stage.high
        val layer = canvas.saveLayer(0f, 0f, wide, high, null)
        val inner = canvas.save()
        block()
        canvas.restoreToCount(inner)
        if (rainbow > .01f) {
            val width = maxOf(.5f, reach * 1.1f) * wide
            matrix.setScale(width, 1f); matrix.postTranslate(center * wide - width / 2f, 0f)
            spectrum.setLocalMatrix(matrix)
            colour.alpha = (235 * rainbow.coerceIn(0f, 1f)).toInt()
            canvas.drawRect(0f, 0f, wide, high, colour)
        }
        if (reach < .999f || center != .5f) {
            matrix.setScale(2f * reach * wide, 1f); matrix.postTranslate((center - reach) * wide, 0f)
            window.setLocalMatrix(matrix)
            canvas.drawRect(0f, 0f, wide, high, mask)
        }
        canvas.restoreToCount(layer)
    }

    private companion object {
        const val PI = 3.14159f
        const val BLUE = 0xff3382ff.toInt()
        const val OPAQUE = 0xff000000.toInt()
        /** These fill the bar or stand in several layers of their own. An echo would only blur them. */
        val ALREADY_DEEP = setOf(Scene.Dots, Scene.Silk, Scene.Tide, Scene.Glow, Scene.Pixels)
    }
}
