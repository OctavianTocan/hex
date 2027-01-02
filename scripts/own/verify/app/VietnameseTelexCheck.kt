package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import ly.anoma.hex.keyboard.LetterFeedback
import ly.anoma.hex.keyboard.VietnameseTelex
import ly.anoma.hex.speech.Spoken
import java.io.File
import java.text.Normalizer

/** Same pure composition and actual KeyboardEngine editor path; no Android device, user text or network. */
internal object VietnameseTelexCheck {
    private val words=linkedMapOf(
        "aw" to "ă", "aa" to "â", "ee" to "ê", "oo" to "ô", "ow" to "ơ", "uw" to "ư", "dd" to "đ",
        "trangw" to "trăng", "cana" to "cân", "ddaau" to "đâu", "ddeem" to "đêm", "nhoo" to "nhô",
        "vuwofwn" to "vườn", "ofw" to "ờ", "owf" to "ờ", "nguwowif" to "người", "dduowcj" to "được",
        "huyeenf" to "huyền", "sawcs" to "sắc", "hoir" to "hỏi", "ngax" to "ngã", "nawngj" to "nặng",
        "asf" to "à", "herr" to "her", "xooong" to "xoong", "vieejt" to "việt", "vieetj" to "việt",
        "tieengs" to "tiếng", "hoaf" to "hòa", "hoanf" to "hoàn", "cari" to "cải", "quys" to "quý",
        "DD" to "Đ", "AAS" to "Ấ", "aaa" to "aa", "aasz" to "a", "asphalt" to "asphalt", "hello" to "hello")
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val typing=Typing(File(args[0]))
        fun run(primary:String="vi",kind:Int=Typing.SENTENCES,opts:Int=0)=typing.Run(Typing.Way("telex-$primary",true,false,36,null,emptyList(),primary),"",0,kind,opts){autocorrect=false;swipe=false;autoCapitalize=false;localCurrency=false}
        fun type(r:Typing.Run,s:String){for(c in s)r.qualityTap(c,typing.grid.centres.getValue(c.lowercaseChar()),typing.grid)}
        check(Spoken.Vietnamese in Spoken.available()&&!Spoken.Vietnamese.hasModel)
        for((raw,expected)in words){
            val composition=VietnameseTelex();for(c in raw)composition.type(c);check(composition.visible==expected){"pure $raw -> ${composition.visible}, expected $expected"}
            check(Normalizer.isNormalized(expected,Normalizer.Form.NFC))
            val r=run();type(r,raw);check(r.field.text==expected){"actual editor $raw -> ${r.field.text}, expected $expected"}
            check(r.take(Typing.Space)==null&&r.field.text=="$expected "){"actual word boundary $raw: ${r.field.text}"}
            check(r.field.composeFrom<0&&r.strip.slots.none{it!=null})
        }
        val allOptions="aăâeêioôơuưy".map{base->listOf(base.toString())+"\u0301\u0300\u0309\u0303\u0323".map{Normalizer.normalize("$base$it",Normalizer.Form.NFC)}}.flatten()+"đ"
        val possible="aeiouyd".flatMap{LetterFeedback.options(it,"vi")}
        check(possible.toSet()==(allOptions+"d").toSet()&&possible.size==74){"held options must contain all 73 native vowel/đ forms plus the base d"}
        check(VietnameseTelex.holdRows('A').size==3&&VietnameseTelex.holdRows('A').all{it.size==6}&&"Ấ" in VietnameseTelex.holdRows('A').flatten())
        val back=run();type(back,"aas");back.engine.delete();check(back.field.text=="â");back.engine.delete();check(back.field.text=="a");back.engine.delete();check(back.field.text.isEmpty())
        val moved=run();type(moved,"as");check(moved.take(Typing.Go("move to start"){0 to 0})==null);type(moved,"f");check(moved.field.text=="fá")
        val direct=run();direct.qualityExplicit("ắ");check(direct.field.text=="ắ");type(direct,"s");check(direct.field.text=="ắs")
        for(kind in listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)){val r=run(kind=kind);type(r,"as");check(r.field.text=="as")}
        val protected=run(opts=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);type(protected,"as");check(protected.field.text=="á") // local typing, not retention
        val en=run(primary="en");type(en,"as");check(en.field.text=="as")
        println("${words.size} independently specified Telex examples passed via pure state and actual synthetic editor, 73 literal held characters, own composition backspace/cursor/explicit/protected/other-layout controls. No model or real device.")
    }
}
