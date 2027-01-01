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
private data class Probe(val word:String,val before:String)
private fun round(f:(Probe)->Int,cases:List<Probe>,repeat:Int):Pair<Double,Double>{
    val initial=allocated();val start=System.nanoTime();repeat(repeat){for(p in cases)sink+=f(p)}
    val time=System.nanoTime()-start;val end=allocated();val n=(repeat*cases.size).toDouble()
    return time/n to if(initial>=0&&end>=initial)(end-initial)/n else -1.0
}
private fun measure(label:String,a:(Probe)->Int,b:(Probe)->Int,cases:List<Probe>){
    val repeat=(30000/cases.size).coerceIn(1,100)
    repeat(5){round(a,cases,repeat);round(b,cases,repeat)}
    val x=ArrayList<Pair<Double,Double>>();val y=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){x+=round(a,cases,repeat);y+=round(b,cases,repeat)}else{y+=round(b,cases,repeat);x+=round(a,cases,repeat)}}
    fun med(values:List<Double>)=values.sorted()[values.size/2]
    val first=med(x.map{it.first});val second=med(y.map{it.first})
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/decision ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/decision ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(args:Array<String>){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val dir=File(args[0]);val rng=Random(170124)
    for(mask in 0 until 64){val b=List(6){mask and (1 shl it)!=0};check(LearnedWordsPrevious.allowed(b[0],b[1],b[2],b[3],b[4],b[5])==LearnedWords.allowed(b[0],b[1],b[2],b[3],b[4],b[5]))}
    for(lang in listOf("en","es")){
        val model=TypingModel.file(File(dir,"$lang.hextm"),lang)
        val spell:(Char)->Boolean={model.code(it)!=0};val knows:(String)->Boolean={model.known(it)||model.index(it)>=0};val blocked:(String)->Boolean={model.neverSuggest.blocks(it,false,-1)}
        val starts=listOf("", "A. ","A!\u201D ","x ","x", "\n", "\n  ","  ", "x?)] ","A.\u00A0", "… ","x\t")
        val words=(0 until model.words step (model.words/1500).coerceAtLeast(1)).map(model::text)
        val synthetic=List(2000){i->"zqv"+('a'+i%26)+('a'+(i/26)%26)+('a'+(i/676)%26)}
        val edge=listOf("", "a", "A", "é", "Élan", "İsim", "I\u0307sim", "ÑOÑO", "Ñoño", "𐐀𐐨", "ßa", "Σigma", "ǅungla", "na’me", "Na’me", "a''x", "'abc", "abc'", "😀yes", "a_b", "192", "a".repeat(32),"z".repeat(33),"\uD800a","a\uDC00")
        var comparisons=0
        for((i,word) in (words+synthetic+edge).withIndex())for(variant in listOf(word,word.uppercase(),word.replaceFirstChar{it.uppercase()},word.replace('\'','\u2019')).distinct())for(before in listOf(starts[i%starts.size],starts[(i+7)%starts.size])){
            val left=ArrayList<String>();val right=ArrayList<String>()
            val old=LearnedWordsPrevious.inspect(variant,before,{left+="s:$it";spell(it)},{left+="k:$it";knows(it)},{left+="b:$it";blocked(it)})
            val next=LearnedWords.inspect(variant,before,{right+="s:$it";spell(it)},{right+="k:$it";knows(it)},{right+="b:$it";blocked(it)})
            check(old.spelling==next.spelling&&old.reason.name==next.reason.name&&left==right);comparisons++
        }
        // Explicit all callback-return combinations preserve early exits and callback order.
        for(word in edge)for(mask in 0 until 8){
            val left=ArrayList<String>();val right=ArrayList<String>()
            val l=LearnedWordsPrevious.inspect(word,".", {left+="s:$it";mask and 1!=0}, {left+="k:$it";mask and 2!=0},{left+="b:$it";mask and 4!=0})
            val r=LearnedWords.inspect(word,".", {right+="s:$it";mask and 1!=0}, {right+="k:$it";mask and 2!=0},{right+="b:$it";mask and 4!=0})
            check(l.spelling==r.spelling&&l.reason.name==r.reason.name&&left==right);comparisons++
        }
        println("$lang $comparisons exact old/new learning decisions, reasons and callback traces; public model and synthetic words only")
        val left:(Probe)->Int={val v=LearnedWordsPrevious.inspect(it.word,it.before,spell,knows,blocked);v.reason.ordinal+(v.spelling?.length?:0)}
        val right:(Probe)->Int={val v=LearnedWords.inspect(it.word,it.before,spell,knows,blocked);v.reason.ordinal+(v.spelling?.length?:0)}
        val mixed=(words.take(1000)+synthetic.take(1000)).mapIndexed{i,w->Probe(if(i%2==0)w.replaceFirstChar{it.uppercase()}else w,starts[i%starts.size])}
        val eligible=synthetic.mapIndexed{i,w->Probe(w.replaceFirstChar{it.uppercase()},starts[i%starts.size])}
        measure("$lang mixed",left,right,mixed);measure("$lang synthetic title-case novel",left,right,eligible)
    }
    val a=PendingKeepPrevious();val b=PendingKeep();val anchor=PendingKeep::class.java.getDeclaredField("anchor").apply{isAccessible=true}
    val kept=PendingKeep::class.java.getDeclaredField("kept").apply{isAccessible=true};var states=0
    fun stateEmpty(){check(anchor.get(b)==""&&kept.get(b)==null);states++}
    stateEmpty()
    repeat(3000){i->
        val token="zqv"+('a'+i%26);val before="synthetic prefix "+i;val target=before+token;val lang=if(i%2==0)"en"else"es";val original=if(i%7==0)"one two"else"old"
        a.undone(original,token,lang,before,target);b.undone(original,token,lang,before,target)
        if(i%7==0)stateEmpty()
        if(i%5==0){a.drop();b.drop();stateEmpty()}
        val current=if(i%3==0)target else target+"x";val input=if(i%4==0)token else null;val langs=if(i%6==0)listOf(lang)else listOf("other")
        val l=a.ended(current,input,langs);val r=b.ended(current,input,langs)
        check(l?.word==r?.word&&l?.language==r?.language&&l?.before==r?.before);stateEmpty()
        check(a.ended(target,token,lang)==null&&b.ended(target,token,lang)==null);stateEmpty()
    }
    println("3000 exact pending-keep transitions, $states candidate empty-anchor/word state checks, 64 eligibility policy combinations; no Android dictionary query or write")
    println("sink=$sink")
}
