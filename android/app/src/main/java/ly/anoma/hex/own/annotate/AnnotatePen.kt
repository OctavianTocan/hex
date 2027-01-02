package ly.anoma.hex.own

import ly.anoma.hex.overlayWindowContext
import ly.anoma.hex.safeDisplay
import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.view.Display
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.barKey
import ly.anoma.hex.useInter
import kotlin.math.roundToInt
import org.json.JSONObject

/** Persistent, draggable recording controls and an explicitly toggled drawing sheet over the granted screen.
 * Outside the sheet's visible pen mode the app beneath receives its own touches. The Android recording notification
 * is independent of this overlay, so a system-hidden overlay never becomes the only way to stop. */
internal class AnnotatePen(service: Context, private val clock: () -> Long, private val told: Told) {
    interface Told {
        fun pen(t: Long)
        fun drawing(now: Boolean)
        fun stroke(one: JSONObject)
        fun undo()
        fun turned()
        fun paused(): Boolean
        fun pause()
        fun stop()
        fun cancel()
        fun subtitles(on: Boolean)
        fun micMuted(): Boolean
        fun level():Float?=null
        fun mic()
    }
    private val context=service.overlayWindowContext()
    private val windows=context.getSystemService(WindowManager::class.java)
    private val density=context.resources.displayMetrics.density
    private fun dp(value:Int)=(value*density).roundToInt()
    val dpi get()=context.resources.configuration.densityDpi
    val screen:Rect get()=windows.safeDisplay(context,null,maximum=true).bounds
    private val look=AnnotateLook(service)
    private val recorderLook=RecorderLook(service)
    private val anywhereLook=AnywhereLook(service)
    private var anywhere=false
    private var pinNumber=0
    private val sheet=AnnotateSheet(context)
    private var turned=Rect()
    private var opened=false
    private var sheetAdded=false
    private var pillAdded=false
    private var captionArea:Rect?=null
    private var captionDock:Rect?=null
    private val dock=RecorderDock(context,R.string.annotate_recording,clock,told::paused,told::pause,told::stop,told::cancel,statusTitle={if(told.micMuted())R.string.annotate_screen_only else if(sheet.ink!=null)R.string.annotate_pen_away else R.string.annotate_recording},level=told::level)
    private val penIcon=PhoneGlyphView(context,R.drawable.ic_own_annotate)
    private val pen=barKey(context,penIcon,VoiceShape.Scallop) {out(sheet.ink==null);dock.collapse()}
    private val holdMs=ViewConfiguration.getLongPressTimeout().toLong()
    private val hold=MomentaryPen(ViewConfiguration.get(context).scaledTouchSlop.toFloat(),holdMs)
    private var heldPointer=-1
    private val holdArm=Runnable{
        if(hold.hold(SystemClock.uptimeMillis(),canHold())){
            pen.isPressed=false
            pen.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            // Keep the original target in place until its release; no tool-panel
            // resize, no body-drag, and no new capture.
            if(sheet.ink==null)out(true,momentary=true)else choices()
        }
    }
    private fun label(action:()->Unit)=TextView(context).apply {
        useInter(550);textSize=13f;includeFontPadding=false;setTextColor(context.hexColor(R.color.ink));gravity=Gravity.CENTER;minHeight=dp(44)
        background=GradientDrawable().apply{setColor(context.hexColor(R.color.key));cornerRadius=dp(16).toFloat()}
        setPadding(dp(6),0,dp(6),0);isFocusable=true;setOnClickListener{action()}
    }
    private val mode=label {val current=look.style;look.style=current.copy(mode=InkMode.entries[(current.mode.ordinal+1)%InkMode.entries.size]);choices();dock.collapse()}
    private val color=label {val current=look.style;val at=InkStyle.COLORS.indexOf(current.color);look.style=current.copy(color=InkStyle.COLORS[(at+1)%InkStyle.COLORS.size]);choices();dock.collapse()}
    private val widthPick=label {val current=look.style;val at=InkStyle.WIDTHS.indexOf(current.thickness);look.style=current.copy(thickness=InkStyle.WIDTHS[(at+1)%InkStyle.WIDTHS.size]);choices();dock.collapse()}
    private val undo=barKey(context,PhoneGlyphView(context,R.drawable.ic_undo),VoiceShape.Square) {sheet.ink?.undo();dock.collapse()}.apply{contentDescription=context.getString(R.string.own_tool_undo)}
    private val clear=barKey(context,PhoneGlyphView(context,R.drawable.ic_delete),VoiceShape.Square){sheet.ink?.clear();dock.collapse()}.apply{contentDescription=context.getString(R.string.annotate_clear_canvas)}
    private val subtitles=label { look.subtitles=!look.subtitles;told.subtitles(look.subtitles);caption("");choices();dock.collapse() }
    private val micIcon=PhoneGlyphView(context,R.drawable.ic_mic)
    private val micButton=barKey(context,micIcon,VoiceShape.Square){told.mic();dock.collapse()}
    private val captions=AnnotateCaption(context,windows)
    private val options=LinearLayout(context).apply {
        gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(2),dp(4),dp(2))
        addView(mode,LinearLayout.LayoutParams(0,dp(44),1f))
        for(v in listOf(color,widthPick,undo,clear))addView(v,LinearLayout.LayoutParams(dp(44),dp(44)).apply{marginStart=dp(3)})
        visibility=View.GONE
    }
    private val tools=LinearLayout(context).apply {
        visibility=View.GONE
        gravity=Gravity.CENTER_VERTICAL;addView(pen,LinearLayout.LayoutParams(dp(46),dp(44)))
        addView(subtitles,LinearLayout.LayoutParams(0,dp(44),1f).apply{marginStart=dp(4);marginEnd=dp(4)})
        addView(micButton,LinearLayout.LayoutParams(dp(46),dp(44)))
    }
    private val pill=RecordingHandle(context,::move).apply {
        orientation=LinearLayout.VERTICAL
        addView(dock,LinearLayout.LayoutParams(-1,-2));addView(tools,LinearLayout.LayoutParams(-1,-2));addView(options,LinearLayout.LayoutParams(-1,-2))
        outside={if(!hold.armed)dock.collapse()}
    }
    private val place=LayoutParams(dp(recorderLook.width),LayoutParams.WRAP_CONTENT,LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_SPLIT_TOUCH,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT;title="h4x annotate controls"
    }
    private val turns=object:ComponentCallbacks {
        override fun onConfigurationChanged(now:Configuration){if(screen==turned)return;turned=screen;out(false);move(0,0);told.turned()}
        @Deprecated("Android asks for it")override fun onLowMemory()=Unit
    }
    private val room:()->Unit={pill.post{move(0,0)}}
    init{
        installPenGesture()
        dock.compactMode{expanded->
        if(!expanded&&hold.owned){val retract=hold.armed;resetHold();if(retract)out(false)}

        pill.background=if(expanded)GradientDrawable().apply{setColor(context.hexColor(R.color.keyboard));cornerRadius=dp(26).toFloat();setStroke(dp(1),context.hexColor(R.color.rule))}else null
        tools.visibility=if(expanded)View.VISIBLE else View.GONE
        options.visibility=if(expanded&&sheet.ink!=null)View.VISIBLE else View.GONE
        pill.post{move(0,0)}
    }}
    fun open(){
        try {
            windows.addView(sheet,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT,LayoutParams.TYPE_APPLICATION_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or LayoutParams.FLAG_SPLIT_TOUCH,PixelFormat.TRANSLUCENT).apply {
                if(android.os.Build.VERSION.SDK_INT>=30){layoutInDisplayCutoutMode=LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;setFitInsetsTypes(0)}
                else layoutInDisplayCutoutMode=LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                title="h4x annotate sheet"
            })
            sheetAdded=true
            anywhere=AnywhereDock.claim(context,AnywhereAction.Annotate)
            turned=screen;place.x=turned.width()-dp(recorderLook.width+8);place.y=turned.height()/5;move(0,0)
            windows.addView(pill,place);pillAdded=true;opened=true;context.registerComponentCallbacks(turns);AnnotateLink.heard+=room
            AnnotateLink.controls(true);told.subtitles(look.subtitles);caption("");choices();pill.post{move(0,0)}
        }catch(fault:RuntimeException){close();throw fault}
    }
    fun close(){
        if(opened){opened=false;AnnotateLink.heard-=room;runCatching{context.unregisterComponentCallbacks(turns)}}
        resetHold();sheet.ink?.cancelStroke();sheet.ink=null;AnnotateLink.draws(null)
        captionArea=null;captionDock=null;captions.close()
        if(pillAdded){pillAdded=false;runCatching{windows.removeViewImmediate(pill)};AnnotateLink.controls(false)}
        if(sheetAdded){sheetAdded=false;runCatching{windows.removeViewImmediate(sheet)}}
    }
    fun present()=opened&&pill.isAttachedToWindow
    fun state(){if(told.paused())out(false);dock.refresh();choices();caption("")}
    fun caption(words:String){
        captions.words(if(look.subtitles&&!told.paused()&&!told.micMuted()&&AnnotateLink.live?.writing!=true)words else "")
        updateCaption()
    }
    private fun choices(){
        val style=look.style
        dock.indicator(if(told.micMuted())R.drawable.ic_own_mic_off else if(sheet.ink!=null)R.drawable.ic_own_annotate else null)
        micIcon.show(if(told.micMuted())R.drawable.ic_own_mic_off else R.drawable.ic_mic)
        micButton.contentDescription=context.getString(if(told.micMuted())R.string.annotate_unmute else R.string.annotate_mute)
        micButton.isSelected=told.micMuted()
        mode.setText(when(style.mode){InkMode.Permanent->R.string.annotate_ink_permanent;InkMode.Fade->R.string.annotate_ink_fade;InkMode.Laser->R.string.annotate_ink_laser;InkMode.Pin->R.string.annotate_ink_pin})
        mode.maxLines=2;mode.contentDescription=mode.text
        color.text="●";color.setTextColor(style.color);color.textSize=23f;color.contentDescription=context.getString(R.string.annotate_color)+" #"+String.format(java.util.Locale.ROOT,"%06X",style.color and 0xffffff)
        widthPick.text="${style.thickness}dp";widthPick.contentDescription=context.getString(R.string.annotate_thickness)+": "+widthPick.text
        subtitles.setText(if(look.subtitles&&told.micMuted())R.string.annotate_subtitles_paused else if(look.subtitles)R.string.annotate_subtitles_on else R.string.annotate_subtitles_off)
        pen.contentDescription=context.getString(if(hold.armed)R.string.annotate_pen_holding else if(sheet.ink!=null)R.string.annotate_pen_away_hold else R.string.annotate_pen_hold)
        pen.tooltipText=pen.contentDescription;pen.isSelected=sheet.ink!=null
        pen.isEnabled=!told.paused();pen.alpha=if(pen.isEnabled)1f else .45f;penIcon.imageTintList=ColorStateList.valueOf(if(sheet.ink!=null)context.hexColor(R.color.recording)else context.hexColor(R.color.ink))
    }
    private fun canHold()=opened&&dock.expanded&&pen.isShown&&pen.isEnabled&&!told.paused()
    private fun resetHold(){
        hold.reset();heldPointer=-1;pen.removeCallbacks(holdArm);pen.isPressed=false
        pen.parent?.requestDisallowInterceptTouchEvent(false)
    }
    private fun cancelHeld(){
        val retract=hold.armed
        resetHold()
        if(retract){out(false);dock.collapse()}
    }
    private fun traceHeld(event:MotionEvent,index:Int,released:Boolean=false){
        val ink=sheet.ink?:return
        // One actual geometry snapshot per MotionEvent, including all its
        // historical pressure samples, not a window query for each point.
        val area=screen;val at=IntArray(2);pill.getLocationOnScreen(at)
        val box=Rect(at[0],at[1],at[0]+pill.width,at[1]+pill.height)
        ink.heldMove(event,index,{px,py->px.isFinite()&&py.isFinite()&&area.contains(px.toInt(),py.toInt())&&!box.contains(px.toInt(),py.toInt())},released)
    }
    /** The pen button owns its own original pointer. Ordinary body/Stop/timer
     * recognizers remain unchanged. Other real pointers may go to the
     * annotation sheet through Android split-touch window semantics. */
    @SuppressLint("ClickableViewAccessibility")
    private fun installPenGesture(){
        pen.setOnTouchListener{view,event->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    if(hold.down(event.getPointerId(0),event.rawX,event.rawY,event.eventTime,canHold())){
                        heldPointer=event.getPointerId(0)
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        view.drawableHotspotChanged(event.x,event.y);view.isPressed=true
                        view.postDelayed(holdArm,holdMs)
                    }
                }
                MotionEvent.ACTION_MOVE->{
                    val index=event.findPointerIndex(heldPointer)
                    if(index<0){cancelHeld()}
                    else{
                        val active=hold.moved(heldPointer,event.getRawX(index),event.getRawY(index))
                        if(!hold.pressed){view.removeCallbacks(holdArm);view.isPressed=false}
                        if(active)traceHeld(event,index)
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN->cancelHeld()
                MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP->{
                    val i=event.actionIndex
                    val id=event.getPointerId(i)
                    if(hold.owner(id)){
                        if(android.os.Build.VERSION.SDK_INT>=33&&event.flags and MotionEvent.FLAG_CANCELED!=0)cancelHeld()
                        else{
                            val armed=hold.armed
                            if(armed)traceHeld(event,i,released=true)
                            val result=hold.up(id,event.getRawX(i),event.getRawY(i),
                                event.getX(i)>=0&&event.getY(i)>=0&&event.getX(i)<view.width&&event.getY(i)<view.height,canHold())
                            resetHold()
                            when(result){
                                MomentaryPen.Release.Tap->view.performClick()
                                MomentaryPen.Release.PutAway->{sheet.ink?.finishHeld();out(false);dock.collapse()}
                                MomentaryPen.Release.Ignore->Unit
                            }
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL->cancelHeld()
            }
            true
        }
    }
    private fun out(now:Boolean,momentary:Boolean=false){
        if(!momentary)resetHold()
        val keep=now&&!told.paused()
        if(keep)told.pen(clock())else sheet.ink?.cancelStroke()
        sheet.ink=if(keep)AnnotateInk(screen,density,clock,told,{look.style},{++pinNumber})else null
        AnnotateLink.draws(sheet.ink)
        // The temporary gesture never changes the control's bounds while a
        // pointer is held. Persistent pen mode keeps its existing tool options.
        if(!momentary)options.visibility=if(keep&&dock.expanded)View.VISIBLE else View.GONE
        choices()
        if(!momentary)pill.post{move(0,0)}
    }
    private fun updateCaption(){
        val area=captionArea;val control=captionDock
        if(opened&&area!=null&&control!=null&&AnnotateLink.live?.writing!=true)captions.position(area,control)else captions.hide()
    }
    private fun move(x:Int,y:Int){
        val metrics=windows.safeDisplay(context,pill,maximum=true);val all=metrics.bounds;val inset=metrics.insets
        val left=inset.left+dp(4);val right=all.width()-inset.right-dp(4);val top=inset.top+dp(4)
        val oldWidth=place.width;place.width=minOf(dp(dock.preferredWidth),(right-left).coerceAtLeast(dp(1)))
        if(x==0&&oldWidth!=place.width&&place.x+oldWidth/2>(left+right)/2)place.x+=oldWidth-place.width
        pill.alpha=(if(anywhere)anywhereLook.opacity else recorderLook.opacity)/100f
        place.x=(place.x+x).coerceIn(left,(right-place.width).coerceAtLeast(left))
        val bottom=all.height()-maxOf(inset.bottom,AnnotateLink.covered)-dp(4)
        val area=ly.anoma.hex.keyboard.PillPlacement.Area(left,top,right-left,bottom-top);val safeHeight=(bottom-top).coerceAtLeast(0)
        pill.measure(View.MeasureSpec.makeMeasureSpec(place.width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
        val height=maxOf(dp(54),pill.measuredHeight)
        if(anywhere&&x==0&&y==0)anywhereLook.anchor().fit(area,place.width,height,place.width)?.let{place.x=it.x;place.y=it.y}
        place.y=(place.y+y).coerceIn(top,(bottom-height).coerceAtLeast(top))
        if(anywhere&&(x!=0||y!=0))anywhereLook.anchor(ly.anoma.hex.keyboard.FloatingAnchor.from(area,ly.anoma.hex.keyboard.PillPlacement.Box(place.x,place.y,place.width,height),place.x.toFloat(),place.y.toFloat(),anywhereLook.anchor()))
        if(pillAdded){
            runCatching{windows.updateViewLayout(pill,place)}.onFailure{close();return}
            captionArea=if(safeHeight>=height)Rect(left,top,right,bottom)else null
            captionDock=Rect(place.x,place.y,place.x+place.width,place.y+height)
            updateCaption()
        }
    }
}
