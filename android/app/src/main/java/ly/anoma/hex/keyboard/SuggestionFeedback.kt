package ly.anoma.hex.keyboard

import ly.anoma.hex.typing.Suggestion
import java.util.Locale

/** An explicit 'less often' preference only alters ordinary visible alternatives. It is not a
 * dictionary deletion, correction decision, learned ranking weight or typing-history event. */
internal class SuggestionFeedback {
    private data class Turn(val edit:Int,val phase:Int)
    private val turns=HashMap<String,Turn>()
    private var known:Set<String> = emptySet()
    fun forget(word:String){turns.remove(key(word))}
    fun display(slots:List<Suggestion>,token:String,edit:Int,chosen:Set<String>):List<Suggestion>{
        if(chosen!==known){turns.keys.retainAll(chosen);known=chosen}
        if(chosen.isEmpty()||slots.isEmpty())return slots
        var filtered:MutableList<Suggestion>?=null
        for((i,slot) in slots.withIndex()){
            val hide=ordinary(slot,token)&&key(slot.text).let{word->
                if(word !in chosen)false else {
                    val old=turns[word]
                    val turn=if(old?.edit==edit)old else Turn(edit,((old?.phase?:-1)+1)%4).also{turns[word]=it}
                    turn.phase!=3
                }
            }
            if(hide){if(filtered==null)filtered=slots.take(i).toMutableList()}
            else filtered?.add(slot)
        }
        val out=filtered?:return slots
        // Don't empty a usable strip just because every offered option was demoted.
        if(out.none{it.kind!=Suggestion.Kind.Emoji}){
            val best=slots.firstOrNull{it.kind!=Suggestion.Kind.Emoji}?:return slots
            out.add(0,best)
        }
        return out
    }
    private fun ordinary(slot:Suggestion,token:String):Boolean{
        if(slot.kind!=Suggestion.Kind.Word&&slot.kind!=Suggestion.Kind.Next)return false
        val word=key(slot.text);val typed=key(token)
        // A literal, or a nearly completed explicitly typed word, remains available.
        if(typed.isNotEmpty()&&(word==typed||typed.length>=3&&word.startsWith(typed)&&word.length<=typed.length+2))return false
        return word.isNotEmpty()&&' ' !in word
    }
    companion object {
        fun key(word:String)=word.lowercase(Locale.ROOT).replace('’','\'')
        fun valid(word:String)=key(word).let{it.length in 1..64&&it.any(Char::isLetter)&&it.none{c->c.isWhitespace()||c.isISOControl()}}
    }
}
