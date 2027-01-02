package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.PowerManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.PopupWindow
import androidx.core.view.WindowInsetsCompat
import ly.anoma.hex.R
import ly.anoma.hex.safeDisplay
import ly.anoma.hex.safeInsets
import kotlin.math.*

/** One short-lived IME-owned, non-touchable visual window. The original slot owns all input;
 * neither a drag payload nor the word is sent to Android's inter-app drag/drop service. */
internal class SuggestionDrag(private val host:KeyboardView,private val source:View,private val text:String,
    private val label:Int,font:Typeface?,textPx:Float,private val pointer:Int,private val valid:()->Boolean,private val commit:()->Unit){
    private val context=host.context
    private val density=host.resources.displayMetrics.density
    private fun dp(n:Int)=(n*density).roundToInt().coerceAtLeast(1)
    private fun color(id:Int)=ly.anoma.hex.own.PhoneLook.keyboardColor(context,id)
    private val ink=color(R.color.ink);private val key=color(R.color.key);private val accent=color(R.color.accent)
    private val glyph=context.getDrawable(host.paints.icon(R.drawable.ic_model_bin))?.mutate()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val type=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);textSize=14f*host.resources.displayMetrics.scaledDensity}
    private val ghostType=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{typeface=font?:Typeface.create("sans-serif-medium",Typeface.NORMAL);textSize=textPx.coerceIn(dp(12).toFloat(),max(dp(24).toFloat(),16f*host.resources.displayMetrics.scaledDensity))}
    private val loc=IntArray(2)
    private var layout:SuggestionDragGeometry.Layout?=null
    private var safeBounds:SuggestionDragGeometry.Box?=null
    private var sourceBounds:SuggestionDragGeometry.Box?=null
    private var caption:StaticLayout?=null;private var ghostWord="";private var captionWidth=0f;private var ghostWidth=0f;private var ghostHeight=0f
    private var gesture:SuggestionDragGesture?=null
    private var x=0f;private var y=0f
    private var progress=1f
    private var animator:ValueAnimator?=null
    private var closed=false
    private val visual=object:View(context){override fun onDraw(canvas:Canvas){this@SuggestionDrag.draw(canvas)}}.apply{
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO;isClickable=false;isFocusable=false
    }
    private val popup=PopupWindow(visual,0,0,false).apply{
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));isTouchable=false;isFocusable=false;isOutsideTouchable=false
        inputMethodMode=PopupWindow.INPUT_METHOD_NOT_NEEDED;setIsLaidOutInScreen(true);setIsClippedToScreen(true);animationStyle=0
    }
    private fun box(view:View):SuggestionDragGeometry.Box{
        val xy=IntArray(2);view.getLocationOnScreen(xy)
        return SuggestionDragGeometry.Box(xy[0],xy[1],xy[0]+view.width,xy[1]+view.height)
    }
    fun show(rawX:Float,rawY:Float):Boolean{
        if(closed||!valid()||!source.isShown||!source.isAttachedToWindow)return false
        val wm=context.getSystemService(WindowManager::class.java)?:return false
        val mask=WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        val screen=wm.safeDisplay(context,host,mask=mask);val b=screen.bounds;val bars=screen.insets;val root=host.safeInsets(mask)
        val safe=SuggestionDragGeometry.Box(b.left+max(bars.left,root?.left?:0),b.top+max(bars.top,root?.top?:0),
            b.right-max(bars.right,root?.right?:0),b.bottom-max(bars.bottom,root?.bottom?:0))
        val keyboard=box(host);val title=context.getString(label)
        val textWidth=(min(safe.right,keyboard.right)-max(safe.left,keyboard.left)-dp(30)).coerceAtLeast(1)
        type.color=ink
        val layoutText=StaticLayout.Builder.obtain(title,0,title.length,type,textWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
        val labelHeight=layoutText.height+dp(12)
        val origin=box(source);val place=SuggestionDragGeometry.place(safe,keyboard,origin,density,labelHeight)?:return false
        safeBounds=safe;sourceBounds=origin;layout=place;gesture=SuggestionDragGesture(pointer,place);x=rawX-place.window.left;y=rawY-place.window.top
        caption=layoutText;captionWidth=((0 until layoutText.lineCount).maxOfOrNull{layoutText.getLineWidth(it)}?:0f)+dp(18)
        captionWidth=captionWidth.coerceAtMost(place.label.width.toFloat())
        val maxGhost=min(dp(208),place.window.width-dp(12)).coerceAtLeast(dp(42))
        ghostWord=TextUtils.ellipsize(text,ghostType,(maxGhost-dp(22)).coerceAtLeast(1).toFloat(),TextUtils.TruncateAt.END).toString()
        ghostWidth=(ghostType.measureText(ghostWord)+dp(22)).coerceIn(min(dp(48),maxGhost).toFloat(),maxGhost.toFloat())
        ghostHeight=max(dp(36).toFloat(),ghostType.fontMetrics.descent-ghostType.fontMetrics.ascent+dp(10)).coerceAtMost(place.window.height.toFloat())
        popup.width=place.window.width;popup.height=place.window.height
        return try{
            popup.showAtLocation(host,Gravity.TOP or Gravity.LEFT,place.window.left,place.window.top)
            if(!popup.isShowing){close();false}else {
                val motion=ValueAnimator.areAnimatorsEnabled()&&context.getSystemService(PowerManager::class.java)?.isPowerSaveMode!=true
                if(motion){progress=0f;animator=ValueAnimator.ofFloat(0f,1f).apply{duration=150;addUpdateListener{progress=it.animatedValue as Float;visual.invalidate()};start()}}
                visual.invalidate();true
            }
        }catch(_:RuntimeException){close();false}
    }
    /** Use actual attached location/size, including Android's inset/window placement. */
    private fun point(rawX:Float,rawY:Float):Pair<Float,Float>?{
        val p=layout?:return null
        if(closed||!valid()||!popup.isShowing||!source.isShown||!source.isAttachedToWindow||!visual.isAttachedToWindow)return null
        if(visual.width!=p.window.width||visual.height!=p.window.height)return null
        visual.getLocationOnScreen(loc)
        // The platform may shift an attached popup. Its real target is the painted local
        // circle at the actual location; reject only a clipped/unsafe or overlapping target.
        val safe=safeBounds?:return null;val t=p.target
        if(loc[0]+t.left<safe.left||loc[0]+t.right>safe.right||loc[1]+p.label.top<safe.top||loc[1]+t.bottom>safe.bottom)return null
        val actual=box(source);if(actual!=sourceBounds)return null
        val cy=loc[1]+t.cy
        if(cy in (actual.top-t.height*.5f)..(actual.bottom+t.height*.5f))return null
        return rawX-loc[0] to rawY-loc[1]
    }
    fun move(id:Int,rawX:Float,rawY:Float):Boolean{
        if(closed)return false
        // The first input frame can beat PopupWindow layout. It must not arm a drop until
        // the actual painted window is available, but don't lose the original pointer.
        if(!visual.isLaidOut)return valid()&&id==pointer
        val (px,py)=point(rawX,rawY)?:run{close();return false}
        val action=gesture?:return false;val was=action.hovering
        if(!action.move(id,px,py,true)){close();return false}
        x=px;y=py
        if(action.hovering&&!was)ButtonFeel.hold(context)
        visual.invalidate();return true
    }
    fun release(id:Int,rawX:Float,rawY:Float){
        val at=point(rawX,rawY)
        val accepted=at!=null&&gesture?.finish(id,at.first,at.second,valid())==true
        close()
        if(accepted&&valid())commit()
    }
    fun close(){
        if(closed)return
        closed=true;gesture?.cancel();animator?.cancel();animator=null
        if(popup.isShowing)popup.dismiss();gesture=null;layout=null;safeBounds=null;sourceBounds=null
    }
    private fun draw(canvas:Canvas){
        val p=layout?:return;val hover=gesture?.hovering==true
        paint.color=Color.argb((78*progress).roundToInt(),0,0,0)
        canvas.drawRect(0f,0f,p.window.width.toFloat(),p.dimBottom.toFloat(),paint)
        val w=ghostWidth;val h=ghostHeight
        val gx=x.coerceIn(w*.5f,p.window.width-w*.5f);val gy=(y-dp(18)).coerceIn(h*.5f,p.window.height-h*.5f)
        val ghost=RectF(gx-w*.5f,gy-h*.5f,gx+w*.5f,gy+h*.5f)
        paint.color=Color.argb(55,0,0,0);val shadow=RectF(ghost).apply{offset(0f,dp(3).toFloat())};canvas.drawRoundRect(shadow,h*.5f,h*.5f,paint)
        paint.color=key;canvas.drawRoundRect(ghost,h*.5f,h*.5f,paint)
        ghostType.color=ink;ghostType.textAlign=Paint.Align.CENTER;canvas.drawText(ghostWord,gx,baseline(gy,ghostType),ghostType)
        val t=p.target;val cx=t.cx;val cy=t.cy;val r=t.width*.5f*(.91f+.09f*progress)*(if(hover)1.06f else 1f)
        paint.color=Color.argb((36*progress).roundToInt(),0,0,0);canvas.drawCircle(cx,cy+dp(3),r+dp(2),paint)
        paint.color=if(hover)accent else key;canvas.drawCircle(cx,cy,r,paint)
        glyph?.let{it.setTint(if(hover)contrasting(accent) else ink);val size=dp(24);it.setBounds((cx-size*.5f).roundToInt(),(cy-size*.5f).roundToInt(),(cx+size*.5f).roundToInt(),(cy+size*.5f).roundToInt());it.draw(canvas)}
        val labelBox=p.label
        val badge=RectF(labelBox.cx-captionWidth*.5f,labelBox.top.toFloat(),labelBox.cx+captionWidth*.5f,labelBox.bottom.toFloat())
        paint.color=key;canvas.drawRoundRect(badge,badge.height()*.5f,badge.height()*.5f,paint)
        caption?.let{layout->canvas.save();canvas.translate(badge.centerX()-layout.width*.5f,badge.centerY()-layout.height*.5f);layout.draw(canvas);canvas.restore()}
    }
    private fun baseline(y:Float,p:Paint)=y-(p.fontMetrics.ascent+p.fontMetrics.descent)*.5f
    private fun contrasting(c:Int):Int=if(androidx.core.graphics.ColorUtils.calculateLuminance(c)>.45)Color.BLACK else Color.WHITE
}
