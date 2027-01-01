package ly.anoma.hex.own

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.core.view.WindowInsetsCompat
import ly.anoma.hex.keyboard.ButtonFeel
import ly.anoma.hex.keyboard.FloatingAnchor
import ly.anoma.hex.keyboard.FloatingDrag
import ly.anoma.hex.keyboard.FloatingLook
import ly.anoma.hex.keyboard.FloatingPosition
import ly.anoma.hex.keyboard.FloatingSurface
import ly.anoma.hex.keyboard.PillPlacement
import ly.anoma.hex.overlayWindowContext
import ly.anoma.hex.safeDisplay
import kotlin.math.roundToInt

/** Same recording rail as the normal IME. Only this bounded touch band owns the explicit global session. */
internal class AnywhereSpeechWindow(service:Context,stop:()->Unit,cancel:()->Unit,private val switch:()->Unit,private val useAnywhereAnchor:Boolean=true){
    private val context=service.overlayWindowContext().also(Themes::wear);private val wm=context.getSystemService(WindowManager::class.java)
    private val look=AnywhereLook(context);private val moves=Moves.of(context);private val drag=FloatingDrag()
    private fun savedAnchor()=if(useAnywhereAnchor)look.anchor()else moves.floatingPosition.anchor
    private fun saveAnchor(a:FloatingAnchor){if(useAnywhereAnchor)look.anchor(a)else moves.floatingPosition=FloatingPosition(a,true)}
    private fun resetAnchor(){if(useAnywhereAnchor)look.reset()else moves.floatingPosition=FloatingPosition.DEFAULT}
    private var pointer=-1;private var anchor=savedAnchor();private var box:PillPlacement.Box?=null;private var area:PillPlacement.Area?=null
    private val wait=FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong());private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private val params=WindowManager.LayoutParams(0,0,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.LEFT;title="h4x Anywhere dictation"}
    private var mounted=false
    private val themeChanged:()->Unit={if(mounted)layout()}
    private val preferences=context.getSharedPreferences("own.moves",Context.MODE_PRIVATE)
    private val appearanceChanged=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,key->
        if(mounted&&key!=null&&(key.startsWith("floating")||key.startsWith("compactText")||key.startsWith("scene")))layout()
    }
    val showing get()=mounted&&view.isAttachedToWindow
    val view=FloatingSurface(context,FloatingSurface.Actions({},cancel,stop,::touch,{mounted},
        {resetAnchor();anchor=savedAnchor();layout()},::nudge,{false},{},{false},{},switch))
    private fun viewport():PillPlacement.Area{
        val mask=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures()
        val d=wm.safeDisplay(context,view,true,mask);val b=d.bounds;val i=d.insets
        val left=b.left+i.left+dp(8);val top=b.top+maxOf(i.top,dp(22))+dp(4)
        return PillPlacement.Area(left,top,b.right-i.right-dp(8)-left,b.bottom-i.bottom-dp(8)-top)
    }
    fun open():Boolean=layout()
    fun reload(){interrupt();layout()}
    private fun layout():Boolean{
        val bounds=viewport();area=bounds
        val selected=(drag.draft?:anchor).fit(bounds,dp(FloatingLook.wanted(moves.floatingSize,moves.floatingWidth,true)),dp(48),dp(144))?:return false
        view.setLook(moves.floatingSize,moves.floatingOpacity);box=selected
        params.x=selected.x;params.y=selected.y;params.width=selected.w;params.height=selected.h
        return runCatching{if(mounted)wm.updateViewLayout(view,params)else{wm.addView(view,params);mounted=true;Themes.watch(themeChanged);preferences.registerOnSharedPreferenceChangeListener(appearanceChanged)};true}.getOrDefault(false)
    }
    private fun nudge(x:Int,y:Int){val b=box?:return;val a=area?:return;anchor=FloatingAnchor.from(a,b,(b.x+dp(x)).toFloat(),(b.y+dp(y)).toFloat(),anchor);saveAnchor(anchor);layout()}
    private val hold=Runnable{if(drag.hold(android.os.SystemClock.uptimeMillis(),wait))ButtonFeel.hold(context)}
    private fun interrupt(){view.removeCallbacks(hold);drag.cancel();pointer=-1;layoutIfMounted()}
    private fun layoutIfMounted(){if(mounted)layout()}
    private fun touch(body:View,event:MotionEvent,mic:Boolean):Boolean{
        if(!mounted)return false
        val i=event.findPointerIndex(pointer)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{pointer=event.getPointerId(0);drag.down(box,event.rawX,event.rawY,event.eventTime,true);view.postDelayed(hold,wait)}
            MotionEvent.ACTION_MOVE->{if(i!=0||event.pointerCount!=1){interrupt();return true};if(drag.move(area,event.rawX,event.rawY,event.eventTime,wait,slop,anchor))ButtonFeel.hold(context);if(drag.draft!=null)layout()}
            MotionEvent.ACTION_UP->{view.removeCallbacks(hold);if(i!=0){interrupt();return true};when(val done=drag.up(event.eventTime,wait)){
                is FloatingDrag.Release.Save->{anchor=done.anchor;saveAnchor(anchor);layout()}
                FloatingDrag.Release.Tap->{if(body.isClickable)body.performClick()else switch()}
                FloatingDrag.Release.None->layout()
            };pointer=-1}
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP->interrupt()
        }
        return true
    }
    fun close(){view.removeCallbacks(hold);drag.cancel();pointer=-1;if(mounted){Themes.unwatch(themeChanged);preferences.unregisterOnSharedPreferenceChangeListener(appearanceChanged);runCatching{wm.removeViewImmediate(view)};mounted=false};box=null;area=null}
}
