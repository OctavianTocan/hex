package ly.anoma.hex.own

/** The currently visible caption is renewed by actual changed words, not
 * repeated layout or unchanged partial results. The transcript itself is untouched. */
internal class CaptionLifetime {
    private var last=""
    private var shownAt=0L
    fun update(words:String,now:Long):Boolean{
        if(words==last)return false
        last=words;shownAt=now;return true
    }
    fun clear(){last="";shownAt=0L}
    val fadeAt get()=shownAt+HOLD_MS
    val expiresAt get()=fadeAt+FADE_MS
    fun text(now:Long)=last.takeIf{it.isNotEmpty()&&now<expiresAt}
    fun alpha(now:Long)=if(text(now)==null)0f else (1f-((now-fadeAt).coerceAtLeast(0L).toFloat()/FADE_MS)).coerceIn(0f,1f)
    companion object {
        const val HOLD_MS=3_000L
        const val FADE_MS=650L
    }
}
