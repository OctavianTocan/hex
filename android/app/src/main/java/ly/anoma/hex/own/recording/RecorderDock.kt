package ly.anoma.hex.own

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.barKey
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Compact recording controls shared by the independent recording services. It is not a recorder; it always shows the
 * service's real state and sends only the person's taps back to that service. */
internal class RecorderDock(context: Context, private val title: Int, private val elapsed: () -> Long,
                           private val paused: () -> Boolean, private val pause: () -> Unit,
                           stop: () -> Unit, private val discard: () -> Unit,
                           private val manualPaused: () -> Boolean = paused, private val statusTitle: () -> Int = { title },
                           private val canPause: () -> Boolean = { true }) : LinearLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private var confirmingUntil = 0L
    private val dot = object : View(context) {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            paint.color=context.getColor(if (paused()) R.color.ink else R.color.recording)
            paint.alpha=if (paused()) 130 else 255
            canvas.drawCircle(width / 2f,height / 2f,dp(4).toFloat(),paint)
        }
    }
    private val label = TextView(context).apply {
        useInter(550);textSize=13f;includeFontPadding=false;setTextColor(context.getColor(R.color.ink));maxLines=1
    }
    private val time = TextView(context).apply {
        useInter(450);textSize=12f;fontFeatureSettings="tnum";includeFontPadding=false;setTextColor(context.getColor(R.color.ink));maxLines=1
    }
    private val pauseIcon=ImageView(context)
    private val pauseKey=barKey(context,pauseIcon,VoiceShape.Square) {confirmingUntil=0;pause();refresh()}
    private val discardKey=barKey(context,ImageView(context).apply{setImageResource(R.drawable.ic_cancel)},VoiceShape.Scallop) {
        val now=SystemClock.elapsedRealtime()
        if (confirmingUntil>now) { confirmingUntil=0; discard() }
        else { confirmingUntil=now+4_000; refresh() }
    }
    private val tick=object:Runnable {override fun run(){refresh();if(isAttachedToWindow)postDelayed(this,250)}}
    init {
        gravity=Gravity.CENTER_VERTICAL;setPadding(dp(9),dp(3),dp(4),dp(3))
        background=GradientDrawable().apply { setColor(context.getColor(R.color.keyboard));cornerRadius=dp(27).toFloat();setStroke(dp(1),context.getColor(R.color.rule)) }
        addView(dot,LayoutParams(dp(14),dp(14)))
        addView(LinearLayout(context).apply {orientation=VERTICAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(5),0,dp(5),0);addView(label);addView(time)},LayoutParams(0,dp(48),1f))
        addView(pauseKey,LayoutParams(dp(48),dp(48)))
        addView(barKey(context,ImageView(context).apply {setImageResource(R.drawable.ic_own_stop)},VoiceShape.Square,stop).apply{contentDescription=context.getString(R.string.recording_stop)},LayoutParams(dp(48),dp(48)))
        addView(discardKey,LayoutParams(dp(48),dp(48)))
        refresh()
    }
    fun refresh() {
        val held=paused();val confirm=confirmingUntil>SystemClock.elapsedRealtime()
        label.text=context.getString(if(confirm)R.string.recording_discard_short else statusTitle())
        time.text=if(held)context.getString(R.string.recording_paused)+" · "+MeetingRules.clock(elapsed()) else MeetingRules.clock(elapsed())
        val manual=manualPaused()
        pauseIcon.setImageResource(if(manual)R.drawable.ic_own_play else R.drawable.ic_own_pause)
        pauseKey.contentDescription=context.getString(if(manual)R.string.recording_resume else R.string.recording_pause)
        pauseKey.isEnabled=canPause();pauseKey.alpha=if(pauseKey.isEnabled)1f else .4f
        discardKey.contentDescription=context.getString(if(confirm)R.string.recording_discard_confirm else R.string.recording_discard)
        discardKey.isSelected=confirm;dot.invalidate()
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();tick.run()}
    override fun onDetachedFromWindow(){removeCallbacks(tick);confirmingUntil=0;super.onDetachedFromWindow()}
}
