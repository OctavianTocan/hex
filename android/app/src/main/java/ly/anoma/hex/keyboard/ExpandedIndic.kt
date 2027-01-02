package ly.anoma.hex.keyboard

/** Native Devanagari mobile rows for Hindi, Marathi and Nepali. These are H4X's
 * own phone-sized grouping of Unicode letters, independent vowels, dependent
 * signs and consonant pairs, not a copied physical keyboard or transliterator.
 * Dotted circles are display-only: the editor receives the actual code points. */
internal object ExpandedIndic {
    private val devanagari = listOf("अािीुूेैोौृ्", "कगचजटडतदनपब", "मयरलवशसहं")
    const val DIGITS = "१२३४५६७८९०"
    fun applies(code:String?)=code=="hi"||code=="mr"||code=="ne"
    fun rows(code:String)=devanagari.takeIf{applies(code)}
    private val alternate=mapOf(
        'ा' to 'आ','ि' to 'इ','ी' to 'ई','ु' to 'उ','ू' to 'ऊ','े' to 'ए','ै' to 'ऐ','ो' to 'ओ','ौ' to 'औ','ृ' to 'ऋ',
        '्' to '़','क' to 'ख','ग' to 'घ','च' to 'छ','ज' to 'झ','ट' to 'ठ','ड' to 'ढ','त' to 'थ','द' to 'ध',
        'न' to 'ण','प' to 'फ','ब' to 'भ','र' to 'ऱ','ल' to 'ळ','श' to 'ष','ं' to 'ँ')
    private val extra=mapOf(
        'अ' to listOf("ऑ","ऍ","ॐ"), 'ा' to listOf("आ","ॉ","ऑ"), 'े' to listOf("ए","ॅ","ऍ"),
        'ृ' to listOf("ऋ","ॄ","ॠ","ॢ","ऌ"), '्' to listOf("़","\u200d","\u200c"),
        'क' to listOf("क़","ख़","क्ष"), 'ग' to listOf("ङ","ग़"), 'ज' to listOf("ञ","ज़","ज्ञ"),
        'ड' to listOf("ड़","ढ़"), 'त' to listOf("त्र"), 'प' to listOf("फ़"), 'य' to listOf("य़"),
        'र' to listOf("ऱ"), 'ल' to listOf("ळ"), 'श' to listOf("श्र"), 'ं' to listOf("ः","ऽ"))
    private val unshifted=alternate.entries.associate{(base,other)->other to base}
    fun shifted(c:Char)=alternate[c]?:c
    fun options(c:Char):List<String>{
        val base=unshifted[c]?:c
        val all=(listOf(c.toString(),base.toString(),shifted(base).toString())+extra[base].orEmpty()).distinct()
        return all.takeIf{it.size>1}.orEmpty()
    }
    fun display(value:String):String {
        val ch=value.singleOrNull()?:return value
        if(ch=='\u200c')return "␣"
        if(ch=='\u200d')return "◌+"
        if(ch !in '\u0900'..'\u097f')return value
        return when(Character.getType(ch).toInt()){
            Character.NON_SPACING_MARK.toInt(),Character.COMBINING_SPACING_MARK.toInt(),Character.ENCLOSING_MARK.toInt()->"◌$value"
            else->value
        }
    }
}
