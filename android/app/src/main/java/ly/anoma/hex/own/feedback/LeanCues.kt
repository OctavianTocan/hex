package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.speech.SoundSet
import ly.anoma.hex.speech.SpeechPreferences

/** Classic feedback (including the shared Signature error cue) stays in the
 * bootstrap. All other exact cue families are optional complete data groups. */
internal object LeanCues {
    fun source(context:Context,set:SoundSet)=if(set==SoundSet.Classic)null else LeanData.source(context,"cue-${set.folder}")
    fun available(context:Context,set:SoundSet)=set==SoundSet.Classic||source(context,set)!=null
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
