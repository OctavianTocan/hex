package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random

private var sink=0L
private val bean=ManagementFactory.getThreadMXBean() as? ThreadMXBean
private val thread=Thread.currentThread().threadId()
private fun allocated()=bean?.takeIf{it.isThreadAllocatedMemorySupported&&it.isThreadAllocatedMemoryEnabled}?.getThreadAllocatedBytes(thread)?:-1L
private fun round(f:(String)->Boolean,cases:List<String>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)if(f(p))sink++}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(String)->Boolean,b:(String)->Boolean,cases:List<String>){
    val length=cases.maxOf{it.length}
    val target=when{length>=4000->1000;length>=512->3000;else->12000}
    val repeat=(target/cases.size).coerceIn(1,100)
    repeat(8){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/eligibility ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/eligibility ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
private fun plan(min:Int,mode:Int):Pair<DictationPlanPrevious,DictationPlan>{
    val steps=when(mode){0->emptyList();1->listOf(DictationStep("a","a"," ",true));2->listOf(DictationStep("a","a","x",false));else->listOf(DictationStep("a","a","x",true),DictationStep("b","b","",true))}
    return DictationPlanPrevious("test","test",minimum=min,steps=steps.map{DictationStepPrevious(it.id,it.name,it.prompt,it.enabled)}) to DictationPlan("test","test",minimum=min,steps=steps)
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val mins=listOf(-1,0,1,2,3,5,20,100,101);val plans=mins.map{plan(it,3)};var comparisons=0
    fun inspect(s:String,p:Pair<DictationPlanPrevious,DictationPlan>){check(p.first.accepts(s)==p.second.accepts(s));check(p.first.active.isNotEmpty()==p.second.hasActiveSteps);comparisons++}
    val chars=charArrayOf('a','1',' ', '\n','\t','\r','\u000B','\u000C','\u00A0','\u2003','\u2028','\u202F','\u200B','\u0301','é','\uD800','\uDC00')
    val rng=Random(170132)
    for(c in Char.MIN_VALUE.code..Char.MAX_VALUE.code){val ch=c.toChar();for(p in plans.take(6)){inspect("a${ch}b",p);inspect("${ch}a${ch}",p)}}
    repeat(12000){i->val s=String(CharArray(i%48){if(i%3==0)rng.nextInt(0,65536).toChar()else chars[rng.nextInt(chars.size)]});for(p in plans)inspect(s,p)}
    val edge=listOf("", "  ","\uD800\uDC00","👋", "\u00A0a\u2003b\u00A0", "a\u000B\u000Cb", "a ", "  a  b ","a".repeat(4000),"a".repeat(4001)," ".repeat(3999)+"a",("a ").repeat(2000),"ñ\u2003é\u202Fd")
    for(mode in 0..3)for(min in mins)for(s in edge)inspect(s,plan(min,mode))
    println("$comparisons exact old/new dictation plan eligibility + active-step predicates, all UTF16 units, whitespace classes, synthetic random and length boundaries")
    for(min in listOf(0,20,100)){
        val p=plan(min,3);val a:(String)->Boolean=p.first::accepts;val b:(String)->Boolean=p.second::accepts
        for(length in listOf(64,512,4000)){
            val cases=List(250){i->val pattern=listOf("one two ","uno\u00A0dos ", "a\t b\n", "word ", "abcdef")[i%5];pattern.repeat(length/pattern.length+1).take(length)}
            measure("minimum $min, $length-char synthetic transcript",a,b,cases)
        }
    }
    println("sink=$sink")
}
