package ly.anoma.hex.keyboard

import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.random.Random
import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.speech.VocabularyPacks
import ly.anoma.hex.speech.VocabularyPacksPrevious

/** Exact before/after production membership and diagnostic state machines,
 * public packaged terms plus deterministic synthetic Unicode/consent events.
 * No personal spelling, audio, Android editor or network access. */
private data class Attribution(val ids:List<String>,val groups:List<String>)
private typealias Old=VocabularyPacksPrevious.TypingTerms
private typealias New=VocabularyPacks.TypingTerms
private fun oldAttribution(term:String,indexes:List<Old>)=Attribution(
    indexes.flatMap{it.sourcePacks(term)}.distinct().take(12),
    indexes.flatMap{it.sourceGroups(term)}.distinct().take(12))
private fun newAttribution(term:String,one:New?,two:New?):Attribution {
    val a=one?.sourcePacks(term).orEmpty();val b=two?.sourcePacks(term).orEmpty()
    return Attribution(VocabularyPacks.mergeSources(a,b),
        VocabularyPacks.mergeSources(one?.groupsForSources(a).orEmpty(),two?.groupsForSources(b).orEmpty()))
}
private val bean=ManagementFactory.getThreadMXBean() as ThreadMXBean
private val thread=Thread.currentThread().threadId()
private var sink=0L
private fun alloc()=bean.getThreadAllocatedBytes(thread)
private fun bench(label:String,n:Int,old:()->Int,new:()->Int){
    fun once(f:()->Int):Pair<Double,Double>{
        val a=alloc();val t=System.nanoTime();sink+=f();return (System.nanoTime()-t).toDouble()/n to (alloc()-a).toDouble()/n
    }
    repeat(10){once(old);once(new)}
    val a=ArrayList<Pair<Double,Double>>();val b=ArrayList<Pair<Double,Double>>()
    repeat(9){if(it%2==0){a+=once(old);b+=once(new)}else{b+=once(new);a+=once(old)}}
    fun med(x:List<Double>)=x.sorted()[x.size/2].roundToLong()
    println("$label n=$n old/new ns/op ${med(a.map{it.first})}/${med(b.map{it.first})}; bytes/op ${med(a.map{it.second})}/${med(b.map{it.second})}")
    println("  individual ns/op old=${a.map{it.first.roundToLong()}} new=${b.map{it.first.roundToLong()}}")
}
private data class Event(val task:String,val result:String,val lang:String,val ms:Long,val details:Map<String,Long>)
private data class Result(val events:List<Event>,val oldCalls:Int,val newCalls:Int,val slots:List<Triple<Int,Int,Boolean>>)
private fun episodes(seed:Int,term:String,oldIndexes:List<Old>,one:New?,two:New?):Result{
    val r=Random(seed);val session=KeyboardStats.Session();var allowed:KeyboardStats.Session?=session
    var clock=100L
    val a=ArrayList<Event>();val b=ArrayList<Event>();var oldCalls=0;var newCalls=0
    val before=PackStripMeasurementPrevious(1,session,null,7,100,{clock},{allowed}){t,x,l,m,d->a.add(Event(t,x,l,m,d))}
    val after=PackStripMeasurement(1,session,null,7,100,{clock},{allowed}){t,x,l,m,d->b.add(Event(t,x,l,m,d))}
    val slots=ArrayList<Triple<Int,Int,Boolean>>()
    before.settingsAge(3);after.settingsAge(3)
    repeat(20){i->
        clock++
        when(r.nextInt(7)){
            0->{val d=mapOf("prefixMatches" to r.nextInt(20).toLong());before.query("en","early",d);after.query("en","early",d)}
            1,2,3->{
                val changed=r.nextBoolean();val size=r.nextInt(5)
                val kinds=List(size){when(r.nextInt(4)){0->null;1->"Typed";2->"Fix";else->"Word"}}
                fun values()=kinds.map{kind->kind?.let{ if(it=="Word")oldAttribution(term,oldIndexes)else Attribution(emptyList(),emptyList())}}
                oldCalls++;before.publish(values().mapIndexed{n,it->it?.let{PackStripMeasurementPrevious.Source(kinds[n]!!,kinds[n]=="Word",it.ids,it.groups)}},changed)
                after.publish(changed){newCalls++;kinds.map{kind->kind?.let{val v=if(it=="Word")newAttribution(term,one,two)else Attribution(emptyList(),emptyList());PackStripMeasurement.Source(it,it=="Word",v.ids,v.groups)}}}
            }
            4->{val at=r.nextInt(1,5);val x=before.slot(at);val y=after.slot(at);check((x==null)==(y==null));x?.draw();y?.draw();check(x?.drawn==y?.drawn)}
            5->{if(i>13){val at=r.nextInt(1,4);val confirm=r.nextBoolean();before.slot(at)?.let{before.pick(it,confirm)};after.slot(at)?.let{after.pick(it,confirm)}}}
            else->{if(i>12&&r.nextBoolean())allowed=null}
        }
        check(before.offeredCount()==after.offeredCount()&&before.drawnCount()==after.drawnCount()&&before.finished==after.finished)
        slots.add(Triple(before.offeredCount(),before.drawnCount(),before.finished))
    }
    before.finish("edited");after.finish("edited"); check(a==b){"event parity failed seed=$seed"}
    check(a.none{e->e.details.keys.any{it.contains(term)} })
    return Result(a,oldCalls,newCalls,slots)
}
fun main(args:Array<String>){
    check(bean.isThreadAllocatedMemorySupported);bean.isThreadAllocatedMemoryEnabled=true
    val asset=File(args[0]);val old=asset.useLines{VocabularyPacksPrevious.parse(it)};val new=asset.useLines{VocabularyPacks.parse(it)}
    val enOld=Old(old.filter{it.speaks("en")});val esOld=Old(old.filter{it.speaks("es")})
    val en=New(new.filter{it.speaks("en")});val es=New(new.filter{it.speaks("es")})
    val raw=new.flatMap{it.terms}.distinct()
    val forms=raw.flatMap{listOf(it,it.lowercase(Locale.ROOT),it.uppercase(Locale.ROOT))}.distinct()+
        listOf("", "not present", "İ", "ı", "I", "i", "cafe\u0301", "café", "a’b", "a'b", "\ud800")
    val pairs=listOf(Triple(listOf(enOld),en,null),Triple(listOf(esOld),es,null),Triple(listOf(enOld,esOld),en,es),Triple(listOf(esOld,enOld),es,en))
    var cases=0
    for((oldIndexes,one,two)in pairs)for(term in forms){
        check(oldAttribution(term,oldIndexes)==newAttribution(term,one,two)){"public membership mismatch"}
        cases++
    }
    // More than twelve unique IDs and secondary groups contributing despite
    // the cross-language ID cap; duplicate IDs, unsafe and Unicode group names.
    val term="ZyxAlpha"
    val oldSynthetic=(0 until 24).map{n->VocabularyPacksPrevious.Pack("k%02d".format(n),"en",if(n%3==0)"Ünicode Group" else "group $n","test",emptySet(),listOf(term,term.lowercase()),emptyList())}
    val newSynthetic=(0 until 24).map{n->VocabularyPacks.Pack("k%02d".format(n),"en",if(n%3==0)"Ünicode Group" else "group $n","test",emptySet(),listOf(term,term.lowercase()),emptyList())}
    val ox=Old(oldSynthetic.take(14));val oy=Old(oldSynthetic.drop(6));val nx=New(newSynthetic.take(14));val ny=New(newSynthetic.drop(6))
    for(value in listOf(term,term.uppercase(),term.lowercase(),"ZyxBeta")){
        check(oldAttribution(value,listOf(ox,oy))==newAttribution(value,nx,ny))
        check(oldAttribution(value,listOf(oy,ox))==newAttribution(value,ny,nx));cases+=2
    }
    check(nx.sourcePacks(term).size==12);check(oldAttribution(term,listOf(ox,oy)).groups.any{it=="group_16"})
    val r=Random(72)
    repeat(10000){
        val a=List(r.nextInt(13)){"g"+r.nextInt(20)}.distinct();val b=List(r.nextInt(13)){"g"+r.nextInt(20)}.distinct()
        check((a+b).distinct().take(12)==VocabularyPacks.mergeSources(a,b))
    }
    var oldCalls=0;var newCalls=0;var eventCount=0
    repeat(1200){seed->val result=episodes(seed,term,listOf(ox,oy),nx,ny);oldCalls+=result.oldCalls;newCalls+=result.newCalls;eventCount+=result.events.size}
    check(newCalls<oldCalls)
    // The existing eager source builder could observe consent revocation
    // before publish. The candidate must recheck after evaluating a genuinely
    // changed source builder, without publishing anything for that session.
    val revokeSession=KeyboardStats.Session()
    var oldConsent:KeyboardStats.Session?=revokeSession;var newConsent:KeyboardStats.Session?=revokeSession
    val beforeRevoke=PackStripMeasurementPrevious(1,revokeSession,null,1,100,{101},{oldConsent}){_,_,_,_,_->error("revoked old emit")}
    val afterRevoke=PackStripMeasurement(1,revokeSession,null,1,100,{101},{newConsent}){_,_,_,_,_->error("revoked new emit")}
    val oldValue=listOf(PackStripMeasurementPrevious.Source("Word",true,listOf("lab"),listOf("group")))
    oldConsent=null;beforeRevoke.publish(oldValue,true)
    afterRevoke.publish(true){newConsent=null;listOf(PackStripMeasurement.Source("Word",true,listOf("lab"),listOf("group")))}
    check(beforeRevoke.offeredCount()==0&&afterRevoke.offeredCount()==0)
    beforeRevoke.finish("edited");afterRevoke.finish("edited")
    println("Revoke during attribution: old/new zero offered slots and no emitted events.")
    println("Exact production attribution parity $cases public/synthetic language-form cases; 10000 merge/cap cases; 1200 diagnostic episodes / $eventCount exact emitted events, old/new source builds $oldCalls/$newCalls. All event maps and terminal/drawn/consent states identical.")
    val sample=forms.filter{enOld.sourcePacks(it).isNotEmpty()||esOld.sourcePacks(it).isNotEmpty()}.filterIndexed{i,_->i%3==0}.take(1800)
    val missing=List(1800){"xxzzmissing"+it}
    for((label,items)in listOf("EN/ES public membership" to sample,"EN/ES membership misses" to missing)){
        val times=20
        bench(label,items.size*times,{
            var total=0;repeat(times){for(item in items){val v=oldAttribution(item,listOf(enOld,esOld));total+=v.ids.size+v.groups.size}};total
        },{
            var total=0;repeat(times){for(item in items){val v=newAttribution(item,en,es);total+=v.ids.size+v.groups.size}};total
        })
    }
    val session=KeyboardStats.Session()
    val before=PackStripMeasurementPrevious(1,session,null,1,100,{101},{session}){_,_,_,_,_->}
    val after=PackStripMeasurement(1,session,null,1,100,{101},{session}){_,_,_,_,_->}
    val repeated=sample.first()
    fun oldSource()=oldAttribution(repeated,listOf(enOld,esOld)).let{PackStripMeasurementPrevious.Source("Word",true,it.ids,it.groups)}
    fun newSource()=newAttribution(repeated,en,es).let{PackStripMeasurement.Source("Word",true,it.ids,it.groups)}
    before.publish(listOf(oldSource(),oldSource(),null),true);after.publish(true){listOf(newSource(),newSource(),null)}
    bench("unchanged actual publication",30000,{
        repeat(30000){before.publish(listOf(oldSource(),oldSource(),null),false)};before.offeredCount()
    },{
        repeat(30000){after.publish(false){listOf(newSource(),newSource(),null)}};after.offeredCount()
    })
    println("sink=$sink; host component only; no real editor or phone latency claim.")
}
