package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Optional, single-line live tail. It never expands the recording handle and never owns input. */
internal class AnnotateCaption(private val context: Context, private val windows: WindowManager) {
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private val maximum=if(Build.VERSION.SDK_INT>=31)
        context.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch ?: 0f else 1f
    private val view=TextView(context).apply {
        useInter(550);textSize=13f;includeFontPadding=false;setTextColor(context.hexColor(R.color.ink))
        maxLines=1;ellipsize=TextUtils.TruncateAt.START;gravity=Gravity.CENTER_VERTICAL
        setShadowLayer(dp(1).toFloat(),0f,0f,context.hexColor(R.color.keyboard))
        setPadding(dp(7),dp(3),dp(7),dp(3))
        background=GradientDrawable().apply {
            setColor(context.hexColor(R.color.keyboard));cornerRadius=dp(12).toFloat()
            setStroke(dp(1),ColorUtils.setAlphaComponent(context.hexColor(R.color.ink),42))
        }
        accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
        isFocusable=false;isClickable=false
    }
    private val place=WindowManager.LayoutParams(0,0,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT;title="h4x annotation captions"
        // Android 12+ rejects untrusted touch-through above its actual obscuring limit. The caption and dock
        // never overlap; a system-hidden overlay is not essential and never changes the recipient app's touches.
        alpha=minOf(.72f,maximum*.9f)
    }
    private var mounted=false
    private val lifetime=CaptionLifetime()
    private val main=Handler(Looper.getMainLooper())
    private val fade=Runnable{animateCaption()}
    private val retire=Runnable{if(lifetime.text(SystemClock.uptimeMillis())==null)hide()}
    fun words(words:String){
        val text=words.trim().takeLast(420).dropWhile{it.isLowSurrogate()}.replace('\n',' ')
        if(text.isEmpty()){clear();return}
        if(lifetime.update(text,SystemClock.uptimeMillis()))animateCaption()
    }
    private fun animateCaption(){
        main.removeCallbacks(fade);main.removeCallbacks(retire);view.animate().cancel()
        val now=SystemClock.uptimeMillis()
        if(lifetime.text(now)==null){hide();return}
        if(now<lifetime.fadeAt){
            view.alpha=1f;main.postDelayed(fade,lifetime.fadeAt-now)
        }else if(!ValueAnimator.areAnimatorsEnabled()){
            // Reduced motion gets a quiet disappearance, never a fade.
            hide()
        }else{
            view.alpha=lifetime.alpha(now)
            if(mounted)view.animate().alpha(0f).setDuration(lifetime.expiresAt-now).start()
        }
        main.postDelayed(retire,(lifetime.expiresAt-now).coerceAtLeast(0L))
    }
    fun position(safe:Rect,dock:Rect){
        val now=SystemClock.uptimeMillis()
        val text=lifetime.text(now)
        if(text==null||!ValueAnimator.areAnimatorsEnabled()&&now>=lifetime.fadeAt||place.alpha<=0f||safe.width()<dp(96)){hide();return}
        val width=minOf(dp(218),safe.width())
        if(view.text.toString()!=text)view.text=text
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.AT_MOST),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        val w=view.measuredWidth;val h=view.measuredHeight
        if(w<=0||h<=0||h>safe.height()){hide();return}
        val gap=dp(8)
        val sideY=(dock.centerY()-h/2).coerceIn(safe.top,safe.bottom-h)
        val before=dock.left-gap-w;val after=dock.right+gap
        val aligned=(dock.centerX()-w/2).coerceIn(safe.left,safe.right-w)
        val above=dock.top-gap-h;val below=dock.bottom+gap
        val next=when {
            before>=safe.left&&dock.centerX()>safe.centerX()->Rect(before,sideY,before+w,sideY+h)
            after+w<=safe.right->Rect(after,sideY,after+w,sideY+h)
            before>=safe.left->Rect(before,sideY,before+w,sideY+h)
            above>=safe.top->Rect(aligned,above,aligned+w,above+h)
            below+h<=safe.bottom->Rect(aligned,below,aligned+w,below+h)
            else->null
        }
        if(next==null||Rect.intersects(next,dock)){hide();return}
        val changed=place.x!=next.left||place.y!=next.top||place.width!=w||place.height!=h
        place.x=next.left;place.y=next.top;place.width=w;place.height=h
        try {
            if(!mounted){windows.addView(view,place);mounted=true;animateCaption()}else if(changed)windows.updateViewLayout(view,place)
        }catch(_:RuntimeException){hide()}
    }
    fun hide(){view.animate().cancel();if(mounted){mounted=false;runCatching{windows.removeViewImmediate(view)}};view.text=""}
    private fun clear(){lifetime.clear();main.removeCallbacks(fade);main.removeCallbacks(retire);hide()}
    fun close(){clear()}
}
