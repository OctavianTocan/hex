package ly.anoma.hex.own

/** Optional conservative contrast assistance for a user-selected background.
 * The actual decoded image's channel bounds contain every pixel, every centre
 * crop and interpolated pixel. No sampling or work on the drawing hot path. */
internal object PhotoContrast {
    private const val OPAQUE = -16777216
    private const val MAX_PIXELS = 1600L*1600L
    private fun channel(c:Int,shift:Int)=(c ushr shift) and 255
    private fun rgb(r:Int,g:Int,b:Int)=OPAQUE or (r shl 16) or (g shl 8) or b
    internal data class Bounds(val low:Int,val high:Int){
        init { require(channel(low,24)==255&&channel(high,24)==255&&channel(low,16)<=channel(high,16)&&channel(low,8)<=channel(high,8)&&channel(low,0)<=channel(high,0)) }
        companion object { val All=Bounds(OPAQUE,-1) }
    }
    internal data class Decision(val alpha:Int,val backing:Bounds)
    /** Exact once-only row-buffer scan. Unknown/translucent input gets the same
     * conservative full-colour interval as a missing or stale analysis. */
    fun scan(width:Int,height:Int,readRow:(Int,IntArray)->Unit):Bounds {
        require(width>0&&height>0&&width.toLong()*height<=MAX_PIXELS)
        val row=IntArray(width)
        var r0=255;var g0=255;var b0=255;var r1=0;var g1=0;var b1=0
        for(y in 0 until height){
            readRow(y,row)
            for(c in row){
                if(channel(c,24)!=255)return Bounds.All
                val r=channel(c,16);val g=channel(c,8);val b=channel(c,0)
                r0=minOf(r0,r);g0=minOf(g0,g);b0=minOf(b0,b)
                r1=maxOf(r1,r);g1=maxOf(g1,g);b1=maxOf(b1,b)
            }
        }
        return Bounds(rgb(r0,g0,b0),rgb(r1,g1,b1))
    }
    private val linear=DoubleArray(256){i->val s=i/255.0;if(s<=.04045)s/12.92 else Math.pow((s+.055)/1.055,2.4)}
    private fun luma(c:Int)=.2126*linear[channel(c,16)]+.7152*linear[channel(c,8)]+.0722*linear[channel(c,0)]
    /** Interval of real composited colours, including integer rounding either way. */
    fun blend(fill:Int,under:Bounds,alpha:Int):Bounds {
        val a=alpha.coerceIn(0,255)
        fun channelAt(shift:Int,other:Int,ceil:Boolean):Int=(channel(fill,shift)*a+channel(other,shift)*(255-a)+if(ceil)254 else 0)/255
        fun at(other:Int,ceil:Boolean)=rgb(channelAt(16,other,ceil),channelAt(8,other,ceil),channelAt(0,other,ceil))
        return Bounds(at(under.low,false),at(under.high,true))
    }
    /** Lower bound on actual contrast including a translucent foreground. If the
     * intervals overlap in luminance, only 1:1 is guaranteed; never assume that
     * the two endpoint contrast ratios alone prove the intervening colours. */
    internal fun guaranteed(backing:Bounds,ink:Int):Double {
        val foreground=blend(ink,backing,channel(ink,24))
        val dark=luma(backing.low)+.05;val light=luma(backing.high)+.05
        val fgDark=luma(foreground.low)+.05;val fgLight=luma(foreground.high)+.05
        return when { fgLight<=dark -> dark/fgLight; fgDark>=light -> fgDark/light; else -> 1.0 }
    }
    /** Preserve each ink's original opaque-theme contrast if lower than 4.5,
     * otherwise 4.5:1. Keep requested fade/opacity as a minimum, and choose the
     * least extra veil that guarantees the floor over the entire interval. */
    fun resolve(fill:Int,under:Bounds,inks:IntArray,requested:Int):Decision {
        val base=fill or OPAQUE
        val floor=DoubleArray(inks.size){minOf(4.5,guaranteed(Bounds(base,base),inks[it]))}
        // An image wholly on the other side of a mid-tone ink can be safe
        // at low fade, unsafe in the middle, then safe again near the theme.
        // Scan the bounded 256 alphas rather than assuming monotonicity.
        for(alpha in requested.coerceIn(0,255)..255){
            val backing=blend(base,under,alpha)
            if(inks.indices.all{guaranteed(backing,inks[it])+1e-8>=floor[it]})return Decision(alpha,backing)
        }
        return Decision(255,Bounds(base,base))
    }
}
