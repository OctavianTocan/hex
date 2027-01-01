package ly.anoma.hex.own

import android.content.Context

/** eSpeak's GPL-covered generated data, shared by only the chosen neural
 * voice families which need it. Preserve all existing other model files. */
internal object LeanVoiceData {
    fun selected(context:Context):Boolean=Voices.all(context).filter{it.spelled}.any{model->
        model.languages.any{language->Voices.choice(context,language)?.substringBefore('/')==model.id}
    }
    fun readyForSlim(context:Context)=!selected(context)||LeanData.retained(context,"voice-phonemes")
    fun prepareSelectedOffline(context:Context)=!selected(context)||LeanData.retain(context,"voice-phonemes"){selected(context)}&&readyForSlim(context)
}
