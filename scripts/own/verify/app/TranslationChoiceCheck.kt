package ly.anoma.hex.verify

import ly.anoma.hex.own.Rewriter
import ly.anoma.hex.own.TranslationChoices
import java.util.Locale

/** Actual compiled language-choice and prompt path. No inference or external request. */
internal object TranslationChoiceCheck {
    @JvmStatic fun main(args:Array<String>){
        val all=TranslationChoices.languages(Locale.ENGLISH)
        check(all.size==all.toSet().size&&all.containsAll(listOf("en","es","ro","fa","ur","he","uk","zh","nb")))
        check("no" !in all&&"nn" !in all)
        for(source in all){
            val ordered=TranslationChoices.languages(Locale.forLanguageTag("es"),source,"en")
            check(ordered.size==all.size-1&&source !in ordered&&ordered.toSet()==all.toSet()-source)
            if(source!="en")check(ordered.first()=="en")
        }
        check(TranslationChoices.languages(Locale.ENGLISH,"no","nb")==TranslationChoices.languages(Locale.ENGLISH,"nb","no"))
        check(Rewriter.translate("es")=="Translate it into Spanish. Keep its tone.")
        check(Rewriter.translate("es","en")=="Translate it from English into Spanish. Keep its tone, names, facts and formatting.")
        check(Rewriter.translate("he","fa").contains("from Persian into Hebrew"))
        println("${all.size} existing native language IDs, exact source exclusions and preferred sorting, unchanged automatic quick prompt and explicit source-target prompts. No translation inference run.")
    }
}
