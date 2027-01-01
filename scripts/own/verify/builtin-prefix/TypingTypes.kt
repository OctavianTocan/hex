package ly.anoma.hex.typing

// Production TypingModel only uses this interface and the 32-character bound.
// Real model loading, output restrictions, ranking, cache and asset parsing are
// compiled directly. No editor or Android UI is instantiated by this replay.
internal interface Lexicon {
    val size:Int
    fun length(word:Int):Int
    fun child(lo:Int,hi:Int,depth:Int,code:Int):Long
}
internal object TypingWord { const val MAX_LENGTH=32 }
