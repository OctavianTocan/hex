package ly.anoma.hex.keyboard

/** Optional literal letter layouts. Native alphabet/standard mobile row facts checked
 * against AOSP LatinIME method.xml and locale key text data, Apache-2.0. H4X own
 * geometry, glyphs, popup and editor behavior; no external model, code or data copied. */
internal object ExpandedLatin {
    private val qwerty=listOf("qwertyuiop","asdfghjkl","zxcvbnm")
    private val qwertz=listOf("qwertzuiop","asdfghjkl","yxcvbnm")
    private class Layout(val rows:List<String>,val accents:Map<Char,String> = emptyMap())
    private val choices=mapOf(
        "nl" to Layout(qwerty,mapOf('e' to "éëèê",'i' to "ïí",'a' to "áä",'o' to "óö",'u' to "üú",'y' to "ÿ")),
        "pl" to Layout(qwerty,mapOf('a' to "ą",'c' to "ć",'e' to "ę",'l' to "ł",'n' to "ń",'o' to "ó",'s' to "ś",'z' to "źż")),
        "ro" to Layout(qwerty,mapOf('a' to "ăâ",'i' to "î",'s' to "ș",'t' to "ț")),
        "ca" to Layout(listOf(qwerty[0],"asdfghjklç",qwerty[2]),mapOf('a' to "à",'e' to "èé",'i' to "íï",'o' to "òó",'u' to "úü",'c' to "ç",'n' to "ñ")),
        "cs" to Layout(qwertz,mapOf('a' to "á",'c' to "č",'d' to "ď",'e' to "éě",'i' to "í",'n' to "ň",'o' to "ó",'r' to "ř",'s' to "š",'t' to "ť",'u' to "úů",'y' to "ý",'z' to "ž")),
        "sk" to Layout(qwerty,mapOf('a' to "áä",'c' to "č",'d' to "ď",'e' to "é",'i' to "í",'l' to "ĺľ",'n' to "ň",'o' to "óô",'r' to "ŕ",'s' to "š",'t' to "ť",'u' to "ú",'y' to "ý",'z' to "ž")),
        "hr" to Layout(qwertz,mapOf('c' to "čć",'d' to "đ",'s' to "š",'z' to "ž")),
        "sl" to Layout(qwerty,mapOf('c' to "č",'s' to "š",'z' to "ž")),
        "lt" to Layout(qwerty,mapOf('a' to "ą",'c' to "č",'e' to "ęė",'i' to "į",'s' to "š",'u' to "ųū",'z' to "ž")),
        "lv" to Layout(qwerty,mapOf('a' to "ā",'c' to "č",'e' to "ē",'g' to "ģ",'i' to "ī",'k' to "ķ",'l' to "ļ",'n' to "ņ",'s' to "š",'u' to "ū",'z' to "ž")),
        "da" to Layout(listOf("qwertyuiopå","asdfghjklæø",qwerty[2]),mapOf('a' to "åæ",'o' to "ø",'æ' to "ä",'ø' to "ö")),
        "fi" to Layout(listOf("qwertyuiopå","asdfghjklöä",qwerty[2]),mapOf('a' to "äå",'o' to "ö",'s' to "š",'z' to "ž")),
        "is" to Layout(qwerty,mapOf('a' to "áæ",'d' to "ð",'e' to "é",'i' to "í",'o' to "óö",'t' to "þ",'u' to "ú",'y' to "ý")),
        "id" to Layout(qwerty),
        "ms" to Layout(qwerty),
        "fil" to Layout(listOf(qwerty[0],"asdfghjklñ",qwerty[2]),mapOf('n' to "ñ",'a' to "á",'e' to "é",'i' to "í",'o' to "ó",'u' to "ú"))
    )
    fun rows(code:String)=choices[code]?.rows
    fun holds(code:String,letter:Char,regular:String?):String? {
        val native=choices[code]?.accents?.get(letter)?:return regular
        // The layout's own letters are first, then H4X's existing standard holds;
        // never alter the previous locale's held characters or order.
        return (letter.toString()+native+regular.orEmpty()).toList().distinct().joinToString("")
    }
}
