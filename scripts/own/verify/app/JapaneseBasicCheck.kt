package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import ly.anoma.hex.keyboard.EnterKey
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.keyboard.KeyboardPage
import ly.anoma.hex.speech.Spoken
import java.io.File

/** Actual existing local Kana engine exposed via explicitly selected Japanese.
 * No claim to a ranked Japanese conversion model, device behavior or corpus. */
internal object JapaneseBasicCheck {
    private val words=linkedMapOf("konnichiha" to "こんにちは","nihongo" to "にほんご","gakkou" to "がっこう",
        "kan'i" to "かんい","kannya" to "かんにゃ","nn" to "ん","ryokou" to "りょこう","fo" to "ふぉ",
        "she" to "しぇ","lya" to "ゃ","ltu" to "っ","matcha" to "まっちゃ","sushi" to "すし")
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val typing=Typing(File(args[0]))
        val layout=Spoken.Japanese;check(!layout.hasModel&&layout in Spoken.available())
        val typingPrefs=ly.anoma.hex.typing.TypingPreferences(Memory()).also{it.autoCapitalize=true}
        val preview=ly.anoma.hex.own.PreviewEditor()
        for(code in listOf("ja","ko","hi","mr","ne","bn","gu","pa","ta","te","kn","ml")){
            val native=checkNotNull(Spoken.matching(code));check(!preview.shifted(typingPrefs,native)){"preview must not apply $code alternate layer automatically"}
        }
        check(preview.shifted(typingPrefs,Spoken.English)&&preview.shifted(typingPrefs,Spoken.Vietnamese))
        check(KeyboardLetters.rows("ja")==listOf("qwertyuiop","asdfghjkl","zxcvbnm'"))
        val page=KeyboardPage(layout,false,false,false,false,EnterKey(null,EnterKey.RETURN));check(page.commaText=="、"&&page.periodText=="。")
        fun run(primary:String="ja",kind:Int=Typing.SENTENCES,opts:Int=0)=typing.Run(Typing.Way("basic-kana-$primary",true,false,36,null,emptyList(),primary),"",0,kind,opts){autocorrect=true;autoCapitalize=primary=="ja";swipe=true;localCurrency=false}.also{it.engine.japaneseInput(primary=="ja")}
        fun type(r:Typing.Run,s:String){s.forEach(r::qualityLiteralKey)}
        for((raw,expected)in words){
            val r=run();check(r.engine.explicitKanaAvailable&&!r.engine.uppercase)
            type(r,raw);check(r.field.text==expected){"$raw actual editor: ${r.field.text}, expected $expected"}
            check(r.strip.slots.none{it!=null})
        }
        val boundary=run();type(boundary,"shinbun");boundary.qualityBoundary(false,typing.grid);check(boundary.field.text=="しんぶん ")
        val punctuation=run();type(punctuation,"n");punctuation.qualityExplicit("。");check(punctuation.field.text=="ん。"){"owned trailing n before held punctuation: ${punctuation.field.text}"}
        val kanji=run();type(kanji,"nihongo");val options=kanji.engine.kanaChoices();check(options.first()=="にほんご"&&options[3]=="日本語");kanji.engine.convertKana(options.first(),options[3]);check(kanji.field.text=="日本語")
        val kata=run();type(kata,"konnichiha");val other=kata.engine.kanaChoices();check(other[2]=="コンニチハ");kata.engine.convertKana(other.first(),other[2]);check(kata.field.text=="コンニチハ")
        val voice=run();type(voice,"ka");val voiced=voice.engine.kanaChoices();check(voiced[1]=="が");voice.engine.convertKana(voiced.first(),voiced[1]);check(voice.field.text=="が")
        val abc=run();abc.engine.japaneseInput(false);type(abc,"nihongo");check(abc.field.text=="nihongo"&&abc.engine.kanaChoices().isEmpty())
        val moved=run();type(moved,"ka");check(moved.take(Typing.Go("move to start"){0 to 0})==null);check(moved.engine.kanaChoices().isEmpty());type(moved,"ni");check(moved.field.text=="にか")
        val literal=run();literal.qualityExplicit("あ");check(literal.field.text=="あ");type(literal,"ka");check(literal.field.text=="あか")
        for(kind in listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)){
            val r=run(kind=kind);check(!r.engine.explicitKanaAvailable);type(r,"ka");check(r.field.text=="ka"&&r.engine.kanaChoices().isEmpty())
        }
        val terminal=run(kind=InputType.TYPE_NULL);check(!terminal.engine.explicitKanaAvailable)
        val noLearn=run(opts=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);type(noLearn,"ka");check(noLearn.field.text=="か")
        val english=run(primary="en");english.engine.japaneseInput(false);for(c in "ka")english.qualityTap(c,typing.grid.centres.getValue(c),typing.grid);check(!english.engine.explicitKanaAvailable&&english.field.text.equals("ka",ignoreCase=true))
        println("${words.size} actual basic romaji editor examples; n boundary, explicit built-in kanji/katakana/voicing, ABC, caret/held, protected/terminal/no-learning/English controls PASS. No ranked Japanese dictionary or real device.")
    }
}
