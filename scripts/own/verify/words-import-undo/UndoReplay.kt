package ly.anoma.hex.words

import ly.anoma.hex.speech.WordReplacement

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
private fun <T> measure(label:String,a:(T)->Int,b:(T)->Int,cases:List<T>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/undo ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/undo ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}

private fun oldFields(w:WordsUndoPrevious?)=w?.let{listOf(it.customVocabulary,it.lists.terms,it.lists.replacements)}
private fun newFields(w:WordsUndo?)=w?.let{listOf(it.customVocabulary,it.lists.terms,it.lists.replacements)}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    var checks=0;var accepted=0
    fun inspect(s:String){
        val a=WordsUndoPrevious.decode(s);val b=WordsUndo.decode(s)
        check(oldFields(a)==newFields(b))
        check(a?.encode()==b?.encode())
        checks++;if(b!=null)accepted++
    }
    for(c in 0..Char.MAX_VALUE.code){
        val ch=c.toChar()
        inspect("on\nt\ta${ch}b")
        inspect("off\nr\ta${ch}b\tmeant")
        inspect("on\nr\theard\ta${ch}b")
        inspect("on\n${ch}\tx")
    }
    val rng=Random(170147)
    val chars=charArrayOf('a','1',' ', '\n','\t','\r','\\','n','t','r','é','ñ','İ','\uD800','\uDC00')
    repeat(22000){i->inspect(listOf("on","off","bad","")[i%4]+"\n"+String(CharArray(i%100){if(i%3==0)rng.nextInt(0,65536).toChar() else chars[rng.nextInt(chars.size)]}))}
    for(h in listOf("on","off","bad","","on\n","off\n\n"))for(r in listOf("","\n","\nt\t","\nr\t\t","\nt\ta\tb","\nr\ta","\nr\ta\tb\tc","\nt\t\\q\nr\theard\tmeant","\nt\ta\n","\nr\ta\tb\n"))inspect(h+r)
    repeat(2200){i->
        val r=WordsLists(List(i%8){String(CharArray(i%45){chars[rng.nextInt(chars.size)]})},List(i%16){j->WordReplacement(String(CharArray(j%23){chars[rng.nextInt(chars.size)]}),String(CharArray(i%23){chars[rng.nextInt(chars.size)]}))})
        val old=WordsUndoPrevious(r,i%2==0).encode();val new=WordsUndo(r,i%2==0).encode()
        check(old==new);inspect(new)
    }
    println("$checks exact old/new Undo decode/re-encode outcomes ($accepted accepted), all UTF16 row positions, strict headers/trailing/malformed, empty and escaped fields")
    val a:(String)->Int={WordsUndoPrevious.decode(it)?.let{r->r.lists.terms.size+r.lists.replacements.size}?:-1}
    val b:(String)->Int={WordsUndo.decode(it)?.let{r->r.lists.terms.size+r.lists.replacements.size}?:-1}
    for(n in listOf(10,100,1000))for(escaped in listOf(false,true)){
        val cases=List(if(n>=1000)12 else 50){i->
            val r=WordsLists(List(minOf(n,100)){j->"term$j"+if(escaped)"\\t\n"else""},List(n){j->WordReplacement("word$j"+if(escaped)"\\t\n"else"","Meant${i}_$j"+if(escaped)"\t\r\\x"else"")})
            WordsUndo(r,i%2==0).encode()
        }
        measure("$n replacements plus terms Undo escaped=$escaped",a,b,cases,when(n){10->2000;100->400;else->36})
    }
    println("sink=$sink")
}
