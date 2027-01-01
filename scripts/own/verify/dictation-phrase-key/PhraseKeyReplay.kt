package ly.anoma.hex.speech

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private fun round(f:(String)->Int,cases:List<String>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(String)->Int,b:(String)->Int,cases:List<String>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/op ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/op ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}

fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var normalized=0L
    fun inspect(s:String){
        val before=DictationTextPrevious.phraseKey(s)
        val after=DictationText.phraseKey(s)
        check(before==after);checks++;normalized+=after.length
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar()
        inspect(ch.toString());inspect("a${ch}b");inspect("'${ch}’a")
    }
    val rng=Random(170139)
    val chars=charArrayOf('a','1',' ', '\n','\t','\u00A0','.', '\'', '’','\u0301','\u20DD','é','ñ','İ','Σ','ς','\uD800','\uDC00')
    repeat(22000){i->inspect(String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar() else chars[rng.nextInt(chars.size)]}))}
    for(n in listOf(0,1,16,128,4000,50000))for(p in listOf("Word ", "cafe\u0301 don't ", " ' ’ ", "İΣ σς ", "ñ42\u00A0uno ", "😀 "))inspect(p.repeat(n/p.length+1).take(n))
    println("$checks exact old/new phrase keys ($normalized normalized code units), all UTF16 units, malformed/mark/apostrophe, locale/context and long inputs")
    val a:(String)->Int={DictationTextPrevious.phraseKey(it).hashCode()}
    val b:(String)->Int={DictationText.phraseKey(it).hashCode()}
    for(n in listOf(8,24,128,1024)){
        val cases=List(200){i->val p=listOf("Example", "OpenCode", "cafe\u0301 don’t ", "uno\u00A0dos ", "ßİΣ ", "- - ")[i%6]; p.repeat(n/p.length+1).take(n)}
        measure("$n-code-unit key",a,b,cases,when(n){8->20000;24->10000;128->4000;else->1000})
    }
    println("sink=$sink")
}
