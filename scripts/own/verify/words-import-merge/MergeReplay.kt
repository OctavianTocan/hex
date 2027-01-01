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




private data class Probe(val before:WordsLists,val previous:WordsListsPrevious,val incoming:WordsRead.Read,val vocab:Boolean,val repl:Boolean,val theirs:Set<String>,val maxTerms:Int,val maxRepl:Int)
private fun probe(terms:List<String>,r:List<WordReplacement>,v:List<WordsTerm>,incoming:List<WordsReplacement>,vocab:Boolean=true,repl:Boolean=true,theirs:Set<String> =emptySet(),maxTerms:Int=100,maxRepl:Int=1000)=Probe(WordsLists(terms,r),WordsListsPrevious(terms,r),WordsRead.Read(1,false,null,null,v,incoming,emptyList()),vocab,repl,theirs,maxTerms,maxRepl)
private fun old(p:Probe)=WordsMergePrevious.phone(p.previous,p.incoming,p.vocab,p.repl,p.theirs,p.maxTerms,p.maxRepl)
private fun current(p:Probe)=WordsMerge.phone(p.before,p.incoming,p.vocab,p.repl,p.theirs,p.maxTerms,p.maxRepl)
private fun oldFields(w:WordsMergedPrevious)=listOf(w.after.terms,w.after.replacements,
    listOf(w.summary.addedTerms,w.summary.alreadyHaveTerms,w.summary.addedReplacements,w.summary.changedReplacements,w.summary.keptYours,w.summary.alreadyHaveReplacements,w.summary.nothingNew),
    w.notApplied,w.clashes.map{listOf(it.path,it.heard,it.yours,it.theirs)})
private fun newFields(w:WordsMerged)=listOf(w.after.terms,w.after.replacements,
    listOf(w.summary.addedTerms,w.summary.alreadyHaveTerms,w.summary.addedReplacements,w.summary.changedReplacements,w.summary.keptYours,w.summary.alreadyHaveReplacements,w.summary.nothingNew),
    w.notApplied,w.clashes.map{listOf(it.path,it.heard,it.yours,it.theirs)})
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
    println("$label ${cases.size} cases, ${cases.size*repeat} calls/round, nine alternating rounds ns/merge ${first.roundToLong()}/${second.roundToLong()} (x${"%.2f".format(Locale.ROOT,first/second)}), allocated bytes/merge ${med(x.map{it.second}).roundToLong()}/${med(y.map{it.second}).roundToLong()}")
    println("  old_ns="+x.joinToString(","){it.first.roundToLong().toString()}+" new_ns="+y.joinToString(","){it.first.roundToLong().toString()})
}
fun main(){
    if(bean?.isThreadAllocatedMemorySupported==true&&!bean.isThreadAllocatedMemoryEnabled)bean.isThreadAllocatedMemoryEnabled=true
    val rng=Random(170146)
    val terms=listOf("one","One","ONE","two","Two","too","three","tres","uno","dos","alpha","ALPHA","beta","cafe\u0301","café","don't","don’t","ñandú","İ","ß","Σ","ς","σ","\uD800a","\uDC00","-","","  ","a b c","a→b","C++","c#","next.js","word\u200B","word\u001F")
    val writes=listOf("One","two","TWO","new word","", "  ", "\n\t","x\r\nY","\u200B","\u001F","ñandú")
    var checks=0;var clashes=0L;var skips=0L
    fun inspect(p:Probe){val a=old(p);val b=current(p);check(oldFields(a)==newFields(b));checks++;clashes+=b.clashes.size;skips+=b.notApplied.size}
    fun term()=terms[rng.nextInt(terms.size)]
    fun write()=writes[rng.nextInt(writes.size)]
    repeat(2200){i->
        val r=List(i%25){WordReplacement(term(),write())}
        val v=List(i%12){j->WordsTerm(term(),List(j%5){term()})}
        val incoming=List(i%29){WordsReplacement(term(),write(),i%2==0)}
        val theirs=v.flatMapIndexed{j,t->t.soundsLike.indices.map{"vocabulary[$j].soundsLike[$it]"}}.filterIndexed{j,_->j%3==0}.toSet()+incoming.indices.filter{it%3==0}.map{"replacements[$it]"}
        inspect(probe(List(i%10){term()},r,v,incoming,i%4!=0,i%5!=0,theirs,if(i%3==0)i%15 else 100,if(i%7==0)i%30 else 1000))
    }
    for(v in listOf(true,false))for(r in listOf(true,false))for(cap in listOf(0,1,1000)){
        inspect(probe(listOf("one","ONE"),listOf(WordReplacement("Dr.","Doctor"),WordReplacement("dr.","Other")),listOf(WordsTerm("one",listOf("dr.","new")),WordsTerm("two",listOf("new"))),listOf(WordsReplacement("dr.",""),WordsReplacement("Dr.","New Doctor"),WordsReplacement("dr.","duplicate")),v,r,setOf("replacements[1]","vocabulary[0].soundsLike[0]"),cap,cap))
    }
    repeat(6){i->
        inspect(probe(List(100){"term$it"},List(1000){WordReplacement("word$it","Existing$it")},List(500){j->WordsTerm("term${j+i}",listOf("word$j","new$j"))},List(1000){j->WordsReplacement("word${j+i}","Incoming$j")},true,true,setOf("replacements[1]","vocabulary[1].soundsLike[0]")))
    }
    println("$checks exact old/new full merge after/summary/clashes/skip lists ($clashes clashes,$skips skipped), file order, initial duplicates, caps, switches and useTheirs")
    val a:(Probe)->Int={val w=old(it);w.after.replacements.size+w.summary.changedReplacements+w.notApplied.size}
    val b:(Probe)->Int={val w=current(it);w.after.replacements.size+w.summary.changedReplacements+w.notApplied.size}
    for(n in listOf(10,100,1000)){
        val cases=List(if(n>=1000)6 else if(n>=100)20 else 50){i->
            probe(List(minOf(n,100)){"term$it"},List(n){WordReplacement("word$it","Existing$it")},List(minOf(n,100)){j->WordsTerm("term${j+i}",listOf("word$j","new$j"))},List(n){j->WordsReplacement("word${(j+i)%n}","Incoming$j")},true,true,setOf("replacements[1]","vocabulary[1].soundsLike[0]"))
        }
        measure("$n records merge with clashes",a,b,cases,when(n){10->1000;100->60;else->6})
    }
    println("sink=$sink")
}
