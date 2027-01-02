package ly.anoma.hex.own

/** Fixed numeric phases of the original dictionary load interval, never
 * dictionary entries, provider/app identities or editor contents. */
internal enum class DictionaryLoadPhase(val field:String,val metric:String) {
    Queue("dictionaryQueueMs","dictionary_queue"),
    Personal("dictionaryPersonalMs","dictionary_personal"),
    Packs("dictionaryPackMs","dictionary_pack"),
    Finish("dictionaryFinishMs","dictionary_finish");

    fun value(details:Map<String,Long>)=details[field]?.takeIf{it>=0}
}
internal data class DictionaryLoadTiming(
    val enqueued:Long,val started:Long,val personalDone:Long,val packsDone:Long,val ended:Long
) {
    val total get()=ended-enqueued
    fun details(personalReader:Boolean,packCacheHit:Boolean?):Map<String,Long> = buildMap {
        put(DictionaryLoadPhase.Queue.field,(started-enqueued).coerceAtLeast(0))
        put(DictionaryLoadPhase.Personal.field,(personalDone-started).coerceAtLeast(0))
        put(DictionaryLoadPhase.Packs.field,(packsDone-personalDone).coerceAtLeast(0))
        put(DictionaryLoadPhase.Finish.field,(ended-packsDone).coerceAtLeast(0))
        put("personalReaderPresent",if(personalReader)1L else 0L)
        put("packReaderPresent",if(packCacheHit!=null)1L else 0L)
        // An absent reader is not a cache miss. The flag is the actual result
        // of the existing synchronized selection/language index lookup.
        if(packCacheHit!=null)put("packCacheHit",if(packCacheHit)1L else 0L)
    }
}
