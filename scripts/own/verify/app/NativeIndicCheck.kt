package ly.anoma.hex.verify

import android.os.Build
import ly.anoma.hex.keyboard.EnterKey
import ly.anoma.hex.keyboard.ExpandedIndic
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.keyboard.KeyboardPage
import ly.anoma.hex.keyboard.LetterFeedback
import ly.anoma.hex.speech.LetterCase
import ly.anoma.hex.speech.Spoken
import java.io.File

/** Actual native script keys + held options and editor delivery; no data model,
 * device, glyph-rendering claim, or copied upstream corpus. */
internal object NativeIndicCheck {
    private data class Case(val script:String,val digits:String,val sample:String,val extras:List<String>,val period:String)
    private val cases=linkedMapOf(
        "bn" to Case("অআইঈউঊঋএঐওঔকখগঘঙচছজঝঞটঠডঢণতথদধনপফবভমযরলশষসহৎািীুূৃেৈোৌ়্ংঁঃ","১২৩৪৫৬৭৮৯০","নমস্কার বাংলা", listOf("ড়","ঢ়","য়","ক্ষ","জ্ঞ"),"।"),
        "gu" to Case("અઆઇઈઉઊઋએઐઓઔકખગઘઙચછજઝઞટઠડઢણતથદધનપફબભમયરલવશષસહળાિીુૂૃેૈોૌ઼્ંઁઃ","૧૨૩૪૫૬૭૮૯૦","નમસ્તે ગુજરાતી",listOf("ક્ષ","જ્ઞ","ત્ર"),"."),
        "pa" to Case("ਅਆਇਈਉਊਏਐਓਔੳੲਕਖਗਘਙਚਛਜਝਞਟਠਡਢਣਤਥਦਧਨਪਫਬਭਮਯਰਲਵੜਸਹਸ਼ਲ਼ਾਿੀੁੂੇੈੋੌ਼੍ੰਂੱ","੧੨੩੪੫੬੭੮੯੦","ਸਤ ਸ੍ਰੀ ਅਕਾਲ",listOf("ਖ਼","ਗ਼","ਜ਼","ਫ਼","ੴ"),"।"),
        "ta" to Case("அஆஇஈஉஊஎஏஐஒஓஔகஙசஞடணதநபமயரலவழளறனஜஷஸஹாிீுூெேைொோௌ்ஃ","௧௨௩௪௫௬௭௮௯௦","வணக்கம் தமிழ்",listOf("க்ஷ","ஸ்ரீ"),"."),
        "te" to Case("అఆఇఈఉఊఋఎఏఐఒఓఔకఖగఘఙచఛజఝఞటఠడఢణతథదధనపఫబభమయరలవశషసహళఱాిీుూృెేైొోౌ్ంఁః","౧౨౩౪౫౬౭౮౯౦","నమస్తే తెలుగు",listOf("క్ష","జ్ఞ"),"."),
        "kn" to Case("ಅಆಇಈಉಊಋಎಏಐಒಓಔಕಖಗಘಙಚಛಜಝಞಟಠಡಢಣತಥದಧನಪಫಬಭಮಯರಲವಶಷಸಹಳಾಿೀುೂೃೆೇೈೊೋೌ್ಂಃ","೧೨೩೪೫೬೭೮೯೦","ನಮಸ್ಕಾರ ಕನ್ನಡ",listOf("ಕ್ಷ","ಜ್ಞ"),"."),
        "ml" to Case("അആഇഈഉഊഋഎഏഐഒഓഔകഖഗഘങചഛജഝഞടഠഡഢണതഥദധനപഫബഭമയരലവശഷസഹളഴറാിീുൂൃെേൈൊോൗൌ്ംഃൺൻർൽൾൿ","൧൨൩൪൫൬൭൮൯൦","നമസ്കാരം മലയാളം",listOf("ക്ഷ","ജ്ഞ","ൻ്റ"),"."))
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val typing=Typing(File(args[0]))
        for((code,case)in cases){
            val language=checkNotNull(Spoken.matching(code));check(!language.hasModel&&language in Spoken.available())
            val rows=KeyboardLetters.rows(code);check(rows.size==3&&rows.all{it.length in 7..12})
            val keys=rows.joinToString("");check(keys.toSet().size==keys.length)
            val shifted=keys.map{LetterCase.upper(it,code)}
            val all=keys.map{it.toString()}.toSet()+shifted.map{it.toString()}+keys.flatMap{LetterFeedback.options(it,code)}+shifted.flatMap{LetterFeedback.options(it,code)}
            check(case.script.all{it.toString() in all}){"$code missing ${case.script.filter{it.toString() !in all}}"}
            check((case.extras+listOf("\u200d","\u200c")).all{it in all}){"$code missing special sequence"}
            val mark=case.script.first{Character.getType(it).toInt() in listOf(Character.NON_SPACING_MARK.toInt(),Character.COMBINING_SPACING_MARK.toInt())}
            check(ExpandedIndic.display(mark.toString())=="◌$mark")
            val page=KeyboardPage(language,false,false,false,false,EnterKey(null,EnterKey.RETURN),numberRow=true)
            check(page.digits==case.digits&&page.periodText==case.period&&page.copy(symbols=true).lines.first()==case.digits&&page.copy(symbols=true,swiftKey=true).lines.first()==case.digits)
            fun run()=typing.Run(Typing.Way("native-$code",true,false,36,null,emptyList(),code),"",0){autocorrect=true;swipe=true;autoCapitalize=true;localCurrency=false;marksKeepSpace=false;marksTakeFixSpace=false}
            val r=run();check(!r.engine.uppercase)
            for(c in case.sample){
                when{
                    c==' '->check(r.take(Typing.Space)==null)
                    c in keys->r.qualityLiteralKey(c)
                    else->{check(c.toString() in all);r.qualityExplicit(c.toString())}
                }
            }
            check(r.field.text==case.sample){"$code actual literal editor: ${r.field.text}"}
            r.qualityExplicit(case.period);r.qualityExplicit(case.extras.first());r.qualityExplicit("\u200c");r.qualityExplicit(case.digits.first().toString())
            check(r.field.text==case.sample+case.period+case.extras.first()+"\u200c"+case.digits.first())
            check('◌' !in r.field.text&&!r.engine.uppercase&&r.strip.slots.none{it!=null})
            val alternateBase=keys.first{LetterCase.upper(it,code)!=it};val alternate=LetterCase.upper(alternateBase,code)
            val layer=run();layer.engine.shiftDown();layer.engine.shiftUp();check(layer.engine.uppercase);layer.qualityLiteralKey(alternateBase)
            check(layer.field.text==alternate.toString()&&!layer.engine.uppercase)
            println("$code ${keys.length} visible keys, ${case.script.length} expected code points, held special forms, manual alternate/native digits/punctuation and actual literal editor PASS")
        }
        check(Spoken.available().count{it.hasModel}==7)
        println("Seven independently authored explicit native script layouts; host editor and key choices only, no glyph-rendering or transliteration-model claim.")
    }
}
