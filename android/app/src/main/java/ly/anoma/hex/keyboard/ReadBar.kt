package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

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
import ly.anoma.hex.own.ReadLook
import ly.anoma.hex.own.ReadMotion
import ly.anoma.hex.own.ReadRailShape
import ly.anoma.hex.own.ReadColor
import ly.anoma.hex.own.PhoneLook
import ly.anoma.hex.own.SceneMotionSetting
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
    private var appearance = ReadLook.from(context)
    private var base = PhoneLook.color(context,R.color.key)
    private var ink = PhoneLook.color(context,R.color.ink)
    private var accent = PhoneLook.color(context,R.color.accent)
    private val done = Paint(Paint.ANTI_ALIAS_FLAG)
    private var systemMoves = SceneMotionSetting.enabled(context)
    private val motionPolicy by lazy { SceneMotionSetting(context) {
        systemMoves = SceneMotionSetting.enabled(context); line.invalidate()
    } }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)
    private val round = Path()
    private var shown = 0f
    private var target = 0f
    private var beatAt = 0L
    private var reading = false

    private val line = object : TextView(context) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { rail(w,h) }
        override fun onDraw(canvas: Canvas) {
            val moves = systemMoves && appearance.motion != ReadMotion.Still
            shown = if (moves && kotlin.math.abs(target-shown) > .001f) shown + (target - shown) * .12f else target
            val x = width * shown
            canvas.save(); canvas.clipPath(round)
            canvas.drawColor(base)
            val beats = (SystemClock.uptimeMillis() - beatAt) / BEAT_MS
            val beat = if (reading && moves && beats in 0f..1f) (1 - beats) * (1 - beats) else 0f
            val h = height.toFloat()
            val middle = h / 2f
            light.shader = null
            when (appearance.motion) {
                ReadMotion.Glow -> {
                    canvas.drawRect(0f,0f,x,h,done)
                    if (reading && moves && h > 0) {
                        val radius = h * (.7f + 1.1f * beat)
                        light.alpha = 255
                        light.shader = RadialGradient(x,middle,radius,ColorUtils.setAlphaComponent(accent,(70+120*beat).toInt()),
                            ColorUtils.setAlphaComponent(accent,0),Shader.TileMode.CLAMP)
                        canvas.drawCircle(x,middle,radius,light)
                    }
                }
                ReadMotion.Beads -> {
                    canvas.drawRect(0f,0f,x,h,done)
                    if (reading && moves) for (i in 0..2) {
                        val strength = (1f-i*.24f)*(.45f+.55f*beat)
                        light.color = ColorUtils.setAlphaComponent(accent,(90*strength).toInt())
                        canvas.drawCircle(x-i*h*.14f,middle,h*(.05f+.06f*strength),light)
                    }
                }
                ReadMotion.Line -> {
                    val thickness = dp(2).coerceAtLeast(1).toFloat()
                    light.color=ColorUtils.setAlphaComponent(accent,145)
                    canvas.drawRect(0f,h-thickness,x,h,light)
                    if (reading && moves) {
                        light.color = ColorUtils.setAlphaComponent(accent,(110 + 100*beat).toInt())
                        canvas.drawCircle(x,h-thickness,thickness*(1f+beat),light)
                    }
                }
                ReadMotion.Still -> canvas.drawRect(0f,0f,x,h,done)
            }
            canvas.restore()
            super.onDraw(canvas)
            if (moves && isShown && (reading && beats in 0f..1f || kotlin.math.abs(target-shown) > .001f)) postInvalidateOnAnimation()
        }
    }
    private fun rail(w:Int,h:Int) {
        val radius = if(appearance.shape==ReadRailShape.Capsule)h/2f else minOf(dp(12).toFloat(),h/2f)
        round.rewind();round.addRoundRect(0f,0f,w.toFloat(),h.toFloat(),radius,radius,Path.Direction.CW)
    }
    fun setLook(value: ReadLook) {
        appearance=value
        base=PhoneLook.color(context,R.color.key);ink=PhoneLook.color(context,R.color.ink)
        accent=if(value.color==ReadColor.Accent)PhoneLook.color(context,R.color.accent) else ink
        done.color=ColorUtils.setAlphaComponent(accent,56)
        line.setTextColor(ink)
        line.setTextSize(TypedValue.COMPLEX_UNIT_DIP,14f * value.size.coerceIn(ReadLook.TEXT_SIZE)/100f)
        rail(line.width,line.height);line.invalidate()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); motionPolicy.start() }
    override fun onDetachedFromWindow() { motionPolicy.stop(); super.onDetachedFromWindow() }

    private val pauseIcon = ly.anoma.hex.own.PhoneGlyphView(context)
    private val pauseKey = readKey(context, pauseIcon, VoiceShape.Square, toggle)

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(readKey(context, ImageView(context).apply { setImageResource(look.icon(R.drawable.ic_cancel)) }, VoiceShape.Scallop, stop)
            .apply { contentDescription = context.getString(R.string.read_stop) }, LayoutParams(dp(50), -1))
        line.apply {
            useInter(450); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f); includeFontPadding = false; setTextColor(context.hexColor(R.color.ink))
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0)
        }
        addView(line, LayoutParams(0, -1, 1f).apply { topMargin = dp(5); bottomMargin = dp(5) })
        addView(pauseKey, LayoutParams(dp(50), -1))
        setLook(appearance)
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
        controls(read.state == ReadAloud.State.Paused,read.canPause)
        line.invalidate()
    }
    private fun controls(paused:Boolean,canPause:Boolean) {
        pauseIcon.show(if (paused) R.drawable.ic_own_play else R.drawable.ic_own_pause)
        pauseKey.contentDescription=context.getString(if(paused) R.string.read_resume else R.string.read_pause)
        pauseKey.isEnabled=paused||canPause;pauseKey.alpha=if(pauseKey.isEnabled)1f else .4f
    }
    /** Settings-only synthetic words/time, with the exact production drawing and button surfaces. */
    fun preview(text:String,progress:Float,playing:Boolean,newWord:Boolean) {
        reading=playing;target=progress.coerceIn(0f,1f);line.text=text
        controls(!playing,playing)
        if(newWord&&playing)beat()
        else line.invalidate()
    }
    fun beat() { beatAt = SystemClock.uptimeMillis(); line.invalidate() }

    private fun readKey(context:Context, icon:ImageView, shape:VoiceShape, act:()->Unit) =
        makeBarKey(context,icon,shape,{PhoneLook.color(context,it)},act)
    private companion object { const val BEAT_MS = 520f }
}

/** A round key at the end of a bar that stands in the strip's place. */
internal fun barKey(context: Context, icon: ImageView, shape: VoiceShape, act: () -> Unit): View =
    makeBarKey(context,icon,shape,{context.hexColor(it)},act)
private fun makeBarKey(context:Context,icon:ImageView,shape:VoiceShape,color:(Int)->Int,act:()->Unit):View = FrameLayout(context).apply {
    fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    isFocusable = true
    addView(View(context).apply { isDuplicateParentStateEnabled = true; background = VoiceFace(context, shape, color(R.color.modifier)) },
        FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
    icon.imageTintList = ColorStateList.valueOf(color(R.color.ink))
    addView(icon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
    voiceClick(action = act)
}
