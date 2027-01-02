package ly.anoma.hex.own

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechOptions

/** Same six immutable public files pinned by prepareSpeechModel/prepareSmallSpeech.
 * Their exact bundled bytes remain preferred in this transition build. A
 * missing bundle can be explicitly downloaded by the existing ModelStore. */
internal object LeanSpeechAssets {
    internal class Asset(val name:Int,val path:String,id:String,size:Long,sha:String,url:String,extension:String){
        val store=ModelStore(id,size,sha,url,extension,wifiFirst=true,resumeInForeground=true)
        private var bundled: Boolean?=null
        @Synchronized fun bundled(context:Context):Boolean=bundled?:runCatching{
            context.assets.list(path.substringBeforeLast('/',"" )).orEmpty().contains(path.substringAfterLast('/'))
        }.getOrDefault(false).also{bundled=it}
        fun present(context:Context)=bundled(context)||store.installed(context)!=null
        fun local(context:Context):File?=if(bundled(context))null else store.verified(context)
        fun open(context:Context):InputStream=if(bundled(context))context.assets.open(path)else store.verified(context)?.inputStream()?:throw IOException("Speech support file is not installed")
        fun retain(context:Context,wanted:()->Boolean={true})=store.retainBundled(context,path,wanted)
    }
    private const val WHISPER="https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1"
    private const val TINYASR="https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models"
    private const val FIRE="https://huggingface.co/audio-cpp/audio.cpp-gguf/resolve/0dc9c9307387635eb7731ae879671026c6994824"
    private const val FREYA="https://huggingface.co/freyavoice/miskal-en/resolve/498b3147c4750e775a09d7de59778cbc600a9b82"
    val tiny=Asset(R.string.lean_speech_tiny,"whisper-tiny.bin","bootstrap-whisper-tiny",32152673L,"818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7","$WHISPER/ggml-tiny-q5_1.bin","bin")
    val silero=Asset(R.string.lean_speech_silero,"tinyasr/silero_vad.onnx.gz.bin","bootstrap-silero",1936861L,"4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13","$TINYASR/silero_vad.onnx.gz","gz")
    val lid=Asset(R.string.lean_speech_lid,"tinyasr/tinylid.bin.gz.bin","bootstrap-lid",3877996L,"40237963d6012b31ac8a62a3efe887f0a1a1a07ed6dd99bf0b3e48b739029876","$TINYASR/tinylid.bin.gz","gz")
    val fire=Asset(R.string.lean_speech_fire,"ears/firered-vad.gguf","bootstrap-firered",2368640L,"f3019a3b9f8343aa998110bf31d04f086ee75da00f60768c396d1583e3993968","$FIRE/FireRedVAD-GGUF/firered-vad-f32.gguf","gguf")
    val pieces=Asset(R.string.lean_speech_pieces,"freya/pieces.model","bootstrap-freya-pieces",15934L,"277660be595c3c99abecbcc7b5375507920cf76a6a6d7f765389cd3331f74d4f","$FREYA/spm-en-1024-v1.model","model")
    val language=Asset(R.string.lean_speech_language,"freya/language.tlm","bootstrap-freya-language",1881486L,"f1fb40d83faffa30197b8da262674967e274bce09cd88d2cea32729e2ae0053f","$FREYA/miskal-en-lm.tlm","tlm")
    val all=listOf(tiny,silero,lid,fire,pieces,language)
    fun isDependency(store:ModelStore)=all.any{it.store===store}
    fun needs(context:Context,id:String): List<Asset>{
        val model=if(id.isEmpty())null else Models.all(context).firstOrNull{it.id==id}
        return when{
            id.isEmpty()->listOf(tiny)+(if(listOf("hex-tiny","hex-small","hex-english").any{Ears.runs(context,it)})listOf(silero,fire)else emptyList())
            model?.engine==Engine.Freya->listOf(pieces,language)
            model?.engine==Engine.Blood->listOf(silero,lid)
            model!=null&&Ears.runs(context,model.id)->listOf(silero,fire)
            else->emptyList()
        }
    }
    fun requiredDownloads(context:Context,id:String)=needs(context,id).filterNot{it.bundled(context)}.map{it.store}
    /** A capture never starts a download. The user can do so in Setup/Models.
     * A working Standard/English model does not require the optional Tiny fallback to be installed first. */
    fun problem(context:Context,options:SpeechOptions):String?{
        val required=needs(context,options.modelId)
        val missing=required.filterNot{it.present(context)}.filterNot{it===tiny&&
            (ModelStore.small.installed(context)!=null||ly.anoma.hex.speech.engineFor(options)==ly.anoma.hex.speech.Engine.English&&ModelStore.english.installed(context)!=null)}
        return if(missing.isEmpty())null else context.getString(R.string.lean_speech_missing,missing.joinToString{context.getString(it.name)})
    }
    /** Full bridge snapshots the actual installed bundle, not only the active
     * engine. All six pinned support files can be reused without network. */
    fun bundledAssets(context:Context)=all.filter{it.bundled(context)}
    fun missingRetentionBytes(context:Context,assets:List<Asset>)=assets.filterNot{it.store.retainedVerified(context)}.sumOf{it.store.size}
    fun retained(context:Context,assets:List<Asset>)=assets.all{it.store.retainedVerified(context)}
    fun prepareBundledOffline(context:Context,assets:List<Asset>,wanted:()->Boolean,accepted:()->Unit):Boolean {
        for(asset in assets){if(!wanted()||!asset.retain(context,wanted)||!wanted())return false;accepted()}
        return wanted()
    }
    fun chosen(context:Context)=(needs(context,Models.selection(context))+
        Models.backupModelId(Models.backupSelection(context))?.let{needs(context,it)}.orEmpty()).distinct()
    fun readyForSlim(context:Context):Boolean{
        val snapshot=chosen(context)
        return snapshot.all{it.store.verified(context)!=null}&&snapshot==chosen(context)
    }
    fun prepareSelectedOffline(context:Context):Boolean{
        val snapshot=chosen(context)
        return snapshot.all{it in chosen(context)&&it.retain(context)}&&snapshot==chosen(context)&&readyForSlim(context)
    }
}
