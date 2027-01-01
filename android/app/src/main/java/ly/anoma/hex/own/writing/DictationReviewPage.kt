package ly.anoma.hex.own

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** One review, three read-only versions, and explicit insertion or discard. No model result is ever auto-sent. */
internal class DictationReviewPage(private val context:Context,private val body:LinearLayout,
                                   private val finish:(Boolean?,String?)->Unit,private val stop:()->Unit){
    private enum class Tab { Original,Raw,Result }
    private var tab=Tab.Original
    private var showing:DictationReview.Take?=null
    private var state:DictationReview.State?=null
    private fun dp(value:Int)=(value*context.resources.displayMetrics.density).roundToInt()
    private fun label(words:String,size:Float,quiet:Boolean=false)=TextView(context).apply{
        useInter(if(quiet)500 else 550);text=words;textSize=size;includeFontPadding=false
        setTextColor(context.hexColor(if(quiet)R.color.quiet else R.color.ink));setPadding(dp(9),dp(7),dp(9),dp(7))
    }
    private fun button(title:Int,selected:Boolean=false,enabled:Boolean=true,action:()->Unit)=label(context.getString(title),12f).apply{
        gravity=Gravity.CENTER;isFocusable=true;isClickable=enabled;isEnabled=enabled;alpha=if(enabled)1f else .45f;contentDescription=text
        background=GradientDrawable().apply{setColor(context.hexColor(if(selected)R.color.accent else R.color.key));cornerRadius=dp(15).toFloat()}
        if(selected)setTextColor(context.hexColor(R.color.accent_ink));minHeight=dp(48);setOnClickListener{if(enabled)action()}
    }
    private fun row(vararg buttons:View){body.addView(LinearLayout(context).apply{
        gravity=Gravity.CENTER_VERTICAL;setPadding(dp(6),dp(3),dp(6),dp(3));buttons.forEach{addView(it,LinearLayout.LayoutParams(0,dp(48),1f).apply{marginStart=dp(2);marginEnd=dp(2)})}
    },LinearLayout.LayoutParams(-1,-2))}
    fun draw(take:DictationReview.Take?){
        body.removeAllViews();if(take==null)return
        if(showing!==take){showing=take;tab=Tab.Original;state=null}
        if(take.state==DictationReview.State.Ready&&state!=take.state)tab=Tab.Result
        state=take.state
        val status=when(take.state){
            DictationReview.State.Waiting,DictationReview.State.Working->context.getString(R.string.post_working,(take.at+1).coerceAtMost(take.steps.size),take.steps.size)
            DictationReview.State.Ready->context.getString(R.string.post_ready)
            DictationReview.State.Stopped->context.getString(R.string.post_stopped)
            DictationReview.State.Failed->context.getString(R.string.post_failed)
        }
        body.addView(label(status,13f,true).apply{accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE})
        row(button(R.string.post_original,tab==Tab.Original){tab=Tab.Original;draw(take)},button(R.string.post_recognized,tab==Tab.Raw){tab=Tab.Raw;draw(take)},
            button(R.string.post_result,tab==Tab.Result,take.result!=null){tab=Tab.Result;draw(take)})
        val text=when(tab){Tab.Original->take.original;Tab.Raw->take.raw;Tab.Result->take.result?:take.original}
        // Actions remain above a potentially long transcript; the sheet scrolls independently of the editor.
        row(button(R.string.post_keep_original){finish(false,take.original)},
            button(R.string.post_apply,true,take.result!=null){finish(true,take.result)},button(R.string.post_discard){finish(null,null)})
        if(take.state==DictationReview.State.Working||take.state==DictationReview.State.Waiting)row(button(R.string.recording_stop){stop()})
        body.addView(label(text,15f).apply{
            setTypeface(typeface,Typeface.NORMAL);setLineSpacing(dp(2).toFloat(),1f);setPadding(dp(14),dp(10),dp(14),dp(12))
            background=GradientDrawable().apply{setColor(context.hexColor(R.color.sheet));cornerRadius=dp(16).toFloat()}
        },LinearLayout.LayoutParams(-1,-2).apply{setMargins(dp(8),dp(3),dp(8),dp(8))})
    }
    fun clear(){showing=null;state=null;tab=Tab.Original}
}
