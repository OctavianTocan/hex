package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.animation.PathInterpolator
import android.widget.TextView
import ly.anoma.hex.R
import kotlin.math.roundToInt

/** A button's shape as in Material 3 Expressive: fully round, and squarer while a finger is on it ([pressed] dp). The measures
 * are those of Google's ButtonSmallTokens and ButtonMediumTokens. */
internal class ExpressiveShape(private val color: Int, private val over: Int, private val density: Float, private val pressed: Float = 8f) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** 0 at rest, 1 while pressed. */
    private var part = 0f
    private var down = false
    private var focused = false
    private var move: ValueAnimator? = null

    override fun draw(canvas: Canvas) {
        val box = bounds
        val round = minOf(box.width(), box.height()) / 2f
        val radius = round + (minOf(round, pressed * density) - round) * part
        fun fill(tone: Int) { paint.color = tone; canvas.drawRoundRect(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat(), radius, radius, paint) }
        fill(color)
        val veil = if (focused) .1f else .1f * part
        if (veil > 0f) fill((over and 0xFFFFFF) or ((255 * veil).roundToInt() shl 24))
    }

    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val pressing = android.R.attr.state_pressed in state
        val focus = android.R.attr.state_focused in state
        if (pressing == down && focus == focused) return false
        focused = focus
        if (pressing != down) {
            down = pressing
            move?.cancel()
            val to = if (pressing) 1f else 0f
            // Nothing moves where animations are off.
            if (!ValueAnimator.areAnimatorsEnabled()) part = to
            else move = ValueAnimator.ofFloat(part, to).apply {
                duration = if (pressing) 100 else 250
                interpolator = PathInterpolator(.2f, 0f, 0f, 1f)
                addUpdateListener { part = it.animatedValue as Float; invalidateSelf() }
                start()
            }
        }
        invalidateSelf()
        return true
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Filled when [main], tonal otherwise. [large] is Material's medium button, 56 dp high, for the choice a page is about; others
 * are its small one, 40 dp, with 48 dp to touch. */
internal fun expressiveButton(context: Context, words: String, main: Boolean, icon: Int? = null, large: Boolean = false, act: () -> Unit) = TextView(context).apply {
    val density = resources.displayMetrics.density
    fun dp(n: Int) = (n * density).roundToInt()
    val ink = context.hexColor(if (main) R.color.accent_ink else R.color.ink)
    textSize = if (large) 16f else 14f
    typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, 500, false)
    setTextColor(ink)
    gravity = Gravity.CENTER; isFocusable = true
    text = if (icon == null) words else SpannableString("\u00A0\u2002$words").apply {
        val size = dp(if (large) 24 else 20)
        context.getDrawable(KeyLook(context).phoneIcon(icon))?.mutate()?.let {
            it.setTint(ink); it.setBounds(0, 0, size, size)
            setSpan(ImageSpan(it, ImageSpan.ALIGN_CENTER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    contentDescription = words
    minimumHeight = dp(if (large) 56 else 48)
    val shape = ExpressiveShape(context.hexColor(if (main) R.color.accent else R.color.key), ink, density, if (large) 12f else 8f)
    background = if (large) shape else android.graphics.drawable.InsetDrawable(shape, 0, dp(4), 0, dp(4))
    // After the background, which brings a padding of its own.
    setPadding(dp(16), dp(4), dp(16), dp(4))
    setOnClickListener { act() }
}
