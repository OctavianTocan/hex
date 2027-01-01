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


private data class Probe(val table:Map<List<String>,String>,val text:String,val oldFixes:List<DictationFixPrevious>,val fixes:List<DictationFix>)
private fun probe(table:Map<List<String>,String>,text:String):Probe{
    val fixes=table.map{DictationFix(it.key.joinToString(" "),it.value,2,0)}
    return Probe(table,text,fixes.map{DictationFixPrevious(it.heard,it.meant,it.count,it.contradictions,it.lastAt)},fixes)
}
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>,target:Int){
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/replace ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/replace ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170138)
    val words=listOf("one","won","One","ONE","two","Two","too","three","tres","uno","dos","alpha","ALPHA","beta","cafe\u0301","café","don't","don’t","ñandú","İ","ß","\uD800a","\uDC00","-","","  ","sent.","a→b")
    val gaps=listOf(" ","  ","\t"," \t ","","\n","\r\n","-","_","/",". ",".",", ","😀","\u00A0","\u0301")
    val common=words.filter{it.isNotBlank()}.map(DictationText::key)
    val replacement=listOf("New Word","new word","NEW WORD","ñandú","correct","", "One", "upperCase", "a b c d")
    var comparisons=0;var total=0L
    fun inspect(p:Probe){
        val old=DictationFixesPrevious.replace(p.table,p.text)
        check(old==DictationFixes.replace(p.table,p.text))
        check(DictationFixesPrevious.apply(p.oldFixes,p.text)==DictationFixes.apply(p.fixes,p.text))
        total+=old.length;comparisons++
    }
    val fixtures=listOf(mapOf(emptyList<String>() to "no"),
        mapOf(listOf("one") to "First",listOf("one","two") to "pair",listOf("one","two","three") to "triple"),
        mapOf(listOf("cafe\u0301") to "coffee",listOf("don't") to "do not",listOf("ñandú") to "Ostrich"),
        mapOf(listOf("one") to "",listOf("one","two") to "One2",listOf("two") to ""),
        mapOf(List(8){"one"} to "eight",listOf("one") to "single"))
    for(t in fixtures)for(g in gaps)for(x in listOf("one|two|three","One|two|THREE|three","cafe\u0301|don’t|ñandú","one|one|one|one|one|one|one|one","one|one!|one",""))inspect(probe(t,x.replace("|",g)))
    repeat(14000){i->
        val table=linkedMapOf<List<String>,String>()
        repeat(i%20){j->table[List((i+j)%7){common[rng.nextInt(common.size)]}]=replacement[rng.nextInt(replacement.size)]}
        val text=buildString{repeat(i%75){j->if(j>0)append(gaps[rng.nextInt(gaps.size)]);append(words[rng.nextInt(words.size)])}}
        inspect(probe(table,text))
    }
    println("$comparisons exact old/new replace and learned-apply output pairs ($total output code units); longest/shortest, case, punctuation, malformed UTF16, empty/no-match, multiword and arbitrary whitespace")
    val a:(Probe)->Int={DictationFixesPrevious.replace(it.table,it.text).hashCode()}
    val b:(Probe)->Int={DictationFixes.replace(it.table,it.text).hashCode()}
    for(n in listOf(10,40,100,400))for(hit in listOf(false,true)){
        val cases=List(if(n>=400)40 else 150){i->
            val t=linkedMapOf<List<String>,String>()
            for(j in 0 until 32){t[listOf("other$j")]="Alternative";t[listOf("one","two","absent$j")]="Replacement"}
            if(hit){t[listOf("one","two")]="pair";t[listOf("three")]="Third";t[listOf("one")]="first"}
            val x=List(n+i%3){j->listOf("one","two","three","café","ñandú","DON’T","WORD","alpha")[j%8]}.joinToString(if(i%4==0)"\t" else " ")
            probe(t,x)
        }
        measure("$n words, hit=$hit",a,b,cases,when(n){10->6000;40->3000;100->1500;else->400})
    }
    println("sink=$sink")
}
