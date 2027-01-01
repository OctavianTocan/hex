package ly.anoma.hex.keyboard

import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Shared composition for compact dictation: words occupy the same vertical band as the live scene. */
internal object CompactSpeechText {
    fun apply(view: TextView, ink: Int, surface: Int, scale: Int = 100) = with(view) {
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        useInter(500); setTextColor(ink); includeFontPadding = false; isSingleLine = true
        ellipsize = TextUtils.TruncateAt.START; textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        setShadowLayer(5f*resources.displayMetrics.density,0f,0f,surface)
        val min=(12*scale/100f).roundToInt().coerceAtLeast(10)
        val max=(15*scale/100f).roundToInt().coerceAtLeast(min+1)
        setAutoSizeTextTypeUniformWithConfiguration(min,max,1,TypedValue.COMPLEX_UNIT_SP)
    }
    fun tail(words: String)=words.takeLast(160).dropWhile { it.isLowSurrogate() }.replace('\n',' ')
    fun sceneAlpha(words: CharSequence, scope: DotScopeView) = when {
        words.isEmpty() -> 1f
        scope.isRadiance -> .65f
        else -> .4f
    }
}
