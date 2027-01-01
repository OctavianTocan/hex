package ly.anoma.hex.own

// These interfaces compile unused contextual predictors only. The replay
// deliberately leaves habits and sentence null in both real model objects;
// any accidental use fails loudly rather than simulating a prediction.
internal class Habits(private val scorer:(Int,Int,Double)->Double={_,_,_->error("unused")}) {
    fun cost(previous:Int,word:Int,cost:Double):Double=scorer(previous,word,cost)
    fun next(previous:Int):List<Int> = error("unused")
    fun completions(prefix:String,previous:Int):List<Int> = error("unused")
}
internal class Sentence(private val scorer:(Int,Int,Double)->Double={_,_,_->error("unused")}) {
    class Strip(val ids:List<Int>,val ranking:WordBlend.Ranking,val baselineIds:List<Int>)
    fun cost(previous:Int,word:Int,cost:Double):Double=scorer(previous,word,cost)
    fun strip(previous:Int):Strip?=error("unused")
    fun next(previous:Int):List<Int> = error("unused")
    fun completions(range:Long,prefix:Int,previous:Int):List<Int> = error("unused")
}
internal object WordBlend {
    class Ranking(val baseline:Ranking?=null,val source:String="",val usesDownload:Boolean=false){
        fun cost(id:Int,base:Double):Double=error("unused")
    }
    fun alternatives(ordered:List<Pair<Int,Double>>,local:Int?):List<Int> = error("unused")
}
