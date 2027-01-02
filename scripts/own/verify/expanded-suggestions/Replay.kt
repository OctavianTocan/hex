package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import ly.anoma.hex.keyboard.KeyboardEngine
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.KeyRect
import ly.anoma.hex.typing.Suggestion
import java.io.File
import java.util.Locale

/** Compiled real engine, public shipped models, synthetic editor and contact geometry.
 * It exercises the exact chooser session used by the IME, not native grid rendering. */
object ExpandedSuggestionsReplay {
    private fun canonical(s:String)=s.lowercase(Locale.ROOT).replace('’','\'')
    private fun grid(language:String):KeyGrid {
        val rows=KeyboardLetters.rows(language);val max=rows.maxOf{it.length}
        return KeyGrid(buildMap{for((row,line)in rows.withIndex())for((i,c)in line.withIndex())if(c.isLetter())
            put(c,KeyPoint(((max-line.length)/2.0+i+.5)*40.0,(row+.5)*56.0))},40.0,56.0,KeyRect(64.0,212.0,304.0,257.0))
    }
    private fun run(t:Typing,l:String,second:String?,context:String,on:Boolean=true,options:Int=0,kind:Int=Typing.SENTENCES)=
        t.Run(Typing.Way("expanded",true,false,36,second,emptyList(),l),context,context.length,kind=kind,options=options){
            autocorrect=true;autoCapitalize=false;localCurrency=false;keyboardTools=false;toolsBetweenWords=false;emojiSuggestions=false;expandedSuggestions=on
        }
    private fun leading(r:Typing.Run)=listOf(1,0,2).mapNotNull{at->
        r.strip.items.getOrNull(at)?.takeIf{it.kind!=Suggestion.Kind.Emoji}?.let{slot->
            KeyboardEngine.ExpandedChoice(slot,r.engine.bindSuggestion(slot.text,at+1,slot))
        }
    }
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val t=Typing(File(args[0]));var next=0;var typed=0;var extraCount=0;var neutral=0
        for((l,second,contexts) in listOf(
            Triple("en",null,listOf("we are going ","I would like to ","please let me ","this is ","you can ")),
            Triple("es",null,listOf("vamos a ","muchas gracias ","yo quiero ","estamos ","todos los ")),
            Triple("es","en",listOf("vamos a ","we are going ","muchas gracias ","this is ","esto es ")),
            Triple("en","es",listOf("we are going ","vamos a ","I would like to ","todos los ","this is ")))){
            val keys=grid(l)
            for(c in contexts)for(prefix in listOf("","a","co","re")){
                val a=run(t,l,second,c,true);val b=run(t,l,second,c,false)
                for(r in listOf(a,b)){
                    for(ch in prefix)r.qualityTap(ch,keys.centres.getValue(ch),keys)
                    r.take(Typing.Pause(250))
                }
                check(a.field.text==b.field.text&&a.strip.items==b.strip.items){"Setting changed ordinary strip or actual editor"}
                neutral++
                val front=leading(a)
                check(b.engine.openExpanded(leading(b))==null)
                val offer=a.engine.openExpanded(front)?:continue
                if(offer.choices.isEmpty())continue
                check(offer.valid()&&offer.choices.size>front.size&&offer.choices.size<=24)
                check(offer.choices.take(front.size).map{it.slot}==front.map{it.slot})
                check(offer.choices.map{canonical(it.slot.text)}.distinct().size==offer.choices.size)
                val prior=a.field.text
                val choice=offer.choices.drop(front.size).firstOrNull{prefix.isEmpty()||it.slot.text.startsWith(prefix,true)}?:continue
                check(a.field.text==prior){"Opening mutated text"}
                check(offer.pick(choice)){"Valid extra could not be chosen"}
                val after=a.field.text
                check(after.startsWith(c)&&canonical(after.removePrefix(c).trim())==canonical(choice.slot.text)){"Extra pick changed preceding text or failed: '$after'"}
                check(!offer.pick(choice)){"A second attempt used a stale session"}
                if(prefix.isEmpty())next++else typed++
                extraCount+=offer.choices.size-front.size
            }
        }
        check(next>=8&&typed>=8&&neutral==80){"Insufficient actual next and prefix choices: $next/$typed/$neutral"}
        val context="we are going "
        for((name,options,kind) in listOf(Triple("no-learning",EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,Typing.SENTENCES),
            Triple("secure",0,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))){
            val r=run(t,"en",null,context,true,options,kind);check(r.engine.openExpanded(leading(r))==null)
            check(r.field.text==context);println("DENIED $name")
        }
        for(change in listOf(Typing.Go("caret move"){0 to 0},Typing.App("app replaced same-length context"){"we are doing "},
            Typing.Go("selection"){0 to 2})){
            val r=run(t,"en",null,context);val offer=r.engine.openExpanded(leading(r))?:error("Missing actual initial offer")
            check(offer.choices.isNotEmpty());r.take(change);val changed=r.field.text
            check(!offer.pick(offer.choices.last())&&r.field.text==changed){"Stale chooser after $change"}
            println("STALE-REFUSED $change")
        }
        // The host can alter text without sending a selection event. The
        // exact before-cursor re-read, not a notification, must refuse this.
        val silent=run(t,"en",null,context)
        val pending=silent.engine.openExpanded(leading(silent))?:error("Missing actual initial offer")
        val edited="we are doing ";check(edited.length==context.length)
        silent.field.rewrite(edited)
        check(pending.valid()){"The test must leave the original editor revision/caret active"}
        check(!pending.pick(pending.choices.last())&&silent.field.text==edited)
        println("STALE-REFUSED unreported same-length app mutation")
        println("Actual expanded replay: $neutral normal-strip parity, $next next-word and $typed in-word extra picks, $extraCount extra candidates across actual picks; repeat/selection/owner safety.")
    }
}
