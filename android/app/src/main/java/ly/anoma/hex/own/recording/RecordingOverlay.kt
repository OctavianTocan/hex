package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/** A touch-sized, draggable recording bar. The rest of the screen receives its normal touches; this is never an input
 * monitor. Android can hide the overlay on sensitive surfaces, so its independent notification remains mandatory. */
internal class RecordingOverlay(service: Context, make: (Context) -> View) {
    private val context=service.createDisplayContext(service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null)
    private val windows=context.getSystemService(WindowManager::class.java)
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private val panel=RecordingHandle(context,::move).apply { orientation=LinearLayout.VERTICAL; addView(make(context),LinearLayout.LayoutParams(-1,-2)) }
    private val place=WindowManager.LayoutParams(dp(322),WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT;title="h4x recording controls"
    }
    private val changes=object:ComponentCallbacks {
        override fun onConfigurationChanged(next:Configuration){move(0,0)}
        @Deprecated("Android asks for it") override fun onLowMemory()=Unit
    }
    var showing=false; private set
    fun open():Boolean {
        if(showing)return true
        if(!Settings.canDrawOverlays(context))return false
        return runCatching {
            place.x=windows.maximumWindowMetrics.bounds.width()/2-dp(161)
            place.y=dp(80)
            move(0,0)
            windows.addView(panel,place);showing=true;context.registerComponentCallbacks(changes)
            panel.post {move(0,0)};true
        }.getOrElse {close();false}
    }
    private fun move(dx:Int,dy:Int) {
        val metrics=windows.maximumWindowMetrics;val bounds=metrics.bounds
        val insets=metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val left=insets.left+dp(4);val top=insets.top+dp(4);val right=bounds.width()-insets.right-dp(4);val bottom=bounds.height()-insets.bottom-dp(4)
        place.width=minOf(dp(322),(right-left).coerceAtLeast(dp(180)))
        place.x=(place.x+dx).coerceIn(left,(right-place.width).coerceAtLeast(left))
        place.y=(place.y+dy).coerceIn(top,(bottom-maxOf(dp(54),panel.height)).coerceAtLeast(top))
        if(showing&&panel.isAttachedToWindow)runCatching {windows.updateViewLayout(panel,place)}.onFailure{close()}
    }
    fun close() {
        if(!showing&&!panel.isAttachedToWindow)return
        showing=false;runCatching {context.unregisterComponentCallbacks(changes)};runCatching {windows.removeViewImmediate(panel)}
    }
}

/** A movement from a button becomes a drag only after touch slop, so a plain tap never moves the bar. */
internal class RecordingHandle(context:Context, private val move:(Int,Int)->Unit):LinearLayout(context) {
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private var x0=0f;private var y0=0f
    override fun onInterceptTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN){x0=event.rawX;y0=event.rawY}
        return event.actionMasked==MotionEvent.ACTION_MOVE&&(abs(event.rawX-x0)>slop||abs(event.rawY-y0)>slop)
    }
    @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_MOVE){move((event.rawX-x0).roundToInt(),(event.rawY-y0).roundToInt());x0=event.rawX;y0=event.rawY}
        return true
    }
}
