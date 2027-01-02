package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import ly.anoma.hex.own.SelectedWordLookup
import java.io.File

/** Actual compiled engine privacy eligibility and actual word filter. Android external-app handoff is not simulated. */
internal object SelectedWordLookupCheck {
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val typing=Typing(File(args[0]))
        fun run(kind:Int,options:Int=0)=typing.Run(Typing.Way("lookup",true,false,36,null,emptyList(),"en"),"synthetic",9,kind=kind,options=options){localCurrency=false;autoCapitalize=false}
        val normal=InputType.TYPE_CLASS_TEXT
        val cases=listOf(
            Triple(normal,0,true),Triple(normal or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,0,true),
            Triple(normal or InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE,0,true),
            Triple(normal,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,false),
            Triple(normal or InputType.TYPE_TEXT_VARIATION_PASSWORD,0,false),
            Triple(normal or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,0,false),
            Triple(normal or InputType.TYPE_TEXT_VARIATION_URI,0,false),Triple(InputType.TYPE_NULL,0,false),
            Triple(InputType.TYPE_CLASS_NUMBER,0,false))
        for((kind,options,allowed)in cases){val r=run(kind,options);val before=r.field.writes;check(r.engine.selectedWordLookupField()==allowed);check(r.field.writes==before&&r.field.text=="synthetic")}
        val accepted=listOf("word","árbol","l·l","їжак","щъркел","ѓеврек","ђак","ג׳ורג׳","two-fold","don't","  word  ","e\u0301","می\u200cروم","آڑو")
        val rejected=listOf("","two words","123456","name@example.com","https://site.test","abc123","😀","--","\u0301","a".repeat(81))
        for(v in accepted)check(SelectedWordLookup.word(v)==v.trim())
        for(v in rejected)check(SelectedWordLookup.word(v)==null)
        println("${cases.size} actual engine field eligibility cases; ${accepted.size+rejected.size} exact lexical filter cases; no editor writes or external search invoked")
    }
}
