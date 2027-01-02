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
import android.view.animation.LinearInterpolator
import android.graphics.Rect
import android.graphics.RectF
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.FloatingAnchor
import ly.anoma.hex.keyboard.ButtonFeel
import ly.anoma.hex.keyboard.FloatingLook
import ly.anoma.hex.keyboard.IdleBubble
import ly.anoma.hex.keyboard.PillPlacement
import ly.anoma.hex.overlayWindowContext
import ly.anoma.hex.safeDisplay
import ly.anoma.hex.useInter
import kotlin.math.*

/** One permanently positioned bubble, a non-touchable connected backdrop and only the real action targets.
 * Expanding never resizes the bubble's WindowManager surface, which Android otherwise animates independently.
 * Transparent space between actions belongs to the underlying app, not an invisible menu rectangle. */
internal class AnywhereWindow(service:Context,private val choose:(AnywhereAction)->Unit,private val failed:()->Unit,
                              private val previewHost:FrameLayout?=null) {
    private val context=if(previewHost!=null)previewHost.context else service.overlayWindowContext().also(Themes::wear)
    private val look=AnywhereLook(context)
    private var previewAnchor=FloatingAnchor(870,480)
    private fun anchor()=if(previewHost==null)look.anchor()else previewAnchor
    private fun saveAnchor(value:FloatingAnchor){if(previewHost==null)look.anchor(value)else previewAnchor=value}
    private fun resetAnchor(){if(previewHost==null)look.reset()else previewAnchor=FloatingAnchor(870,480)}
    private val previewLocation=IntArray(2)
    private class PreviewWindow(context:Context):FrameLayout(context){
        var touches=true
        override fun dispatchTouchEvent(event:MotionEvent)=touches&&super.dispatchTouchEvent(event)
    }
    private val previewWindows=HashMap<View,PreviewWindow>()
    private fun localX(raw:Float):Float{previewHost?.getLocationOnScreen(previewLocation);return if(previewHost!=null)raw-previewLocation[0]else raw}
    private fun localY(raw:Float):Float{previewHost?.getLocationOnScreen(previewLocation);return if(previewHost!=null)raw-previewLocation[1]else raw}
    private val windows=context.getSystemService(WindowManager::class.java)
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private val mask=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures()
    private val root=object:FrameLayout(context){
        override fun dispatchTouchEvent(event:MotionEvent):Boolean {
            if(event.actionMasked==MotionEvent.ACTION_OUTSIDE){if(expanded){cancel();collapse()};return false}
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
    private val gesture=AnywhereGesture();private val wait=FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong());private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private var area:PillPlacement.Area?=null;private var box:PillPlacement.Box?=null
    private var placed:PillPlacement.Box?=null;private var menuPlaced:PillPlacement.Box?=null
    private var expanded=false;private var closing=false
    private var lastPlan:AnywhereFan.Plan?=null;private var lastActions=emptyList<AnywhereAction>()
    private var lastMenu=look.menuStyle;private var lastMotion=look.motionStyle;private var lastHold=look.holdStyle
    private var lastClose=look.closeMotion;private var lastSelect=look.selectMotion;private var lastMorph=look.morphStyle
    private fun activeMotion()=if(closing)look.closeMotion.profile?:look.motionStyle else look.motionStyle
    private fun morphRotation()=look.morphStyle.rotation?:activeMotion().rotation
    private var bodyPaint=emptyList<Int>();private var cluster:View?=null
    private data class Target(val view:View,val frame:WindowManager.LayoutParams,val bounds:PillPlacement.Box,var touchable:Boolean=false)
    private data class TileFace(val view:LinearLayout,val face:GradientDrawable,val icon:PhoneGlyphView,val text:TextView,val radius:Float,var selected:Float=0f)
    private val petals=ArrayList<Target>(5)
    private val faces=ArrayList<TileFace>(5)
    private var animation:ValueAnimator?=null;private var selectionAnimation:ValueAnimator?=null
    private var share=0f;private var effect=0f;private var spatialShare=0f
    private var hovered:Int?=null
    private var mounted=false;private var menuMounted=false
    private val themeChanged:()->Unit={if(mounted)layout(false)}
    private fun bodyGlyph(semantic:Int)=PhoneGlyphView(context,semantic).apply{
        scaleType=ImageView.ScaleType.CENTER_INSIDE;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val launcherGlyph=bodyGlyph(R.drawable.h4x_brand_mark)
    private val closeGlyph=bodyGlyph(R.drawable.ic_cancel)
    private val pressedMask=GradientDrawable().apply{setColor(android.graphics.Color.WHITE);cornerRadius=dp(60).toFloat()}
    // The full-size body remains the same accessible input window. Only its painted child scales.
    private val bodyFace=FrameLayout(context).apply{
        isDuplicateParentStateEnabled=true;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS;elevation=dp(3).toFloat()
        addView(launcherGlyph,FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER))
        addView(closeGlyph,FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER));closeGlyph.alpha=0f
    }
    private val idleVisual by lazy {IdleBubble(root){scale->bodyFace.scaleX=scale;bodyFace.scaleY=scale}}
    private val bodyView=FrameLayout(context).apply {
        isFocusable=true;isClickable=true
        addView(bodyFace,FrameLayout.LayoutParams(-1,-1))
        setOnFocusChangeListener{_,focused->idleVisual.focus(focused)}
        setOnClickListener{if(expanded)collapse()else expand()}
        setOnTouchListener(::touch)
    }
    private fun paintGlyphs(progress:Float){
        val p=AnywhereMotion.smooth(progress);launcherGlyph.alpha=1-p;closeGlyph.alpha=p
        val spin=morphRotation()
        launcherGlyph.rotation=90*p*spin;launcherGlyph.scaleX=1-.32f*p*spin.coerceAtMost(1f);launcherGlyph.scaleY=launcherGlyph.scaleX
        closeGlyph.rotation=-45*(1-p)*spin;closeGlyph.scaleX=1-.32f*(1-p)*spin.coerceAtMost(1f);closeGlyph.scaleY=closeGlyph.scaleX
    }
    init{
        root.addView(bodyView,FrameLayout.LayoutParams(-1,-1));root.setOnClickListener{if(expanded)collapse()}
        fun movement(id:Int,dx:Int,dy:Int){ViewCompat.addAccessibilityAction(bodyView,context.getString(id)){_,_->nudge(dx,dy)}}
        movement(R.string.pill_up,0,-32);movement(R.string.pill_down,0,32)
        movement(R.string.pill_left,-32,0);movement(R.string.pill_right,32,0)
        ViewCompat.addAccessibilityAction(bodyView,context.getString(R.string.anywhere_reset_position)){_,_->cancel();dropMenu();idleVisual.engage();resetAnchor();layout(false);idleVisual.release();true}
    }
    private var heldView:View?=null
    private val held=Runnable{if(gesture.hold(SystemClock.uptimeMillis(),wait)){
        if(gesture.mode==AnywhereGesture.Mode.Marking)beginMarking()else beginMoving()
    }}
    // addView has accepted ownership before the asynchronous View attachment callback. Repeated state
    // notifications must update that same window, not attempt a second registration during first traversal.
    private var changing=false
    val showing get()=mounted
    private fun color(id:Int)=PhoneLook.color(context,id)
    private fun surface()=GradientDrawable().apply {
        shape=GradientDrawable.RECTANGLE;setColor(color(R.color.accent));cornerRadius=dp(60).toFloat()
        setStroke(dp(1),ColorUtils.blendARGB(color(R.color.accent),color(R.color.accent_ink),.14f))
        alpha=(255*look.opacity/100f).roundToInt()
    }
    private fun neutral()=ColorUtils.blendARGB(color(R.color.sheet),color(R.color.ink),.045f)
    private fun rounding(radius:Int,tint:Int)=GradientDrawable().apply{cornerRadius=dp(radius).toFloat();setColor(tint)}

    /** The bloom originates in the actual launcher. A moving, translucent lobe shell is painted in one
     * non-touchable window, then handed off to the real, fixed action target. No default white spokes. */
    private fun backdrop(plan:AnywhereFan.Plan):View=object:View(context){
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
        private val path=Path();private val rect=RectF()
        private val phoneIcons=context.getSharedPreferences(KeyLook.FILE,Context.MODE_PRIVATE).getBoolean(KeyLook.PHONE_ICONS,false)
        private val icons=lastActions.map{action->context.getDrawable(PhoneIcons.resolve(action.icon,phoneIcons))?.mutate()}
        private val iconTints=IntArray(icons.size){Int.MIN_VALUE}
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            val b=plan.body;val cx=b.x+b.w/2f;val cy=b.y+b.h/2f
            val travel=if(activeMotion()==AnywhereMotionStyle.Fade)1f else spatialShare.coerceIn(0f,1f)
            val grown=(1f+.24f*(spatialShare-1f).coerceIn(0f,.16f))
            val alpha=look.opacity/100f
            // Separate spatial and effect progress: opacity never overshoots, the silhouette can gently spring.
            // A quiet, connected contour joins the lobes; transparent spaces beyond this thin arc remain clear.
            if(plan.tiles.size>1&&!plan.scroll&&activeMotion().connected&&look.menuStyle!=AnywhereMenuStyle.Arc){
                path.reset();plan.tiles.forEachIndexed{i,v->
                    val x=cx+(v.x+v.w/2f-cx)*travel;val y=cy+(v.y+v.h/2f-cy)*travel
                    if(i==0)path.moveTo(x,y)else{
                        val prev=plan.tiles[i-1];val px=cx+(prev.x+prev.w/2f-cx)*travel;val py=cy+(prev.y+prev.h/2f-cy)*travel
                        val midX=(px+x)/2f;val midY=(py+y)/2f
                        path.quadTo(midX+(cx-midX)*.12f,midY+(cy-midY)*.12f,x,y)
                    }
                }
                paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(27).toFloat()*travel;paint.color=neutral()
                paint.alpha=(230*alpha*effect).roundToInt();canvas.drawPath(path,paint)
            }
            val points=if(look.menuStyle==AnywhereMenuStyle.Dial&&!plan.scroll)plan.tiles else plan.panel?.let{listOf(it)}?:plan.tiles
            for((i,one) in points.withIndex()){
                val tx=one.x+one.w/2f;val ty=one.y+one.h/2f
                val x=cx+(tx-cx)*travel;val y=cy+(ty-cy)*travel
                val size=(.26f+.74f*travel)*grown
                val progress=targetProgress(i)
                val handoff=if(progress>=.22f&&effect>=.30f)progress else 0f
                paint.style=Paint.Style.FILL;paint.color=if(hovered==i)color(R.color.accent)else neutral()
                paint.alpha=(255*alpha*effect*(1f-handoff)).roundToInt().coerceIn(0,255)
                rect.set(x-one.w*size/2,y-one.h*size/2,x+one.w*size/2,y+one.h*size/2)
                val curve=if(look.menuStyle==AnywhereMenuStyle.Dial&&!plan.scroll&&one.w>=dp(96))ConcentricPill.radius(one.h.toFloat()) else dp(tileCorner()).toFloat()
                canvas.drawRoundRect(rect,curve*size,curve*size,paint)
                // The semantic glyph travels with the decorative lobe and
                // hands off to the real action view instead of appearing late.
                if(!plan.scroll&&plan.tiles.size==lastActions.size&&activeMotion()!=AnywhereMotionStyle.Fade){
                    icons.getOrNull(i)?.let{icon->
                        val glyph=(dp(21)*size).coerceAtLeast(1f)
                        val dial=look.menuStyle==AnywhereMenuStyle.Dial&&one.w>=dp(96)
                        val direction=if(context.resources.configuration.layoutDirection==View.LAYOUT_DIRECTION_RTL)1f else -1f
                        val glyphX=if(dial)x+direction*(one.w/2f-ConcentricPill.radius(one.h.toFloat()))*size else x
                        val glyphY=if(dial)y else y-one.h*size*.13f
                        val tint=color(if(hovered==i)R.color.accent_ink else R.color.ink)
                        if(iconTints[i]!=tint){iconTints[i]=tint;icon.setTint(tint)};icon.alpha=paint.alpha
                        icon.setBounds((glyphX-glyph/2).roundToInt(),(glyphY-glyph/2).roundToInt(),(glyphX+glyph/2).roundToInt(),(glyphY+glyph/2).roundToInt());icon.draw(canvas)
                    }
                }
            }
            // A single short curved highlight leads from the source toward the current choice, only while marking.
            val selected=hovered?.let{plan.tiles.getOrNull(it)}
            if(selected!=null&&(gesture.mode==AnywhereGesture.Mode.Marking||closing)){
                val x=cx+(selected.x+selected.w/2f-cx)*travel;val y=cy+(selected.y+selected.h/2f-cy)*travel
                val dx=x-cx;val dy=y-cy;val length=hypot(dx,dy).coerceAtLeast(1f)
                val start=minOf(b.w,b.h)*bodyFace.scaleX/2f;val finish=(length-minOf(selected.w,selected.h)/2f).coerceAtLeast(start)
                path.reset();path.moveTo(cx+dx*start/length,cy+dy*start/length);path.lineTo(cx+dx*finish/length,cy+dy*finish/length)
                paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(5).toFloat();paint.color=color(R.color.accent)
                paint.alpha=(180*alpha*effect).roundToInt();canvas.drawPath(path,paint)
            }
        }
    }.apply{importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable=false;isFocusable=false}

    private fun tileCorner()=when(look.menuStyle){AnywhereMenuStyle.Bloom->22;AnywhereMenuStyle.Arc->32;AnywhereMenuStyle.Dial->25}
    private fun tile(action:AnywhereAction,list:Boolean=false,width:Int,height:Int):LinearLayout {
        // Only horizontally labelled capsule rows get end-centred icons. The
        // stacked Bloom/Arc faces retain their distinct silhouettes.
        val corner=if(list&&look.menuStyle==AnywhereMenuStyle.Dial)ConcentricPill.radius(height.toFloat()) else dp(tileCorner()).toFloat()
        val capsule=list&&corner>=height/2f
        val view=LinearLayout(context).apply{
            orientation=if(list)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity=Gravity.CENTER;isClickable=true;isFocusable=true;contentDescription=context.getString(action.title)
            layoutDirection=context.resources.configuration.layoutDirection
            setPaddingRelative(dp(5),dp(4),dp(5),dp(4))
        }
        val tinted=rounding(tileCorner(),neutral()).apply{
            cornerRadius=corner
            setStroke(dp(1),ColorUtils.blendARGB(color(R.color.sheet),color(R.color.ink),.18f));alpha=(255*look.opacity/100f).roundToInt()
        }
        view.background=RippleDrawable(ColorStateList.valueOf(color(R.color.pressed)),tinted,rounding(tileCorner(),color(R.color.sheet)).apply{cornerRadius=corner})
        view.setOnClickListener{if(expanded&&!closing&&gesture.mode!=AnywhereGesture.Mode.Marking&&effect>=.68f)commit(action)}
        val icon=PhoneGlyphView(context,action.icon).apply{
            imageTintList=ColorStateList.valueOf(color(R.color.ink));scaleType=ImageView.ScaleType.CENTER_INSIDE
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        view.addView(icon,LinearLayout.LayoutParams(dp(21),dp(21)))
        val label=TextView(context).apply{
            useInter(600);textSize=12f;gravity=if(list)Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
            maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;includeFontPadding=false
            setText(action.title);setTextColor(color(R.color.ink));importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            if(list)setPaddingRelative(dp(9),0,0,0)else setAutoSizeTextTypeUniformWithConfiguration(11,12,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        view.addView(label,if(list)LinearLayout.LayoutParams(0,-1,1f)else LinearLayout.LayoutParams(-1,0,1f))
        if(capsule){
            // Preserve a readable two-line label in constrained translated or
            // large-text rows; reduce only the spare optical text padding.
            val textRoom=(label.paint.measureText(label.text.toString())/2f).roundToInt()+dp(9)
            val spacing=ConcentricPill.labeled(height,dp(21),dp(5),width,textRoom)
            view.setPaddingRelative(spacing.leading,dp(4),spacing.trailing,dp(4))
        }
        faces.add(TileFace(view,tinted,icon,label,corner));return view
    }
    private fun paintFace(face:TileFace,value:Float){
        face.selected=value
        face.face.setColor(ColorUtils.blendARGB(neutral(),color(R.color.accent),value))
        face.face.cornerRadius=face.radius+dp(if(look.menuStyle==AnywhereMenuStyle.Arc)2 else 8)*value
        face.face.setStroke(dp(1),ColorUtils.blendARGB(ColorUtils.blendARGB(color(R.color.sheet),color(R.color.ink),.18f),color(R.color.accent),value))
        val ink=ColorUtils.blendARGB(color(R.color.ink),color(R.color.accent_ink),value)
        face.icon.imageTintList=ColorStateList.valueOf(ink);face.text.setTextColor(ink)
    }
    private fun select(index:Int?,haptic:Boolean=true){
        if(hovered==index)return
        hovered=index;cluster?.invalidate()
        if(index!=null&&haptic)ButtonFeel.hold(context)
        val old=selectionAnimation;selectionAnimation=null;old?.cancel()
        val initial=faces.map{it.selected}
        if(!motion()){faces.forEachIndexed{i,face->paintFace(face,if(i==index)1f else 0f)};return}
        val anim=ValueAnimator.ofFloat(0f,1f).apply{
            val profile=look.selectMotion.profile?:look.motionStyle;duration=profile.selectMs;interpolator=LinearInterpolator()
            addUpdateListener{a->val f=profile.effect((a.animatedValue as Float)*duration/1000f,duration)
                faces.forEachIndexed{i,face->val from=initial.getOrElse(i){0f};paintFace(face,from+((if(i==index)1f else 0f)-from)*f)} }
            addListener(object:AnimatorListenerAdapter(){override fun onAnimationEnd(anim:Animator){if(selectionAnimation===anim){selectionAnimation=null;faces.forEachIndexed{i,v->paintFace(v,if(i==index)1f else 0f)}}}})
        }
        selectionAnimation=anim;anim.start()
    }

    private fun buildMenu(plan:AnywhereFan.Plan,absolute:PillPlacement.Box,actions:List<AnywhereAction>,animate:Boolean){
        stopAnimation();retireMenuWindows();share=if(animate&&motion())0f else 1f;effect=share;spatialShare=share
        val sheet=backdrop(plan);setFrame(visualParams,absolute);sheet.alpha=1f
        mount(sheet,visualParams);cluster=sheet;menuMounted=true;menuPlaced=absolute
        fun target(view:View,b:PillPlacement.Box){
            val abs=b.copy(x=b.x+absolute.x,y=b.y+absolute.y)
            val frame=window("h4x Anywhere action",false).apply{flags=flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;alpha=0f}
            setFrame(frame,abs);view.alpha=0f;mount(view,frame);petals.add(Target(view,frame,b))
        }
        if(plan.scroll){
            val panel=requireNotNull(plan.panel)
            val list=LinearLayout(context).apply{orientation=LinearLayout.VERTICAL;actions.forEach{addView(tile(it,true,panel.w,dp(54)),LinearLayout.LayoutParams(-1,dp(54)))}}
            target(ScrollView(context).apply{isFillViewport=true;addView(list,FrameLayout.LayoutParams(-1,-2))},panel)
        }else actions.zip(plan.tiles).forEach{(action,b)->target(tile(action,look.menuStyle==AnywhereMenuStyle.Dial&&b.w>=dp(96),b.w,b.h),b)}
        updateBody();paintMenu(plan,share,effect,if(share<1f)bodyFace.scaleX else bodyScale(1f))
        if(share<1f)root.postOnAnimation{if(expanded&&!closing&&lastPlan==plan&&menuMounted)animateTo(plan,1f){}}
    }
    private fun retireMenuWindows(){
        for(target in petals.asReversed())runCatching{retire(target.view)}
        petals.clear();faces.clear();val old=selectionAnimation;selectionAnimation=null;old?.cancel();hovered=null;cluster?.let{runCatching{retire(it)}};cluster=null
        menuMounted=false;menuPlaced=null
    }
    private fun updateBody():Boolean {
        val b=box?:return false
        val paint=listOf(b.w,b.h,look.opacity,color(R.color.accent),color(R.color.rule),color(R.color.accent_ink))
        val changed=bodyPaint!=paint
        if(changed){
            bodyPaint=paint;bodyFace.background=surface()
            bodyFace.foreground=RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(color(R.color.accent_ink),45)),null,pressedMask)
            val glyph=minOf(dp(23),b.w/2)
            for(icon in listOf(launcherGlyph,closeGlyph)){
                icon.imageTintList=ColorStateList.valueOf(color(R.color.accent_ink))
                icon.layoutParams=FrameLayout.LayoutParams(glyph,glyph,Gravity.CENTER)
            }
        }
        paintGlyphs(effect)
        bodyView.contentDescription=context.getString(if(expanded)R.string.anywhere_close_menu else R.string.anywhere_title)
        bodyView.tooltipText=bodyView.contentDescription
        bodyView.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        if(!expanded){bodyFace.rotation=0f;(bodyFace.background as? GradientDrawable)?.cornerRadius=dp(60).toFloat();pressedMask.cornerRadius=dp(60).toFloat()}
        return changed
    }
    private fun bodyScale(value:Float):Float {
        val size=box?.w?.coerceAtLeast(1)?:return 1f
        return 1f-(1f-minOf(size,dp(52)).toFloat()/size)*value
    }

    private fun motion()=ValueAnimator.areAnimatorsEnabled()&&context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true
    private fun stopAnimation(){val old=animation;animation=null;old?.cancel()}
    private fun targetProgress(index:Int):Float {
        val active=if(closing&&hovered==index)effect+.24f*effect*(1-effect)else effect
        val stagger=activeMotion().stagger
        val p=((active-index*stagger)/(1f-(petals.size-1).coerceAtLeast(0)*stagger)).coerceIn(0f,1f)
        val progress=if(activeMotion()==AnywhereMotionStyle.Fade)p else minOf(share,p)
        return AnywhereMotion.smooth(((progress-.30f)/.70f).coerceIn(0f,1f))
    }
    private fun paintMenu(plan:AnywhereFan.Plan,spatial:Float,opacityProgress:Float,visualScale:Float){
        spatialShare=spatial;share=spatial.coerceIn(0f,1f);effect=opacityProgress.coerceIn(0f,1f)
        val b=plan.body;val cx=b.x+b.w/2f;val cy=b.y+b.h/2f
        cluster?.invalidate()
        for((i,target) in petals.withIndex()){
            val tile=target.bounds;val v=target.view;val progress=targetProgress(i)
            v.pivotX=(cx-tile.x).coerceIn(0f,tile.w.toFloat());v.pivotY=(cy-tile.y).coerceIn(0f,tile.h.toFloat())
            v.alpha=progress;val from=activeMotion().scaleFrom;v.scaleX=from+(1f-from)*share;v.scaleY=v.scaleX
            v.isEnabled=effect>=.68f&&!closing
            // Only already visible action windows receive touches. A held mark's original pointer stays on the body.
            val hit=progress>=.22f&&effect>=.30f
            if(hit!=target.touchable){
                target.touchable=hit
                target.frame.alpha=if(hit)1f else 0f
                target.frame.flags=if(hit)target.frame.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else target.frame.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                try{moveWindow(v,target.frame)}catch(_:RuntimeException){hide();failed();return}
            }
        }
        paintGlyphs(effect)
        bodyFace.rotation=-12f*(1f-share)*effect*morphRotation()
        bodyFace.scaleX=visualScale;bodyFace.scaleY=visualScale
        val corner=dp(60).toFloat()+(dp(20)-dp(60))*share
        (bodyFace.background as? GradientDrawable)?.cornerRadius=corner;pressedMask.cornerRadius=corner
    }
    private fun animateTo(plan:AnywhereFan.Plan,target:Float,done:()->Unit){
        stopAnimation();val endScale=bodyScale(target)
        if(!motion()){paintMenu(plan,target,target,endScale);done();return}
        val oldSpatial=spatialShare;val oldEffect=effect;val oldBody=bodyFace.scaleX
        val run=ValueAnimator.ofFloat(0f,1f).apply{
            val profile=if(target>share)look.motionStyle else look.closeMotion.profile?:look.motionStyle;duration=if(target>share)profile.openMs else profile.closeMs;interpolator=LinearInterpolator()
            addUpdateListener{v->val elapsed=(v.animatedValue as Float)*duration/1000f;val eased=profile.effect(elapsed,duration)
                paintMenu(plan,oldSpatial+(target-oldSpatial)*profile.spatial(elapsed,duration),oldEffect+(target-oldEffect)*eased,oldBody+(endScale-oldBody)*eased)}
            addListener(object:AnimatorListenerAdapter(){override fun onAnimationEnd(anim:Animator){if(animation===anim){animation=null;paintMenu(plan,target,target,endScale);done()}}})
        }
        animation=run;run.start()
    }
    private fun previewParams(p:WindowManager.LayoutParams)=FrameLayout.LayoutParams(p.width,p.height,Gravity.TOP or Gravity.LEFT).apply{leftMargin=p.x;topMargin=p.y}
    private fun previewState(window:PreviewWindow,p:WindowManager.LayoutParams){window.alpha=p.alpha;window.touches=p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE==0}
    private fun mount(view:View,p:WindowManager.LayoutParams){
        if(previewHost==null)windows.addView(view,p)else{
            val window=PreviewWindow(context);previewState(window,p);window.addView(view,FrameLayout.LayoutParams(-1,-1));previewWindows[view]=window
            previewHost.addView(window,previewParams(p))
        }
    }
    private fun moveWindow(view:View,p:WindowManager.LayoutParams){if(previewHost==null)windows.updateViewLayout(view,p)else previewWindows[view]?.let{window->previewState(window,p);window.layoutParams=previewParams(p)}}
    private fun retire(view:View){if(previewHost==null)windows.removeViewImmediate(view)else previewWindows.remove(view)?.let{window->window.removeView(view);previewHost.removeView(window)}}
    private fun viewport():PillPlacement.Area {
        previewHost?.let{return PillPlacement.Area(dp(8),dp(8),(it.width-dp(16)).coerceAtLeast(0),(it.height-dp(16)).coerceAtLeast(0))}
        val metrics=windows.safeDisplay(context,root,maximum=true,mask=mask);val b=metrics.bounds;val i=metrics.insets
        val left=b.left+i.left+dp(8);val top=b.top+maxOf(i.top,dp(22))+dp(4)
        return PillPlacement.Area(left,top,b.right-i.right-dp(8)-left,b.bottom-i.bottom-dp(8)-top)
    }
    fun open(){if(showing){layout(false);return};layout(true)}
    fun reload(){if(showing)layout(false)}
    fun previewReplay(){if(previewHost!=null&&mounted){cancel();dropMenu();expand()}}
    private fun expand(){if(!expanded){idleVisual.leave(reset=false);expanded=true;layout(true,true)}}
    fun collapse(){
        if(!expanded||closing)return
        select(null,false);closing=true
        val plan=lastPlan
        if(plan==null)dropMenu()else animateTo(plan,0f,::dropMenu)
    }
    private fun dropMenu(){
        val wasExpanded=expanded
        stopAnimation();expanded=false;closing=false;share=0f;effect=0f;spatialShare=0f;lastPlan=null;lastActions=emptyList();retireMenuWindows();updateBody()
        if(wasExpanded&&mounted){idleVisual.appear(initial=false,fromScale=bodyFace.scaleX);if(bodyView.hasFocus())idleVisual.focus(true)}
    }
    fun hide(){
        cancel();dropMenu();idleVisual.leave();placed=null;bodyPaint=emptyList()
        if(mounted){mounted=false;Themes.unwatch(themeChanged);runCatching{retire(root)}}
    }
    private fun setFrame(p:WindowManager.LayoutParams,b:PillPlacement.Box){p.x=b.x;p.y=b.y;p.width=b.w;p.height=b.h}
    private fun layout(rebuild:Boolean,opening:Boolean=false) {
        if(changing)return
        val a=viewport();if(area!=null&&area!=a){cancel();dropMenu()};area=a
        val size=FloatingLook.scale(48,look.size).let(::dp);val p=gesture.draft?:anchor();val idle=p.fit(a,size,size,size)?:return hide()
        if(placed!=null&&placed!=idle&&expanded)dropMenu()
        box=idle
        idleVisual.configure(look.idleLook,FloatingLook.scale(48,look.size))
        changing=true
        try {
            // Expanding and collapsing never call updateViewLayout on this surface. Android cannot apply
            // a move animation to the real button as a side effect of showing another window.
            if(!mounted||placed!=idle){setFrame(params,idle);if(mounted)moveWindow(root,params)else{mount(root,params);mounted=true;Themes.watch(themeChanged);idleVisual.appear(initial=true);if(bodyView.hasFocus())idleVisual.focus(true)};placed=idle}
            val recolored=updateBody()
            if(!expanded)return
            val actions=look.menuActions
            if(menuMounted&&(recolored||lastActions!=actions||lastMenu!=look.menuStyle||lastMotion!=look.motionStyle||lastHold!=look.holdStyle||lastClose!=look.closeMotion||lastSelect!=look.selectMotion||lastMorph!=look.morphStyle)){dropMenu();return}
            if(menuMounted&&!rebuild)return
            val plan=when(look.menuStyle){
                AnywhereMenuStyle.Bloom->AnywhereFan.open(a,idle,actions.size,dp(72),dp(58),dp(4),dp(4),dp(138))
                AnywhereMenuStyle.Arc->AnywhereFan.open(a,idle,actions.size,dp(60),dp(60),dp(6),dp(4),dp(138))
                AnywhereMenuStyle.Dial->AnywhereFan.dial(a,idle,actions.size,dp(142),dp(50),dp(5))
            }
            if(plan.tiles.isEmpty()&&!plan.scroll){dropMenu();return}
            val current=plan.window
            val relative=AnywhereFan.Plan(PillPlacement.Box(0,0,current.w,current.h),plan.local(plan.body),plan.tiles.map(plan::local),plan.panel?.let(plan::local),plan.scroll)
            if(menuMounted&&menuPlaced!=current){dropMenu();return}
            if(closing)return
            if(rebuild||lastPlan!=relative||lastActions!=actions||!menuMounted){
                lastPlan=relative;lastActions=actions;lastMenu=look.menuStyle;lastMotion=look.motionStyle;lastHold=look.holdStyle;lastClose=look.closeMotion;lastSelect=look.selectMotion;lastMorph=look.morphStyle;buildMenu(relative,current,actions,opening)
            }
        }catch(_:RuntimeException){hide();failed()}finally{changing=false}
    }
    private fun cancel(){root.removeCallbacks(held);heldView?.isPressed=false;heldView=null;gesture.cancel();if(!expanded)idleVisual.release()}
    private fun nudge(dx:Int,dy:Int):Boolean {
        val a=area?:return false;val b=box?:return false
        cancel();dropMenu();idleVisual.engage();saveAnchor(FloatingAnchor.from(a,b,b.x+dp(dx).toFloat(),b.y+dp(dy).toFloat(),anchor()));layout(false);idleVisual.release();return true
    }
    private fun beginMoving(){heldView?.isPressed=false;ButtonFeel.hold(context);if(expanded)dropMenu();idleVisual.engage()}
    private fun beginMarking(){
        heldView?.isPressed=false;ButtonFeel.hold(context);expand()
    }
    private fun markingTargets():Pair<PillPlacement.Box,List<PillPlacement.Box>>? {
        val plan=lastPlan?:return null
        // getGlobalVisibleRect is relative to that target's root, not the physical screen. Account for
        // the actual WindowManager offset plus the currently painted scale/pivot; never commit to a
        // future full-size rectangle while it is still growing, or to a clipped list item.
        fun screen(target:Target,rect:Rect):PillPlacement.Box {
            val v=target.view;val f=target.frame
            val left=ceil(v.pivotX+(rect.left-v.pivotX)*v.scaleX).toInt()
            val right=floor(v.pivotX+(rect.right-v.pivotX)*v.scaleX).toInt()
            val top=ceil(v.pivotY+(rect.top-v.pivotY)*v.scaleY).toInt()
            val bottom=floor(v.pivotY+(rect.bottom-v.pivotY)*v.scaleY).toInt()
            return PillPlacement.Box(f.x+left,f.y+top,(right-left).coerceAtLeast(0),(bottom-top).coerceAtLeast(0))
        }
        val targets=if(plan.scroll){
            val panel=petals.firstOrNull()?:return null
            val panelRect=Rect();panel.view.getGlobalVisibleRect(panelRect)
            faces.map{val rect=Rect();if(it.view.getGlobalVisibleRect(rect)){
                if(previewHost!=null)rect.offset(-panelRect.left,-panelRect.top)
                screen(panel,rect)
            }else PillPlacement.Box(-1,-1,0,0)}
        }else petals.map{screen(it,Rect(0,0,it.bounds.w,it.bounds.h))}
        return (box?:return null) to targets
    }
    private fun mark(x:Float,y:Float,release:Boolean=false):Int? {
        val (body,targets)=markingTargets()?:return null
        val hit=if(release)AnywhereSelection.eligible(body,targets,x,y)else AnywhereSelection.hover(body,targets,x,y,hovered,dp(4))
        val index=hit?.takeIf{it in lastActions.indices&&effect>=.30f&&(!release||targetProgress(if(lastPlan?.scroll==true)0 else it)>=.28f)}
        if(!release)select(index)
        return index
    }
    private fun commit(action:AnywhereAction){
        if(!expanded||closing||!mounted||action !in lastActions)return
        closing=true;select(lastActions.indexOf(action),false)
        // A deliberate completed selection may animate closed before the same action is launched.
        // Permission/viewport/owner loss cancels the animation and therefore cannot launch a stale command.
        val plan=lastPlan?:return dropMenu()
        animateTo(plan,0f){if(mounted&&expanded&&closing){dropMenu();choose(action)}}
    }
    @SuppressLint("ClickableViewAccessibility") private fun touch(v:View,e:MotionEvent):Boolean {
        val id=e.getPointerId(e.actionIndex)
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{
                if(closing)return true
                cancel();idleVisual.engage();heldView=v;gesture.down(box,localX(e.rawX),localY(e.rawY),e.eventTime,id,look.holdStyle.marks(expanded));v.isPressed=true;root.postDelayed(held,wait)
            }
            MotionEvent.ACTION_POINTER_DOWN->{val mark=gesture.mode==AnywhereGesture.Mode.Marking;cancel();if(mark)collapse()else layout(false)}
            MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP->{
                val previous=gesture.mode
                val next=gesture.move(area,localX(e.rawX),localY(e.rawY),e.eventTime,id,wait,slop,anchor())
                if(next!=previous){
                    v.isPressed=false;root.removeCallbacks(held)
                    when(next){AnywhereGesture.Mode.Moving->beginMoving();AnywhereGesture.Mode.Marking->beginMarking();else->Unit}
                }
                if(next==AnywhereGesture.Mode.Moving&&gesture.draft!=null)layout(false)
                if(next==AnywhereGesture.Mode.Marking)mark(localX(e.rawX),localY(e.rawY))
                if(e.actionMasked==MotionEvent.ACTION_UP){
                    val releaseHit=if(next==AnywhereGesture.Mode.Marking)mark(localX(e.rawX),localY(e.rawY),true)else null
                    val result=gesture.up(localX(e.rawX),localY(e.rawY),id);cancel()
                    when(result){is AnywhereGesture.Release.Move->{saveAnchor(result.anchor);layout(false)}
                        AnywhereGesture.Release.Tap->v.performClick()
                        is AnywhereGesture.Release.Mark->{val action=releaseHit?.let{lastActions.getOrNull(it)};if(action!=null)commit(action)else collapse()}
                        AnywhereGesture.Release.Cancel->{if(previous==AnywhereGesture.Mode.Marking)collapse()else layout(false)}}
                }
            }
            MotionEvent.ACTION_CANCEL->{val marking=gesture.mode==AnywhereGesture.Mode.Marking;cancel();if(marking)collapse()else layout(false)}
        }
        return true
    }
}
