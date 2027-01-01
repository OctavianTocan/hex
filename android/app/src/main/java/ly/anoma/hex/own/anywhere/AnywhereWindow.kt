package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import androidx.core.view.WindowInsetsCompat
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.FloatingAnchor
import ly.anoma.hex.keyboard.FloatingDrag
import ly.anoma.hex.keyboard.FloatingLook
import ly.anoma.hex.keyboard.PillPlacement
import ly.anoma.hex.overlayWindowContext
import ly.anoma.hex.safeDisplay
import ly.anoma.hex.useInter
import kotlin.math.*

/** A touch-sized, nonfocusable application overlay; the expanded menu occupies only its own bounded rectangle. */
internal class AnywhereWindow(service:Context,private val choose:(AnywhereAction)->Unit,private val failed:()->Unit) {
    private val context=service.overlayWindowContext();private val look=AnywhereLook(context)
    private val windows=context.getSystemService(WindowManager::class.java)
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private val mask=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures()
    private val root=object:FrameLayout(context){override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_OUTSIDE){collapse();return false}
        return super.dispatchTouchEvent(event)
    }}
    private val params=WindowManager.LayoutParams(0,0,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT;title="h4x Anywhere"
    }
    private val drag=FloatingDrag();private val wait=FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong());private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private var area:PillPlacement.Area?=null;private var box:PillPlacement.Box?=null
    private var expanded=false;private var lastSize=-1;private var lastOpacity=-1;private var lastActions=emptyList<AnywhereAction>()
    private var heldView:View?=null
    private val held=Runnable{if(drag.hold(SystemClock.uptimeMillis(),wait)){heldView?.isPressed=false;heldView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)}}
    // addView has accepted ownership before the asynchronous View attachment callback. Repeated state
    // notifications must update that same window, not attempt a second registration during first traversal.
    private var mounted=false
    private var changing=false
    val showing get()=mounted
    private fun surface(accent:Boolean)=GradientDrawable().apply {
        shape=GradientDrawable.OVAL;setColor(context.hexColor(if(accent)R.color.accent else R.color.sheet));setStroke(dp(1),context.hexColor(R.color.rule))
    }
    private fun button(icon:Int,label:Int,accent:Boolean,size:Int,action:()->Unit)=ImageView(context).apply {
        setImageResource(icon);imageTintList=ColorStateList.valueOf(context.hexColor(if(accent)R.color.accent_ink else R.color.ink));scaleType=ImageView.ScaleType.CENTER_INSIDE
        background=surface(accent);setPadding(size/4,size/4,size/4,size/4);contentDescription=context.getString(label);isFocusable=true;isClickable=true
        setOnClickListener{action()};elevation=dp(3).toFloat()
    }
    private fun build(size:Int,menu:Int) {
        root.removeAllViews();root.alpha=look.opacity/100f
        if(expanded&&menu<dp(245)){
            val scroll=ScrollView(context);val list=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;background=GradientDrawable().apply{setColor(context.hexColor(R.color.keyboard));cornerRadius=dp(18).toFloat()};setPadding(dp(6),dp(6),dp(6),dp(6))}
            fun row(title:Int,icon:Int,action:()->Unit){list.addView(LinearLayout(context).apply{gravity=Gravity.CENTER_VERTICAL;isFocusable=true;isClickable=true;contentDescription=context.getString(title);setOnClickListener{action()};addView(button(icon,title,false,dp(48),action),LinearLayout.LayoutParams(dp(48),dp(48)));addView(TextView(context).apply{useInter(550);textSize=13f;setText(title);setTextColor(context.hexColor(R.color.ink));maxLines=2},LinearLayout.LayoutParams(0,-2,1f))},LinearLayout.LayoutParams(-1,dp(52)))}
            row(R.string.anywhere_close_menu,R.drawable.ic_cancel,::collapse)
            look.shortcuts.forEach{action->row(action.title,action.icon){collapse();choose(action)}}
            scroll.addView(list);root.addView(scroll,FrameLayout.LayoutParams(-1,-1));return
        }
        val center=if(expanded)menu/2 else size/2
        val body=button(if(expanded)R.drawable.ic_cancel else R.drawable.ic_own_anywhere,if(expanded)R.string.anywhere_close_menu else R.string.anywhere_title,true,size) { if(expanded)collapse()else{expanded=true;layout(true)} }
        root.addView(body,FrameLayout.LayoutParams(size,size).apply{leftMargin=center-size/2;topMargin=center-size/2})
        if(!expanded){body.setOnTouchListener(::touch);return}
        val actions=look.shortcuts;val orbit=(menu-size)/2f-dp(20);val target=dp(54)
        actions.forEachIndexed{i,action->
            val angle=-PI/2+2*PI*i/actions.size.coerceAtLeast(1);val x=center+cos(angle)*orbit;val y=center+sin(angle)*orbit
            val tile=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;isClickable=true;isFocusable=true;contentDescription=context.getString(action.title);setOnClickListener{collapse();choose(action)}}
            val icon=button(action.icon,action.title,false,target){collapse();choose(action)}
            icon.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO;icon.isFocusable=false
            tile.addView(icon,LinearLayout.LayoutParams(target,target))
            tile.addView(TextView(context).apply{
                useInter(550);textSize=10f;gravity=Gravity.CENTER;maxLines=2;setText(action.title);setTextColor(context.hexColor(R.color.ink));setPadding(dp(3),dp(2),dp(3),dp(2));background=GradientDrawable().apply{setColor(context.hexColor(R.color.sheet));cornerRadius=dp(8).toFloat()};importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(-1,-2))
            val w=dp(82);val h=dp(86)
            root.addView(tile,FrameLayout.LayoutParams(w,h).apply{leftMargin=(x-w/2).roundToInt().coerceIn(0,(menu-w).coerceAtLeast(0));topMargin=(y-target/2).roundToInt().coerceIn(0,(menu-h).coerceAtLeast(0))})
        }
        // The close body remains above any nearby label; no radial item can steal its touch target.
        body.bringToFront()
    }
    private fun viewport():PillPlacement.Area {
        val metrics=windows.safeDisplay(context,root,maximum=true,mask=mask);val b=metrics.bounds;val i=metrics.insets
        val left=b.left+i.left+dp(8);val top=b.top+maxOf(i.top,dp(22))+dp(4)
        return PillPlacement.Area(left,top,b.right-i.right-dp(8)-left,b.bottom-i.bottom-dp(8)-top)
    }
    fun open(){if(showing){layout(false);return};layout(true)}
    fun reload(){if(showing)layout(false)}
    fun collapse(){if(expanded){expanded=false;layout(true)}}
    fun hide(){
        cancel();expanded=false
        if(mounted){mounted=false;runCatching{windows.removeViewImmediate(root)}}
    }
    private fun layout(rebuild:Boolean) {
        if(changing)return
        val a=viewport();if(area!=null&&area!=a)cancel();area=a
        val size=FloatingLook.scale(48,look.size).let(::dp);val p=drag.draft?:look.anchor();val idle=p.fit(a,size,size,size)?:return hide()
        val menu=minOf(dp(302),a.w,a.h)
        val current=if(!expanded)idle else PillPlacement.Box((idle.x+idle.w/2-menu/2).coerceIn(a.x,a.x+a.w-menu),(idle.y+idle.h/2-menu/2).coerceIn(a.y,a.y+a.h-menu),menu,menu)
        box=idle;params.x=current.x;params.y=current.y;params.width=current.w;params.height=current.h
        if(rebuild||lastSize!=size||lastOpacity!=look.opacity||lastActions!=look.shortcuts){build(size,menu);lastSize=size;lastOpacity=look.opacity;lastActions=look.shortcuts}
        changing=true
        try {
            if(mounted)windows.updateViewLayout(root,params)else {windows.addView(root,params);mounted=true}
        }catch(_:RuntimeException){hide();failed()}finally{changing=false}
    }
    private fun cancel(){root.removeCallbacks(held);heldView?.isPressed=false;heldView=null;drag.cancel()}
    @SuppressLint("ClickableViewAccessibility") private fun touch(v:View,e:MotionEvent):Boolean {
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{cancel();heldView=v;drag.down(box,e.rawX,e.rawY,e.eventTime,true);v.isPressed=true;root.postDelayed(held,wait)}
            MotionEvent.ACTION_POINTER_DOWN->{cancel();layout(false)}
            MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP->{
                if(drag.move(area,e.rawX,e.rawY,e.eventTime,wait,slop,look.anchor())){v.isPressed=false;v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)}
                if(!drag.pressing){v.isPressed=false;root.removeCallbacks(held)}
                if(drag.draft!=null)layout(false)
                if(e.actionMasked==MotionEvent.ACTION_UP){val result=drag.up(e.eventTime,wait);cancel();when(result){is FloatingDrag.Release.Save->{look.anchor(result.anchor);layout(false)};FloatingDrag.Release.Tap->v.performClick();else->layout(false)}}
            }
            MotionEvent.ACTION_CANCEL->{cancel();layout(false)}
        }
        return true
    }
}
