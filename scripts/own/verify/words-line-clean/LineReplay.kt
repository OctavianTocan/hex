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



fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var units=0L
    fun inspect(s:String){
        val old=WordsTextPrevious.line(s);val current=WordsText.line(s)
        check(old==current);checks++;units+=current.length
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar();inspect(ch.toString());inspect("a${ch}b");inspect("${ch}a${ch}");inspect("a ${ch} b")
    }
    val rng=Random(170145)
    val chars=charArrayOf('a','1',' ', '\n','\t','\u00A0','.', '\'', '’','\u0301','\u20DD','é','ñ','İ','Σ','ς','\uD800','\uDC00','\u200B','\u001F','\u2000','\u202F')
    repeat(22000){i->inspect(String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar() else chars[rng.nextInt(chars.size)]}))}
    for(i in 0 until 20000){val cp=rng.nextInt(65536,Character.MAX_CODE_POINT+1);inspect(" a "+String(Character.toChars(cp))+"\u00A0b ")}
    val white=listOf("\t","\n","\r"," ","\u0085","\u00A0","\u1680","\u2000","\u2001","\u2002","\u2003","\u2004","\u2005","\u2006","\u2007","\u2008","\u2009","\u200A","\u2028","\u2029","\u202F","\u205F","\u3000")
    for(a in white)for(b in white)for(c in white)inspect(a+"cafe\u0301"+b+c+"ñandú"+a+b)
    for(n in listOf(0,1,16,128,4000,50000))for(p in listOf("Word ", "cafe\u0301 don't ", " ' ’ ", "İΣ σς ", "ñ42\u00A0uno ", "😀 ","\u200B","\u001F","\u00A0\t"))inspect(p.repeat(n/p.length+1).take(n))
    println("$checks exact old/new NFC cleaned lines ($units output code units); every UTF16 unit, supplementary, malformed, every whitespace pair/triple, decomposed and long inputs")
    val a:(String)->Int={WordsTextPrevious.line(it).hashCode()}
    val b:(String)->Int={WordsText.line(it).hashCode()}
    for(n in listOf(8,32,128,1024))for(clean in listOf(true,false)){
        val cases=List(200){i->
            val p=if(clean)listOf("Example ","OpenCode ","café don’t ","uno dos ","ßİΣ ","😀 ", "ñandú ")[i%7]else listOf("  Example\t", "OpenCode\n\n", "cafe\u0301 don’t ", "uno\u00A0dos ", "ßİΣ\u202F", "- - ","\u00A0\t","😀 ", "word\u200B")[i%9]
            val x=p.repeat(n/p.length+1).take(n)
            if(clean)x.trim(' ') else x
        }
        val target=when(n){8->20000;32->10000;128->4000;else->1000}
        measure("$n-unit line clean=$clean",a,b,cases,target)
    }
    println("sink=$sink")
}
