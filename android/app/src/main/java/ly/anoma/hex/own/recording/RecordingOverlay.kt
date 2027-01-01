package ly.anoma.hex.own

import ly.anoma.hex.overlayWindowContext
import ly.anoma.hex.safeDisplay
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
import ly.anoma.hex.keyboard.FloatingLook
import androidx.core.view.WindowInsetsCompat
import android.view.WindowManager
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/** A touch-sized, draggable recording bar. The rest of the screen receives its normal touches; this is never an input
 * monitor. Android can hide the overlay on sensitive surfaces, so its independent notification remains mandatory. */
internal class RecordingOverlay(service: Context, private val action:AnywhereAction?=null, private val reuseAnywhere:Boolean=false, make: (Context) -> View) {
    private val context=service.overlayWindowContext()
    private val windows=context.getSystemService(WindowManager::class.java)
    private var anywhere=false
    private val anywhereLook=AnywhereLook(context)
    val fromAnywhere get()=anywhere
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private val look=RecorderLook(context)
    private val bar=make(context)
    private val dock=bar as? RecorderDock
    private val panel=RecordingHandle(context){x,y->move(x,y)}.apply { orientation=LinearLayout.VERTICAL; addView(bar,LinearLayout.LayoutParams(-1,-2));outside={dock?.collapse()} }
    private val place=WindowManager.LayoutParams(dp(look.width),WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT;title="h4x recording controls"
    }
    private val changes=object:ComponentCallbacks {
        override fun onConfigurationChanged(next:Configuration){move(0,0)}
        @Deprecated("Android asks for it") override fun onLowMemory()=Unit
    }
    var showing=false; private set
    init{dock?.compactMode{panel.post{move(0,0)}}}
    fun open():Boolean {
        if(showing)return true
        if(!Settings.canDrawOverlays(context))return false
        return runCatching {
            anywhere=reuseAnywhere||action?.let{AnywhereDock.claim(context,it)}==true
            place.width=dp(dock?.preferredWidth?:look.width);place.x=windows.safeDisplay(context,panel,maximum=true).bounds.width()/2-place.width/2
            place.y=dp(80)
            move(0,0,initial=true)
            windows.addView(panel,place);showing=true;context.registerComponentCallbacks(changes)
            panel.post {move(0,0)};true
        }.getOrElse {close();false}
    }
    private fun move(dx:Int,dy:Int,initial:Boolean=false) {
        val metrics=windows.safeDisplay(context,panel,maximum=true,mask=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures());val bounds=metrics.bounds
        val insets=metrics.insets
        val left=insets.left+dp(4);val top=insets.top+dp(4);val right=bounds.width()-insets.right-dp(4);val bottom=bounds.height()-insets.bottom-dp(4)
        val oldWidth=place.width;place.width=minOf(dp(dock?.preferredWidth?:look.width),(right-left).coerceAtLeast(dp(1)))
        if(dx==0&&oldWidth!=place.width&&place.x+oldWidth/2>(left+right)/2)place.x+=oldWidth-place.width
        panel.alpha=(if(anywhere)anywhereLook.opacity else look.opacity)/100f
        val area=ly.anoma.hex.keyboard.PillPlacement.Area(left,top,right-left,bottom-top)
        val height=maxOf(dp(54),panel.height)
        if(anywhere&&(initial||dx==0&&dy==0))anywhereLook.anchor().fit(area,place.width,height,place.width)?.let{place.x=it.x;place.y=it.y}
        place.x=(place.x+dx).coerceIn(left,(right-place.width).coerceAtLeast(left))
        place.y=(place.y+dy).coerceIn(top,(bottom-maxOf(dp(54),panel.height)).coerceAtLeast(top))
        if(anywhere&&(dx!=0||dy!=0))anywhereLook.anchor(ly.anoma.hex.keyboard.FloatingAnchor.from(area,ly.anoma.hex.keyboard.PillPlacement.Box(place.x,place.y,place.width,height),place.x.toFloat(),place.y.toFloat(),anywhereLook.anchor()))
        if(showing&&panel.isAttachedToWindow)runCatching {windows.updateViewLayout(panel,place)}.onFailure{close()}
    }
    fun close() {
        if(!showing&&!panel.isAttachedToWindow)return
        showing=false;runCatching {context.unregisterComponentCallbacks(changes)};runCatching {windows.removeViewImmediate(panel)}
    }
}

/** Hold the body to move it. Slipping before the hold threshold cancels the tap instead of activating a control. */
internal class RecordingHandle(context:Context, private val move:(Int,Int)->Unit):LinearLayout(context) {
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private val wait=FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong())
    private var x0=0f;private var y0=0f;private var down=0L;private var dragging=false
    var outside:(()->Unit)?=null
    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_OUTSIDE){outside?.invoke();return false}
        return super.dispatchTouchEvent(event)
    }
    override fun onInterceptTouchEvent(event:MotionEvent):Boolean {
        when(event.actionMasked){MotionEvent.ACTION_DOWN->{x0=event.rawX;y0=event.rawY;down=event.eventTime;dragging=false}
            MotionEvent.ACTION_POINTER_DOWN->{dragging=false;return true}
            MotionEvent.ACTION_MOVE->if(abs(event.rawX-x0)>slop||abs(event.rawY-y0)>slop){dragging=event.eventTime-down>=wait;if(dragging)performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);return true}}
        return false
    }
    @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_MOVE&&dragging){move((event.rawX-x0).roundToInt(),(event.rawY-y0).roundToInt());x0=event.rawX;y0=event.rawY}
        if(event.actionMasked in setOf(MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_DOWN))dragging=false
        return true
    }
}
