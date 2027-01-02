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

/** Actual native rows, separate label vs value, explicit Shift layer and editor
 * strings for three languages sharing Devanagari. Synthetic host only, no model. */
internal object DevanagariCheck {
    private val alphabet="अआइईउऊऋएऐओऔकखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहळ"+
        "ािीुूृेैोौ़्ंँःऽ"
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val typing=Typing(File(args[0]))
        val samples=mapOf("hi" to "नमस्ते हिन्दी", "mr" to "नमस्कार मराठी", "ne" to "नमस्ते नेपाली")
        for((code,sample)in samples){
            val language=checkNotNull(Spoken.matching(code));check(!language.hasModel&&language in Spoken.available())
            val rows=KeyboardLetters.rows(code);check(rows.size==3&&rows.map{it.length}==listOf(12,11,9))
            val keys=rows.joinToString("");check(keys.toSet().size==keys.length)
            val shifted=keys.map{LetterCase.upper(it,code)}
            val all=keys.map{it.toString()}.toSet()+shifted.map{it.toString()}+keys.flatMap{LetterFeedback.options(it,code)}+shifted.flatMap{LetterFeedback.options(it,code)}
            check(alphabet.all{it.toString() in all}){"$code missing ${alphabet.filter{it.toString() !in all}}"}
            check(listOf("क्ष","ज्ञ","त्र","श्र","क़","फ़","\u200d","\u200c").all{it in all})
            check(ExpandedIndic.display("्")=="◌्"&&ExpandedIndic.display("ि")=="◌ि"&&ExpandedIndic.display("क")=="क")
            val page=KeyboardPage(language,false,false,false,false,EnterKey(null,EnterKey.RETURN),numberRow=true)
            check(page.digits==ExpandedIndic.DIGITS&&page.periodText=="।"&&page.copy(symbols=true).lines.first()==ExpandedIndic.DIGITS&&page.copy(symbols=true,swiftKey=true).lines.first()==ExpandedIndic.DIGITS)
            val r=typing.Run(Typing.Way("native-$code",true,false,36,null,emptyList(),code),"",0){autocorrect=true;swipe=true;autoCapitalize=true;localCurrency=false}
            check(!r.engine.uppercase){"native alternate layer must not come on automatically"}
            for(c in sample){
                when{
                    c==' '->check(r.take(Typing.Space)==null)
                    c in keys->r.qualityLiteralKey(c)
                    c in shifted->{val base=keys[shifted.indexOf(c)];r.engine.shiftDown();r.engine.shiftUp();check(r.engine.uppercase);r.qualityLiteralKey(base);check(!r.engine.uppercase)}
                    else->{check(c.toString() in all);r.qualityExplicit(c.toString())}
                }
            }
            check(r.field.text==sample){"$code actual literal editor: ${r.field.text}"}
            r.qualityExplicit("।");check(r.field.text=="$sample।");check(!r.engine.uppercase)
            r.qualityExplicit("क्ष");r.qualityExplicit("\u200c");r.qualityExplicit("१");check(r.field.text=="$sample।क्ष\u200c१")
            check('◌' !in r.field.text&&r.strip.slots.none{it!=null})
            println("$code 32 native visible keys, ${alphabet.length} expected basic code points, held conjunct/nukta/joiner, manual alternate layer, native digits/punctuation and literal editor PASS")
        }
        check(Spoken.available().count{it.hasModel}==7)
        println("Three explicit Devanagari layouts, no automatic alternate layer or unrelated predictor. Host engine/editor only; not Android glyph rendering or phonetic transliteration.")
    }
}
