package ly.anoma.hex.own

/** Finds a numeric fragment only when a nearby explicit label supports it.
 * Input is the existing bounded clipboard preview, never stored or sent by this helper. */
internal object CopyCode {
    private val number=Regex("""(?<![\w.,:/+-])\d{4,8}(?![\w:/-]|[.,]\d)""")
    private val label=Regex("""\b(?:verification\s+code|one[ -]time\s+(?:code|password|pin)|c[oó]digo\s+(?:de\s+verificaci[oó]n|de\s+un\s+solo\s+uso)|codice\s+di\s+verifica|otp|passcode|pin|verification|verify|code|c[oó]digo|codice|kode)\b""",RegexOption.IGNORE_CASE)
    private const val REACH=56
    fun candidates(text:String,blocked:List<IntRange>):List<String> {
        fun overlaps(range:IntRange)=blocked.any{it.first<=range.last&&range.first<=it.last}
        val numbers=number.findAll(text).filterNot{overlaps(it.range)}.toList()
        if(numbers.isEmpty())return emptyList()
        val labels=label.findAll(text).filterNot{overlaps(it.range)}.toList()
        if(labels.isEmpty())return emptyList()
        data class Choice(val text:String,val distance:Int,val start:Int)
        val choices=ArrayList<Choice>()
        for(cue in labels){
            // Pair each label with its nearest number, not every number in a
            // receipt/message which happens to contain the word "code".
            var low=0;var high=numbers.size
            while(low<high){val mid=(low+high)/2;if(numbers[mid].range.first<cue.range.first)low=mid+1 else high=mid}
            var best:Choice?=null
            for(index in low-1..low){
                val value=numbers.getOrNull(index)?:continue
                val before=value.range.last<cue.range.first
                val from=if(before)value.range.last+1 else cue.range.last+1
                val to=if(before)cue.range.first else value.range.first
                if(to<from||to-from>REACH)continue
                if(text.substring(from,to).count{it=='\n'}>1)continue
                val score=to-from+(if(before)3 else 0)
                if(best==null||score<best.distance)best=Choice(value.value,score,value.range.first)
            }
            best?.let(choices::add)
        }
        return choices.sortedWith(compareBy<Choice>{it.distance}.thenBy{it.start}).map{it.text}.distinct().take(2)
    }
}
