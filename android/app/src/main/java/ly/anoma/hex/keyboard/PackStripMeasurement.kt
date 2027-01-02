package ly.anoma.hex.keyboard

import ly.anoma.hex.own.KeyboardStats
import ly.anoma.hex.own.PredictionSettings

/** One local, text-free prefix episode. A proposal is not an impression; an actual
 * renderer must acknowledge each slot separately. Repeated draws and equal
 * publications cannot inflate the count. All values are fixed categories or
 * numbers; the only identity is the existing process-random diagnostic episode. */
internal class PackStripMeasurement(
    val revision:Int, val session:KeyboardStats.Session, private val settings:PredictionSettings?,
    val id:Long=KeyboardStats.id(),private val began:Long=KeyboardStats.now(),
    private val now:()->Long=KeyboardStats::now,
    private val currentConsent:()->KeyboardStats.Session?={KeyboardStats.consent},
    private val emit:(String,String,String,Long,Map<String,Long>)->Unit={task,result,language,ms,details->
        KeyboardStats.event(session,task,if(task=="Vocabulary prefix")"built-in packs" else "local suggestions",result,ms,
            language=language,id=id,details=details,settings=settings)
    }
) {
    data class Source(val kind:String,val pack:Boolean,val packIds:List<String>,val groups:List<String>)
    class Slot internal constructor(val owner:PackStripMeasurement,val position:Int,val publication:Int,val source:Source){
        var drawn=false;private set
        fun draw(){if(!drawn&&owner.draw(this))drawn=true}
    }
    private val queries=LinkedHashMap<Pair<String,String>,Map<String,Long>>()
    private var queryCalls=0L
    private var publication=0
    private var current=emptyList<Slot?>()
    private val counts=LinkedHashMap<String,Long>()
    fun settingsAge(ms:Long){if(eligible())counts["settingsSampleAgeMs"]=ms.coerceAtLeast(0)}
    fun discard(){finished=true;queries.clear();current=emptyList();counts.clear()}
    var finished=false;private set
    private fun add(key:String,n:Long=1){counts[key]=(counts[key]?:0)+n}
    private fun pack(source:Source,stage:String){
        for(id in source.packIds.distinct().take(12))if(SAFE_ID.matches(id))add("pack_${id}_$stage")
        for(group in source.groups.distinct().take(12))if(SAFE_ID.matches(group))add("group_${group}_$stage")
    }
    private fun eligible()=!finished&&session===currentConsent()
    fun query(language:String,pass:String,details:Map<String,Long>){
        if(!eligible())return
        queryCalls++
        // At most an early and a settled pass per two active decoder languages;
        // store only the latest observation of each, not large repeated maps.
        if(queries.size<4||(language to pass) in queries)queries[language to pass]=details
    }
    fun publish(changed:Boolean,sources:()->List<Source?>){
        if(!eligible()||current.isNotEmpty()&&!changed)return
        val offered=sources()
        // The old eager caller resolved sources before checking consent.
        // Preserve that final check even though unchanged/revoked offers now skip it.
        if(!eligible()||current.isNotEmpty()&&!changed)return
        publication++
        current=offered.take(3).mapIndexed{index,source->source?.let{
            add("offeredSlots");if(it.pack)add("offeredPackSlots")
            add("offered_${it.kind}");pack(it,"offered_slot")
            Slot(this,index+1,publication,it)
        }}
        add("publications")
    }
    fun slot(position:Int)=current.getOrNull(position-1).takeIf{eligible()}
    fun offeredCount()=current.count{it!=null}
    fun drawnCount()=current.count{it?.drawn==true}
    private fun draw(slot:Slot):Boolean{
        if(!eligible()||slot.owner!==this||current.getOrNull(slot.position-1)!==slot)return false
        add("drawnSlots");if(slot.source.pack)add("drawnPackSlots")
        add("drawn_${slot.source.kind}");pack(slot.source,"drawn_slot")
        if("firstDrawMs" !in counts)add("firstDrawMs",(now()-began).coerceAtLeast(0))
        return true
    }
    fun pick(slot:Slot,confirmed:Boolean){
        if(!eligible()||slot.owner!==this)return
        add("pickedSlots");add("pickedRank${slot.position}")
        if(slot.drawn)add("pickedDrawn")
        if(confirmed){add("acceptedSlots");if(slot.source.pack)add("acceptedPackSlots");pack(slot.source,"accepted_slot")}
        else add("unconfirmedSlots")
        finish(if(confirmed)"picked" else "pick unconfirmed")
    }
    fun finish(reason:String){
        if(finished)return
        finished=true
        if(session!==currentConsent()){discard();return}
        for((key,details)in queries)emit("Vocabulary prefix",key.second,key.first,-1,details.toMap())
        add("queryCalls",queryCalls);add("queryPasses",queries.size.toLong())
        emit("Vocabulary strip",reason,"",now()-began,counts.toMap())
        queries.clear();current=emptyList();counts.clear()
    }
    companion object {private val SAFE_ID=Regex("[a-z0-9_]{1,48}")}
}
