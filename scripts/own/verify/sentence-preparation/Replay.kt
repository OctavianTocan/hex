package ly.anoma.hex.own

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random
import ly.anoma.hex.typing.TypingModel

/** Actual baseline methods extracted from Sentence.kt, actual candidate helper,
 * shipped English SentenceNet and immutable lexicon. No personal text/model
 * download, no external inference, no device. */
private val word=Regex("\\p{L}[\\p{L}'’]*").toPattern()
private val bean=ManagementFactory.getThreadMXBean() as ThreadMXBean
private val thread=Thread.currentThread().threadId()
private var sink=0L
private fun bench(name:String,count:Int,old:()->Int,new:()->Int){
    fun once(f:()->Int):Pair<Double,Double>{
        val a=bean.getThreadAllocatedBytes(thread);val t=System.nanoTime();sink+=f()
        return (System.nanoTime()-t).toDouble()/count to (bean.getThreadAllocatedBytes(thread)-a).toDouble()/count
    }
    repeat(10){once(old);once(new)}
    val a=ArrayList<Pair<Double,Double>>();val b=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){a+=once(old);b+=once(new)}else{b+=once(new);a+=once(old)}}
    fun med(x:List<Double>)=x.sorted()[x.size/2].roundToLong()
    println("$name calls/round=$count old/new ns/op ${med(a.map{it.first})}/${med(b.map{it.first})}; bytes/op ${med(a.map{it.second})}/${med(b.map{it.second})}")
    println("  individual ns/op old=${a.map{it.first.roundToLong()}} new=${b.map{it.first.roundToLong()}}")
}
private fun same(a:IntArray?,b:IntArray?)=if(a==null)b==null else b!=null&&a.contentEquals(b)
private fun bits(a:FloatArray,b:FloatArray)=a.size==b.size&&a.indices.all{a[it].toRawBits()==b[it].toRawBits()}
fun main(args:Array<String>){
    bean.isThreadAllocatedMemoryEnabled=true
    val assets=File(args[0]);val vocab=File(assets,"nets/sentence.txt").readLines().filter(String::isNotEmpty)
    check(vocab.size==SentenceNet.WORDS)
    val numbers=HashMap<String,Int>(vocab.size*2).apply{
        vocab.forEachIndexed{i,v->put(v,i)};vocab.forEachIndexed{i,v->putIfAbsent(v.lowercase(),i)}
    }
    val rng=Random(72)
    val exotic=listOf("","'","’","a","I","I'm","I’m","Árbol","niño","İstanbul","ß","𐐀","𐐨","a\u0301","\ud800","\udc00","😀","42","a'","a’’","’b","中","देव","a\u00a0b")
    val separators=listOf(" ","\t","\u00a0","-","—","!","?","\n",".","  ","/","😀",",","\r")
    val contexts=ArrayList<String>()
    contexts+=listOf("","  ","!","hello.","Hello. I’m here","one two three! four five","it's","I’m","..\n","a\r\nb","ok?","😀","a\\b","a.𐐀’bc","a\u0301 b")
    for(e in exotic)for(sep in separators)contexts+=e+sep+e+sep+"I’m here"+sep+e
    repeat(24000){
        val n=rng.nextInt(0,55)
        contexts+=buildString{
            repeat(n){
                if(it>0)append(if(rng.nextInt(4)==0)separators.random(rng)else " ")
                val v=if(rng.nextInt(4)==0)exotic.random(rng)else vocab.random(rng)
                append(if(rng.nextInt(5)==0)v.uppercase(Locale.ROOT)else v)
            }
        }
    }
    for(text in contexts)check(same(previousIds(text,numbers),SentencePreparation.lastIds(text,numbers,word))){"token ID parity"}
    println("${contexts.size} actual previous/candidate ID results exactly equal, case, punctuation, curly apostrophes, Unicode and malformed inputs")
    val special=floatArrayOf(-0f,0f,-1f,0.2f,1f,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY,Float.NaN)
    var topCases=0;var callbackCases=0
    repeat(16000){
        val size=rng.nextInt(0,100);val a=FloatArray(size){if(rng.nextInt(2)==0)special.random(rng)else rng.nextFloat()}
        val start=rng.nextInt(0,size+1);val end=rng.nextInt(start,size+1);val range=start until end
        for(k in listOf(2,6,8)){
            val before=ArrayList<Int>();val after=ArrayList<Int>()
            val x=previousBest(a,k,range){before.add(it);it%3!=0}
            val y=SentencePreparation.best(a,k,range){after.add(it);it%3!=0}
            check(x==y&&before==after);topCases++;callbackCases+=before.size
        }
    }
    // Exhaustive short tie/nonfinite sequences; always compare actual original
    // strict insertion, including when a full list discards a late NaN.
    for(code in 0 until 8*8*8*8*8){
        var n=code;val a=FloatArray(5){special[n%8].also{n/=8}}
        for(k in 1..5){check(previousBest(a,k,a.indices)==SentencePreparation.best(a,k,a.indices));topCases++}
    }
    println("$topCases actual rank comparisons, $callbackCases exact predicate calls/order, signed zero, NaN, infinities, ties and filtered/empty ranges")
    val model=TypingModel.file(File(assets,"typing/en.hextm"),"en")
    val known=IntArray(vocab.size){model.index(vocab[it].lowercase())}
    val net=SentenceNet(File(assets,"nets/sentence.f16").readBytes())
    fun project(chances:FloatArray):FloatArray{
        val out=FloatArray(model.words)
        for(i in chances.indices)if(known[i]>=0)out[known[i]]+=chances[i]
        return out
    }
    val actual=contexts.filter{previousIds(it,numbers)!=null}.filterIndexed{i,_->i%807==0}.take(24)
    val distributions=actual.map{text->
        val old=previousIds(text,numbers)!!;val new=SentencePreparation.lastIds(text,numbers,word)!!
        val x=net.next(old);val y=net.next(new)
        check(bits(x,y));val px=project(x);val py=project(y);check(bits(px,py))
        check(previousBest(px,8,px.indices)==SentencePreparation.best(py,8,py.indices))
        check(previousBest(px,6,100 until 1000){model.length(it)>3}==SentencePreparation.best(py,6,100 until 1000){model.length(it)>3})
        py
    }
    check(distributions.size==24)
    println("Actual shipped SentenceNet probability bits ${distributions.size*vocab.size}, projected dictionary probability bits ${distributions.size*model.words}, top-k results exact for ${distributions.size} contexts")
    val short=(0 until 1200).map{n->(0 until (n%16+1)).joinToString(" "){vocab[(n*37+it*53)%vocab.size]}}
    val long=(0 until 1200).map{n->(0 until (n%72+36)).joinToString(" "){vocab[(n*41+it*17)%vocab.size]}}
    for((label,cases)in listOf("Context short (1–16 tokens)" to short,"Context long (36–107 tokens)" to long)){
        val times=12
        bench(label,cases.size*times,{
            var sum=0;repeat(times){for(c in cases)sum+=previousIds(c,numbers)?.size?:0};sum
        },{
            var sum=0;repeat(times){for(c in cases)sum+=SentencePreparation.lastIds(c,numbers,word)?.size?:0};sum
        })
    }
    val times=8
    bench("Actual projected full top-eight",distributions.size*times,{
        var sum=0;repeat(times){for(a in distributions)sum+=previousBest(a,8,a.indices).sum()};sum
    },{
        var sum=0;repeat(times){for(a in distributions)sum+=SentencePreparation.best(a,8,a.indices).sum()};sum
    })
    val narrow=80
    bench("Actual projected range top-six",distributions.size*narrow,{
        var sum=0;repeat(narrow){for(a in distributions)sum+=previousBest(a,6,100 until 1000){model.length(it)>3}.sum()};sum
    },{
        var sum=0;repeat(narrow){for(a in distributions)sum+=SentencePreparation.best(a,6,100 until 1000){model.length(it)>3}.sum()};sum
    })
    println("sink=$sink; latency is the measured local token preparation/top-k only, not the complete network/phone/downloaded model or queue.")
}
