package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.keyboard.KeyPaints
import ly.anoma.hex.keyboard.KeyShape

/** A key's drawn background in [KeyLook]'s way. Pressed it changes at once, and lifted it fades back. Android's own list of
 * states can fade too, but it divides by the fade's length: with none for a press, a key pressed again while it still
 * faded took the whole keyboard down. */
internal class KeyFace private constructor(private val pressed: Drawable, private val resting: Drawable) : Drawable() {
    private var down = false
    private var liftedAt = -FADE

    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val now = android.R.attr.state_pressed in state
        if (now == down) return false
        down = now
        liftedAt = if (now || !ValueAnimator.areAnimatorsEnabled()) -FADE else SystemClock.uptimeMillis()
        invalidateSelf()
        return true
    }
    override fun jumpToCurrentState() { liftedAt = -FADE; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val left = if (down) FADE else (FADE - (SystemClock.uptimeMillis() - liftedAt)).coerceIn(0, FADE)
        if (left < FADE) resting.draw(canvas)
        if (left > 0) { pressed.alpha = (255 * left / FADE).toInt(); pressed.draw(canvas) }
        if (left in 1 until FADE || !down && left == FADE) invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) { pressed.bounds = bounds; resting.bounds = bounds }
    override fun getOutline(outline: Outline) = resting.getOutline(outline)
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    /** As tall as it may be and in the middle of its key. */
    private class Pill(val most: Int) : GradientDrawable() {
        override fun setBounds(left: Int, top: Int, right: Int, bottom: Int) {
            val spare = ((bottom - top - most) / 2).coerceAtLeast(0)
            super.setBounds(left, top + spare, right, bottom - spare)
            cornerRadius = (bottom - top - 2 * spare) / 2f
        }
    }

    /** Cached until layout changes. The same contour draws the pressed key and its edge. */
    private class Cut(val shape: Silhouette, val detail: Int) : GradientDrawable() {
        private val path = android.graphics.Path()
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private var line = 0
        private var tint = 0
        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            shape.trace(path, bounds.left.toFloat(), bounds.top.toFloat(), bounds.width().toFloat(), bounds.height().toFloat(), detail = detail)
        }
        override fun setStroke(width: Int, color: Int) { line = width; tint = color }
        override fun getOutline(outline: Outline) = outline.setPath(path)
        override fun draw(canvas: Canvas) {
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = color?.defaultColor ?: Color.TRANSPARENT
            paint.alpha = paint.alpha * alpha / 255
            canvas.drawPath(path, paint)
            if (line > 0) {
                paint.style = android.graphics.Paint.Style.STROKE
                paint.strokeWidth = line.toFloat()
                paint.color = tint
                paint.alpha = paint.alpha * alpha / 255
                canvas.drawPath(path, paint)
            }
        }
    }

    /** A keycap that stands on the keyboard in one of the ways of [Depth]. [down] it lies lower. */
    private class Cap(private val cap: GradientDrawable, colour: Int, paints: KeyPaints, private val density: Float, private val down: Boolean) : Drawable() {
        private val depth = paints.depth
        private val amount = .3f + paints.intensity * .014f
        private val under: GradientDrawable? = when (depth) {
            Depth.Edge -> copy(ColorUtils.blendARGB(colour or (0xff shl 24), Color.BLACK, 0.26f))
            Depth.Shadow -> copy(Color.BLACK)
            else -> null
        }
        init { if (depth == Depth.Outline) cap.setStroke(maxOf(1, (amount * density).toInt()), ColorUtils.setAlphaComponent(paints.ink, if (down) 0x70 else 0x38)) }
        private fun copy(colour: Int) = (if (cap is Pill) Pill(cap.most) else if (cap is Cut) Cut(cap.shape, cap.detail) else GradientDrawable().apply { cornerRadius = cap.cornerRadius }).apply { setColor(colour) }
        private val trim = when (depth) {
            Depth.Neon, Depth.DoubleLine, Depth.Glass, Depth.Arcade -> copy(Color.TRANSPARENT).apply {
                setStroke(maxOf(1, (amount * density * if (depth == Depth.Neon) 1.8f else 1f).toInt()),
                    when (depth) {
                        Depth.Glass -> 0x99ffffff.toInt()
                        Depth.DoubleLine -> ColorUtils.setAlphaComponent(paints.ink, 104)
                        else -> ColorUtils.setAlphaComponent(paints.choice, if (down) 230 else 170)
                    })
            }
            else -> null
        }
        private val shine = if (depth == Depth.Glass || depth == Depth.Arcade)
            copy(ColorUtils.setAlphaComponent(if (depth == Depth.Glass) Color.WHITE else paints.choice, (amount*40).toInt())) else null
        private var seen = 255

        override fun draw(canvas: Canvas) {
            val low = if (down) LOW * density * amount / 2 else 0f
            when (depth) {
                Depth.Edge -> under?.let { it.alpha = seen; it.draw(canvas) }
                Depth.Shadow -> if (!down) under?.let {
                    for (step in 1..3) { it.alpha = seen * 16 / 255; canvas.save(); canvas.translate(0f, step * 0.7f * density * amount); it.draw(canvas); canvas.restore() }
                }
                else -> Unit
            }
            canvas.save(); canvas.translate(0f, if (depth == Depth.Edge) low else 0f); cap.alpha = seen; cap.draw(canvas); canvas.restore()
            trim?.let {
                it.alpha = seen; it.draw(canvas)
                if (depth == Depth.DoubleLine) {
                    canvas.save(); canvas.scale(.82f, .86f, bounds.exactCenterX(), bounds.exactCenterY()); it.draw(canvas); canvas.restore()
                }
            }
            shine?.let {
                canvas.save()
                if (depth == Depth.Glass) canvas.clipRect(0,0,bounds.right,bounds.height()/3)
                else canvas.clipRect(0,bounds.height()*4/5,bounds.right,bounds.bottom)
                it.draw(canvas); canvas.restore()
            }
        }
        override fun onBoundsChange(bounds: Rect) {
            under?.bounds = bounds; trim?.bounds = bounds; shine?.bounds = bounds
            cap.setBounds(bounds.left, bounds.top, bounds.right, bounds.bottom - if (depth == Depth.Edge) (LOW * density * amount).toInt() else 0)
        }
        override fun getOutline(outline: Outline) = cap.getOutline(outline)
        override fun setAlpha(alpha: Int) { seen = alpha }
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val LOW = 2.5f
        private const val FADE = 90L
        private const val PILL = 36f

        fun of(paints: KeyPaints, shape: KeyShape, colour: Int, pressed: Int, density: Float): Drawable {
            paints.knob?.let{if(Color.alpha(colour)>0)return KnobFace(colour,it,shape==KeyShape.Honey)}
            val own = paints.borders || shape == KeyShape.Round || shape == KeyShape.Honey
            val (letter, space, spacePressed) = paints.bareFill
            fun drawn(colour: Int) = when {
                shape == KeyShape.Honey -> Cut(Silhouette.Hexagon, -1)
                !paints.borders && shape != KeyShape.Plain -> Pill((PILL * density).toInt())
                paints.round && shape == KeyShape.Round -> Pill(Int.MAX_VALUE)
                paints.borders && paints.silhouette != Silhouette.Classic -> Cut(paints.silhouette, paints.detail)
                else -> GradientDrawable().apply { cornerRadius = paints.corner * density }
            }.apply { setColor(colour) }
            return when {
                own && Color.alpha(colour) > 0 -> KeyFace(Cap(drawn(pressed), colour, paints, density, down = true), Cap(drawn(if (paints.depth == Depth.Flat && paints.intensity > 0 && shape == KeyShape.Plain)
                    ColorUtils.blendARGB(colour, paints.ink, paints.intensity * .0016f) else colour), colour, paints, density, down = false))
                own -> KeyFace(drawn(pressed), drawn(colour))
                shape == KeyShape.Space -> KeyFace(drawn(spacePressed), drawn(space))
                else -> KeyFace(drawn(letter), drawn(Color.TRANSPARENT))
            }
        }
    }
}
