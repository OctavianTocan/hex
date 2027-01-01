package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private data class Probe(val grid:KeyGrid,val x:Double,val y:Double,val loose:Double)
private fun equal(a:SpatialDecoderPrevious.Tap,b:SpatialDecoder.Tap){
    check(a.cost.size==b.cost.size&&a.cost.indices.all{a.cost[it].toBits()==b.cost[it].toBits()})
    check(a.choices.contentEquals(b.choices)&&a.belowLetters==b.belowLetters&&a.missedSpaceCost.toBits()==b.missedSpaceCost.toBits()&&a.spaceCost.toBits()==b.spaceCost.toBits()&&a.barCost.toBits()==b.barCost.toBits())
}
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>){
    val repeat=(30000/cases.size).coerceIn(1,100)
    repeat(3){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/tap ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/tap ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
private fun layout(rows:List<String>,px:Double,py:Double):KeyGrid {
    val centres=linkedMapOf<Char,KeyPoint>();val widths=listOf(0.0,0.25,0.75)
    for((r,row) in rows.withIndex())for((c,ch) in row.withIndex())centres[ch]=KeyPoint((c+.5+widths[r])*px,(r+.5)*py)
    return KeyGrid(centres,px,py,KeyRect(2.0*px,3*py,8.0*px,4*py))
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val rng=Random(20270101)
    for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val oldModel=TypingModel.file(file,lang);val newModel=TypingModel.file(file,lang)
        val old=SpatialDecoderPrevious(oldModel);val next=SpatialDecoder(newModel)
        val rows=if(lang=="es")listOf("qwertyuiop","asdfghjklñ","zxcvbnm")else listOf("qwertyuiop","asdfghjkl","zxcvbnm")
        val grids=listOf(layout(rows,39.5,56.0),layout(rows,43.0,37.0),layout(listOf("qwertzuioäüp","asdfghjklñö","yxcvbnméß"),52.0,44.0),layout(rows,30.0,32.0))
        val normal=ArrayList<Probe>();val broad=ArrayList<Probe>();var comparisons=0
        for(g in grids){
            for(i in 0 until 1500){
                val p=if(i%3==0)g.centres.values.elementAt(i%g.centres.size)else KeyPoint(rng.nextDouble(-1.0,12.0)*g.pitchX,rng.nextDouble(-1.0,5.0)*g.pitchY)
                val v=Probe(g,p.x,p.y,listOf(1.0,1.15,1.5,0.8)[i%4]);equal(old.score(g,v.x,v.y,v.loose),next.score(g,v.x,v.y,v.loose));comparisons++;normal+=v
            }
            for(i in 0 until 150){val p=Probe(g,rng.nextDouble(-1.0,12.0)*g.pitchX,rng.nextDouble(-1.0,5.0)*g.pitchY,4.0+i%3);equal(old.score(g,p.x,p.y,p.loose),next.score(g,p.x,p.y,p.loose));comparisons++;broad+=p}
        }
        val equalGrid=KeyGrid(grids[0].centres.mapValues{KeyPoint(0.0,0.0)},35.0,35.0)
        for(g in listOf(equalGrid,*grids.toTypedArray()))for(x in listOf(-0.0,0.0,1.0,Double.NaN,Double.POSITIVE_INFINITY))for(y in listOf(0.0,-0.0,32.0,Double.NaN))for(loose in listOf(0.0,1.0,-1.0,Double.POSITIVE_INFINITY,Double.NaN)){
            equal(old.score(g,x,y,loose),next.score(g,x,y,loose));comparisons++
        }
        // Actual old/new whole-decision paths, public model terms with deterministic nearby perturbation.
        val g=grids[0];var decisions=0
        for(id in 0 until oldModel.words step 977){
            val public=oldModel.text(id);if(public.length !in 2..12||public.any{it !in g.centres})continue
            val miss=public.mapIndexed{i,c->if(i==1&&id%2==0){val row=rows.first{c in it};row[(row.indexOf(c)+1)%row.length]}else c}.joinToString("")
            val pts=miss.mapIndexed{i,c->val p=g.centres.getValue(c);KeyPoint(p.x+(if(i%3==0)-0.25 else 0.13)*g.pitchX,p.y+0.12*g.pitchY)}
            val a=old.decide(miss,pts.map{old.score(g,it.x,it.y)},-1,id%2==0,id%3==0)
            val b=next.decide(miss,pts.map{next.score(g,it.x,it.y)},-1,id%2==0,id%3==0)
            check(a.replace==b.replace&&a.readings.size==b.readings.size&&a.readings.zip(b.readings).all{(l,r)->l.text==r.text&&l.cost.toBits()==r.cost.toBits()&&l.frequency==r.frequency});decisions++
        }
        val f:(Probe)->Int={val t=old.score(it.grid,it.x,it.y,it.loose);t.choices.size+(t.choices.firstOrNull()?:0)}
        val h:(Probe)->Int={val t=next.score(it.grid,it.x,it.y,it.loose);t.choices.size+(t.choices.firstOrNull()?:0)}
        println("$lang $comparisons exact old/new full tap results including costs/choices/ties/space states and $decisions exact real-decoder decisions from public synthetic taps")
        measure("$lang typical/mixed geometry",f,h,normal);measure("$lang broad loosening",f,h,broad)
    }
    println("sink=$sink")
}
