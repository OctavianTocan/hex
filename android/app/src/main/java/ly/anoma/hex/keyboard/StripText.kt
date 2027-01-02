package ly.anoma.hex.keyboard

import ly.anoma.hex.R
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The existing default is a 16dp word shrinking to 12dp, with 10dp padding at each edge. */
internal object StripText {
    const val SIZE = 16f
    const val MIN = 12f
    const val PADDING = 10
    const val EXPANDED_WIDTH = 44
    val SIZES = 80..160
    val GAPS = 4..16
    val SMALLEST = 50..100
    val NARROWEST = 50..100
    const val DEFAULT_SIZE = 100
    const val DEFAULT_SMALLEST = 75
    const val DEFAULT_NARROWEST = 70
    fun dividerPixels(density:Float)=maxOf(1,density.roundToInt()/2+1)

    /** Same native row weights, including the existing borrowed-width behavior, used by the preview.
     * Zero-width empty slots remain empty. A row not yet measured uses equal weights. */
    fun weights(rowWidth:Float,natural:List<Float>,filled:List<Boolean>,forceEqual:Boolean,minimumWidth:Float):List<Float>{
        val count=filled.count{it}
        val share=if(count==0)0f else rowWidth/count
        val equal=forceEqual||rowWidth<=0f||natural.indices.all{!filled[it]||natural[it]<=share}
        return natural.indices.map{if(!filled[it])0f else if(equal)1f else maxOf(natural[it],minimumWidth)}
    }
}

internal enum class StripFit(val title:Int,val shrink:Boolean,val narrow:Boolean){
    Shrink(R.string.strip_fit_shrink,true,false),
    NarrowThenShrink(R.string.strip_fit_narrow_shrink,true,true),
    ShrinkThenNarrow(R.string.strip_fit_shrink_narrow,true,true),
    Narrow(R.string.strip_fit_narrow,false,true),
    CutOff(R.string.strip_fit_cutoff,false,false)
}

internal data class StripTypography(
    val sizePercent:Int=StripText.DEFAULT_SIZE,val paddingDp:Int=StripText.PADDING,
    val mode:StripFit=StripFit.Shrink,val smallestPercent:Int=StripText.DEFAULT_SMALLEST,
    val narrowestPercent:Int=StripText.DEFAULT_NARROWEST
){
    val nominal get()=StripText.SIZE*sizePercent.coerceIn(StripText.SIZES)/100f
    val spacing get()=paddingDp.coerceIn(StripText.GAPS)
    fun labelHeight(stripHeightDp:Float)=if(sizePercent<=100)minOf(30f,stripHeightDp)else minOf(36f,stripHeightDp)
    data class Fitted(val size:Float,val scaleX:Float)

    /** One sizing policy for the real Android text and all settings previews.
     * Width/height are in the renderer's pixels; the chosen size stays in dp.
     * Never enlarge short words. The height cap prevents a big requested
     * type size from pushing the row or clipping vertically. If a word is
     * longer even after the requested minima, the renderer ellipsizes it. */
    fun fit(available:Float,high:Float,width:(Float)->Float,height:(Float)->Float):Fitted{
        val size=nominal
        val base=if(high>0)fitTextSize(high,size,1f){ceil(height(it))}else size
        val min=minOf(base,size*smallestPercent.coerceIn(StripText.SMALLEST)/100f)
        val narrow=narrowestPercent.coerceIn(StripText.NARROWEST)/100f
        fun scale(at:Float):Float{
            val w=width(at)
            if(w<=available||w<=0f)return 1f
            return (available/w).coerceIn(narrow,1f)
        }
        fun shrink(at:Float,scale:Float)=fitTextSize(available,at,minOf(at,min)){ceil(width(it)*scale)}
        if(available>0&&ceil(width(base))<=available)return Fitted(base,1f)
        return when(mode){
            StripFit.Shrink->Fitted(shrink(base,1f),1f)
            StripFit.NarrowThenShrink->{val x=scale(base);Fitted(shrink(base,x),x)}
            StripFit.ShrinkThenNarrow->{val s=shrink(base,1f);Fitted(s,scale(s))}
            StripFit.Narrow->Fitted(base,scale(base))
            StripFit.CutOff->Fitted(base,1f)
        }
    }
}

/** [size] when a word [width] wide at a given size fits [available], else the largest size down to
 * [min] that does. [width] measures a word at a size, so the result is the largest that fits. */
internal fun fitTextSize(available: Float, size: Float, min: Float, width: (Float) -> Float): Float {
    if (available <= 0f) return min
    if (width(size) <= available) return size
    var fits = min
    var over = size
    repeat(12) {
        val mid = (fits + over) / 2f
        if (width(mid) <= available) fits = mid else over = mid
    }
    return fits
}
