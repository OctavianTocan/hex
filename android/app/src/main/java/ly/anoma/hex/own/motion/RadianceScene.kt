package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.os.Build
import kotlin.math.sin

/** One instance per drawing surface. Only the six light heights follow the microphone. */
internal class RadianceScene {
    private val light = FloatArray(6)
    private var color = 0
    private var spread = 0f
    private var spectrum = 0f
    private var drift = 0f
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
        val accepted = heard.thinking
        val seconds = if (motion) heard.processingMs / 1000f else 1f
        val release = if (accepted) smooth(seconds / .24f) else 0f
        color = if (stage.accent == stage.ink) 0xffffe438.toInt() else stage.accent
        mirrored = heard.mirror
        scale = heard.scale
        val bloom = smooth(time / .34f)
        spread = bloom + (1f - bloom) * release
        spectrum = 1f - smooth((time - .22f) / .38f) * (1f - release)
        drift = .12f * sin(seconds * 2.4f) * release
        for (i in light.indices) {
            val phase = time * 1.65f + i * 1.3f
            val level = if (motion) .32f * heard.level + .68f * heard.ago(i * .83f) else .43f
            val listening = .245f + .035f * sin(phase) + level * (.68f + .12f * sin(phase * 1.6f))
            val opening = .68f + (listening - .68f) * smooth(time / .6f)
            val processing = .66f + .12f * sin(seconds * 3f - i * 1.2f)
            light[i] = opening + (processing - opening) * release
        }
        ready = true
        draw(canvas, stage, if (motion) stage.previewSweep else 0f)
    }

    /** The overlay reuses the last frame after the view clears its audio buffer. */
    fun draw(canvas: Canvas, stage: Stage, sweep: Float = 0f) {
        if (!ready) return
        val progress = smooth(sweep)
        val rainbow = spectrum + (1f - spectrum) * smooth(sweep * 3f)
        val height = stage.high * scale
        val save = canvas.save()
        canvas.clipRect(0f, 0f, stage.wide, stage.high)
        if (mirrored) canvas.scale(1f, -1f, stage.wide / 2f, stage.middle)
        canvas.translate(0f, stage.high - height)
        val renderer = if (canvas.isHardwareAccelerated) shader ?: fallback else fallback
        val width = spread + (1f - spread) * smooth(sweep * 3f)
        renderer.paint(canvas, stage.wide, height, stage.dp, color, light, width, rainbow, drift, progress)
        canvas.restoreToCount(save)
    }

    companion object {
        const val SWEEP_MS = 480L
        fun smooth(value: Float): Float {
            val t = value.coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}

internal interface RadiancePainter {
    fun paint(canvas: Canvas, width: Float, height: Float, dp: Float, tint: Int,
              light: FloatArray, spread: Float, rainbow: Float, drift: Float, sweep: Float)
}
