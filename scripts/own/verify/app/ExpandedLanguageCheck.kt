package ly.anoma.hex.verify

import android.os.Build
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.keyboard.KeyboardPage
import ly.anoma.hex.keyboard.EnterKey
import ly.anoma.hex.keyboard.ExpandedArabic
import ly.anoma.hex.keyboard.LetterFeedback
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.LetterCase
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.typingLayout
import java.io.File

/** Actual app row and held alternate logic plus editor fixture, not device rendering. */
internal object ExpandedLanguageCheck {
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val typing=Typing(File(args[0]))
        val expected=linkedMapOf(
            "nl" to "éëï", "pl" to "ąśćęłńóźż", "ro" to "ăâîșț", "ca" to "àèéíïòóúüçl·l",
            "cs" to "áčďéěíňóřšťúůýž", "sk" to "áäčďéíĺľňóôŕšťúýž", "hr" to "čćđšž", "sl" to "čšž",
            "lt" to "ąčęėįšųūž", "lv" to "āčēģīķļņšūž", "da" to "åæø", "fi" to "åöäšž", "is" to "áæðéíóöþúý",
            "id" to "abcdefghijklmnopqrstuvwxyz", "ms" to "abcdefghijklmnopqrstuvwxyz", "fil" to "ñáéíóú",
            "uk" to "абвгґдеєжзиіїйклмнопрстуфхцчшщьюя", "bg" to "абвгдежзийклмнопрстуфхцчшщъьюяѝ",
            "mk" to "абвгдѓежзѕијклљмнњопрстќуфхцчџшѐѝ", "sr" to "абвгдђежзијклљмнњопрстћуфхцчџш",
            "he" to "אבגדהוזחטיךכלםמןנסעףפץצקרשת",
            "fa" to "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی", "ur" to "اآبپتٹثجچحخدڈذرڑزژسشصضطظعغفقکگلمنںوہھءیئے", "vi" to "ăâđêôơưấềệởựũỳ")
        val samples=mapOf("nl" to "geëerd", "pl" to "zażółć", "ro" to "știință", "ca" to "col·laboració", "cs" to "příliš", "sk" to "ľúbiť", "hr" to "đak", "sl" to "šola", "lt" to "ąžuolų", "lv" to "ķēde", "da" to "rødgrød", "fi" to "ääni", "is" to "þjóð", "id" to "bahasa", "ms" to "bahasa", "fil" to "niño", "uk" to "їжак", "bg" to "щъркел", "mk" to "ѓеврек", "sr" to "ђак", "he" to "ג׳ורג׳", "fa" to "می\u200cروم", "ur" to "آڑو", "vi" to "Việt")
        for((code,letters)in expected){
            val layout=checkNotNull(Spoken.matching(code));check(!layout.hasModel&&layout in Spoken.available())
            check(typingLayout(layout,DictationLanguage.English)==null)
            val rows=KeyboardLetters.rows(code);check(rows.size==3&&rows.all{it.length in 7..12})
            val keys=rows.joinToString("");check(keys.toSet().size==keys.length)
            val possible=keys.map{it.toString()}.toSet()+keys.flatMap{LetterFeedback.options(it,code)}
            val upper=keys.map{LetterCase.upper(it,code).toString()}.toSet()+keys.flatMap{LetterFeedback.options(LetterCase.upper(it,code),code)}
            val wanted=if(code=="ca")letters.removeSuffix("l·l") else letters
            for(ch in wanted){check(ch.toString() in possible){"$code missing $ch"};check(LetterCase.upper(ch,code).toString() in upper){"$code missing shifted $ch"}}
            if(code=="ca")check("l·l" in possible&&"L·L" in upper)
            if(code=="he")check("ג׳" in possible&&"ח׳" in possible&&"ץ׳" in possible)
            if(ExpandedArabic.applies(code)){
                check(ExpandedArabic.HALF_SPACE in possible&&ExpandedArabic.display(ExpandedArabic.HALF_SPACE)=="␣")
                val page=KeyboardPage(layout,false,false,false,false,EnterKey(null,EnterKey.RETURN),numberRow=true)
                check(page.digits==ExpandedArabic.DIGITS&&page.commaText=="،"&&page.periodText==if(code=="ur") "۔" else ".")
                check(page.copy(symbols=true).lines.first()==ExpandedArabic.DIGITS)
                check(page.copy(symbols=true,swiftKey=true).lines.first()==ExpandedArabic.DIGITS)
            }
            val r=typing.Run(Typing.Way("literal-$code",true,false,36,null,emptyList(),code),"",0){autocorrect=true;swipe=true;autoCapitalize=false;localCurrency=false}
            // Actual editor route for a deliberate held alternate or a literal native key.
            val sample=samples.getValue(code)
            when(code){
                "ca"->{r.qualityExplicit("co");r.qualityExplicit("l·l");r.qualityExplicit("aboració")}
                "he"->listOf("ג׳","ו","ר","ג׳").forEach(r::qualityExplicit)
                else -> for(c in sample)r.qualityExplicit(c.toString())
            }
            r.take(Typing.Space)?.let{error("$code space: $it")}
            check(r.field.text=="$sample "){"$code literal text differed: ${r.field.text}"}
            check(r.strip.slots.none{it!=null}){"$code offered unrelated dictionary suggestions"}
            println("$code actual row/hold/shift coverage ${wanted.length}; literal editor PASS")
        }
        check(Spoken.available().count{it.hasModel}==7)
        check(Spoken.available().count{!it.hasModel}>=29)
        check(DictationLanguage.Dutch.layout==null&&DictationLanguage.Polish.layout==null&&DictationLanguage.Indonesian.layout==null&&DictationLanguage.Hebrew.layout==null)
        println("24 additional explicit layouts (16 Latin, 4 Cyrillic, Hebrew, Persian, Urdu, Vietnamese held native letters), seven existing typing-model languages unchanged, automatic legacy layout unchanged")
    }
}
