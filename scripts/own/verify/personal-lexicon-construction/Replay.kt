package ly.anoma.hex.typing

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

/** Exact old/current PersonalWords, immutable shipped EN/ES models, public
 * country/timezone names and synthetic provider/import records. Never queries
 * Android's package manager or personal dictionary; no private data. */
private val bean=ManagementFactory.getThreadMXBean() as ThreadMXBean
private val thread=Thread.currentThread().threadId()
private var sink=0L
private fun bench(name:String,count:Int,old:()->Int,new:()->Int){
    fun once(f:()->Int):Pair<Double,Double>{
        val a=bean.getThreadAllocatedBytes(thread);val t=System.nanoTime();sink+=f()
        return (System.nanoTime()-t).toDouble()/count to (bean.getThreadAllocatedBytes(thread)-a).toDouble()/count
    }
    repeat(8){once(old);once(new)}
    val a=ArrayList<Pair<Double,Double>>();val b=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){a+=once(old);b+=once(new)}else{b+=once(new);a+=once(old)}}
    fun med(x:List<Double>)=x.sorted()[x.size/2].roundToLong()
    println("$name builds/round=$count old/new ns/op ${med(a.map{it.first})}/${med(b.map{it.first})}; bytes/op ${med(a.map{it.second})}/${med(b.map{it.second})}")
    println("  individual ns/op old=${a.map{it.first.roundToLong()}} new=${b.map{it.first.roundToLong()}}")
}
private fun names(lang:String):List<String>{
    val found=LinkedHashMap<String,String>()
    fun add(name:String,shortest:Int){
        for(word in name.split(' ','-','/','_','(',')'))if(word.length in shortest..24&&word.all(Char::isLetter)&&word.any(Char::isUpperCase))found.putIfAbsent(word.lowercase(),word)
    }
    listOf("Android","GitHub","Kotlin","Google","OpenAI","H4X","Firefox","Windows","Mozilla","Iberian SyntheticName").forEach{add(it,4)}
    val here=Locale.forLanguageTag(lang)
    for(c in Locale.getISOCountries())add(Locale("",c).getDisplayCountry(here),6)
    for(z in TimeZone.getAvailableIDs())if(z.startsWith("Europe/")||z.startsWith("America/")||z.startsWith("Asia/")||z.startsWith("Africa/")||z.startsWith("Australia/"))
        z.substringAfterLast('/').let{if('_' !in it)add(it,6)}
    return found.values.toList()
}
private fun synthetic(n:Int)="Qzv"+('a'+n%26)+('a'+(n/26)%26)+('a'+(n/676)%26)
private fun oldBuild(model:TypingModel,provider:List<String>,imported:List<String>,publicNames:List<String>,shortcuts:Map<String,String>):PersonalWordsPrevious {
    // Exact previous Names.missing expression, followed by PersonalWords.newTo as in read().
    val missing=publicNames.filter{model.index(it.lowercase())<0}
    return PersonalWordsPrevious(model,provider+PersonalWordsPrevious.newTo(model,imported+missing),shortcuts,provider.size+shortcuts.size)
}
private fun newBuild(model:TypingModel,provider:List<String>,imported:List<String>,publicNames:List<String>,shortcuts:Map<String,String>)=
    PersonalWords(model,provider+PersonalWords.newTo(model,imported+publicNames),shortcuts,provider.size+shortcuts.size)
fun main(args:Array<String>){
    bean.isThreadAllocatedMemoryEnabled=true
    for(lang in listOf("en","es")){
        val model=TypingModel.file(File(args[0],"typing/$lang.hextm"),lang)
        val publicNames=names(lang)
        val known=(0 until model.words step (model.words/1200).coerceAtLeast(1)).take(1200).map(model::text)
        val unique=List(5000,::synthetic)
        val variants=listOf("Árbol","árbol","ÁRBOL","niño","NIÑO","O'Clock","o'clock","cafe\u0301","café","İstanbul","ıSTANBUL","x","foo-bar","a b","a’b","\ud800","\u0000")
        val provider=(unique.take(2200)+unique.take(2000).map{it.lowercase()}+unique.take(500).map{it.uppercase()}+variants+publicNames).take(5000)
        val imported=known+List(500){synthetic(it+3000)}+unique.take(600).map{it.uppercase()}+variants
        val shortcuts=linkedMapOf("qzsig" to "Synthetic signature","AbC" to "Exact phrase","abc" to "Latest phrase","x.y" to "Another test","ññ" to "Árbol sintético")
        val old=oldBuild(model,provider,imported,publicNames,shortcuts);val new=newBuild(model,provider,imported,publicNames,shortcuts)
        check(old.providerCount==new.providerCount&&old.isEmpty==new.isEmpty&&old.words==new.words&&old.size==new.size)
        check(PersonalWordsPrevious.newTo(model,imported+publicNames.filter{model.index(it.lowercase())<0})==PersonalWords.newTo(model,imported+publicNames))
        repeat(new.size){i->check(old.text(i)==new.text(i)&&old.length(i)==new.length(i))}
        val queries=(provider+imported+publicNames+unique+variants+listOf("qzsig","Qzsig","ABC","Abc","X.Y","x.y","ññ","ÑÑ","Synthetic signature")).distinct()
        var lookups=0;var completions=0;var branches=0
        for(q in queries)for(form in listOf(q,q.lowercase(),q.uppercase())){
            check(old.index(form)==new.index(form)&&old.owns(form)==new.owns(form)&&old.shortcut(form)==new.shortcut(form))
            lookups++
        }
        for(q in queries.filterIndexed{i,_->i%5==0})for(len in 0..minOf(5,q.length))for(limit in listOf(0,1,4,12)){
            val prefix=q.take(len)
            check(old.completions(prefix,limit)==new.completions(prefix,limit));completions++
        }
        for(q in listOf("qzsig","Qzsig","abc","ABC","x.y","ññ","ÑÑ","nope"))for(before in listOf(q,"word $q","($q","x$q","$q ")){
            check(old.replacement(before)==new.replacement(before))
        }
        fun trie(lo:Int,hi:Int,depth:Int){
            if(depth>4)return
            for(code in -1..model.alphabet){
                val a=old.child(lo,hi,depth,code);val b=new.child(lo,hi,depth,code);check(a==b);branches++
                if(a!=0L&&code>0)trie((a ushr 32).toInt(),a.toInt(),depth+1)
            }
        }
        trie(0,new.size,0)
        println("$lang public names=${publicNames.size}; synthetic provider=${provider.size}; import=${imported.size}; exact lexicon=${new.size}, lookups=$lookups completions=$completions child ranges=$branches, replacements/first spelling/shortcut collisions PASS")
        fun <T> repeated(n:Int,f:()->T,result:(T)->Int):Int{var nsum=0;repeat(n){nsum+=result(f())};return nsum}
        val count=20
        bench("$lang public name filter (immutable model)",100,{
            repeated(100,{PersonalWordsPrevious.newTo(model,imported+publicNames.filter{model.index(it.lowercase())<0})}){it.size}
        },{
            repeated(100,{PersonalWords.newTo(model,imported+publicNames)}){it.size}
        })
        bench("$lang unique lexicon constructor",count,{
            repeated(count,{PersonalWordsPrevious(model,unique,shortcuts,unique.size)}){it.size}
        },{
            repeated(count,{PersonalWords(model,unique,shortcuts,unique.size)}){it.size}
        })
        bench("$lang duplicate-heavy full synthetic construction",count,{
            repeated(count,{oldBuild(model,provider,imported,publicNames,shortcuts)}){it.size}
        },{
            repeated(count,{newBuild(model,provider,imported,publicNames,shortcuts)}){it.size}
        })
    }
    println("sink=$sink; host local lexicon construction only, no Android provider/package lookup, queue or device speed claim.")
}
