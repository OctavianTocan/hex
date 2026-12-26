package ly.anoma.hex.updates

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import ly.anoma.hex.R
import ly.anoma.hex.own.KeyLook
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

// The update screen's moving parts, as in our other apps (Strata's Renew.kt), in Hex's colours.

/** The colours a part is drawn in: [main] with [on] on it, [deep] while pressed, [track] for what is still to come. */
internal data class Ink(val main: Int, val on: Int, val deep: Int, val track: Int)

private fun View.dp(size: Float) = size * resources.displayMetrics.density

internal fun blend(a: Int, b: Int, part: Float): Int {
    fun mixed(shift: Int) = ((a shr shift and 255) + ((b shr shift and 255) - (a shr shift and 255)) * part).toInt()
    return Color.rgb(mixed(16), mixed(8), mixed(0))
}

/** Hex's sign on a cookie that turns once in forty seconds. */
internal class Mark(context: Context) : View(context) {
    private val dough = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sign = context.getDrawable(R.drawable.hex_mark)?.mutate()
    private var cookie = Path()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun colour(ink: Ink) { dough.color = ink.main; sign?.setTint(ink.on); invalidate() }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        cookie = cookie(width.toFloat())
        val inset = width * 27 / 100
        sign?.setBounds(inset, inset, width - inset, height - inset)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.rotate(SystemClock.uptimeMillis() % 40_000 * 0.009f, width / 2f, height / 2f)
        canvas.drawPath(cookie, dough)
        canvas.restore()
        sign?.draw(canvas)
        if (ValueAnimator.areAnimatorsEnabled()) postInvalidateOnAnimation()
    }
}

/** Material's cookie with nine sides: eighteen arcs that run into each other. */
private fun cookie(size: Float) = Path().apply {
    val unit = size / 1.7846f
    fun arc(way: Float, far: Float, from: Float, sweep: Float) {
        val x = size / 2 + cos(Math.toRadians(way.toDouble())).toFloat() * far * unit
        val y = size / 2 + sin(Math.toRadians(way.toDouble())).toFloat() * far * unit
        val r = 0.281f * unit
        arcTo(x - r, y - r, x + r, y + r, from, sweep, false)
    }
    for (i in 0 until 9) {
        val way = i * 40f - 90f
        arc(way, 0.6207f, way - 42.2f, 84.4f)
        arc(way + 20f, 1.1035f, way + 222.2f, -44.4f)
    }
    close()
}

/** The main button. While the phone works, it flattens into a line, and the line becomes a wave. */
@SuppressLint("ViewConstructor")
internal class WaveButton(context: Context) : View(context) {
    private val high = dp(56f)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = KeyLook(context).font.typeface(resources, 600)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dp(4f); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private var look = Ink(0, 0, 0, 0)
    private var words = ""
    private var goal = 1f
    private var down = 0f
    private var flat = 0f
    private var far = 0f
    private var wave = 0f
    private var last = 0L

    init { isFocusable = true; isClickable = true }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Button::class.java.name
    }

    /** [text] is what it does, or null while the phone works and is [got] of the way there. */
    fun show(text: String?, got: Float, colours: Ink) {
        if (isEnabled && text == null) far = 0f
        isEnabled = text != null
        if (text != null) { words = text; contentDescription = text }
        goal = got
        look = colours
        postInvalidateOnAnimation()
    }

    override fun onMeasure(width: Int, height: Int) = setMeasuredDimension(MeasureSpec.getSize(width), high.toInt())
    override fun drawableStateChanged() { super.drawableStateChanged(); postInvalidateOnAnimation() }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val passed = ((now - last) / 1000f).coerceAtMost(0.05f)
        last = now
        val still = !ValueAnimator.areAnimatorsEnabled()
        var moves = false
        fun follow(from: Float, to: Float, speed: Float): Float {
            if (still || abs(to - from) < 0.002f) return to
            moves = true
            return from + (to - from) * (1 - exp(-speed * passed))
        }
        val press = isPressed && isEnabled
        down = follow(down, if (press) 1f else 0f, if (press) 30f else 14f)
        flat = follow(flat, if (isEnabled) 0f else 1f, 14f)
        val works = flat == 1f
        wave = follow(wave, if (works && !still) 1f else 0f, 8f)
        far = follow(far, if (works) goal else 0f, 6f)
        if (works) wave(canvas, now) else {
            val cut = (high - dp(4f)) / 2 * flat
            val round = high / 2 + (dp(16f) - high / 2) * down
            fill.color = blend(look.main, look.deep, down)
            canvas.drawRoundRect(0f, cut, width.toFloat(), height - cut, round, round, fill)
            ink.color = look.on
            ink.alpha = ((1 - flat * 2.5f).coerceIn(0f, 1f) * 255).toInt()
            canvas.drawText(words, width / 2f, height / 2f - (ink.ascent() + ink.descent()) / 2, ink)
        }
        if (moves || works && !still) postInvalidateOnAnimation()
    }

    private fun wave(canvas: Canvas, now: Long) {
        val thin = dp(4f); val middle = height / 2f
        val edge = thin / 2
        val end = edge + (width - thin) * far
        line.color = look.track
        if (end + 2 * thin < width - edge) canvas.drawLine(end + 2 * thin, middle, width - edge, middle, line)
        fill.color = look.main
        canvas.drawCircle(width - edge, middle, edge, fill)
        line.color = look.main
        val long = dp(40f); val tall = dp(3f) * wave
        path.rewind()
        var x = edge
        while (true) {
            val y = middle + tall * sin((x / long - now % 1000 / 1000f) * 2 * Math.PI.toFloat())
            if (path.isEmpty) path.moveTo(x, y) else path.lineTo(x, y)
            if (x >= end) break
            x = min(x + thin / 2, end)
        }
        canvas.drawPath(path, line)
    }
}
