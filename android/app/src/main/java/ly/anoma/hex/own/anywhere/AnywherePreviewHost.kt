package ly.anoma.hex.own

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout

/** The actual AnywhereWindow with an ordinary in-app frame host instead of
 * overlay WindowManager surfaces. No service, capture permission, global
 * position write or recorder launch is reachable from this settings preview. */
internal class AnywherePreviewHost(context:Context,selection:(AnywhereAction)->Unit):FrameLayout(context){
    private val sample=AnywhereWindow(context,selection,{},this)
    init {isClickable=true;setOnTouchListener{_,event->if(event.actionMasked==MotionEvent.ACTION_DOWN)sample.collapse();true}}
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){super.onSizeChanged(w,h,oldw,oldh);post{if(isAttachedToWindow&&w>0&&h>0)sample.open()}}
    override fun onAttachedToWindow(){super.onAttachedToWindow();post{if(isAttachedToWindow&&width>0&&height>0)sample.open()}}
    override fun onDetachedFromWindow(){sample.hide();super.onDetachedFromWindow()}
    fun refresh(){if(isAttachedToWindow&&width>0&&height>0){if(sample.showing)sample.reload()else sample.open()}}
    fun replay(){refresh();sample.previewReplay()}
    fun close(){sample.hide()}
}
