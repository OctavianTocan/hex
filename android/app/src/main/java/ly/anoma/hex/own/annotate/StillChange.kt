package ly.anoma.hex.own

import kotlin.math.abs

/** Screen-pixel relevance only. No touch interception, app content inspection,
 * accessibility service, OCR, identity or cross-app event collection. */
internal object StillChange {
    const val GRID=64
    private const val TILE=8
    enum class Kind { Same, Local, Global }
    fun between(a:IntArray?,b:IntArray):Kind {
        if(a==null||a.size!=b.size||b.size!=GRID*GRID)return Kind.Global
        var energy=0;var changed=0
        val local=IntArray((GRID/TILE)*(GRID/TILE))
        val strong=IntArray(local.size)
        for(i in b.indices){
            val x=a[i];val y=b[i]
            val d=maxOf(abs((x shr 16 and 255)-(y shr 16 and 255)),abs((x shr 8 and 255)-(y shr 8 and 255)),abs((x and 255)-(y and 255)))
            energy+=d
            if(d>=16)changed++
            val tile=(i/GRID/TILE)*(GRID/TILE)+(i%GRID/TILE)
            if(d>=12)local[tile]+=d
            if(d>=22)strong[tile]++
        }
        if(energy>=b.size*4||changed>=b.size/20)return Kind.Global
        // A small menu, button state, text overlay or isoluminant color change
        // merits a still even if its contribution to the whole frame is tiny.
        if(local.indices.any{strong[it]>=4&&local[it]>=180})return Kind.Local
        return Kind.Same
    }
}

/** A bounded allocation of routine and high-relevance frames throughout a
 * ten-minute recording, leaving real late-session room for explicit marks. */
internal object StillBudget {
    const val ROUTINE=240
    const val IMPORTANT=120
    const val ROUTINE_BYTES=96L*1024*1024
    const val IMPORTANT_BYTES=96L*1024*1024
    fun allowed(t:Long,reason:StillReason,count:Int,bytes:Long):Boolean = if(reason.important){
        val explicit=reason in setOf(StillReason.Pen,StillReason.Stroke,StillReason.Marker,StillReason.Undo,StillReason.Final)
        // Inferred small/transient frames cannot consume every explicit or
        // late-session slot in the first few seconds.
        val allowed=if(explicit)IMPORTANT else minOf(96,8+(t.coerceAtLeast(0L)/6000L).toInt())
        count<allowed&&bytes<IMPORTANT_BYTES
    }else{
        count<minOf(ROUTINE,12+(t.coerceAtLeast(0L)/2500L).toInt())&&bytes<ROUTINE_BYTES
    }
}

internal enum class StillReason(val wire:String,val important:Boolean) {
    First("first",false), Settled("settled",false), Local("local",true),
    Transient("transient",true), Restored("restored",true), Motion("motion",false),
    Rotation("rotation",true), Pen("pen",true), Stroke("stroke",true), Marker("marker",true), Undo("undo",true), Final("final",true)
}
