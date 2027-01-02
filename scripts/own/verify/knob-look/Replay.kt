package ly.anoma.hex.verify

import ly.anoma.hex.own.*
import ly.anoma.hex.keyboard.KeyboardLetters
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.min
import kotlin.math.pow

/** Replay the real compiled colour, geometry, paint-layer and letter-row paths.
 * AWT renders the same cap layer plan as Android, not a claim of Android pixels
 * or physical touch/animation verification. No actual editor or private data. */
internal object KnobReplay {
    private fun contrast(a:Int,b:Int):Double{
        fun l(n:Int):Double {
            fun s(v:Int):Double{val x=v/255.0;return if(x<=.04045)x/12.92 else ((x+.055)/1.055).pow(2.4)}
            return .2126*s(n ushr 16 and 255)+.7152*s(n ushr 8 and 255)+.0722*s(n and 255)
        }
        val aa=l(a);val bb=l(b)
        return (maxOf(aa,bb)+.05)/(min(aa,bb)+.05)
    }
    private fun within(a:KnobBox,b:KnobBox)=a.left>=b.left-.001f&&a.top>=b.top-.001f&&a.right<=b.right+.001f&&a.bottom<=b.bottom+.001f&&a.width>0&&a.height>0
    private fun box(g:Graphics2D,b:KnobBox,r:Float,a:Int,z:Int=a){
        g.paint=if(a==z)Color(a,true)else GradientPaint(0f,b.top,Color(a,true),0f,b.bottom,Color(z,true))
        val arc=min(r,min(b.width,b.height)/2)*2
        g.fill(RoundRectangle2D.Float(b.left,b.top,b.width,b.height,arc,arc))
    }
    private fun cap(g:Graphics2D,b:KnobBox,letter:String,fill:Int,ink:Int,c:KnobColors,down:Boolean=false,phase:Float=0f){
        val f=KnobGeometry.frame(b,if(down)1f else 0f,phase)
        val old=g.transform
        for(layer in knobLayers(f,fill,c,false)){
            g.transform=old
            if(layer.moving&&f.scale!=1f){g.translate(f.well.cx.toDouble(),f.well.cy.toDouble());g.scale(1.0,f.scale.toDouble());g.translate(-f.well.cx.toDouble(),-f.well.cy.toDouble())}
            box(g,layer.box,layer.radius,layer.start,layer.end)
        }
        g.transform=old
        if(f.scale>=.25f){
            g.translate(f.well.cx.toDouble(),f.well.cy.toDouble());g.scale(1.0,f.scale.toDouble());g.translate(-f.well.cx.toDouble(),-f.well.cy.toDouble())
            g.color=Color(ink,true);g.font=Font("SansSerif",Font.PLAIN,(min(b.width,b.height)*if(letter.length>2).34f else .51f).toInt().coerceAtLeast(8))
            val m=g.fontMetrics;g.drawString(letter,b.cx-m.stringWidth(letter)/2f,b.cy+f.labelShift+(m.ascent-m.descent)/2f)
        }
        g.transform=old
    }
    private fun keyboard(g:Graphics2D,x:Float,y:Float,c:KnobColors,language:String,press:Boolean=false,elapsed:Long=Long.MAX_VALUE,previous:KnobColors?=null){
        val origin=g.transform;g.translate(x.toDouble(),y.toDouble())
        val width=450f;val height=246f;val rows=KeyboardLetters.rows(language);val cell=44f;val h=46f
        box(g,KnobBox(0f,0f,width,height),13f,c.chassisLight,c.chassisDark)
        box(g,KnobBox(3f,3f,width-3,height-3),11f,c.plate)
        // The real rail width varies with mic placement; here the ordinary
        // right-mic / three suggestion state is deliberately synthetic.
        box(g,KnobBox(9f,8f,395f,40f),8f,c.well,c.chassisDark)
        box(g,KnobBox(10.5f,9.5f,393.5f,38.5f),6.5f,c.rail.sheet,c.well)
        g.paint=GradientPaint(13f,0f,Color(c.displayStart,true),391f,0f,Color(c.displayEnd,true))
        g.fill(RoundRectangle2D.Float(13f,36f,378f,2f,2f,2f))
        g.color=Color(c.rail.ink,true);g.font=Font("SansSerif",Font.PLAIN,14);g.drawString("⋯             the          hello          world",20,28)
        box(g,KnobBox(403f,8f,442f,40f),14f,c.rail.key);g.color=Color(c.rail.ink,true);g.drawString("●",417,29)
        fun key(at:Float,row:Int,w:Float,letter:String,fill:Int,ink:Int){
            val b=KnobBox(at+1.5f,46+row*h,at+w-1.5f,46+(row+1)*h-2f)
            val phase=if(previous==null)0f else KnobGeometry.wave(elapsed,b.cx/width,row/3f)
            val old=previous?.takeIf{phase<.5f}
            val tone=old?.let{when(fill){c.accent->it.accentInk;c.modifier->it.modifierInk;else->it.ink}}?:ink
            cap(g,b,letter,old?.let{c.previousFill(fill,it)}?:fill,tone,c,press&&letter=="A",phase)
        }
        rows.forEachIndexed{row,line->
            val start=(width-line.length*cell)/2
            line.forEachIndexed{i,ch->key(start+i*cell,row,cell,ch.uppercase(),c.cap,c.ink)}
            if(row==2){key(5f,row,start-5f,"⇧",c.modifier,c.modifierInk);key(width-start,row,start-5f,"⌫",c.accent,c.accentInk)}
        }
        key(5f,3,62f,"?123",c.modifier,c.modifierInk);key(67f,3,44f,",",c.modifier,c.modifierInk)
        key(111f,3,222f,if(language=="es")"Español" else "English",c.cap,c.ink);key(333f,3,44f,".",c.modifier,c.modifierInk);key(377f,3,68f,"↵",c.accent,c.accentInk)
        g.transform=origin
    }
    @JvmStatic fun main(args:Array<String>){
        val phone=Phone(File(args[0]));val look=KeyLook(phone)
        check(look.knobPalette==KnobPalette.Off&&KnobPalette.read("bad")==KnobPalette.Off)
        val prefs=phone.getSharedPreferences(KeyLook.FILE,0)
        prefs.edit().putString("phonePalette","Frost").putString("silhouette","Bevel").putInt("corners",37).putInt("weight",600).putBoolean("borders",false).putString("icons","Hex").apply()
        val saved=prefs.all.toMap()
        var witnesses=0;var least=100.0
        for(p in KnobPalette.entries.drop(1)){
            val c=checkNotNull(p.colors)
            prefs.edit().putString("knobPalette",p.name).apply();check(look.knobPalette==p);check(prefs.all.filterKeys{it!="knobPalette"}==saved)
            for(w in listOf(14f,22f,28f,42f,60f,140f))for(h in listOf(17f,24f,35f,46f,64f))for(honey in listOf(false,true)){
                val b=KnobBox(11f,7f,11+w,7+h);val rest=KnobGeometry.frame(b);val down=KnobGeometry.frame(b,1f)
                check(down.labelShift>rest.labelShift&&down.rim.bottom>rest.rim.bottom&&down.face.top>rest.face.top)
                for(pressure in listOf(0f,.25f,.6f,1f))for(flip in listOf(0f,.25f,.5f,.75f,1f)){
                    val frame=KnobGeometry.frame(b,pressure,flip)
                    for(layer in knobLayers(frame,c.cap,c,honey))check(within(layer.box,b))
                    check(frame.reveal==(frame.scale<.86f));check(frame.scale in .075f..1f);witnesses++
                }
            }
            for((fill,ink) in listOf(c.cap to c.ink,c.cap to c.quiet,c.modifier to c.modifierInk,c.accent to c.accentInk)){
                val top=knobMix(fill,-1,.047f);val bottom=knobMix(fill,0xff000000.toInt(),.034f)
                val ratio=min(contrast(ink,top),contrast(ink,bottom));least=min(least,ratio);check(ratio>=4.5){"${p.name}: $ratio"}
            }
            check(KnobGeometry.wave(125,1f,0f)>KnobGeometry.wave(125,0f,1f))
            check(KnobGeometry.wave(Long.MAX_VALUE,0f,1f)==1f)
            check(KnobGeometry.wave(0,0f,0f)==0f)
        }
        prefs.edit().putString("knobPalette","Off").apply();check(look.knobPalette==KnobPalette.Off);check(prefs.all.filterKeys{it!="knobPalette"}==saved)
        check("ñ" in KeyboardLetters.rows("es")[1]&&"ñ" !in KeyboardLetters.rows("en")[1])
        val image=BufferedImage(958,854,BufferedImage.TYPE_INT_ARGB);val g=image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color=Color(0x171b1c);g.fillRect(0,0,image.width,image.height)
        val palettes=KnobPalette.entries.drop(1)
        palettes.forEachIndexed{i,p->
            val x=14f+(i%2)*480;val y=30f+(i/2)*278
            g.color=Color.WHITE;g.font=Font("SansSerif",Font.BOLD,14);g.drawString(p.name,x,y-9)
            keyboard(g,x,y,checkNotNull(p.colors),if(i%2==0)"es" else "en",press=i==0)
        }
        g.color=Color.WHITE;g.font=Font("SansSerif",Font.BOLD,14);g.drawString("Palette wave · midpoint",494,577)
        keyboard(g,494f,586f,checkNotNull(KnobPalette.Moss.colors),"es",elapsed=225,previous=KnobPalette.Stone.colors)
        g.dispose();ImageIO.write(image,"png",File(args[1]))
        println("Shared compiled layers: $witnesses bound/motion/honey witnesses; minimum face text contrast ${"%.3f".format(java.util.Locale.ROOT,least)}:1; EN/ES actual rows, saved preferences and Off parity. Host visual only; no Android pixels or touch.")
    }
}
