package ly.anoma.hex.own

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt

/** Host geometry replay using the exact compiled app helper, not an Android
 * view screenshot. The old/new diagram intentionally shows glyph bounds and
 * round-end guides rather than fabricated app artwork. */
fun main(args:Array<String>){
    data class Surface(val name:String,val painted:Int,val mark:Int,val normal:Int,val before:Int,val gap:Int=6,val both:Boolean=false)
    val rows=listOf(
        Surface("Setup: lock",28,13,12,12),
        Surface("Toolbar: Undo (intrinsic 24)",30,24,12,12),
        Surface("Clipboard chip",32,16,12,12),
        Surface("Small voice: Undo",36,18,12,14),
        Surface("Picture chip",34,26,10,4,10),
        Surface("Emoji search",36,20,12,12,8),
        Surface("Search edit, close at 40",40,20,0,12,8,true),
        Surface("Anywhere Dial",50,21,5,5,9),
        Surface("Anywhere Dial, scroll row",54,21,5,5,9),
        Surface("Recording timer",40,14,0,8,4,true),
        Surface("Signal timer",40,22,0,8,4,true),
        Surface("Expanded timer",54,14,0,8,4,true),
        Surface("Meeting middle",38,8,12,12,8),
        // Existing grammar actions centred an inline span with text; no
        // meaningful fixed old end inset to claim as an observation.
        Surface("Grammar action (new only)",56,24,16,-1,8)
    )
    val densities=listOf(.75f,1f,1.25f,1.5f,2f,2.625f,3f,3.5f,4f)
    var normal=0;var constrained=0;var dynamic=0;var floating=0
    var error=0f
    for(d in densities){
        fun px(n:Int)=(n*d).roundToInt()
        for(row in rows)for(rtl in listOf(false,true))for(trailing in listOf(false,true)){
            val h=px(row.painted);val mark=px(row.mark);val width=px(220)
            val pad=ConcentricPill.labeled(h,mark,px(row.normal),width,trailingMark=trailing)
            val at=if(trailing)width-pad.trailing-mark/2f else pad.leading+mark/2f
            val actual=if(rtl)width-at else at
            val end=if(rtl xor trailing)width-h/2f else h/2f
            error=maxOf(error,abs(actual-end));check(abs(actual-end)<=.501f)
            if(!row.both)check((if(trailing)pad.leading else pad.trailing)==(px(row.normal)+h/2f*.21f).roundToInt())
            normal++
        }
        for(hDp in listOf(28,36,40,48,54,56,68,84,108))for(markDp in listOf(13,16,18,20,21,24,26))for(rtl in listOf(false,true))for(trailing in listOf(false,true)){
            val h=px(hDp);val mark=px(markDp);val width=px(320)
            val pad=ConcentricPill.labeled(h,mark,px(12),width,trailingMark=trailing)
            val actual=if(rtl xor trailing)width-ConcentricPill.markPx(h,mark)-mark/2f else ConcentricPill.markPx(h,mark)+mark/2f
            val target=if(rtl xor trailing)width-h/2f else h/2f
            check(abs(actual-target)<=.501f)
            check(pad.leading+mark+pad.trailing+px(40)<=width);dynamic++
            for(w in listOf(mark,mark+px(8),mark+px(20),px(80),px(100),px(142))){
                val room=px(26)
                val limited=ConcentricPill.labeled(h,mark,px(12),w,room,trailing)
                val icon=if(trailing)limited.trailing else limited.leading
                val text=if(trailing)limited.leading else limited.trailing
                check(icon>=0&&text>=0&&icon+mark+text<=w)
                check(text<=ConcentricPill.textPx(h,px(12)))
                if(w>=mark+room+ConcentricPill.markPx(h,mark))check(icon==ConcentricPill.markPx(h,mark))
                if(w>=mark+room)check(text+icon+mark+room<=w)
                constrained++
            }
        }
        for(height in 32..44){
            val target=px(48);val h=px(height);val face=px(minOf(38,height-6))
            val shift=ConcentricPill.radius((target-h).toFloat())
            val left=target/2f-shift;val right=target/2f+shift
            // The face lives wholly within its original 48dp target; no visual
            // outside the hit area. Square/soft shapes remain unshifted.
            check(abs(left-h/2f)<.001f&&abs(right-(target-h/2f))<.001f)
            check(left-face/2f>=0f&&right+face/2f<=target)
            check(face<=h&&target>=h);floating++
        }
    }
    val image=BufferedImage(1120,rows.sumOf{maxOf(it.painted+24,56)}+80,BufferedImage.TYPE_INT_ARGB)
    val g=image.createGraphics();g.color=Color(0x161b22);g.fillRect(0,0,image.width,image.height)
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
    g.font=Font("SansSerif",Font.PLAIN,17);g.color=Color.WHITE
    g.drawString("Host replay — old and new glyph bounds; round end marked by vertical guide",20,28)
    g.drawString("Before (source values)",275,58);g.drawString("After (compiled helper)",555,58);g.drawString("After RTL",835,58)
    var y=78
    fun draw(row:Surface,x:Int,at:Int,leading:Int,rtl:Boolean){
        val w=238;val h=row.painted;val top=at;val mark=row.mark
        g.color=Color(0x444c57);g.fillRoundRect(x,top,w,h,h,h)
        val center=if(rtl)x+w-h/2 else x+h/2
        g.color=Color(0x93d8b7);g.drawLine(center,top,center,top+h)
        val markX=if(rtl)x+w-leading-mark else x+leading
        g.color=Color(0xe4c6ff);g.drawRoundRect(markX,top+(h-mark)/2,mark,mark,3,3)
        g.font=Font("SansSerif",Font.PLAIN,13);g.color=Color.WHITE
        val title=if(rtl)"RTL" else "Label"
        val tx=if(rtl)markX-row.gap-g.fontMetrics.stringWidth(title) else markX+mark+row.gap
        g.drawString(title,tx,top+h/2+(g.fontMetrics.ascent-g.fontMetrics.descent)/2)
    }
    for(row in rows){
        g.font=Font("SansSerif",Font.PLAIN,14);g.color=Color.WHITE;g.drawString(row.name,20,y+row.painted/2+5)
        val inset=ConcentricPill.markPx(row.painted,row.mark)
        if(row.before>=0)draw(row,275,y,row.before,false)
        draw(row,555,y,inset,false);draw(row,835,y,inset,true)
        val before=if(row.before<0)"n/a" else "${row.before+row.mark/2f-row.painted/2f}dp"
        println("${row.name}: old centre error=$before, new=${inset+row.mark/2f-row.painted/2f}dp; painted=${row.painted}, mark=${row.mark}, optical text=${ConcentricPill.textPx(row.painted,row.normal)}")
        y+=maxOf(row.painted+24,56)
    }
    g.dispose();ImageIO.write(image,"png",File(args.single()))
    println("Production helper geometry replay: $normal normal/RTL/leading/trailing, $dynamic dynamic height, $constrained constrained labels, $floating floating rail/unchanged endpoint targets; max centre error $error px. Host diagram only; no Android runtime or personal data.")
}
