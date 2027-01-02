package ly.anoma.hex.own

import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.Spoken
import java.text.Collator
import java.util.Locale

/** Real language identifiers already recognized by H4X, not a claim that every
 * local writer has equal translation quality. No new model/provider/dependency. */
internal object TranslationChoices {
    private fun normalized(code:String?)=when(code){"no","nb","nn"->"nb";else->code}
    private val codes=(Spoken.entries.map{it.layoutCode}+DictationLanguage.entries.map{it.code}).mapNotNull(::normalized).distinct()
    fun languages(locale:Locale,source:String?=null,preferred:String?=null):List<String>{
        val from=normalized(source);val first=normalized(preferred)
        val sorted=codes.filter{it!=from}.sortedWith(compareBy(Collator.getInstance(locale)){Locale.forLanguageTag(it).getDisplayLanguage(locale)})
        return if(first!=null&&first in sorted)listOf(first)+sorted.filter{it!=first}else sorted
    }
}
