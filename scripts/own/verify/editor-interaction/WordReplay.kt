package ly.anoma.hex.keyboard

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private fun <T> round(f:(T)->Int,cases:List<T>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun <T> measure(label:String,a:(T)->Int,b:(T)->Int,cases:List<T>){
    val repeat=(30000/cases.size).coerceIn(1,400)
    repeat(12){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/op ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/op ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
private data class Snapshot(val caret:Int,val before:String,val after:String,val minimum:Int)
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170158);val atoms=charArrayOf('a','Ä','İ','Σ','\u0301',' ','\n','\t','\u00a0','.','\'', '’','”','“','"','1','_','/','@','-',':')
    var anchors=0;var picks=0
    fun inspect(p:Snapshot){
        val a=EditorWordPrevious.at(p.caret,p.before,p.after,p.minimum);val b=EditorWord.at(p.caret,p.before,p.after,p.minimum)
        fun compare(x:EditorWordPrevious?,y:EditorWord?){
            check((x==null)==(y==null));if(x!=null&&y!=null){check(listOf(x.caret,x.start,x.spelling,x.left,x.right)==listOf(y.caret,y.start,y.spelling,y.left,y.right));for(replacement in listOf("sample","", "two words", "café", "’")){val op=x.pick(replacement);val np=y.pick(replacement);check(listOf(op.written,op.advance,op.inserted,op.caret(x.start))==listOf(np.written,np.advance,np.inserted,np.caret(y.start)));picks++}};anchors++
        }
        compare(a,b);compare(EditorWordPrevious.inspection(p.caret,p.before,p.after),EditorWord.inspection(p.caret,p.before,p.after))
    }
    fun checkWindow(left:String,right:String){inspect(Snapshot(left.length,left,right,1));inspect(Snapshot(left.length+if(left.length==96)50 else 1,left,right,2));inspect(Snapshot(-1,left,right,2))}
    for(c in 0..65535){val ch=c.toChar();checkWindow("hello x"+ch,"word");checkWindow("hello ",ch+" word");checkWindow("hello "+"a".repeat(20)+ch+" ","world");checkWindow("x".repeat(95)+ch,"abc".repeat(32))}
    repeat(20000){i->val left=String(CharArray(i%97){atoms[rng.nextInt(atoms.size)]});val right=String(CharArray((i*7)%105){atoms[rng.nextInt(atoms.size)]});checkWindow(left,right);checkWindow(left.take(50)+" test "," ".repeat(i%12)+"word"+right)}
    for(n in listOf(0,1,7,8,31,32,33,47,48,49,95,96,97,128))for(m in listOf(1,2,5,32,33))inspect(Snapshot(n,"a".repeat(n),"b".repeat(96),m))
    println("PASS $anchors exact anchor/inspection decisions, $picks exact pick decisions")
    for(n in listOf(8,48,96)){
        val cases=List(200){i->val lead="prefix ".repeat(n/7);val l=(lead+listOf("hello ","hello wor","hello! ","hello'", "http:", "www.", "hello ' ","hello ")[i%8]).takeLast(n);val r=listOf("world! "+lead,"ld "+lead," next "+lead,"’ good ","//host","abc","hello","    word "+lead)[i%8];Snapshot(l.length,l,r.take(n),i%3+1)}
        measure("word at $n",{x:Snapshot->EditorWordPrevious.at(x.caret,x.before,x.after,x.minimum)?.hashCode()?:0},{x:Snapshot->EditorWord.at(x.caret,x.before,x.after,x.minimum)?.hashCode()?:0},cases)
        measure("word inspection $n",{x:Snapshot->EditorWordPrevious.inspection(x.caret,x.before,x.after)?.hashCode()?:0},{x:Snapshot->EditorWord.inspection(x.caret,x.before,x.after)?.hashCode()?:0},cases)
    }
    println("sink=$sink")
}
