package ly.anoma.hex.keyboard

import kotlin.math.*

/** All targets use painted popup-local coordinates, not the editor or finger's old origin. */
internal object SuggestionDragGeometry {
    data class Box(val left:Int,val top:Int,val right:Int,val bottom:Int){
        val width get()=right-left;val height get()=bottom-top
        val cx get()=(left+right)*.5f;val cy get()=(top+bottom)*.5f
        fun local(x:Int,y:Int)=Box(left-x,top-y,right-x,bottom-y)
    }
    data class Layout(val window:Box,val target:Box,val label:Box,val source:Box,val dimBottom:Int,val slop:Int){
        fun hit(x:Float,y:Float):Boolean {
            if(!x.isFinite()||!y.isFinite())return false
            val radius=target.width*.5f+slop
            return (x-target.cx)*(x-target.cx)+(y-target.cy)*(y-target.cy)<=radius*radius
        }
    }
    /** Prefer a circle above the strip, fall back below only on constrained/fullscreen editors.
     * Never reach outside the current safe display or put an overlapping target under the held word. */
    fun place(safe:Box,keyboard:Box,source:Box,density:Float,labelHeight:Int):Layout?{
        if(!density.isFinite()||density<=0||safe.width<=0||safe.height<=0||source.width<=0||source.height<=0)return null
        fun dp(n:Int)=(n*density).roundToInt().coerceAtLeast(1)
        val left=max(safe.left,keyboard.left);val right=min(safe.right,keyboard.right)
        if(right-left<dp(100)||source.left<safe.left||source.right>safe.right||source.top<safe.top||source.bottom>safe.bottom)return null
        val radius=dp(30);val diameter=radius*2;val label=labelHeight.coerceAtLeast(dp(30));val gap=dp(7);val edge=dp(14)
        val cx=(left+right)/2
        val above=source.top-safe.top>=diameter+label+gap+edge*2
        val below=safe.bottom-source.bottom>=diameter+label+gap+edge*2
        if(!above&&!below)return null
        val cy=if(above)source.top-edge-radius else source.bottom+edge+label+gap+radius
        val target=Box(cx-radius,cy-radius,cx+radius,cy+radius)
        val caption=Box(left+dp(6),target.top-gap-label,right-dp(6),target.top-gap)
        val window=if(above)Box(left,safe.top,right,min(safe.bottom,source.bottom+dp(32)))
            else Box(left,max(safe.top,source.top-dp(12)),right,safe.bottom)
        return Layout(window,target.local(window.left,window.top),caption.local(window.left,window.top),
            source.local(window.left,window.top),if(above)(source.top-window.top).coerceIn(0,window.height)else window.height,dp(6))
    }
}

/** A long hold alone is not consent. The same pointer must deliberately leave the source and
 * lift over the actual drawn target; another pointer, cancel or retired owner can never commit. */
internal class SuggestionDragGesture(private val pointer:Int,private val layout:SuggestionDragGeometry.Layout){
    var hovering=false;private set
    private var alive=true
    fun move(id:Int,x:Float,y:Float,valid:Boolean):Boolean{
        if(!alive||id!=pointer||!valid){cancel();return false}
        hovering=layout.hit(x,y);return true
    }
    fun finish(id:Int,x:Float,y:Float,valid:Boolean):Boolean{
        if(!move(id,x,y,valid))return false
        val chosen=hovering;cancel();return chosen
    }
    fun cancel(){alive=false;hovering=false}
}
