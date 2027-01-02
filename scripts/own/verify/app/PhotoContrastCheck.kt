package ly.anoma.hex.verify

import ly.anoma.hex.own.Backdrop
import ly.anoma.hex.own.BackgroundScene
import ly.anoma.hex.own.PhotoContrast
import ly.anoma.hex.own.SceneContrast
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/** Actual pure photo analysis, resolved live/preview cap policy and independent
 * rounded-pixel contrast measurement on entirely synthetic image data. */
internal object PhotoContrastCheck {
    private fun rgb(r:Int,g:Int,b:Int)=0xff000000.toInt() or (r shl 16) or (g shl 8) or b
    private fun ch(c:Int,s:Int)=(c ushr s) and 255
    private fun blend(fill:Int,under:Int,alpha:Int):Int {
        fun c(s:Int)=(ch(fill,s)*alpha+ch(under,s)*(255-alpha)+127)/255
        return rgb(c(16),c(8),c(0))
    }
    private fun luma(c:Int):Double {
        fun linear(s:Int):Double{val v=ch(c,s)/255.0;return if(v<=.04045)v/12.92 else ((v+.055)/1.055).pow(2.4)}
        return .2126*linear(16)+.7152*linear(8)+.0722*linear(0)
    }
    private fun contrast(ink:Int,background:Int):Double {
        val fg=luma(blend(ink,background,ch(ink,24)))+.05;val bg=luma(background)+.05
        return maxOf(fg,bg)/minOf(fg,bg)
    }
    private fun scan(pixels:IntArray)=PhotoContrast.scan(pixels.size,1){_,row->pixels.copyInto(row)}
    private fun worst(pixels:IntArray,base:Int,ink:Int,a:Int)=pixels.minOf{contrast(ink,blend(base,it,a))}
    private fun report(label:String,pixels:IntArray,base:Int,ink:Int,requested:Int):PhotoContrast.Decision {
        val result=PhotoContrast.resolve(base,scan(pixels),intArrayOf(ink),requested)
        val before=worst(pixels,base,ink,requested);val after=worst(pixels,base,ink,result.alpha)
        check(after+0.025>=min(4.5,contrast(ink,base))&&result.alpha>=requested)
        println("$label: alpha $requested→${result.alpha}, worst measured contrast ${"%.3f".format(java.util.Locale.ROOT,before)}→${"%.3f".format(java.util.Locale.ROOT,after)}")
        return result
    }
    @JvmStatic fun main(args:Array<String>){
        val black=rgb(0,0,0);val white=rgb(255,255,255);val grey=rgb(119,119,119);val dark=rgb(32,32,32);val light=rgb(238,238,238)
        val bright=intArrayOf(white,rgb(242,232,210),rgb(250,254,245));val shaded=intArrayOf(black,rgb(26,12,8),rgb(38,28,12))
        check(scan(intArrayOf(rgb(2,30,8),rgb(19,5,120)))==PhotoContrast.Bounds(rgb(2,5,8),rgb(19,30,120)))
        check(scan(intArrayOf(0x00123456))==PhotoContrast.Bounds.All)
        check(runCatching{PhotoContrast.scan(1601,1601){_,_->}}.isFailure)
        check(report("dark photo / light ink",shaded,dark,white,51).alpha==51)
        check(report("bright photo / light ink",bright,dark,white,51).alpha>51)
        check(report("dark photo / dark ink",shaded,light,black,51).alpha>51)
        check(report("light photo / dark ink",bright,light,black,51).alpha==51)
        check(report("safe opposite-side mid-tone ink",intArrayOf(black),white,grey,0).alpha==0)
        val rng=Random(1701)
        var adjusted=0
        repeat(128){i->
            val pixels=IntArray(96){rgb(rng.nextInt(256),rng.nextInt(256),rng.nextInt(256))}
            val base=if(i%2==0)dark else light;val ink=if(i%2==0)white else black
            val quiet=(ink and 0xffffff) or (rng.nextInt(100,256) shl 24)
            val bounds=scan(pixels);val minAlpha=rng.nextInt(51,230)
            val inks=intArrayOf(ink,quiet);val result=PhotoContrast.resolve(base,bounds,inks,minAlpha)
            check(result.alpha>=minAlpha);if(result.alpha>minAlpha)adjusted++
            // Every actual synthetic pixel must retain the independently measured
            // opaque theme floor, with the integer rounding interval allowed.
            for(c in inks)check(worst(pixels,base,c,result.alpha)+0.025>=min(4.5,contrast(c,base)))
            for(a in minAlpha until result.alpha){
                val backing=PhotoContrast.blend(base,bounds,a)
                check(inks.any{PhotoContrast.guaranteed(backing,it)+1e-8<min(4.5,PhotoContrast.guaranteed(PhotoContrast.Bounds(base,base),it))})
            }
        }
        val cap=rgb(115,115,115);val brightBounds=scan(bright)
        val old=Backdrop.capAlpha(BackgroundScene.Off,0,true,true,cap,white,white,null)
        val aided=Backdrop.capAlpha(BackgroundScene.Off,0,true,true,cap,white,white,brightBounds)
        check(old==Backdrop.CAP&&aided>old)
        check(worst(bright,cap,white,aided)+0.025>=min(4.5,contrast(white,cap)))
        check(Backdrop.capAlpha(BackgroundScene.Koi,75,true,true,cap,white,white,brightBounds)==SceneContrast.capFor(BackgroundScene.Koi,75,true,true,cap,white,white))
        check(Backdrop.capAlpha(BackgroundScene.Off,0,true,false,cap,white,white,brightBounds)==255)
        println("opaque-photo cap: alpha $old→$aided; worst contrast ${"%.3f".format(java.util.Locale.ROOT,worst(bright,cap,white,old))}→${"%.3f".format(java.util.Locale.ROOT,worst(bright,cap,white,aided))}; original default, non-photo and active scene parity PASS")
        var rows=0;var buffer:IntArray?=null;val began=System.nanoTime()
        val large=PhotoContrast.scan(1600,1600){y,row->
            if(buffer==null)buffer=row else check(buffer===row)
            rows++;for(x in row.indices)row[x]=rgb(x and 255,y and 255,(x+y) and 255)
        }
        check(rows==1600&&buffer?.size==1600&&large==PhotoContrast.Bounds.All)
        println("128 deterministic synthetic photos ($adjusted effective fade increases), exact minimum under conservative bound, 2.56M pixels once with one 1600-int row buffer; host scan ${(System.nanoTime()-began)/1_000_000} ms (not phone or per-frame latency).")
    }
}
