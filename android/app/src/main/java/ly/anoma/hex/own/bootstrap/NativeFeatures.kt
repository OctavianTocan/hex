package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.BuildConfig
import ly.anoma.hex.R
import ly.anoma.hex.speech.SpeechOptions
import ly.anoma.hex.speech.SpeechPreferences

/** Group IDs are stable same-package Android feature split names, not remote
 * shared-object names. All full builds behave exactly as before. On a starter,
 * no JNI class may be initialized before its OS-installed group is present. */
internal enum class NativeFeature(val split:String,val label:Int,val libraries:Set<String>){
    Speech("speech_core",R.string.feature_speech,setOf("libhexspeech.so","libears.so","libearsbase.so","libhexears.so","libhexearsbase.so")),
    Recognition("speech_extra",R.string.feature_recognition,setOf("libhexenglish.so")),
    Freya("freya",R.string.feature_freya,setOf("libhexfreya.so")),
    Voice("voice",R.string.feature_voice,setOf("libhexvoice.so")),
    Language("local_language",R.string.feature_language,setOf("libhexwords.so")),
    Annotation("annotation",R.string.feature_annotation,setOf("libhexannotate.so"));
}
internal object NativeFeatures {
    val starter get()=BuildConfig.OWN_FEATURE_STARTER
    @Volatile private var app:Context?=null
    fun attach(context:Context){app=context.applicationContext}
    fun installed(context:Context):Set<NativeFeature>{
        if(!starter)return NativeFeature.entries.toSet()
        val splits=runCatching{context.packageManager.getPackageInfo(context.packageName,0).splitNames.orEmpty().toSet()}.getOrDefault(emptySet())
        return NativeFeature.entries.filter{it.split in splits}.toSet()
    }
    fun has(context:Context,feature:NativeFeature)=!starter||feature in installed(context)
    fun has(feature:NativeFeature)=!starter||app?.let{has(it,feature)}==true
    fun requiredSpeech(context:Context,options:SpeechOptions):Set<NativeFeature>{
        if(options.modelId.isEmpty())return buildSet{
            add(NativeFeature.Speech)
            if(ly.anoma.hex.speech.engineFor(options)==ly.anoma.hex.speech.Engine.English)add(NativeFeature.Recognition)
        }
        val model=Models.pinned(context,options)
        if(model?.requiresBlood==true)return setOf(NativeFeature.Speech)
        return when(model?.engine){
            Engine.Freya->setOf(NativeFeature.Freya)
            Engine.Blood->setOf(NativeFeature.Speech)
            Engine.Transcribe->setOf(NativeFeature.Speech,NativeFeature.Recognition)
            null->emptySet()
        }
    }
    fun speechProblem(context:Context,options:SpeechOptions):String?{
        val model=Models.pinned(context,options)
        if(starter){
            val missing=requiredSpeech(context,options)-installed(context)
            if(missing.isNotEmpty())return context.getString(R.string.feature_missing_names,missing.joinToString{context.getString(it.label)})
        }
        return if(model?.requiresBlood==true&&!Ears.runs(context,model.id))context.getString(R.string.granite_q4_ears_required)else null
    }
    fun recorderMissing(context:Context,kind:RecorderLauncher.Kind,microphone:Boolean):Set<NativeFeature>{
        if(!starter)return emptySet()
        val needed=buildSet{
            if(kind==RecorderLauncher.Kind.Annotate)add(NativeFeature.Annotation)
            if(kind!=RecorderLauncher.Kind.Annotate||microphone)addAll(requiredSpeech(context,SpeechPreferences(context).options(null)))
        }
        return needed-installed(context)
    }
}
