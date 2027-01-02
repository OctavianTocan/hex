package ly.anoma.hex.verify

import ly.anoma.hex.typing.JointStrip
import ly.anoma.hex.typing.PersonalWords
import ly.anoma.hex.typing.SpatialDecoder
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingWord
import java.io.File

/** Actual production merge/real dictionaries with synthetic, deliberately injected entries.
 * These are narrow rank boundary witnesses, not a physical/provider test. */
object ContinuationProtectionReplay {
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args[0]);val en=TypingModel.file(File(assets,"typing/en.hextm"),"en")
        val es=TypingModel.file(File(assets,"typing/es.hextm"),"es")
        val a=TypingWord(SpatialDecoder(en).also{it.personal=PersonalWords(en,emptyList(),mapOf("e" to "my synthetic phrase"))},true)
        val b=TypingWord(SpatialDecoder(es),true);a.twin=b
        a.reset("todos los ");a.hardwareLetter("e")
        check(a.token==b.token)
        // Preserve the actual old rank/permission distinction. With the synthetic
        // shortcut disallowed as a Fix, the old bilingual shortlist does not offer
        // it in this context; continuity is not meant to promote it. With an
        // allowed Fix, the same actual shortcut must remain in the visible strip.
        for(allow in listOf(false,true)){
            val before=JointStrip.prepare(a,false,true){_,_->allow}.rank()
            val choices=JointStrip.prepare(a,false,true,nextCarried=listOf("estados"),keepPrefix=true){_,_->allow}.rank()
            val protected=before.filter{it.kind==Suggestion.Kind.Fix||it.text=="my synthetic phrase"}
            check(protected.all{it in choices}){"Existing bilingual user shortcut was displaced"}
            if(allow)check(protected.any{it.text=="my synthetic phrase"&&it.kind==Suggestion.Kind.Fix})
            else check(before.none{it.text=="my synthetic phrase"})
        }
        val typed=Suggestion("e",Suggestion.Kind.Typed)
        val fix=Suggestion("el",Suggestion.Kind.Fix)
        val personal=Suggestion("my synthetic phrase",Suggestion.Kind.Word)
        val pack=Suggestion("engineer",Suggestion.Kind.Word,pack=true)
        val remembered=TypingWord.Ranked(Suggestion("estados",Suggestion.Kind.Word),-100.0,
            completion=true,carryRank=0,reserveOnly=true)
        fun merge(other:Suggestion)=JointStrip.merge(typed,listOf(TypingWord.Ranked(fix,-40.0),
            TypingWord.Ranked(other,1.0,protectedChoice=other==personal),remembered))
        for(other in listOf(personal,pack)){
            val result=merge(other);check(result==listOf(typed,fix,other)){"Protected literal, Space fix or ${other.text} displaced"}
        }
        val spare=Suggestion("echo",Suggestion.Kind.Word)
        check(merge(spare)==listOf(typed,fix,remembered.slot)){"Free ordinary slot did not accept prior prediction"}
        println("Actual bilingual synthetic shortcut retained, fixed/typed/personal/pack precedence, spare slot reservation: PASS")
    }
}
