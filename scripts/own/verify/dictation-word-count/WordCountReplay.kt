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
private fun oldEdit(e:DictationEditPrevious?)=e?.let { listOf(it.outcome.name,it.wordCount,it.changedWords,it.pairs.map{p->listOf(p.heard,p.inserted,p.meant)},it.keptHeard) }
private fun newEdit(e:DictationEdit?)=e?.let { listOf(it.outcome.name,it.wordCount,it.changedWords,it.pairs.map{p->listOf(p.heard,p.inserted,p.meant)},it.keptHeard) }
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170134);var cases=0;var words=0L;var bounded=0
    fun inspect(s:String){
        val a=DictationTextPrevious.words(s);val b=DictationText.words(s);check(a.size==b.size&&a.zip(b).all{(l,r)->l.text==r.text&&l.start==r.start&&l.end==r.end})
        check(DictationText.wordCount(s)==a.size&&DictationText.hasWords(s)==a.isNotEmpty());for(cap in listOf(1,4,401)){check(DictationText.wordCount(s,cap)==minOf(a.size,cap));bounded++};cases++;words+=a.size
    }
    for(c in Char.MIN_VALUE.code..Char.MAX_VALUE.code){val ch=c.toChar();inspect(ch.toString());inspect("a${ch}b");inspect("'${ch}’a")}
    val chars=charArrayOf('a','1',' ', '\n','\t','\u00A0','.', '\'', '’','\u0301','\u20DD','é','\uD800','\uDC00')
    repeat(10000){i->inspect(String(CharArray(i%80){if(i%3==0)rng.nextInt(0,65536).toChar()else chars[rng.nextInt(chars.size)]}))}
    for(n in listOf(0,1,3,4,80,400,401,800,4000,50000))for(p in listOf("a ","cafe\u0301 don't ","' ’ ","ñ42\u00A0uno ","😀 "))inspect(p.repeat(n/p.length+1).take(n))
    check(runCatching{DictationText.wordCount("a",0)}.exceptionOrNull() is IllegalArgumentException)
    println("$cases exact token span lists ($words words), exact counts and existence, $bounded capped counts incl all UTF16 units, malformed/mark/apostrophe and long synthetic text")
    var edits=0;var rewrites=0
    val vocabulary=listOf("one","two","three","uno","dos","tres","alpha","beta","cafe\u0301","café","don't","can’t","ñandú","word","42")
    repeat(600){i->
        val base=List(1+i%24){vocabulary[rng.nextInt(vocabulary.size)]}.joinToString(" ")
        val replacement=when(i%8){0->base;1->base.replaceFirst("one","won");2->"before "+base;3->base+" after";4->"";5->base.uppercase();6->base.split(' ').dropLast(1).joinToString(" ");else->base.replace(vocabulary[i%vocabulary.size],"synthetic")}
        val heard=if(i%3==0)base.replace("one","won") else null
        check(oldEdit(DictationEditsPrevious.classify(heard,base,replacement,i%7==0))==newEdit(DictationEdits.classify(heard,base,replacement,i%7==0)));edits++
        check(oldEdit(DictationEditsPrevious.redictation(heard,base,replacement))==newEdit(DictationEdits.redictation(heard,base,replacement)));rewrites++
    }
    println("$edits exact classifier outcomes/pairs/kept runs and $rewrites exact redictation outcomes on synthetic edits")
    var fixComparisons=0
    repeat(500){i->
        val records=List(i%8){j->DictationFix(vocabulary[(i+j)%vocabulary.size],vocabulary[(i+j+1)%vocabulary.size],1+j%4,j%3,j.toLong())}
        val previous=records.map{DictationFixPrevious(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}
        val src=vocabulary[i%vocabulary.size];val dest=vocabulary[(i+2)%vocabulary.size]
        val e=DictationEdit(DictationOutcome.Edited,listOf(DictationEditPair(src,src,dest)),1,1)
        val pe=DictationEditPrevious(DictationOutcomePrevious.Edited,listOf(DictationEditPairPrevious(src,src,dest)),1,1)
        val a=DictationFixesPrevious.merge(previous,pe,i.toLong());val b=DictationFixes.merge(records,e,i.toLong())
        check(a.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}==b.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)})
        val al=DictationFixesPrevious.learned(a);val bl=DictationFixes.learned(b);check(al.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)}==bl.map{listOf(it.heard,it.meant,it.count,it.contradictions,it.lastAt)})
        val text=vocabulary.joinToString(" ");check(DictationFixesPrevious.apply(al,text)==DictationFixes.apply(bl,text));fixComparisons++
    }
    println("$fixComparisons exact synthetic merge/learned/apply fix triplets; no stored personalization")
    for(length in listOf(64,512,4000)){
        val c=List(200){i->val p=listOf("one two ","cafe\u0301 don’t ","uno\u00A0dos ","- - ","one ")[i%5];p.repeat(length/p.length+1).take(length)}
        val target=if(length==4000)1200 else 6000
        measure("$length-char count",{DictationTextPrevious.words(it).size},{DictationText.wordCount(it)},c,target)
        measure("$length-char has words",{if(DictationTextPrevious.words(it).isNotEmpty())1 else 0},{if(DictationText.hasWords(it))1 else 0},c,target)
        measure("$length-char bounded four",{minOf(DictationTextPrevious.words(it).size,4)},{DictationText.wordCount(it,4)},c,target)
    }
    println("sink=$sink")
}
