package ly.anoma.hex.verify

import java.io.File
import ly.anoma.hex.R
import ly.anoma.hex.own.Ears
import ly.anoma.hex.own.Engine
import ly.anoma.hex.own.ModelCatalogFacts
import ly.anoma.hex.own.Models
import ly.anoma.hex.own.NativeFeature
import ly.anoma.hex.own.NativeFeatures
import ly.anoma.hex.own.OwnSpeech
import ly.anoma.hex.own.SpeechUnavailable
import ly.anoma.hex.own.Purpose
import ly.anoma.hex.own.review
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.Style

/** Actual compiled app catalog, route, preferences and refusal with ordinary APK assets.
 * The exact native model/decoder is exercised separately via ears_open; no JNI or phone here. */
object GraniteQ4Replay {
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args[0]);val prior=File(args[1]);val phone=Phone(assets)
        fun rows(root:File)=root.resolve("models/own.txt").readLines().filter{it.isNotBlank()}.associateBy{it.substringBefore('\t')}
        var n=0
        fun witness(value:Boolean){check(value){"Witness $n"};n++}
        val before=rows(prior);val after=rows(assets)
        witness(before.size==61&&after.size==62&&before.all{(id,row)->after[id]==row})
        val all=Models.all(phone);val model=all.single{it.id=="GraniteSpeech5Q4KM"};val old=all.single{it.id=="GraniteSpeech5"}
        witness(all.filter{it.requiresBlood}==listOf(model)&&model.engine==Engine.Transcribe&&old.engine==Engine.Transcribe)
        witness(model.bytes==279170720L&&old.bytes-model.bytes==226492416L&&model.store.size==model.bytes&&model.store.fileName!=old.store.fileName)
        witness(model.store.matchesPin("959646de88d43100a82459da1c0c9d3a2b1a7536b54338b9c4fc9535bdb30970","88845afaa7beadca4b9ec545df0dd7332349ab88"))
        val facts=checkNotNull(ModelCatalogFacts.speech(phone,model));witness(facts.verified&&facts.quant=="q4_k_m"&&facts.parameters==473014752L&&facts.architecture=="granite_speech5_ctc"&&facts.license=="apache-2.0")
        witness(facts.benchmarks.map{it.percent}==listOf(5.39,1.33,2.76)&&facts.benchmarks.all{it.language=="en"&&it.group==null})
        witness(facts.repo?.id=="vladers/granite-speech-5.0-470m-turboctc-GGUF"&&facts.repo?.likes==4L&&facts.repo?.downloads==1305L)
        witness(review(Purpose.Speech,model.id,model.store)?.use==R.string.use_granitespeech5q4&&ModelCatalogFacts.matches(phone,model,"q4_k_m"))
        witness(OwnSpeech.needs(model)/1048576+1==532L&&OwnSpeech.needs(old)/1048576+1==769L)
        witness(model.languages==old.languages&&!model.hint&&model.languages.size==7)
        val original=SpeechOptions(Style.Verbatim,DictationLanguage.Spanish,false,false,modelId=model.id,candidates=listOf(DictationLanguage.Spanish,DictationLanguage.English),automaticLanguage=true)
        for(language in DictationLanguage.entries){
            val options=original.copy(spoken=language,candidates=listOf(language),automaticLanguage=false)
            witness((model.forSpeech(options)!=null)==(language.code in model.languages))
            witness(model.forSpeech(options.copy(translate=true))==null)
        }
        witness(model.forSpeech(original)?.languages==original.languages&&Models.backupOptions(original.copy(modelId=old.id,backupModelId=model.id))?.modelId==model.id)
        witness(Models.selection(phone)==""&&Models.backupSelection(phone)=="")
        witness(Ears.offered&&Ears.on(phone)&&NativeFeatures.requiredSpeech(phone,original)==setOf(NativeFeature.Speech)&&NativeFeatures.speechProblem(phone,original)==null)
        val previous=original.copy(modelId=old.id)
        witness(NativeFeatures.requiredSpeech(phone,previous)==setOf(NativeFeature.Speech,NativeFeature.Recognition))
        Ears.choose(phone,false)
        witness(NativeFeatures.speechProblem(phone,original)==phone.getString(R.string.granite_q4_ears_required)&&NativeFeatures.speechProblem(phone,previous)==null)
        val failure=runCatching{OwnSpeech.open(phone,model,2)}.exceptionOrNull() as? SpeechUnavailable
        witness(failure?.reason==phone.getString(R.string.granite_q4_ears_required)&&failure.canRetryMemory==false)
        witness(Models.selection(phone)==""&&Models.backupSelection(phone)=="")
        Ears.choose(phone,true);Ears.refuse(phone,model.id)
        witness(NativeFeatures.speechProblem(phone,original)==phone.getString(R.string.granite_q4_ears_required)&&NativeFeatures.speechProblem(phone,previous)==null)
        Ears.choose(phone,true);witness(NativeFeatures.speechProblem(phone,original)==null)
        witness(Models.selection(phone)==""&&Models.backupSelection(phone)=="")
        println("Actual compiled Granite Q4 catalog/route replay $n witnesses; 61 previous rows identical; exact model pin, English-only comparison facts, seven languages, 532 vs 769 MiB admission estimates, Blood-only unavailable and re-enable, existing model unaffected; no real user/preferences/JNI/download.")
    }
}
