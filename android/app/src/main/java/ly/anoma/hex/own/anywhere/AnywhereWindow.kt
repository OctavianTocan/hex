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
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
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
    private var expanded=false;private var closing=false
    private var lastPlan:AnywhereFan.Plan?=null;private var lastOpacity=-1;private var lastActions=emptyList<AnywhereAction>()
    private var bodyView:View?=null;private var cluster:View?=null;private val petals=ArrayList<View>(4)
    private var animation:ValueAnimator?=null;private var share=0f
    private var heldView:View?=null
    private val held=Runnable{if(drag.hold(SystemClock.uptimeMillis(),wait)){heldView?.isPressed=false;heldView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)}}
    // addView has accepted ownership before the asynchronous View attachment callback. Repeated state
    // notifications must update that same window, not attempt a second registration during first traversal.
    private var mounted=false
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
            val sheet=color(R.color.sheet);val ink=color(R.color.ink)
            paint.style=Paint.Style.FILL;paint.color=ColorUtils.blendARGB(sheet,ink,.09f);paint.alpha=(255*look.opacity/100f).roundToInt()
            canvas.drawPath(shape,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(1).toFloat();paint.color=ColorUtils.blendARGB(sheet,ink,.24f);paint.alpha=(255*look.opacity.coerceAtLeast(70)/100f).roundToInt()
            canvas.drawPath(shape,paint)
        }
    }.apply{importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable=false;isFocusable=false}

    private fun tile(action:AnywhereAction,list:Boolean=false)=LinearLayout(context).apply{
        orientation=if(list)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity=Gravity.CENTER;isClickable=true;isFocusable=true;contentDescription=context.getString(action.title)
        setPadding(dp(4),dp(3),dp(4),dp(3))
        background=RippleDrawable(ColorStateList.valueOf(color(R.color.pressed)),null,rounding(14,color(R.color.sheet)))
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

    private fun build(plan:AnywhereFan.Plan,animate:Boolean){
        stopAnimation();root.removeAllViews();petals.clear();cluster=null
        root.setOnClickListener(if(expanded)View.OnClickListener{collapse()}else null)
        root.isClickable=expanded
        if(expanded){
            val sheet=backdrop(plan);cluster=sheet;root.addView(sheet,FrameLayout.LayoutParams(-1,-1))
            if(plan.scroll){
                val panel=requireNotNull(plan.panel)
                val list=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;look.shortcuts.forEach{addView(tile(it,true),LinearLayout.LayoutParams(-1,dp(54)))}}
                val scroll=ScrollView(context).apply{isFillViewport=true;addView(list,FrameLayout.LayoutParams(-1,-2))}
                root.addView(scroll,childParams(panel));petals.add(scroll)
            }else look.shortcuts.zip(plan.tiles).forEach{(action,box)->tile(action).also{root.addView(it,childParams(box));petals.add(it)}}
        }
        val b=plan.body
        val body=PhoneGlyphView(context,if(expanded)R.drawable.ic_cancel else R.drawable.ic_own_anywhere).apply{
            val label=if(expanded)R.string.anywhere_close_menu else R.string.anywhere_title
            contentDescription=context.getString(label);tooltipText=contentDescription
            imageTintList=ColorStateList.valueOf(color(R.color.accent_ink));scaleType=ImageView.ScaleType.CENTER_INSIDE
            val visual=if(expanded)minOf(b.w,dp(52))else b.w
            val inset=(b.w-visual)/2
            background=if(inset>0)InsetDrawable(surface(true),inset)else surface(true)
            setPadding((b.w-dp(23).coerceAtMost(visual/2))/2,(b.h-dp(23).coerceAtMost(visual/2))/2,(b.w-dp(23).coerceAtMost(visual/2))/2,(b.h-dp(23).coerceAtMost(visual/2))/2)
            elevation=dp(3).toFloat();isFocusable=true;isClickable=true
            setOnClickListener{if(expanded)collapse()else{expanded=true;layout(true,true)}}
        }
        bodyView=body;root.addView(body,childParams(b));body.bringToFront()
        if(!expanded){body.setOnTouchListener(::touch);share=0f;return}
        share=if(animate&&motion())0f else 1f;paintMenu(plan,share)
        if(share<1f)root.postOnAnimation{if(expanded&&!closing&&lastPlan==plan)animateTo(plan,1f){}}
    }

    private fun motion()=ValueAnimator.areAnimatorsEnabled()&&context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true
    private fun stopAnimation(){val old=animation;animation=null;old?.cancel()}
    private fun paintMenu(plan:AnywhereFan.Plan,value:Float){
        share=value.coerceIn(0f,1f)
        val b=plan.body;val cx=b.x+b.w/2f;val cy=b.y+b.h/2f
        cluster?.apply{pivotX=cx;pivotY=cy;alpha=share;scaleX=.72f+.28f*share;scaleY=scaleX}
        petals.forEachIndexed{i,v->
            val tile=if(plan.scroll)requireNotNull(plan.panel)else plan.tiles[i]
            val progress=((share-i*.075f)/(1f-(petals.size-1)*.075f)).coerceIn(0f,1f)
            v.translationX=(cx-tile.x-tile.w/2f)*(1f-progress)
            v.translationY=(cy-tile.y-tile.h/2f)*(1f-progress)
            v.alpha=progress;v.scaleX=.48f+.52f*progress;v.scaleY=v.scaleX
            v.isEnabled=share>=.98f&&!closing
        }
        bodyView?.rotation=if(expanded)-45f*(1f-share)else 0f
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
        fun closed(){expanded=false;closing=false;layout(true)}
        if(plan==null)closed()else animateTo(plan,0f,::closed)
    }
    fun hide(){
        cancel();stopAnimation();expanded=false;closing=false;lastPlan=null
        if(mounted){mounted=false;runCatching{windows.removeViewImmediate(root)}}
    }
    private fun layout(rebuild:Boolean,opening:Boolean=false) {
        if(changing)return
        val a=viewport();if(area!=null&&area!=a){cancel();if(closing){expanded=false;closing=false;stopAnimation()}};area=a
        val size=FloatingLook.scale(48,look.size).let(::dp);val p=drag.draft?:look.anchor();val idle=p.fit(a,size,size,size)?:return hide()
        val actions=look.shortcuts
        val plan=if(expanded)AnywhereFan.open(a,idle,actions.size,dp(74),dp(58),dp(4),dp(4),dp(140))else AnywhereFan.idle(idle)
        if(expanded&&plan.tiles.isEmpty()&&!plan.scroll){expanded=false;closing=false}
        val current=plan.window
        val relative=AnywhereFan.Plan(PillPlacement.Box(0,0,current.w,current.h),plan.local(plan.body),plan.tiles.map(plan::local),plan.panel?.let(plan::local),plan.scroll)
        box=idle;params.x=current.x;params.y=current.y;params.width=current.w;params.height=current.h
        val changed=rebuild||lastPlan!=relative||lastOpacity!=look.opacity||lastActions!=actions
        if(closing&&changed){expanded=false;closing=false;stopAnimation();layout(true);return}
        if(changed){lastPlan=relative;lastOpacity=look.opacity;lastActions=actions;build(relative,opening)}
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
