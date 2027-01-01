package ly.anoma.hex.words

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


private fun old(s:String):Int{
    var n=0
    if(WordsTextPrevious.lineHidden(s))n=n or 1
    if(WordsTextPrevious.outputHidden(s))n=n or 2
    if(WordsTextPrevious.hasLetterOrDigit(s))n=n or 4
    if(WordsTextPrevious.blank(s))n=n or 8
    return n
}
private fun current(s:String):Int{
    var n=0
    if(WordsText.lineHidden(s))n=n or 1
    if(WordsText.outputHidden(s))n=n or 2
    if(WordsText.hasLetterOrDigit(s))n=n or 4
    if(WordsText.blank(s))n=n or 8
    return n
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var keys=0
    fun inspect(s:String,key:Boolean){
        check(old(s)==current(s));checks++
        if(key){check(WordsTextPrevious.termKey(s)==WordsText.termKey(s));keys++}
    }
    for(cp in 0..Character.MAX_CODE_POINT){inspect(String(Character.toChars(cp)),cp<=Char.MAX_VALUE.code||cp%101==0)}
    val rng=Random(170144)
    val chars=charArrayOf('a','1',' ', '\n','\t','\u00A0','.', '\'', '’','\u0301','\u20DD','é','ñ','İ','Σ','ς','\uD800','\uDC00','\u200B','\u001F')
    repeat(22000){i->inspect(String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar() else chars[rng.nextInt(chars.size)]}),true)}
    for(n in listOf(0,1,16,128,4000,50000))for(p in listOf("Word ", "cafe\u0301 don't ", " ' ’ ", "İΣ σς ", "ñ42\u00A0uno ", "😀 ","\u200B","\u001F","\u00A0\t"))inspect(p.repeat(n/p.length+1).take(n),true)
    println("$checks exact code-point predicate groups (four per input), $keys exact normalized term keys; every Unicode code point, malformed UTF16, whitespace/hidden/marks and long strings")
    val a:(String)->Int={old(it)}
    val b:(String)->Int={current(it)}
    for(n in listOf(8,32,128,1024)){
        val cases=List(200){i->val p=listOf("Example", "OpenCode", "cafe\u0301 don’t ", "uno\u00A0dos ", "ßİΣ ", "- - ","\u00A0\t","😀 ", "word\u200B")[i%9]; p.repeat(n/p.length+1).take(n)}
        val target=when(n){8->20000;32->10000;128->4000;else->1000}
        measure("$n-unit four validators",a,b,cases,target)
    }
    println("sink=$sink")
}
