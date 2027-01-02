package ly.anoma.hex.keyboard

/** Native phone-sized groupings of Unicode abugida letters, independent vowels,
 * dependent signs and consonant pairs. These are H4X's own native layouts, not
 * a copy of a physical keyboard or a phonetic transliteration dictionary. */
internal object ExpandedIndic {
    private class Script(val rows:List<String>,val digits:String,pairs:String,val extra:Map<Char,List<String>>){
        private val keys=rows.joinToString("")
        private val pairList=pairs.split(' ')
        val alternate=pairList.associate{require(it.length==2);it[0] to it[1]}
        init {
            require(rows.size==3&&rows.all{it.length in 7..12}&&keys.toSet().size==keys.length)
            require(digits.length==10&&digits.toSet().size==10)
            require(alternate.size==pairList.size&&alternate.keys.all{it in keys}&&alternate.values.toSet().size==alternate.size)
            require(extra.keys.all{it in keys})
        }
        val unshifted=alternate.entries.associate{(base,other)->other to base}
        fun shifted(c:Char)=alternate[c]?:c
        fun options(c:Char):List<String>{
            val base=unshifted[c]?:c
            val all=(listOf(c.toString(),base.toString(),shifted(base).toString())+extra[base].orEmpty()).distinct()
            return all.takeIf{it.size>1}.orEmpty()
        }
    }
    const val DIGITS = "१२३४५६७८९०" // Devanagari; each other script owns its own native digits.
    private val devanagari=Script(listOf("अािीुूेैोौृ्", "कगचजटडतदनपब", "मयरलवशसहं"),DIGITS,
        "ाआ िइ ीई ुउ ूऊ ेए ैऐ ोओ ौऔ ृऋ ़् कख गघ चछ जझ टठ डढ तथ दध नण पफ बभ रऱ लळ शष ंँ",
        mapOf('अ' to listOf("ऑ","ऍ","ॐ"), 'ा' to listOf("आ","ॉ","ऑ"), 'े' to listOf("ए","ॅ","ऍ"),
            'ृ' to listOf("ऋ","ॄ","ॠ","ॢ","ऌ"), '्' to listOf("़","\u200d","\u200c"),
            'क' to listOf("क़","ख़","क्ष"), 'ग' to listOf("ङ","ग़"), 'ज' to listOf("ञ","ज़","ज्ञ"),
            'ड' to listOf("ड़","ढ़"), 'त' to listOf("त्र"), 'प' to listOf("फ़"), 'य' to listOf("य़"),
            'र' to listOf("ऱ"), 'ल' to listOf("ळ"), 'श' to listOf("श्र"), 'ं' to listOf("ः","ऽ")))
    private val scripts=mapOf("hi" to devanagari,"mr" to devanagari,"ne" to devanagari,
        "bn" to Script(listOf("অািীুূেৈোৌৃ্", "কগচজটডতদনপব", "মযরলশসহংৎ"),"১২৩৪৫৬৭৮৯০",
            "াআ িই ীঈ ুউ ূঊ েএ ৈঐ োও ৌঔ ৃঋ ়্ কখ গঘ চছ জঝ টঠ ডঢ তথ দধ নণ পফ বভ শষ ংঁ",
            mapOf('অ' to listOf("ঌ","ৠ"),'ৃ' to listOf("ৄ","ৢ","ঌ"),'্' to listOf("়","\u200d","\u200c","॥"),
                'গ' to listOf("ঙ"),'জ' to listOf("ঞ","জ্ঞ"),'ক' to listOf("ক্ষ"),'ড' to listOf("ড়","ঢ়"),
                'য' to listOf("য়"),'ত' to listOf("ত্র"),'শ' to listOf("শ্র"),'ং' to listOf("ঃ"))),
        "gu" to Script(listOf("અાિીુૂેૈોૌૃ્", "કગચજટડતદનપબ", "મયરલવશસહં"),"૧૨૩૪૫૬૭૮૯૦",
            "ાઆ િઇ ીઈ ુઉ ૂઊ ેએ ૈઐ ોઓ ૌઔ ૃઋ ઼્ કખ ગઘ ચછ જઝ ટઠ ડઢ તથ દધ નણ પફ બભ લળ શષ ંઁ",
            mapOf('અ' to listOf("ઑ","ઍ","ૐ"),'ા' to listOf("ૉ","ઑ"),'ે' to listOf("ૅ","ઍ"),'ૃ' to listOf("ૄ","ૠ","ૢ","ઌ"),
                '્' to listOf("઼","\u200d","\u200c","।"),'ક' to listOf("ક્ષ"),'ગ' to listOf("ઙ"),'જ' to listOf("ઞ","જ્ઞ"),
                'ત' to listOf("ત્ર"),'શ' to listOf("શ્ર"),'ં' to listOf("ઃ","ઽ"))),
        "pa" to Script(listOf("ਅਾਿੀੁੂੇੈੋੌ੍ੰ", "ਕਗਚਜਟਡਤਦਨਪਬ", "ਮਯਰਲਵਸਹੜਂ"),"੧੨੩੪੫੬੭੮੯੦",
            "ਾਆ ਿਇ ੀਈ ੁਉ ੂਊ ੇਏ ੈਐ ੋਓ ੌਔ ਼੍ ੰੱ ਕਖ ਗਘ ਚਛ ਜਝ ਟਠ ਡਢ ਤਥ ਦਧ ਨਣ ਪਫ ਬਭ ਲਲ਼ ਸਸ਼",
            mapOf('ਅ' to listOf("ੳ","ੲ","ੴ"),'ਿ' to listOf("ੲ"),'ੁ' to listOf("ੳ"),'੍' to listOf("਼","\u200d","\u200c","॥"),
                'ਕ' to listOf("ਖ਼"),'ਗ' to listOf("ਙ","ਗ਼"),'ਜ' to listOf("ਞ","ਜ਼"),'ਪ' to listOf("ਫ਼"),'ਸ' to listOf("ਸ਼"),
                'ਂ' to listOf("ੱ","ਃ"))),
        "ta" to Script(listOf("அாிீுூெேைொோௌ", "கஙசஞடணதநபமய", "ரலவழளறன்ஃ"),"௧௨௩௪௫௬௭௮௯௦",
            "ாஆ ிஇ ீஈ ுஉ ூஊ ெஎ ேஏ ைஐ ொஒ ோஓ ௌஔ சஜ",
            mapOf('க' to listOf("ஹ","க்ஷ"),'ச' to listOf("ஜ","ஷ","ஸ","ஸ்ரீ"),'ஃ' to listOf("்"),'்' to listOf("\u200d","\u200c","।","॥"))),
        "te" to Script(listOf("అాిీుూెేైొోౌ", "కగచజటడతదనపబ", "మయరలవశసహ్ం"),"౧౨౩౪౫౬౭౮౯౦",
            "ాఆ ిఇ ీఈ ుఉ ూఊ ెఎ ేఏ ైఐ ొఒ ోఓ ౌఔ కఖ గఘ చఛ జఝ టఠ డఢ తథ దధ నణ పఫ బభ లళ శష ంఁ",
            mapOf('అ' to listOf("ఋ","ౠ","ఌ"),'ు' to listOf("ృ","ౄ","ౢ"),'్' to listOf("\u200d","\u200c","।"),
                'క' to listOf("క్ష"),'గ' to listOf("ఙ"),'జ' to listOf("ఞ","జ్ఞ"),'ర' to listOf("ఱ"),'ం' to listOf("ః"))),
        "kn" to Script(listOf("ಅಾಿೀುೂೆೇೈೊೋೌ", "ಕಗಚಜಟಡತದನಪಬ", "ಮಯರಲವಶಸಹ್ಂ"),"೧೨೩೪೫೬೭೮೯೦",
            "ಾಆ ಿಇ ೀಈ ುಉ ೂಊ ೆಎ ೇಏ ೈಐ ೊಒ ೋಓ ೌಔ ಕಖ ಗಘ ಚಛ ಜಝ ಟಠ ಡಢ ತಥ ದಧ ನಣ ಪಫ ಬಭ ಲಳ ಶಷ",
            mapOf('ಅ' to listOf("ಋ","ೠ","ಌ"),'ು' to listOf("ೃ","ೄ","ೢ"),'್' to listOf("\u200d","\u200c","।"),
                'ಕ' to listOf("ಕ್ಷ"),'ಗ' to listOf("ಙ"),'ಜ' to listOf("ಞ","ಜ್ಞ"),'ಂ' to listOf("ಃ","ಁ"))),
        "ml" to Script(listOf("അാിീുൂെേൈൊോൗ", "കഗചജടഡതദനപബ", "മയരലവശസഹ്ം"),"൧൨൩൪൫൬൭൮൯൦",
            "ാആ ിഇ ീഈ ുഉ ൂഊ െഎ േഏ ൈഐ ൊഒ ോഓ ൗഔ കഖ ഗഘ ചഛ ജഝ ടഠ ഡഢ തഥ ദധ നണ പഫ ബഭ ലള ശഷ",
            mapOf('അ' to listOf("ഋ","ൠ","ഌ"),'ു' to listOf("ൃ","ൄ","ൢ"),'ൗ' to listOf("ൌ"),'്' to listOf("\u200d","\u200c","।"),
                'ക' to listOf("ക്ഷ","ൿ"),'ഗ' to listOf("ങ"),'ജ' to listOf("ഞ","ജ്ഞ"),'ന' to listOf("ൻ","ൺ","ൻ്റ"),
                'ര' to listOf("റ","ർ"),'ല' to listOf("ഴ","ൽ","ൾ"),'ം' to listOf("ഃ"))))
    fun applies(code:String?)=code!=null&&scripts.containsKey(code)
    fun rows(code:String)=scripts[code]?.rows
    fun digits(code:String)=scripts[code]?.digits?:DIGITS
    fun period(code:String)=if(code=="hi"||code=="mr"||code=="ne"||code=="bn"||code=="pa")"।" else "."
    fun shifted(code:String,c:Char)=scripts[code]?.shifted(c)?:c
    fun options(code:String,c:Char)=scripts[code]?.options(c).orEmpty()
    /** Dotted circles are display-only: the editor receives the actual code points. */
    fun display(value:String):String {
        val ch=value.singleOrNull()?:return value
        if(ch=='\u200c')return "␣"
        if(ch=='\u200d')return "◌+"
        if(ch !in '\u0900'..'\u0d7f')return value
        return when(Character.getType(ch).toInt()){
            Character.NON_SPACING_MARK.toInt(),Character.COMBINING_SPACING_MARK.toInt(),Character.ENCLOSING_MARK.toInt()->"◌$value"
            else->value
        }
    }
}
