package ly.anoma.hex.typing

// Production score and decoder use the actual immutable model, dictionary, layout
// and shifted-hand code. These are unrelated API shapes only; no swipe instantiated.
internal object TypingWord { const val MAX_LENGTH=32 }
internal data class Correction(val original:String,val replacement:String)
internal class SwipeReader(decoder:Any) { init { error("not used in tap replay") } }
