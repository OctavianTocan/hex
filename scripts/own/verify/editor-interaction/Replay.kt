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
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val old=EditorAnchorsPrevious();val now=EditorAnchors();val rng=Random(170156)
    val atoms=charArrayOf('a','Ä','İ','Σ','\u0301',' ','\n','\t','\u00a0','.','\'', '’','”','“','"','1','_','/','@')
    val marks=charArrayOf(',', '.', '!', '?', ';', ':', 'a', ' ')
    var anchors=0;var spaces=0;var quotes=0;var presses=0
    fun anchor(a:String?,b:String){check(old.sameAnchor(a,b)==now.sameAnchor(a,b));anchors++}
    fun inspect(s:String){for(m in marks){check(SpaceRulesPrevious.bringsSpace(m,s)==SpaceRules.bringsSpace(m,s)){"space mismatch length=${s.length}, mark=$m"};spaces++};check(SpaceRulesPrevious.closingQuoteTakesSpace(s)==SpaceRules.closingQuoteTakesSpace(s));quotes++}
    fun generate(s:String,d:Int){inspect(s);inspect("prefix "+s+" ");if(d>0)for(c in atoms)generate(s+c,d-1)}
    generate("",3)
    for(c in 0..65535){val ch=c.toChar();inspect("x"+ch+"y”");inspect("\"a"+ch+" ");anchor("a".repeat(64)+ch,"b".repeat(65)+ch);anchor("a".repeat(64)+ch,"a".repeat(64)+((c+1) and 65535).toChar())}
    for(s in listOf("http","https","ftp","file","mailto","tel","sms","geo","content","HTTP","Www","WWW","İ","i\u0307","ß","www”","www’","www'","https”","https ","x http","x https","other line\n“a ” z "))inspect(s)
    repeat(20000){i->
        val tail=String(CharArray(i%100){atoms[rng.nextInt(atoms.size)]});val lead="x".repeat(i%1024)
        inspect(lead+" "+tail);inspect(lead+" "+tail+" ")
        anchor(lead+tail,"other"+lead+tail);anchor(tail,tail.dropLast(1)+"x");anchor(tail,tail);anchor(null,tail)
        val before=lead+tail;val choices=listOf(null,"",before,"prefix"+before,before+"x")
        val v=List(4){choices[rng.nextInt(choices.size)]};val time=rng.nextLong();val whenPressed=if(i%3==0)time+rng.nextLong(800,1100)else rng.nextLong();val deliberate=i%2==0;val period=i%4==0
        old.heldAnchor=v[0];old.spaceAnchor=v[1];old.pickedAnchor=v[2];old.crossedAnchor=v[3];old.spaceAt=time
        now.heldAnchor=v[0];now.spaceAnchor=v[1];now.pickedAnchor=v[2];now.crossedAnchor=v[3];now.spaceAt=time
        check(old.press(before,whenPressed,deliberate,period).name==now.press(before,whenPressed,deliberate,period).name);presses++
    }
    println("PASS $anchors exact anchor matches, $presses press decisions, $spaces punctuation decisions, $quotes quote decisions")
    data class Pairing(val a:String?,val b:String)
    for(n in listOf(16,64,96,256,1000)){
        val cases=List(200){i->val x=String(CharArray(n){atoms[rng.nextInt(atoms.size)]});Pairing(when(i%5){0->null;1->"other"+x;2->x.dropLast(1)+"Z";3->x;else->"z"+x.drop(1)},x)}
        measure("anchors $n",{x:Pairing->if(old.sameAnchor(x.a,x.b))1 else 0},{x:Pairing->if(now.sameAnchor(x.a,x.b))1 else 0},cases)
    }
    data class Mark(val m:Char,val s:String)
    for(n in listOf(12,64,256,1000)){
        val cases=List(200){i->val prefix=if(n==12)"" else "hello world ".repeat(n/12);Mark(marks[i%marks.size],prefix+listOf("hello","engineering”","123abc","www","HTTP","hello'","x@host","café ")[i%8])}
        measure("punctuation $n",{x:Mark->if(SpaceRulesPrevious.bringsSpace(x.m,x.s))1 else 0},{x:Mark->if(SpaceRules.bringsSpace(x.m,x.s))1 else 0},cases)
        val q=List(200){i->val prefix="something “nice” ".repeat((n/16).coerceAtLeast(1));prefix+listOf("\"open ","nothing ","“open ","last\n“open ","space  ","closing” ","a\"b ")[i%7]}
        measure("quote $n",{x:String->if(SpaceRulesPrevious.closingQuoteTakesSpace(x))1 else 0},{x:String->if(SpaceRules.closingQuoteTakesSpace(x))1 else 0},q)
    }
    println("sink=$sink")
}
