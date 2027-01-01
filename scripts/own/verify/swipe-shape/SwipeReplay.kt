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
private data class Probe(val grid:KeyGrid,val x:DoubleArray,val y:DoubleArray,val times:DoubleArray?,val previous:String?,val limit:Int)
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>){
    val repeat=(24/cases.size).coerceIn(1,8)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/swipe ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/swipe ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
private fun layout(rows:List<String>,px:Double,py:Double):KeyGrid {
    val centres=linkedMapOf<Char,KeyPoint>();val widths=listOf(0.0,0.25,0.75)
    for((r,row) in rows.withIndex())for((c,ch) in row.withIndex())centres[ch]=KeyPoint((c+.5+widths[r])*px,(r+.5)*py)
    return KeyGrid(centres,px,py,KeyRect(2.0*px,3*py,8.0*px,4*py))
}
private fun swipe(g:KeyGrid,w:String,rng:Random,noise:Double,timed:Boolean,prior:String?,limit:Int):Probe{
    val x=ArrayList<Double>();val y=ArrayList<Double>();val times=ArrayList<Double>();var time=0.0
    for(i in 0 until w.lastIndex){val a=g.centres.getValue(w[i]);val b=g.centres.getValue(w[i+1]);for(j in 0 until 5){val t=j/5.0;x+=a.x+t*(b.x-a.x)+rng.nextDouble(-noise,noise)*g.pitchX;y+=a.y+t*(b.y-a.y)+rng.nextDouble(-noise,noise)*g.pitchY;times+=time;time+=if(j==0&&i%2==0)0.065 else 0.012}}
    val last=g.centres.getValue(w.last());x+=last.x;y+=last.y;times+=time
    return Probe(g,x.toDoubleArray(),y.toDoubleArray(),if(timed)times.toDoubleArray() else null,prior,limit)
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val rng=Random(170122)
    for(lang in listOf("en","es")){
        val file=File(dir,"$lang.hextm");val old=SwipeDecoderPrevious(TypingModel.file(file,lang));val next=SwipeDecoder(TypingModel.file(file,lang))
        val rows=if(lang=="es")listOf("qwertyuiop","asdfghjklñ","zxcvbnm")else listOf("qwertyuiop","asdfghjkl","zxcvbnm")
        val grids=listOf(layout(rows,39.5,56.0),layout(rows,43.0,37.0))
        val terms=(0 until next.model.words step 391).map(next.model::text).filter{it.length in 3..10&&it.toSet().size>=2&&it.all{c->c in grids[0].centres}}.take(64)
        val cases=terms.mapIndexed { i,w -> swipe(grids[i%2],w,rng,if(i%2==0).015 else .18,i%3!=0,if(i%2==0)terms[(i+1)%terms.size] else null,if(i%4==0)6 else 4) }
        fun a(p:Probe)=old.read(p.x,p.y,p.times,p.x.size,p.grid,p.previous,p.limit)
        fun b(p:Probe)=next.read(p.x,p.y,p.times,p.x.size,p.grid,p.previous,p.limit)
        var comparisons=0;var scoreCount=0;var candidateCount=0
        for(p in cases){val l=a(p);val r=b(p);check(l.scored==r.scored&&l.candidates.size==r.candidates.size&&l.candidates.zip(r.candidates).all{(u,v)->u.text==v.text&&u.cost.toBits()==v.cost.toBits()});comparisons++;scoreCount+=l.scored;candidateCount+=l.candidates.size}
        println("$lang $comparisons exact shape-only real decoder outputs across $scoreCount initial candidates and $candidateCount returned candidate/cost pairs")
        val left:(Probe)->Int={val v=a(it);v.scored+v.candidates.size};val right:(Probe)->Int={val v=b(it);v.scored+v.candidates.size}
        measure("$lang timed and untimed swipes",left,right,cases.take(16))
    }
    println("sink=$sink")
}
