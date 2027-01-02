package ly.anoma.hex.verify

import ly.anoma.hex.keyboard.StripFit
import ly.anoma.hex.keyboard.StripText
import ly.anoma.hex.keyboard.StripTypography
import java.awt.Font
import java.awt.font.FontRenderContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.ceil

/** Exact compiled, shared sizing/weight implementation, measured with the
 * actual existing public packaged font files in a headless JVM. AWT font
 * metrics are a host witness, not Android TextView / rendered pixel evidence. */
object SuggestionTypographyReplay {
    private val metrics=FontRenderContext(null,true,true)
    private fun oldFit(available:Float,width:(Float)->Float):Float{
        if(available<=0f)return 12f
        if(ceil(width(16f))<=available)return 16f
        var fits=12f;var over=16f
        repeat(12){val m=(fits+over)/2f;if(ceil(width(m))<=available)fits=m else over=m}
        return fits
    }
    private fun oldWeights(w:Float,natural:List<Float>,filled:List<Boolean>,force:Boolean,min:Float):List<Float>{
        val n=filled.count{it}
        val share=if(n==0)0f else w/n
        val equal=force||w==0f||natural.indices.all{!filled[it]||natural[it]<=share}
        return natural.indices.map{if(!filled[it])0f else if(equal)1f else maxOf(natural[it],min)}
    }
    private fun hash(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}
    @JvmStatic fun main(args:Array<String>){
        System.setProperty("java.awt.headless","true")
        val dir=File(args[0]);val files=listOf("font_google.ttf","inter_variable.ttf","font_atkinson.ttf","font_fredoka.ttf","font_jetbrains.ttf","font_lora.ttf")
        val words=listOf("a","keyboard","extraordinarily","teclado","extraordinariamente","pingüino","inconstitucionalmente","¿qué?")
        var defaults=0;var heightCaps=0;var variations=0;var fitting=0;var ellipses=0;var weights=0
        for(name in files){
            val file=File(dir,name);val face=Font.createFont(Font.TRUETYPE_FONT,file)
            println("FONT $name ${hash(file)}")
            for(density in listOf(1f,2f,3f))for(word in words){
                check(face.canDisplayUpTo(word)<0){"Missing fixture glyph in $name"}
                fun width(s:Float)=face.deriveFont(s*density).getStringBounds(word,metrics).width.toFloat()
                fun height(s:Float)=face.deriveFont(s*density).getLineMetrics(word,metrics).height
                for(space in listOf(0f,20f,44f,72f,100f,160f,250f,400f)){
                    val available=space*density
                    val style=StripTypography();val fit=style.fit(available,30f*density,::width,::height)
                    check(fit.scaleX==1f)
                    if(ceil(height(16f))<=30f*density){
                        check(fit.size.toBits()==oldFit(available,::width).toBits()){"Changed default $name '$word' $density $space"}
                        defaults++
                    }else{check(ceil(height(fit.size))<=30f*density);heightCaps++}
                    for(mode in StripFit.entries)for(size in listOf(80,100,160))for(min in listOf(50,75,100)){
                        val s=StripTypography(size,10,mode,min,70)
                        val high=s.labelHeight(38f)*density
                        val f=s.fit(available,high,::width,::height)
                        check(f.size>0f&&f.size<=s.nominal+.0001f&&f.scaleX in .7f..1f)
                        check(ceil(height(f.size))<=high){"Vertical overflow $name '$word' $s $f"}
                        if(!mode.narrow)check(f.scaleX==1f)
                        if(!mode.shrink&&ceil(height(s.nominal))<=high)check(f.size.toBits()==s.nominal.toBits())
                        // When it fits at full requested size, the renderer must not compress it.
                        if(ceil(height(s.nominal))<=high&&available>0&&ceil(width(s.nominal))<=available)
                            check(f.size.toBits()==s.nominal.toBits()&&f.scaleX==1f)
                        val minimum=if(mode.shrink)minOf(f.size,s.nominal*min/100f)else f.size
                        val least=ceil(width(minimum)*(if(mode.narrow).7f else 1f))
                        if(available>0&&least<=available){
                            check(ceil(width(f.size)*f.scaleX)<=available+1f){"Fittable text overflow $name '$word' $s $f"}
                            fitting++
                        }else ellipses++
                        variations++
                    }
                }
            }
            for(row in listOf(listOf("a","keyboard","extraordinarily"),listOf("","teclado",""),listOf("a","","inconstitucionalmente")))
                for(space in listOf(0f,96f,180f,280f,600f))for(equal in listOf(false,true))for(gap in listOf(4,10,16)){
                    val filled=row.map{it.isNotEmpty()}
                    val natural=row.map{if(it.isEmpty())0f else face.deriveFont(16f).getStringBounds(it,metrics).width.toFloat()+2*gap}
                    val actual=StripText.weights(space,natural,filled,equal,56f)
                    check(actual==oldWeights(space,natural,filled,equal,56f)){"Changed row sharing"}
                    check(actual.indices.all{i->if(filled[i])actual[i]>0 else actual[i]==0f})
                    weights++
                }
        }
        // The two operation orders must genuinely differ and share precise
        // endpoints; not just five labels for the same shrink algorithm.
        fun w(s:Float)=10f*s
        fun h(s:Float)=1.1f*s
        val first=StripTypography(mode=StripFit.NarrowThenShrink).fit(130f,30f,::w,::h)
        val second=StripTypography(mode=StripFit.ShrinkThenNarrow).fit(130f,30f,::w,::h)
        check(first.size==16f&&first.scaleX<1f&&second.size<16f&&second.scaleX==1f)
        val veryNarrow=StripTypography(mode=StripFit.NarrowThenShrink).fit(40f,30f,::w,::h)
        check(veryNarrow.size==12f&&veryNarrow.scaleX==.7f)
        check(StripTypography(mode=StripFit.CutOff).fit(40f,30f,::w,::h)==StripTypography.Fitted(16f,1f))
        check(StripTypography().spacing==10&&StripTypography().labelHeight(38f)==30f)
        check(StripText.EXPANDED_WIDTH==44)
        println("Actual font metric replay: defaultsBitExact=$defaults heightSafetyCaps=$heightCaps variants=$variations fitting=$fitting ellipsisNeeded=$ellipses rowWeightsExact=$weights modeOrderAndLimits=PASS")
    }
}
