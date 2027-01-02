package ly.anoma.hex.own

/** One full family in the primary list; each GGUF remains a separate exact
 * pin, download and optional backup selection. Nano is intentionally separate. */
internal object CohereVariants {
    const val original="CohereTranscribe2"
    data class Member(val id:String,val quant:String)
    val members=listOf(
        Member("CohereTranscribe2Q4KM","Q4_K_M"),
        Member("CohereTranscribe2Q5KM","Q5_K_M"),
        Member("CohereTranscribe2Mixed","Q8_0 / FFN Q4_K"),
        Member("CohereTranscribe2Q6K","Q6_K"),
        Member(original,"Q8_0"),
    )
    fun member(id:String)=members.firstOrNull{it.id==id}
    fun additional(id:String)=id!=original&&member(id)!=null
    fun full(all:List<Model>)=members.mapNotNull{m->all.firstOrNull{it.id==m.id}}
}
