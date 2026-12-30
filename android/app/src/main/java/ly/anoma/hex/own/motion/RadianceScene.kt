package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.os.Build
import kotlin.math.sin

/** The preview, live bar and retiring overlay use the same light field. */
internal class RadianceScene {
    private val light = FloatArray(6)
    private val frame = FloatArray(6)
    private var color = 0
    private var radius = 0f
    private var spectrum = 0f
    private var crest = 0f
    private var mirrored = false
    private var scale = 1f
    private var ready = false
    private val shader: RadiancePainter? by lazy {
        if (Build.VERSION.SDK_INT >= 33) try {
            RadianceShader()
        } catch (_: IllegalArgumentException) {
            null
        } else null
    }
    private val fallback by lazy { RadianceCanvas() }

    fun render(canvas: Canvas, stage: Stage, heard: Heard) {
        if (stage.wide <= 0f || stage.high <= 0f) return
        val motion = ValueAnimator.areAnimatorsEnabled()
        val time = if (motion) heard.time else 1f
        val seconds = if (motion) heard.processingMs / 1000f else 1f
        val release = if (heard.thinking) smooth(seconds / .24f) else 0f
        color = if (stage.accent == stage.ink) 0xffffe541.toInt() else stage.accent
        mirrored = heard.mirror
        scale = heard.scale

        // Expand from the middle, then let a broad crest carry the dots across the bar.
        // On Stop the listening clock freezes. Only the separate processing clock advances.
        val bloom = smooth(time / .29f)
        val listen = smooth((time - .22f) / .42f)
        val clock = time + if (heard.thinking) seconds else 0f
        val strength = if (motion) heard.level else .45f
        val peak = crest(clock)
        crest = peak + (.84f - peak) * (1f - listen) * (1f - release)
        radius = .11f + .59f * (bloom + (1f - bloom) * release)
        val shimmer = .09f + strength * (.26f + .16f * sin(time * 3.3f))
        spectrum = 1f - (1f - shimmer) * listen * (1f - release)
        for (i in light.indices) {
            val x = i / 5f
            val level = if (motion) .26f * strength + .74f * heard.ago(i * 1.15f) else strength
            val distance = x - peak
            val swell = 1f / (1f + 24f * distance * distance)
            val ripple = sin(time * 5.3f - x * 10f) * (.04f + .10f * level)
            val listening = .30f + .41f * level + (.19f + .49f * level) * swell + ripple
            val opening = .83f + (listening - .83f) * smooth(time / .55f)
            val processing = .63f + .18f * sin(seconds * 4.6f - x * 6f)
            light[i] = opening + (processing - opening) * release
        }
        ready = true
        draw(canvas, stage, if (motion) stage.previewSweep else 0f)
    }

    /** Cancel draws the light in to the middle, low, where it turns to colour and closes. A successful insert bends once and flicks to the right. */
    fun draw(canvas: Canvas, stage: Stage, sweep: Float, cancelled: Boolean = false) {
        if (!ready) return
        val pull = smooth(sweep / .32f)
        val travel = if (cancelled) 0f else smooth((sweep - .20f) / .8f)
        val wiggle = if (cancelled) 0f else sin(sweep * 12.57f) * (1f - sweep)
        val center = .5f + .98f * travel - .075f * wiggle
        val reach = if (cancelled) minOf(radius, folded(sweep)) else radius + (.42f - radius) * pull
        val rainbow = if (cancelled) smooth((sweep - .2f) / .35f) else spectrum + (1f - spectrum) * smooth(sweep * 2.8f)
        val spot = if (cancelled) .42f else crest + (center + .18f - crest) * pull
        for (i in frame.indices) {
            val bend = sin(sweep * 13f - i * 1.05f) * sin(sweep * 3.14159f)
            frame[i] = if (cancelled) .34f + .2f * sin(sweep * 3.14159f)
                else (light[i] + .24f * bend + .12f * wiggle).coerceAtLeast(.12f)
        }
        val height = stage.high * scale
        val save = canvas.save()
        canvas.clipRect(0f, 0f, stage.wide, stage.high)
        if (mirrored) canvas.scale(1f, -1f, stage.wide / 2f, stage.middle)
        canvas.translate(0f, stage.high - height)
        val renderer = if (canvas.isHardwareAccelerated) shader ?: fallback else fallback
        renderer.paint(canvas, stage.wide, height, stage.dp, color, frame, reach, rainbow, center, spot,
            if (stage.corner > 0f) minOf(stage.corner, height / 2f) else corner(stage.wide, height, stage.dp))
        canvas.restoreToCount(save)
    }

    companion object {
        const val SWEEP_MS = 480L
        const val CANCEL_MS = 360L
        /** Half the width a cancelled light still has, as a share of the bar: in at once, then slowly to nothing. */
        fun folded(sweep: Float) = .31f - .24f * sweep + .5f * (1f - smooth(sweep / .09f))
        /** One lower contour for the strip, voice bar, previews and exits. Small bars stay pills. */
        fun corner(width: Float, height: Float, dp: Float) = minOf(20f * dp, height / 2f, width / 2f)
        /** Where along the bar the crest is after [time] seconds, from 0 to 1. Every scene shares its walk. */
        fun crest(time: Float) = .5f + .39f * sin(time * 2.45f) + .09f * sin(time * 4.1f)
        /** The left edge of the light as it flicks to the right after a success. */
        fun tail(sweep: Float) = .5f + .98f * smooth((sweep - .2f) / .8f) - (.7f - .28f * smooth(sweep / .32f))
        fun smooth(value: Float): Float {
            val t = value.coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}

internal interface RadiancePainter {
    fun paint(canvas: Canvas, width: Float, height: Float, dp: Float, tint: Int,
              light: FloatArray, radius: Float, rainbow: Float, center: Float, spot: Float, corner: Float)
}
