package ly.anoma.hex.own

import android.content.Context
import android.os.SystemClock
import android.view.Gravity
import android.widget.FrameLayout
import ly.anoma.hex.R
import kotlin.math.roundToInt

/** Same RecorderDock view and controls; time/level are a labeled synthetic
 * preview only. No service, microphone, projection, file or editor. */
internal class RecorderPreviewHost(context:Context):FrameLayout(context){
    private var start=SystemClock.elapsedRealtime();private var held:Long?=null;private var stopped=false
    private val look=RecorderLook(context)
    private val sample=RecorderDock(context,R.string.recording_preview_title,{held?:SystemClock.elapsedRealtime()-start},
        {held!=null},{if(!stopped){held=if(held==null)SystemClock.elapsedRealtime()-start else {start=SystemClock.elapsedRealtime()-held!!;null}}},
        {if(held==null)held=SystemClock.elapsedRealtime()-start;stopped=true},::replay,
        level={if(held!=null)null else listOf(.12f,.46f,.83f,.32f,.64f,.15f)[((SystemClock.elapsedRealtime()-start)/100L%6).toInt()]})
    init {
        addView(sample,FrameLayout.LayoutParams(dp(look.width),dp(54),Gravity.CENTER));sample.compactMode{size()};size()
    }
    private fun dp(value:Int)=(value*resources.displayMetrics.density).roundToInt()
    private fun size(){sample.layoutParams=FrameLayout.LayoutParams(dp(sample.preferredWidth),dp(54),Gravity.CENTER);sample.alpha=look.opacity/100f}
    fun refresh(width:Int?=null,opacity:Int?=null){
        size();if(width!=null&&!sample.expanded)sample.layoutParams=FrameLayout.LayoutParams(dp(width.coerceIn(RecorderLook.WIDTH)),dp(54),Gravity.CENTER)
        if(opacity!=null)sample.alpha=opacity.coerceIn(RecorderLook.OPACITY)/100f
        sample.refresh()
    }
    fun replay(){start=SystemClock.elapsedRealtime();held=null;stopped=false;sample.collapse();refresh()}
}
