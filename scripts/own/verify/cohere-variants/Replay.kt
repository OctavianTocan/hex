package ly.anoma.hex.verify

import java.io.File
import ly.anoma.hex.own.CohereVariants
import ly.anoma.hex.own.Models as DictationModels
import ly.anoma.hex.own.ModelCatalogFacts
import ly.anoma.hex.own.OwnSpeech
import ly.anoma.hex.own.Engine
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.Style

/** Actual compiled Model/SpeechCatalog, exact pin metadata, display-family
 * and admission logic over the two ordinary APKs' metadata. No model file acquisition. */
object CohereVariantsReplay {
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args[0]);val prior=File(args[1])
        fun rows(root:File)=root.resolve("models/own.txt").readLines().filter{it.isNotBlank()}.associateBy{it.substringBefore('\t')}
        val before=rows(prior);val after=rows(assets)
        var checks=0
        fun witness(value:Boolean){check(value);checks++}
        witness(before.size==57&&after.size==61&&before.all{(id,row)->after[id]==row})
        val phone=Phone(assets)
        val all=DictationModels.all(phone)
        val family=CohereVariants.full(all)
        witness(family.size==5&&family.map{it.id}==CohereVariants.members.map{it.id})
        witness(all.filterNot{CohereVariants.additional(it.id)}.map{it.id}==all.filter{it.id in before}.map{it.id})
        witness(family.none{it.id.contains("Nano")}&&CohereVariants.member("CohereTranscribe2Nano")==null)
        val expected=listOf(
            Triple(1404711296L,1713L,1.38),Triple(1660023168L,1980L,1.36),Triple(1644573056L,1964L,1.32),
            Triple(1838045568L,2167L,1.37),Triple(2352361856L,2707L,1.37)
        )
        val english=DictationLanguage.English;val spanish=DictationLanguage.Spanish
        val primary=family.last()
        val primaryFacts=checkNotNull(ModelCatalogFacts.speech(phone,primary))
        val primaryTest=primaryFacts.benchmarks.first{it.key=="wer_librispeech_test_clean"}
        witness(primary.id=="CohereTranscribe2"&&primary.store.matchesPin("5541edf296d1c2eac72aa299d653ad750dc1161c8986e1a3df560c3f1507d9ca","c5ee570b152bafdede71a08da15a10526d889209"))
        witness(primaryTest.group!=null&&primaryTest.percent==1.37)
        val original=SpeechOptions(Style.Verbatim,spanish,false,false,modelId=primary.id,candidates=listOf(spanish,english),automaticLanguage=true)
        for((i,model) in family.withIndex()){
            val (bytes,room,wer)=expected[i]
            val raw=after.getValue(model.id).split('\t')
            val facts=checkNotNull(ModelCatalogFacts.speech(phone,model))
            val test=facts.benchmarks.first{it.language=="en"&&it.dataset.startsWith("LibriSpeech test-clean")}
            witness(model.bytes==bytes&&model.store.size==bytes&&OwnSpeech.needs(model)/1048576+1==room)
            witness(facts.sha==raw[3]&&facts.architecture=="cohere_v2"&&facts.parameters==2147302279L&&facts.license=="apache-2.0"&&facts.verified)
            witness(test.percent==wer&&(if(i==2)test.group==null&&!test.comparable(primaryTest)else test.comparable(primaryTest)))
            witness(model.engine==Engine.Transcribe&&model.languages==primary.languages&&model.hint&&DictationModels.seconds(model.id)==35)
            witness(model.forSpeech(original.copy(modelId=model.id))?.spoken==spanish&&model.forSpeech(original.copy(translate=true))==null)
            val backup=DictationModels.backupOptions(original.copy(backupModelId=model.id))
            witness(if(i==4)backup==null else backup?.modelId==model.id&&backup.candidates==original.candidates)
            witness(ModelCatalogFacts.matches(phone,model,CohereVariants.member(model.id)!!.quant.substringBefore(" / ").substringBefore('_')))
        }
        witness(family.map{it.store.fileName}.toSet().size==5)
        witness(DictationModels.selection(phone)==""&&DictationModels.backupSelection(phone)=="")
        for((model,pin) in family.zip(expected))println("${model.id} ${model.bytes}B ${pin.second}MiB upstream WER ${pin.third}%")
        println("Actual compiled Cohere family replay: $checks witnesses, original 57 catalog rows byte-identical; five distinct full pins, exact metadata, unchanged original and Nano routes, separate mixed test, memory and EN/ES/backup selection. No downloaded weights or Android inference.")
    }
}
