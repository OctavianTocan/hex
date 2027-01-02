package ly.anoma.hex.verify

import android.os.Build
import android.view.inputmethod.EditorInfo
import android.text.InputType
import ly.anoma.hex.keyboard.KeyboardLetters
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint
import ly.anoma.hex.typing.KeyRect
import ly.anoma.hex.typing.Suggestion
import java.io.File
import java.util.Locale

/** Matched actual compiled engine replay with shipped dictionaries, synthetic host and contact
 * geometry. paintNext() explicitly models a delivered frame; this is not Android renderer or
 * physical touch evidence. No private strings, settings, or data. */
object SuggestionContinuityReplay {
    private val english=listOf("I would like to","we are going","thank you","they were","we can","I wanted to",
        "the","this is","we need","I will","what do you","want to","she is","can you","would you","it was",
        "because of","I don't","there are","a very","in the morning","we should","please let me","as soon as",
        "he has","I have","the best","it looks","all of","we had","it could","just a","see you","I hope")
    private val spanish=listOf("quiero","vamos a","muchas gracias","no puedo","estamos","ella tiene","es muy",
        "me gustaría","buenos","por favor","yo creo","en la","tengo que","para que","no hay","si quieres",
        "lo que","yo no","a las","todos los","necesito","una vez","el próximo","nos vemos","te quiero",
        "porque no","esto es","me voy","podemos","no sé","hoy voy","de la","las personas","me puedes")
    private fun canonical(s:String)=s.lowercase(Locale.ROOT).replace('’','\'')
    private fun grid(lang:String):KeyGrid {
        val rows=KeyboardLetters.rows(lang);val max=rows.maxOf{it.length}
        return KeyGrid(buildMap{for((row,line)in rows.withIndex())for((i,c)in line.withIndex())if(c.isLetter())
            put(c,KeyPoint(((max-line.length)/2.0+i+.5)*40.0,(row+.5)*56.0))},40.0,56.0,KeyRect(64.0,212.0,304.0,257.0))
    }
    private fun run(t:Typing,locale:String,secondary:String?,context:String,options:Int=0,kind:Int=Typing.SENTENCES)=
        t.Run(Typing.Way("continuity",true,false,36,secondary,emptyList(),locale),context,context.length,kind=kind,options=options){
            autocorrect=true;autoCapitalize=false;localCurrency=false;keyboardTools=false;toolsBetweenWords=false;emojiSuggestions=false
        }
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val t=Typing(File(args[0]))
        var episodes=0;var steps=0;var seen=0;var firstSeen=0;var firstCount=0;var noShow=0;var wrong=0
        for((locale,secondary,list) in listOf(Triple("en",null,english),Triple("es",null,spanish),
            Triple("es","en",spanish+english),Triple("en","es",english+spanish))){
            val keys=grid(locale)
            for((n,context) in list.withIndex()){
                val prefix=context+" ";val start=run(t,locale,secondary,prefix)
                start.strip.paintNext()
                val offers=start.strip.drawnNextWords().map(::canonical).filter{it.length>=2&&it.all{c->c in keys.centres}}.distinct()
                if(offers.isEmpty()){noShow++;continue}
                for(w in offers)for(painted in listOf(true,false)){
                    val r=run(t,locale,secondary,prefix);if(painted)r.strip.paintNext()
                    val original=r.strip.items.mapNotNull{it?.takeIf{it.kind==Suggestion.Kind.Next}?.text?.let(::canonical)}
                    check(w in original){"Offer changed before contact"}
                    episodes++
                    for(i in 0 until minOf(3,w.length-1)){
                        val c=w[i];r.qualityTap(c,keys.centres.getValue(c),keys)
                        val actual=r.strip.items.mapNotNull{it?.text?.let(::canonical)}
                        val correct=r.field.text==prefix+w.take(i+1)
                        if(!correct)wrong++
                        val visible=w in actual
                        if(painted){steps++;if(visible)seen++;if(i==0){firstCount++;if(visible)firstSeen++}}
                        println(listOf("CASE",locale,secondary?:"-",n,w,painted,i+1,visible,correct,actual.joinToString("|")).joinToString("\t"))
                    }
                    val prior=r.field.text;val boundary=r.take(Typing.Space)
                    println(listOf("BOUNDARY",locale,secondary?:"-",n,w,painted,r.field.text.removePrefix(prefix),boundary?:"ok",r.field.text.startsWith(prefix),prior.removePrefix(prefix)).joinToString("\t"))
                }
            }
        }
        check(episodes>40&&steps>20&&wrong==0){"Insufficient actual shown offers or changed literal text: episodes=$episodes steps=$steps wrong=$wrong"}
        // No chip should be captured from a private/no-personalized-learning or secure field.
        val sample="we are going "
        for((name,options,kind) in listOf(Triple("no-learning",EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,Typing.SENTENCES),
            Triple("secure",0,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))){
            val keys=grid("en");val printed=run(t,"en",null,sample,options,kind);val unprinted=run(t,"en",null,sample,options,kind)
            printed.strip.paintNext()
            for(r in listOf(printed,unprinted)){for(c in "to")r.qualityTap(c,keys.centres.getValue(c),keys);check(r.field.text==sample+"to")}
            check(printed.strip.items==unprinted.strip.items){"$name differs when painted"}
            println("BOUNDARY-SAFE $name")
        }
        // A cursor move or app replacement invalidates the shown occurrence. Compare against same
        // real actions with no painted witness, rather than assuming a literal's rank.
        for(change in listOf(Typing.Go("move to start"){0 to 0},Typing.App("replace owner text"){"another "},
            Typing.Go("selection"){0 to 2})){
            val a=run(t,"en",null,sample);val b=run(t,"en",null,sample)
            a.strip.paintNext();a.take(change);b.take(change)
            val keys=grid("en");for(r in listOf(a,b))r.qualityTap('t',keys.centres.getValue('t'),keys)
            check(a.field.text==b.field.text&&a.strip.items==b.strip.items){"Stale paint after $change"}
            println("BOUNDARY-SAFE $change")
        }
        println("RESULT episodes=$episodes paintedSteps=$steps retained=$seen first=$firstSeen/$firstCount contextsWithoutShown=$noShow literalAlterations=$wrong")
    }
}
