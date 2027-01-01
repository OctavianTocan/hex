package ly.anoma.hex.own

import android.content.Context
import java.io.IOException
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.typingLayout
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences

/** Required typing dictionary and optional prediction packs are selected by
 * the actual primary/secondary writing choices, not all languages by default. */
internal object LeanTyping {
    fun model(context:Context,language:String):TypingModel {
        val source=LeanData.source(context,"dictionary-$language")?:throw IOException("Dictionary is not installed")
        if(source.fromBundle)return TypingModel.sharedAsset(context.assets,language)
        return TypingModel.sharedPrivate(language,source.identity,{source.map("typing/$it")},{source.has("typing/$it")}){
            context.assets.open("typing/never-suggest.tsv").bufferedReader()
        }
    }
    fun available(context:Context,language:String):TypingModel?=try{model(context,language)}catch(_:IOException){null}
    fun selectedLanguages(context:Context):Set<String>{
        val speech=SpeechPreferences(context)
        val primary=typingLayout(TypingPreferences(context).pinnedLayout,speech.spoken)?.layoutCode
        return if(primary==null)emptySet() else setOfNotNull(primary,TwoLanguages.second(context,primary))
    }
    fun selectedGroups(context:Context):Set<String> = buildSet{
        val languages=selectedLanguages(context)
        languages.forEach{add("dictionary-$it")}
        val speech=SpeechPreferences(context)
        val layout=TypingPreferences(context).pinnedLayout?:speech.spoken.layout?:ly.anoma.hex.speech.Spoken.English
        // The real engine uses a stand-in English geometry/personal lexicon
        // when there is no primary dictionary but the effective keys are EN.
        // A literal layout without a model does not need a downloaded dictionary.
        if(languages.isEmpty()&&layout.hasModel){add("dictionary-${layout.layoutCode}");add("shared-swipe")}
        // These networks are used by actual typing even independently of the
        // inline phrase switch (context scores, sentence openings, swipe).
        languages.filter{it in Sentence.KNOWN}.forEach{add("phrase-$it")}
        if(languages.isNotEmpty())add("shared-swipe")
        if("en" in languages)add("shared-sentence")
        // Dictation's language arbitration and English sentence casing also
        // consume dictionaries. Keep only the selected automatic candidates.
        val candidates=speech.candidates.ifEmpty{listOf(speech.spoken)}
        candidates.mapNotNull{it.layout?.takeIf{it.hasModel}?.layoutCode}.forEach{add("dictionary-$it")}
        if(candidates.any{it.code=="en"})add("dictionary-en")
    }
    fun missing(context:Context)=selectedGroups(context).filter{LeanData.source(context,it)==null}
    fun readyForSlim(context:Context):Boolean{
        val groups=selectedGroups(context)
        return groups.all{LeanData.retained(context,it)}&&groups==selectedGroups(context)
    }
    fun prepareSelectedOffline(context:Context):Boolean{
        val chosen=selectedGroups(context)
        return chosen.all{key->LeanData.retain(context,key){key in selectedGroups(context)}}&&chosen==selectedGroups(context)&&readyForSlim(context)
    }
}
