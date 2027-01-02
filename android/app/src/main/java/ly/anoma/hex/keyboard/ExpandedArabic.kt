package ly.anoma.hex.keyboard

/** Explicit Persian/Urdu literal key alternates, based on Unicode CLDR native
 * alphabet and keyboard-layout facts. Uses H4X's own held-key/editor route. */
internal object ExpandedArabic {
    const val HALF_SPACE = "\u200c"
    const val DIGITS = "۱۲۳۴۵۶۷۸۹۰"
    fun applies(code:String)=code=="fa"||code=="ur"
    fun halfSpaceHint(code:String,c:Char):Char?=if(code=="fa"&&c=='ه'||code=="ur"&&c=='ہ')'␣'else null
    fun display(value:String)=when(value){
        HALF_SPACE -> "␣"
        "َ","ِ","ُ","ً","ٍ","ٌ","ْ","ّ" -> "◌$value"
        else -> value
    }
    fun options(code:String,c:Char):List<String>{
        val more=when(code){
            "fa" -> when(c){
                'ا'->listOf("آ","أ","إ","ء","َ")
                'و'->listOf("ؤ","ُ","ٌ")
                'ی'->listOf("ي","ى","ئ","ِ","ٍ")
                'ه'->listOf("ۀ","ة",HALF_SPACE,"ْ","ّ")
                'ن'->listOf("ً")
                'ک'->listOf("ك")
                else->emptyList()
            }
            "ur" -> when(c){
                'ا'->listOf("آ","أ","إ","ء","َ")
                'ہ'->listOf("ۂ","ة",HALF_SPACE,"ْ","ّ")
                'ت'->listOf("ث","ٹ")
                'د'->listOf("ذ","ڈ")
                'ر'->listOf("ڑ")
                'ز'->listOf("ژ")
                'س'->listOf("ص","ض")
                'ط'->listOf("ظ")
                'ع'->listOf("غ")
                'ن'->listOf("ں","ً")
                'ی'->listOf("ي","ے","ِ","ٍ")
                'ے'->listOf("ۓ")
                'ئ'->listOf("ء")
                'و'->listOf("ؤ","ُ","ٌ")
                else->emptyList()
            }
            else->emptyList()
        }
        return if(more.isEmpty())emptyList()else listOf(c.toString())+more
    }
}
