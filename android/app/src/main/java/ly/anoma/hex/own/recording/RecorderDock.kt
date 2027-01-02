package ly.anoma.hex.own

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.barKey
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Shared controls of a real capture session, never another recorder. An overlay begins with just a clock and Stop;
 * the keyboard's attached row can keep the full controls. No extra panel exists until the person opens it. */
internal class RecorderDock(context: Context, private val title: Int, private val elapsed: () -> Long,
                           private val paused: () -> Boolean, private val pause: () -> Unit,
                           stop: () -> Unit, private val discard: () -> Unit,
                           private val manualPaused: () -> Boolean = paused, private val statusTitle: () -> Int = { title },
                           private val canPause: () -> Boolean = { true },private val level:()->Float?={null}) : LinearLayout(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val iconLook=KeyLook(context)
    private val look=RecorderLook(context)
    private var style=look.style
    private val history=FloatArray(5)
    private var hasLevel=false;private var meterScheduled=false
    private var confirmingUntil = 0L
    private var indicatorId:Int?=null
    private var semanticIndicator:Int?=null
    private var indicator:android.graphics.drawable.Drawable?=null
    private var disclosure: ((Boolean)->Unit)?=null
    val expandable get()=disclosure!=null
    var expanded=true;private set
    private val dot = object : View(context) {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            paint.color=context.hexColor(if (paused()) R.color.ink else R.color.recording)
            paint.alpha=if (paused()) 130 else 255
            val icon=indicator
            if(icon!=null){icon.setTint(paint.color);icon.setBounds(0,0,width,height);icon.draw(canvas)}
            else if(style==RecorderStyle.Signal&&!expanded&&!paused()&&hasLevel){
                // Journal-inspired quiet live waveform, five genuine recent
                // amplitude samples. A muted/no-mic screen uses its normal icon.
                paint.strokeCap=Paint.Cap.ROUND;paint.strokeWidth=dp(2).toFloat()
                for(i in history.indices){val x=width*(i+1f)/(history.size+1f);val h=(dp(2)+(height-dp(3))*history[i]).coerceAtMost(height.toFloat())/2f
                    canvas.drawLine(x,height/2f-h,x,height/2f+h,paint)}
            }else canvas.drawCircle(width / 2f,height / 2f,dp(4).toFloat(),paint)
        }
    }
    private val label = TextView(context).apply {
        useInter(550);textSize=13f;includeFontPadding=false;setTextColor(context.hexColor(R.color.ink));maxLines=1;ellipsize=TextUtils.TruncateAt.END
    }
    private val time = TextView(context).apply {
        useInter(550);textSize=13f;fontFeatureSettings="tnum";includeFontPadding=false;setTextColor(context.hexColor(R.color.ink));maxLines=1;ellipsize=TextUtils.TruncateAt.END
    }
    private val middle=LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL;addView(dot,LayoutParams(dp(14),dp(14)))
        addView(LinearLayout(context).apply{orientation=VERTICAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),0,dp(2),0);addView(label);addView(time)},LayoutParams(0,-1,1f))
    }
    private val pauseIcon=PhoneGlyphView(context)
    private val pauseKey=barKey(context,pauseIcon,VoiceShape.Square) {confirmingUntil=0;pause();collapse();refresh()}
    private val discardKey=barKey(context,PhoneGlyphView(context,R.drawable.ic_cancel),VoiceShape.Scallop) {
        val now=SystemClock.elapsedRealtime()
        if(confirmingUntil>now){confirmingUntil=0;discard()}else{confirmingUntil=now+4_000;refresh()}
    }
    private fun meterWanted()=isAttachedToWindow&&style==RecorderStyle.Signal&&!expanded&&!paused()&&semanticIndicator==null&&SceneMotionSetting.enabled(context)
    private val meterTick=object:Runnable{override fun run(){
        meterScheduled=false
        if(!meterWanted()){hasLevel=false;history.fill(0f);dot.invalidate();return}
        val actual=level()?.takeIf{it.isFinite()&&it in 0f..1f}
        if(actual==null){hasLevel=false;history.fill(0f)}else{history.copyInto(history,0,1,history.size);history[history.lastIndex]=actual;hasLevel=true}
        dot.invalidate();meterScheduled=true;postDelayed(this,100)
    }}
    private fun meter(){
        if(meterWanted()){if(!meterScheduled)meterTick.run()}
        else if(meterScheduled||hasLevel){removeCallbacks(meterTick);meterScheduled=false;hasLevel=false;history.fill(0f);dot.invalidate()}
    }
    private val tick=object:Runnable {override fun run(){refresh();if(isAttachedToWindow)postDelayed(this,250)}}
    init {
        gravity=Gravity.CENTER_VERTICAL;dress()
        addView(middle,LayoutParams(0,dp(48),1f))
        addView(pauseKey,LayoutParams(dp(48),dp(48)))
        addView(barKey(context,PhoneGlyphView(context,R.drawable.ic_own_stop),VoiceShape.Square,stop).apply{contentDescription=context.getString(R.string.recording_stop)},LayoutParams(dp(48),dp(48)))
        addView(discardKey,LayoutParams(dp(48),dp(48)))
        refresh()
    }
    /** A floating dock starts genuinely small. Its clock face can be tapped without starting, pausing or deleting audio. */
    fun compactMode(changed:(Boolean)->Unit){
        disclosure=changed;middle.isClickable=true;middle.isFocusable=true;middle.setOnClickListener{setExpanded(!expanded)};setExpanded(false)
    }
    private fun setExpanded(on:Boolean){
        if(!expandable||on==expanded)return
        expanded=on;confirmingUntil=0;dress()
        label.visibility=if(on)VISIBLE else GONE;pauseKey.visibility=label.visibility;discardKey.visibility=label.visibility
        refresh();disclosure?.invoke(on)
    }
    private fun dress(){
        style=look.style
        val signal=style==RecorderStyle.Signal&&!expanded
        val fill=GradientDrawable().apply{setColor(context.hexColor(if(signal)R.color.sheet else R.color.keyboard));cornerRadius=dp(if(expanded)27 else if(signal)24 else 20).toFloat();setStroke(dp(1),context.hexColor(R.color.rule))}
        val width=dp(if(signal)22 else 14);if(dot.layoutParams.width!=width){dot.layoutParams=LayoutParams(width,dp(14))}
        time.textSize=if(signal)12f else 13f
        background=if(expanded)fill else InsetDrawable(fill,0,dp(7),0,dp(7))
        // The small painted face does not shrink the 48dp accessible timer/Stop targets.
        setPaddingRelative(ConcentricPill.markPx(dp(48)+2*dp(3)-(if(expanded)0 else 2*dp(7)),width),dp(3),dp(4),dp(3))
    }
    override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
        val natural=dp(48)+2*dp(3)
        val offered=View.MeasureSpec.getSize(heightMeasureSpec)
        val high=when(View.MeasureSpec.getMode(heightMeasureSpec)){
            View.MeasureSpec.EXACTLY->offered
            View.MeasureSpec.AT_MOST->minOf(natural,offered)
            else->natural
        }
        val visibleHeight=(high-(if(expanded)0 else 2*dp(7))).coerceAtLeast(0)
        // The existing timer can be wider with system font scaling or a
        // translated pause status. Give its available text room priority over
        // an ideal marker inset in a small user-selected dock.
        val room=if(View.MeasureSpec.getMode(widthMeasureSpec)==View.MeasureSpec.UNSPECIFIED)Int.MAX_VALUE else
            (View.MeasureSpec.getSize(widthMeasureSpec)-(if(expanded)3 else 1)*dp(48)-dp(4)).coerceAtLeast(0)
        val timeRoom=kotlin.math.ceil(time.paint.measureText(time.text.toString()).toDouble()).toInt()+dp(6)
        val inset=ConcentricPill.labeled(visibleHeight,dot.layoutParams.width,0,room,timeRoom).leading
        if(paddingStart!=inset)setPaddingRelative(inset,dp(3),dp(4),dp(3))
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
    fun collapse(){setExpanded(false)}
    fun indicator(icon:Int?){semanticIndicator=icon;val resolved=icon?.let(iconLook::phoneIcon);if(resolved!=indicatorId){indicatorId=resolved;indicator=resolved?.let{context.getDrawable(it)?.mutate()};dot.invalidate()}}
    val preferredWidth get()=if(expanded)RecorderLook.EXPANDED else RecorderLook(context).width
    fun refresh() {
        if(style!=look.style)dress()
        val held=paused();val confirm=confirmingUntil>SystemClock.elapsedRealtime();val clock=MeetingRules.clock(elapsed())
        label.text=context.getString(if(confirm)R.string.recording_discard_short else statusTitle())
        time.text=if(held&&expanded)context.getString(R.string.recording_paused)+" · "+clock else clock
        if(expandable)middle.contentDescription=context.getString(statusTitle())+", "+clock+", "+context.getString(if(expanded)R.string.recording_less else R.string.recording_more)
        val manual=manualPaused()
        pauseIcon.show(if(manual)R.drawable.ic_own_play else R.drawable.ic_own_pause)
        indicator(semanticIndicator)
        pauseKey.contentDescription=context.getString(if(manual)R.string.recording_resume else R.string.recording_pause)
        pauseKey.isEnabled=canPause();pauseKey.alpha=if(pauseKey.isEnabled)1f else .4f
        discardKey.contentDescription=context.getString(if(confirm)R.string.recording_discard_confirm else R.string.recording_discard)
        discardKey.isSelected=confirm;dot.invalidate();meter()
    }
    override fun onAttachedToWindow(){super.onAttachedToWindow();tick.run()}
    override fun onDetachedFromWindow(){removeCallbacks(tick);removeCallbacks(meterTick);meterScheduled=false;hasLevel=false;history.fill(0f);confirmingUntil=0;super.onDetachedFromWindow()}
}
