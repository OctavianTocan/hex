package ly.anoma.hex.keyboard

import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.own.*
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Shared composition for compact dictation: words occupy the same vertical band as the live scene. */
internal object CompactSpeechText {
    /** Selected tint/opacity are honoured up to the contrast needed to read the words. */
    private fun legible(requested:Int,surface:Int,opacity:Int):Int {
        val base=surface or Color.BLACK
        val preferred=ColorUtils.compositeColors(requested,base)
        val tone=legibleOnKeyboard(base,preferred)
        var alpha=(255*opacity.coerceIn(70,100)/100f).roundToInt()
        while(alpha<255&&ColorUtils.calculateContrast(ColorUtils.compositeColors(ColorUtils.setAlphaComponent(tone,alpha),base),base)<4.5)alpha++
        return ColorUtils.setAlphaComponent(tone,alpha)
    }
    fun apply(view: TextView, ink: Int, surface: Int, scale: Int = 100, look:CompactWordsLook=Moves.of(view.context).compactWords) = with(view) {
        gravity = Gravity.CENTER_VERTICAL or when(look.align){CompactWordsAlign.Start->Gravity.START;CompactWordsAlign.Center->Gravity.CENTER_HORIZONTAL;CompactWordsAlign.End->Gravity.END}
        when(look.font){
            CompactWordsFont.Keyboard->if(look.weight==CompactWordsWeight.Follow)useInter(500)else{
                val font=KeyLook(context).font;typeface=font.typeface(context,font.nearest(look.weight.weight))
            }
            CompactWordsFont.Inter->typeface=KeyFont.Inter.typeface(context,look.weight.weight)
            CompactWordsFont.System->typeface=KeyFont.Phone.typeface(context,look.weight.weight)
        }
        fontFeatureSettings="tnum"
        val requested=when(look.color){CompactWordsColor.Ink->ink;CompactWordsColor.Accent->PhoneLook.color(context,R.color.accent);CompactWordsColor.Quiet->PhoneLook.color(context,R.color.quiet)}
        setTextColor(legible(requested,surface,look.opacity)); includeFontPadding = false; isSingleLine = true
        ellipsize = TextUtils.TruncateAt.START; textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        setShadowLayer(5f*resources.displayMetrics.density,0f,0f,surface)
        val combined=(look.size*scale/100f).coerceIn(72f,168f)
        val min=(12*combined/100f).roundToInt().coerceIn(10,12)
        val max=(15*combined/100f).roundToInt().coerceAtLeast(min+1)
        setAutoSizeTextTypeUniformWithConfiguration(min,max,1,TypedValue.COMPLEX_UNIT_SP)
    }
    /** The line remains mounted; motion changes the presentation of newly recognised text only. */
    fun update(view:TextView,text:String,look:CompactWordsLook=Moves.of(view.context).compactWords) {
        if(view.text.toString()==text)return
        view.animate().cancel();view.alpha=1f;view.translationY=0f;view.text=text
        if(text.isEmpty()||!view.isShown||look.motion==CompactWordsMotion.Still||!SceneMotionSetting.enabled(view.context))return
        view.alpha=.78f
        if(look.motion==CompactWordsMotion.Rise)view.translationY=2f*view.resources.displayMetrics.density
        view.animate().alpha(1f).translationY(0f).setDuration(if(look.motion==CompactWordsMotion.Rise)130 else 100).start()
    }
    fun tail(words: String)=words.takeLast(160).dropWhile { it.isLowSurrogate() }.replace('\n',' ')
    fun sceneAlpha(words: CharSequence, scope: DotScopeView) = when {
        words.isEmpty() -> 1f
        scope.isRadiance -> .65f
        else -> .4f
    }
}
