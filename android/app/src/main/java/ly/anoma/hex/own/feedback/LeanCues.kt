package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.speech.SoundSet
import ly.anoma.hex.speech.SpeechPreferences

/** Classic feedback (including the shared Signature error cue) stays in the
 * bootstrap. All other exact cue families are optional complete data groups. */
internal object LeanCues {
    fun source(context:Context,set:SoundSet)=if(set==SoundSet.Classic)null else LeanData.source(context,"cue-${set.folder}")
    fun available(context:Context,set:SoundSet)=set==SoundSet.Classic||source(context,set)!=null
    /** A disposable exact start-cue preview for an uninstalled family. It is
     * neither a selected asset nor a session sound. The picker owns release. */
    internal class Preview(val file:java.io.File){fun close(){file.delete()}}
    fun previewStart(context:Context,set:SoundSet,wanted:()->Boolean):Preview? {
        if(!V3AssetTransfer.available||set==SoundSet.Classic||available(context,set)||!wanted())return null
        val key="cue-${set.folder}"
        val path=ly.anoma.hex.speech.soundAsset(set,ly.anoma.hex.speech.SoundCue.Start)?:return null
        val pin=LeanData.groups(context)[key]?.files?.firstOrNull{it.path==path}?:return null
        if(pin.bytes !in 1L..16_384L||pin.chunks!=1)return null
        var part:java.io.File?=null
        return try{
            val fragments=V3AssetTransfer.parts(context,key).getValue(path)
            val data=V3AssetTransfer.open(fragments,wanted){}.use{it.readBytes()}
            if(data.size.toLong()!=pin.bytes||java.security.MessageDigest.getInstance("SHA-256").digest(data).joinToString(""){"%02x".format(it)}!=pin.sha||
                ly.anoma.hex.speech.wavDurationMs(data)==null||!wanted())return null
            val file=java.io.File.createTempFile("cue-preview-",".wav",context.cacheDir);part=file
            file.outputStream().use{it.write(data)}
            if(!wanted())return null
            Preview(file).also{part=null}
        }catch(_:Exception){null}finally{part?.delete()}
    }
    fun selected(context:Context)=SpeechPreferences(context).soundSet.takeIf{it!=SoundSet.Classic}
    fun readyForSlim(context:Context):Boolean{
        val wanted=selected(context)?:return true
        return LeanData.retained(context,"cue-${wanted.folder}")&&wanted==selected(context)
    }
    fun prepareSelectedOffline(context:Context):Boolean{
        val wanted=selected(context)?:return true
        return LeanData.retain(context,"cue-${wanted.folder}"){wanted==selected(context)}&&readyForSlim(context)
    }
}
