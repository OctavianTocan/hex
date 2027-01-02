package ly.anoma.hex.verify

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import ly.anoma.hex.keyboard.*
import ly.anoma.hex.typing.*
import ly.anoma.hex.own.LessOften
import ly.anoma.hex.own.Unwanted
import java.io.File

/** Actual compiled geometry/gesture decision and real ordinary keyboard pipeline with public
 * shipped models and synthetic editor. No Android popup rendering or physical drag claim. */
object SuggestionFeedbackReplay {
    private fun grid(language:String):KeyGrid {
        val rows=KeyboardLetters.rows(language);val max=rows.maxOf{it.length}
        return KeyGrid(buildMap{for((row,line)in rows.withIndex())for((i,c)in line.withIndex())if(c.isLetter())
            put(c,KeyPoint(((max-line.length)/2.0+i+.5)*40.0,(row+.5)*56.0))},40.0,56.0,KeyRect(64.0,212.0,304.0,257.0))
    }
    private fun run(t:Typing,l:String,second:String?,context:String,words:()->Set<String> = {emptySet()},options:Int=0,kind:Int=Typing.SENTENCES)=
        t.Run(Typing.Way("feedback",true,false,36,second,emptyList(),l),context,context.length,kind=kind,options=options,lessOftenWords=words){
            autocorrect=true;autoCapitalize=false;localCurrency=false;keyboardTools=false;toolsBetweenWords=false;emojiSuggestions=false;expandedSuggestions=true
        }
    private fun leading(r:Typing.Run)=listOf(1,0,2).mapNotNull{at->r.strip.items.getOrNull(at)?.let{KeyboardEngine.ExpandedChoice(it,r.engine.bindSuggestion(it.text,at+1,it))}}
    @JvmStatic fun main(args:Array<String>){
        Build.VERSION.SDK_INT=36
        val assets=File(args.single());var checks=0
        fun witness(ok:Boolean){check(ok);checks++}
        val policy=SuggestionFeedback()
        fun s(text:String,kind:Suggestion.Kind=Suggestion.Kind.Word)=Suggestion(text,kind)
        val ordinary=listOf(s("Hey",Suggestion.Kind.Next),s("there",Suggestion.Kind.Next),s("hello",Suggestion.Kind.Next))
        val chosen=setOf("hey")
        witness(policy.display(ordinary,"",0,emptySet())===ordinary)
        var visible=0
        for(edit in 1..16){val next=policy.display(ordinary,"",edit,chosen);if(ordinary[0] in next)visible++
            witness(next==policy.display(ordinary,"",edit,chosen));witness(ordinary[1] in next&&ordinary[2] in next)}
        witness(visible==4)
        policy.forget("HEY");witness(ordinary[0] !in policy.display(ordinary,"",16,chosen))
        witness(policy.display(ordinary,"",17,emptySet())===ordinary)
        val literal=listOf(s("hey",Suggestion.Kind.Typed),s("Hey",Suggestion.Kind.Fix),s("hello"),s("👋",Suggestion.Kind.Emoji))
        witness(policy.display(literal,"hey",20,chosen)==literal)
        val close=listOf(s("he",Suggestion.Kind.Typed),s("hello"));val strong=listOf(s("hell",Suggestion.Kind.Typed),s("hello"))
        witness(policy.display(strong,"hell",21,setOf("hello"))==strong)
        witness(policy.display(close,"he",22,setOf("hello"))==close.filterNot{it.text=="hello"})
        witness(policy.display(listOf(s("hey")),"",23,chosen)==listOf(s("hey")))
        witness(SuggestionFeedback.key("DON’T")=="don't"&&!SuggestionFeedback.valid("two words"))
        // Actual preferences path, completely synthetic. Existing hard block and explicit
        // soft preference coexist and restore independently; neither is a dictionary edit.
        val phone=Phone(assets);LessOften.reread();Unwanted.reread()
        Unwanted.change(phone,"blocked",true);witness(LessOften.change(phone,"Hello",true));witness(LessOften.all(phone)==setOf("hello")&&Unwanted.all(phone)==setOf("blocked"))
        for(i in 0 until 255)witness(LessOften.change(phone,"sample$i",true))
        witness(!LessOften.change(phone,"extra",true)&&LessOften.all(phone).size==256)
        witness(LessOften.change(phone,"hello",false)&&LessOften.change(phone,"extra",true)&&Unwanted.all(phone)==setOf("blocked"))
        LessOften.reread();witness(LessOften.all(phone).size==256&&"extra" in LessOften.all(phone));LessOften.change(phone,"extra",false)
        // Actual placement with varied phone/fold/landscape/insets and large caption heights.
        var layouts=0;var unavailable=0;var drops=0
        for(d in listOf(1f,2f,3f))for(w in listOf(240,320,390,720,900))for(h in listOf(320,480,720,900))for(label in listOf(30,48,70))for(slot in 0..2){
            fun px(n:Int)=(n*d).toInt()
            val safe=SuggestionDragGeometry.Box(px(4),px(28),px(w-4),px(h-24));val keyboard=SuggestionDragGeometry.Box(px(4),px(h/2),px(w-4),px(h-24))
            val source=SuggestionDragGeometry.Box(px(8+(w-16)*slot/3),px(h/2),px(8+(w-16)*(slot+1)/3),px(h/2+44))
            val layout=SuggestionDragGeometry.place(safe,keyboard,source,d,px(label))
            if(layout==null){unavailable++;continue};layouts++
            val t=layout.target;witness(t.width==t.height&&t.width>=px(60));witness(layout.label.width>0&&layout.label.bottom<t.top)
            witness(layout.window.left>=safe.left&&layout.window.right<=safe.right&&layout.window.top>=safe.top&&layout.window.bottom<=safe.bottom)
            witness(t.left>=0&&t.right<=layout.window.width&&t.top>=0&&t.bottom<=layout.window.height)
            witness(!layout.hit(layout.source.cx,layout.source.cy)&&layout.hit(t.cx,t.cy))
            val action=SuggestionDragGesture(4,layout);witness(action.move(4,t.cx,t.cy,true)&&action.hovering)
            witness(action.finish(4,t.cx,t.cy,true));drops++;witness(!action.finish(4,t.cx,t.cy,true))
            val cancel=SuggestionDragGesture(4,layout);witness(cancel.move(4,t.cx,t.cy,true));witness(!cancel.finish(4,layout.source.cx,layout.source.cy,true))
            val lost=SuggestionDragGesture(4,layout);witness(!lost.move(5,t.cx,t.cy,true)&&!lost.finish(4,t.cx,t.cy,true))
            val stale=SuggestionDragGesture(4,layout);witness(!stale.finish(4,t.cx,t.cy,false));val hold=SuggestionDragGesture(4,layout);witness(!hold.finish(4,layout.source.cx,layout.source.cy,true))
            val closed=SuggestionDragGesture(4,layout);closed.cancel();witness(!closed.finish(4,t.cx,t.cy,true))
        }
        val t=Typing(assets);var reductions=0;var explicit=0;var boundary=0
        val sets=listOf(Triple("en",null,listOf("we are going ","I would like to ","please let me ","this is ","you can ")),
            Triple("es",null,listOf("vamos a ","muchas gracias ","yo quiero ","estamos ","todos los ")),
            Triple("es","en",listOf("vamos a ","we are going ","muchas gracias ","this is ","esto es ")),
            Triple("en","es",listOf("we are going ","vamos a ","I would like to ","todos los ","this is ")))
        for((l,second,contexts) in sets){val keys=grid(l);for(c in contexts){
            val base=run(t,l,second,c);val options=base.strip.items.filterNotNull().filter{it.kind==Suggestion.Kind.Next}
            if(options.size<2)continue
            val target=options.first().text;var selected=emptySet<String>()
            val actual=run(t,l,second,c,{selected});witness(actual.strip.items==base.strip.items)
            val original=actual.field.text;val writes=actual.field.writes
            selected=setOf(SuggestionFeedback.key(target));actual.engine.lessOftenChanged(target)
            witness(actual.field.text==original&&actual.field.writes==writes)
            witness(actual.strip.items.none{it?.text==target});reductions++
            // Deliberate full chooser remains available even when ordinary strip hides the option.
            val full=actual.engine.openExpanded(leading(actual))
            if(full?.choices?.any{it.slot.text==target}==true)explicit++
            for(ch in if(l=="es")"es" else "th")for(r in listOf(base,actual))r.qualityTap(ch,keys.centres.getValue(ch),keys)
            for(r in listOf(base,actual)){r.take(Typing.Pause(250));r.take(Typing.Space)}
            witness(actual.field.text==base.field.text);boundary++
        }}
        witness(reductions>=8&&explicit>=4&&boundary==reductions)
        val c="we are going ";for((name,options,kind) in listOf(Triple("no-learning",EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,Typing.SENTENCES),Triple("secure",0,InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))){
            val a=run(t,"en",null,c,options=options,kind=kind);val b=run(t,"en",null,c,{setOf("to","the","on","a")},options,kind)
            witness(!b.engine.mayReduceSuggestions()&&a.strip.items==b.strip.items&&b.field.text==c);println("PROTECTED $name")
        }
        println("Suggestion feedback actual compiled replay: $checks witnesses; $layouts safe layouts, $unavailable constrained fallbacks, $drops deliberate drops; 4/16 ordinary optional opportunities retained, same-revision stable; $reductions actual EN/ES/bilingual display reductions, $explicit explicit expanded recoveries, $boundary editor boundary parity. No Android popup rendering/physical gesture claim.")
    }
}
