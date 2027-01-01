package ly.anoma.hex.own

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.ColorUtils
import android.graphics.PixelFormat
import android.hardware.input.InputManager
import android.os.Build
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.PathInterpolator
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

/** One permanently positioned bubble, a non-touchable connected backdrop and only the real action targets.
 * Expanding never resizes the bubble's WindowManager surface, which Android otherwise animates independently.
 * Transparent space between actions belongs to the underlying app, not an invisible menu rectangle. */
internal class AnywhereWindow(service:Context,private val choose:(AnywhereAction)->Unit,private val failed:()->Unit) {
    private val context=service.overlayWindowContext();private val look=AnywhereLook(context)
    private val windows=context.getSystemService(WindowManager::class.java)
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private val mask=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures()
    private val root=object:FrameLayout(context){
        override fun dispatchTouchEvent(event:MotionEvent):Boolean {
            if(event.actionMasked==MotionEvent.ACTION_OUTSIDE){if(expanded)collapse();return false}
            return super.dispatchTouchEvent(event)
        }
    }
    private fun window(titleText:String,outside:Boolean)=WindowManager.LayoutParams(0,0,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if(outside)WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0),PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT;title=titleText
    }
    private val params=window("h4x Anywhere",true)
    private val visualParams=window("h4x Anywhere fan",false).apply{
        flags=flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        // Android 12+ blocks pass-through touches obscured by untrusted overlays above its documented
        // maximum. This one decorative layer is below that limit (not a security bypass).
        alpha=if(Build.VERSION.SDK_INT>=31)(context.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch?:.8f)*.95f else .76f
    }
    private val drag=FloatingDrag();private val wait=FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong());private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private var area:PillPlacement.Area?=null;private var box:PillPlacement.Box?=null
    private var placed:PillPlacement.Box?=null;private var menuPlaced:PillPlacement.Box?=null
    private var expanded=false;private var closing=false
    private var lastPlan:AnywhereFan.Plan?=null;private var lastActions=emptyList<AnywhereAction>()
    private var bodyPaint=emptyList<Int>();private var cluster:View?=null
    private data class Target(val view:View,val frame:WindowManager.LayoutParams,val bounds:PillPlacement.Box,var touchable:Boolean=false)
    private val petals=ArrayList<Target>(4)
    private var animation:ValueAnimator?=null;private var share=0f
    private var mounted=false;private var menuMounted=false
    private val bodyView=PhoneGlyphView(context,R.drawable.ic_own_anywhere).apply {
        scaleType=ImageView.ScaleType.CENTER_INSIDE;isFocusable=true;isClickable=true;elevation=dp(3).toFloat()
        setOnClickListener{if(expanded)collapse()else{expanded=true;layout(true,true)}}
        setOnTouchListener(::touch)
    }
    init{root.addView(bodyView,FrameLayout.LayoutParams(-1,-1));root.setOnClickListener{if(expanded)collapse()}}
    private var heldView:View?=null
    private val held=Runnable{if(drag.hold(SystemClock.uptimeMillis(),wait)){heldView?.isPressed=false;heldView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)}}
    // addView has accepted ownership before the asynchronous View attachment callback. Repeated state
    // notifications must update that same window, not attempt a second registration during first traversal.
    private var changing=false
    val showing get()=mounted
    private fun color(id:Int)=PhoneLook.color(context,id)
    private fun surface(accent:Boolean)=GradientDrawable().apply {
        shape=GradientDrawable.OVAL;setColor(color(if(accent)R.color.accent else R.color.sheet));setStroke(dp(1),color(R.color.rule))
        alpha=(255*look.opacity/100f).roundToInt()
    }
    private fun childParams(box:PillPlacement.Box)=FrameLayout.LayoutParams(box.w,box.h).apply{leftMargin=box.x;topMargin=box.y}
    private fun rounding(radius:Int,tint:Int)=GradientDrawable().apply{cornerRadius=dp(radius).toFloat();setColor(tint)}

    /** One shared painted cluster, not separate white labels and floating circles. The real tiles still own touches. */
    private fun backdrop(plan:AnywhereFan.Plan):View=object:View(context){
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
        private val hole=Path()
        // Construct one outlined union once per geometry, including the stems. A solid surface is
        // still distinguishable when the launcher is over an app using exactly the same sheet color.
        private val shape=Path().apply{
            val line=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=dp(18).toFloat();strokeCap=Paint.Cap.ROUND}
            val b=plan.body;val x=b.x+b.w/2f;val y=b.y+b.h/2f
            fun join(tile:PillPlacement.Box,radius:Int){
                val stem=Path().apply{moveTo(x,y);lineTo(tile.x+tile.w/2f,tile.y+tile.h/2f)}
                val thick=Path();line.getFillPath(stem,thick);op(thick,Path.Op.UNION)
                val round=Path().apply{addRoundRect(tile.x.toFloat(),tile.y.toFloat(),(tile.x+tile.w).toFloat(),(tile.y+tile.h).toFloat(),dp(radius).toFloat(),dp(radius).toFloat(),Path.Direction.CW)}
                op(round,Path.Op.UNION)
            }
            val panel=plan.panel
            if(panel!=null)join(panel,18)else plan.tiles.forEach{join(it,17)}
        }
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val b=plan.body;val cx=b.x+b.w/2f;val cy=b.y+b.h/2f
            hole.reset();hole.addCircle(cx,cy,minOf(b.w,b.h)/2f*bodyScale(share),Path.Direction.CW)
            val save=canvas.save();canvas.clipOutPath(hole)
            val grow=.72f+.28f*share;canvas.scale(grow,grow,cx,cy)
            val sheet=color(R.color.sheet);val ink=color(R.color.ink)
            paint.style=Paint.Style.FILL;paint.color=ColorUtils.blendARGB(sheet,ink,.09f);paint.alpha=(255*look.opacity/100f).roundToInt()
            canvas.drawPath(shape,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(1).toFloat();paint.color=ColorUtils.blendARGB(sheet,ink,.24f);paint.alpha=(255*look.opacity.coerceAtLeast(70)/100f).roundToInt()
            canvas.drawPath(shape,paint);canvas.restoreToCount(save)
        }
    }.apply{importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable=false;isFocusable=false}

    private fun tile(action:AnywhereAction,list:Boolean=false)=LinearLayout(context).apply{
        orientation=if(list)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity=Gravity.CENTER;isClickable=true;isFocusable=true;contentDescription=context.getString(action.title)
        setPadding(dp(4),dp(3),dp(4),dp(3))
        val tinted=rounding(17,ColorUtils.blendARGB(color(R.color.sheet),color(R.color.ink),.09f)).apply{alpha=(255*look.opacity/100f).roundToInt()}
        background=RippleDrawable(ColorStateList.valueOf(color(R.color.pressed)),tinted,rounding(17,color(R.color.sheet)))
        setOnClickListener{if(expanded&&!closing&&share>=.98f){collapse();choose(action)}}
        addView(PhoneGlyphView(context,action.icon).apply{
            imageTintList=ColorStateList.valueOf(color(R.color.ink));scaleType=ImageView.ScaleType.CENTER_INSIDE
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(dp(23),dp(23)))
        addView(TextView(context).apply{
            useInter(550);textSize=12f;gravity=if(list)Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
            maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;includeFontPadding=false
            setText(action.title);setTextColor(color(R.color.ink));importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            if(list)setPadding(dp(9),0,0,0)else setAutoSizeTextTypeUniformWithConfiguration(10,12,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        },if(list)LinearLayout.LayoutParams(0,-1,1f)else LinearLayout.LayoutParams(-1,0,1f))
    }

    private fun buildMenu(plan:AnywhereFan.Plan,absolute:PillPlacement.Box,animate:Boolean){
        stopAnimation();retireMenuWindows();share=if(animate&&motion())0f else 1f
        val sheet=backdrop(plan);setFrame(visualParams,absolute);sheet.alpha=share
        windows.addView(sheet,visualParams);cluster=sheet;menuMounted=true;menuPlaced=absolute
        fun target(view:View,b:PillPlacement.Box){
            val abs=b.copy(x=b.x+absolute.x,y=b.y+absolute.y)
            val frame=window("h4x Anywhere action",false).apply{flags=flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;alpha=0f}
            setFrame(frame,abs);view.alpha=0f;windows.addView(view,frame);petals.add(Target(view,frame,b))
        }
        if(plan.scroll){
            val panel=requireNotNull(plan.panel)
            val list=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;look.shortcuts.forEach{addView(tile(it,true),LinearLayout.LayoutParams(-1,dp(54)))}}
            target(ScrollView(context).apply{isFillViewport=true;addView(list,FrameLayout.LayoutParams(-1,-2))},panel)
        }else look.shortcuts.zip(plan.tiles).forEach{(action,b)->target(tile(action),b)}
        updateBody();paintMenu(plan,share)
        if(share<1f)root.postOnAnimation{if(expanded&&!closing&&lastPlan==plan&&menuMounted)animateTo(plan,1f){}}
    }
    private fun retireMenuWindows(){
        for(target in petals.asReversed())runCatching{windows.removeViewImmediate(target.view)}
        petals.clear();cluster?.let{runCatching{windows.removeViewImmediate(it)}};cluster=null
        menuMounted=false;menuPlaced=null
    }
    private fun updateBody():Boolean {
        val b=box?:return false
        val paint=listOf(b.w,b.h,look.opacity,color(R.color.accent),color(R.color.rule),color(R.color.accent_ink))
        val changed=bodyPaint!=paint
        if(changed){
            bodyPaint=paint;bodyView.background=surface(true);bodyView.imageTintList=ColorStateList.valueOf(color(R.color.accent_ink))
            val glyph=minOf(dp(23),b.w/2);val x=(b.w-glyph)/2;val y=(b.h-glyph)/2
            bodyView.setPadding(x,y,x,y)
        }
        bodyView.show(if(expanded)R.drawable.ic_cancel else R.drawable.ic_own_anywhere)
        bodyView.contentDescription=context.getString(if(expanded)R.string.anywhere_close_menu else R.string.anywhere_title)
        bodyView.tooltipText=bodyView.contentDescription
        bodyView.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        if(!expanded){bodyView.rotation=0f;bodyView.scaleX=1f;bodyView.scaleY=1f}
        return changed
    }
    private fun bodyScale(value:Float):Float {
        val size=box?.w?.coerceAtLeast(1)?:return 1f
        return 1f-(1f-minOf(size,dp(52)).toFloat()/size)*value
    }

    private fun motion()=ValueAnimator.areAnimatorsEnabled()&&context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true
    private fun stopAnimation(){val old=animation;animation=null;old?.cancel()}
    private fun paintMenu(plan:AnywhereFan.Plan,value:Float){
        share=value.coerceIn(0f,1f)
        val b=plan.body;val cx=b.x+b.w/2f;val cy=b.y+b.h/2f
        cluster?.apply{alpha=share;invalidate()}
        for((i,target) in petals.withIndex()){
            val tile=target.bounds;val v=target.view
            val progress=((share-i*.075f)/(1f-(petals.size-1)*.075f)).coerceIn(0f,1f)
            v.pivotX=(cx-tile.x).coerceIn(0f,tile.w.toFloat());v.pivotY=(cy-tile.y).coerceIn(0f,tile.h.toFloat())
            v.alpha=progress;v.scaleX=.48f+.52f*progress;v.scaleY=v.scaleX
            v.isEnabled=share>=.98f&&!closing
            // A completely invisible target is both non-touchable and transparent at the WM level.
            // Once it is visible, only its own real action rectangle receives touches, never the gap.
            val hit=progress>0f
            if(hit!=target.touchable){
                target.touchable=hit
                target.frame.alpha=if(hit)1f else 0f
                target.frame.flags=if(hit)target.frame.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else target.frame.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                try{windows.updateViewLayout(v,target.frame)}catch(_:RuntimeException){hide();failed();return}
            }
        }
        bodyView.rotation=if(expanded)-45f*(1f-share)else 0f
        val scale=bodyScale(share);bodyView.scaleX=scale;bodyView.scaleY=scale
    }
    private fun animateTo(plan:AnywhereFan.Plan,target:Float,done:()->Unit){
        stopAnimation();if(!motion()){paintMenu(plan,target);done();return}
        val run=ValueAnimator.ofFloat(share,target).apply{
            duration=if(target>share)230L else 155L
            interpolator=PathInterpolator(.2f,.85f,.2f,1f)
            addUpdateListener{paintMenu(plan,it.animatedValue as Float)}
            addListener(object:AnimatorListenerAdapter(){override fun onAnimationEnd(anim:Animator){if(animation===anim){animation=null;paintMenu(plan,target);done()}}})
        }
        animation=run;run.start()
    }
    private fun viewport():PillPlacement.Area {
        val metrics=windows.safeDisplay(context,root,maximum=true,mask=mask);val b=metrics.bounds;val i=metrics.insets
        val left=b.left+i.left+dp(8);val top=b.top+maxOf(i.top,dp(22))+dp(4)
        return PillPlacement.Area(left,top,b.right-i.right-dp(8)-left,b.bottom-i.bottom-dp(8)-top)
    }
    fun open(){if(showing){layout(false);return};layout(true)}
    fun reload(){if(showing)layout(false)}
    fun collapse(){
        if(!expanded||closing)return
        closing=true
        val plan=lastPlan
        if(plan==null)dropMenu()else animateTo(plan,0f,::dropMenu)
    }
    private fun dropMenu(){
        stopAnimation();expanded=false;closing=false;share=0f;lastPlan=null;lastActions=emptyList();retireMenuWindows();updateBody()
    }
    fun hide(){
        cancel();dropMenu();placed=null;bodyPaint=emptyList()
        if(mounted){mounted=false;runCatching{windows.removeViewImmediate(root)}}
    }
    private fun setFrame(p:WindowManager.LayoutParams,b:PillPlacement.Box){p.x=b.x;p.y=b.y;p.width=b.w;p.height=b.h}
    private fun layout(rebuild:Boolean,opening:Boolean=false) {
        if(changing)return
        val a=viewport();if(area!=null&&area!=a){cancel();dropMenu()};area=a
        val size=FloatingLook.scale(48,look.size).let(::dp);val p=drag.draft?:look.anchor();val idle=p.fit(a,size,size,size)?:return hide()
        if(placed!=null&&placed!=idle&&expanded)dropMenu()
        box=idle
        changing=true
        try {
            // Expanding and collapsing never call updateViewLayout on this surface. Android cannot apply
            // a move animation to the real button as a side effect of showing another window.
            if(!mounted||placed!=idle){setFrame(params,idle);if(mounted)windows.updateViewLayout(root,params)else{windows.addView(root,params);mounted=true};placed=idle}
            val recolored=updateBody()
            if(!expanded)return
            val actions=look.shortcuts
            if(menuMounted&&(recolored||lastActions!=actions)){dropMenu();return}
            if(menuMounted&&!rebuild)return
            val plan=AnywhereFan.open(a,idle,actions.size,dp(74),dp(58),dp(4),dp(4),dp(140))
            if(plan.tiles.isEmpty()&&!plan.scroll){dropMenu();return}
            val current=plan.window
            val relative=AnywhereFan.Plan(PillPlacement.Box(0,0,current.w,current.h),plan.local(plan.body),plan.tiles.map(plan::local),plan.panel?.let(plan::local),plan.scroll)
            if(menuMounted&&menuPlaced!=current){dropMenu();return}
            if(closing)return
            if(rebuild||lastPlan!=relative||lastActions!=actions||!menuMounted){
                lastPlan=relative;lastActions=actions;buildMenu(relative,current,opening)
            }
        }catch(_:RuntimeException){hide();failed()}finally{changing=false}
    }
    private fun cancel(){root.removeCallbacks(held);heldView?.isPressed=false;heldView=null;drag.cancel()}
    @SuppressLint("ClickableViewAccessibility") private fun touch(v:View,e:MotionEvent):Boolean {
        if(expanded)return false
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{cancel();heldView=v;drag.down(box,e.rawX,e.rawY,e.eventTime,true);v.isPressed=true;root.postDelayed(held,wait)}
            MotionEvent.ACTION_POINTER_DOWN->{cancel();layout(false)}
            MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP->{
                if(drag.move(area,e.rawX,e.rawY,e.eventTime,wait,slop,look.anchor())){v.isPressed=false;v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)}
                if(!drag.tapEligible)v.isPressed=false
                if(!drag.pressing)root.removeCallbacks(held)
                if(drag.draft!=null)layout(false)
                if(e.actionMasked==MotionEvent.ACTION_UP){val result=drag.up(e.eventTime,wait);cancel();when(result){is FloatingDrag.Release.Save->{look.anchor(result.anchor);layout(false)};FloatingDrag.Release.Tap->v.performClick();else->layout(false)}}
            }
            MotionEvent.ACTION_CANCEL->{cancel();layout(false)}
        }
        return true
    }
}
