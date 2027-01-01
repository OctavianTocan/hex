package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.ReadAloud
import ly.anoma.hex.own.VoiceFace
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Reading aloud, in the strip's place: Stop, the sentence being read over how far it is, and Pause. Where the voice is, a light
 * swells with each word. Dictation's bar listens to a microphone all over; this one has one place that moves on. */
internal class ReadBar(context: Context, stop: () -> Unit, private val toggle: () -> Unit) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private val look = KeyLook(context)
    private val accent = context.hexColor(R.color.accent)
    private val done = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(accent, 56) }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)
    private val round = Path()
    private var shown = 0f
    private var target = 0f
    private var beatAt = 0L
    private var reading = false

    private val line = object : TextView(context) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            round.rewind(); round.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), h / 2f, h / 2f, Path.Direction.CW)
        }
        override fun onDraw(canvas: Canvas) {
            val moves = ValueAnimator.areAnimatorsEnabled()
            shown = if (moves) shown + (target - shown) * .12f else target
            val x = width * shown
            canvas.save(); canvas.clipPath(round)
            canvas.drawColor(context.hexColor(R.color.key))
            canvas.drawRect(0f, 0f, x, height.toFloat(), done)
            if (reading && moves) {
                // Up at once and down slowly, as a voice's own loudness goes over a word.
                val since = (SystemClock.uptimeMillis() - beatAt) / BEAT_MS
                val beat = if (since in 0f..1f) (1 - since) * (1 - since) else 0f
                val radius = height * (.7f + 1.1f * beat)
                light.shader = RadialGradient(x, height / 2f, radius, ColorUtils.setAlphaComponent(accent, (70 + 120 * beat).toInt()),
                    ColorUtils.setAlphaComponent(accent, 0), Shader.TileMode.CLAMP)
                canvas.drawCircle(x, height / 2f, radius, light)
            }
            canvas.restore()
            super.onDraw(canvas)
            if (moves && isShown && (reading || kotlin.math.abs(target - shown) > .001f)) postInvalidateOnAnimation()
        }
    }
    private val pauseIcon = ly.anoma.hex.own.PhoneGlyphView(context)
    private val pauseKey = barKey(context, pauseIcon, VoiceShape.Square, toggle)

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(barKey(context, ImageView(context).apply { setImageResource(look.icon(R.drawable.ic_cancel)) }, VoiceShape.Scallop, stop)
            .apply { contentDescription = context.getString(R.string.read_stop) }, LayoutParams(dp(50), -1))
        line.apply {
            useInter(450); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); includeFontPadding = false; setTextColor(context.hexColor(R.color.ink))
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0)
        }
        addView(line, LayoutParams(0, -1, 1f).apply { topMargin = dp(5); bottomMargin = dp(5) })
        addView(pauseKey, LayoutParams(dp(50), -1))
    }

    fun show(read: ReadAloud) {
        reading = read.state == ReadAloud.State.Reading
        target = read.progress
        line.text = when (read.state) {
            ReadAloud.State.Starting -> context.getString(if (read.fallback) R.string.read_fallback else R.string.read_starting)
            ReadAloud.State.NoVoice -> context.getString(R.string.read_no_voice)
            ReadAloud.State.Failed -> context.getString(R.string.read_failed)
            ReadAloud.State.Blocked -> context.getString(R.string.read_blocked)
            ReadAloud.State.Stalled -> context.getString(R.string.read_stalled)
            ReadAloud.State.Paused -> context.getString(R.string.read_paused)
            ReadAloud.State.Over -> if (read.progress < 1f) context.getString(R.string.read_stopped) else read.now.replace('\n', ' ')
            ReadAloud.State.Reading -> read.now.replace('\n', ' ')
        }
        val paused = read.state == ReadAloud.State.Paused
        pauseIcon.show(if (paused) R.drawable.ic_own_play else R.drawable.ic_own_pause)
        pauseKey.contentDescription = context.getString(if (paused) R.string.read_resume else R.string.read_pause)
        pauseKey.isEnabled = paused || read.canPause; pauseKey.alpha = if (pauseKey.isEnabled) 1f else .4f
        line.invalidate()
    }
    fun beat() { beatAt = SystemClock.uptimeMillis(); line.invalidate() }

    private companion object { const val BEAT_MS = 520f }
}

/** A round key at the end of a bar that stands in the strip's place. */
internal fun barKey(context: Context, icon: ImageView, shape: VoiceShape, act: () -> Unit): View = FrameLayout(context).apply {
    fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    isFocusable = true
    addView(View(context).apply { isDuplicateParentStateEnabled = true; background = VoiceFace(context, shape, context.hexColor(R.color.modifier)) },
        FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
    icon.imageTintList = ColorStateList.valueOf(context.hexColor(R.color.ink))
    addView(icon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
    voiceClick(action = act)
}
