package ly.anoma.hex.own

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ly.anoma.hex.speech.SpeechOutcomeMetrics
import java.util.UUID

/** Meeting has its own process and intentionally never initializes the app's local history stores.
 * An opaque, in-memory capability issued by the main process carries only numeric recording outcomes
 * back to the existing opt-in stores. A restarted main process cannot resurrect an old capability. */
internal object RecordingOutcomes {
    private const val TOKEN="outcome_token"
    private const val EVENT="outcome_event"
    private const val TERMINAL="outcome_terminal"
    private const val MODEL="outcome_model"
    private const val LANGUAGE="outcome_language"
    private const val METRICS="outcome_metrics"
    private val pending=LinkedHashMap<String,SpeechOutcomeMetrics>()
    private val keys=setOf("recognizedWords","formattedWords","formatRemovedWords","formatReplacedWords","formatAddedWords",
        "formatRetainedWords","formatTextChanged","audioMs","decodeMs","segments","segmentFailed","recovery","captureMs",
        "recordedMs","stills","videoRequested","videoSaved","micMuted","stopUser","stopGuard","stopLimit","stopFailure",
        "stopTimeout","stopDiscard","gapCount","captureProcessHeapMiB","transcriptEditable","shareWords","shareAudio","shareZip","shareStills")
    @Synchronized fun offer(context:Context,intent:Intent):Intent {
        if(PrivateTyping.on(context))return intent
        val ticket=SpeechOutcomeMetrics.start(SpeechOutcomeMetrics.Route.Meeting)?:return intent
        while(pending.size>=8)pending.remove(pending.keys.first())?.finish(SpeechOutcomeMetrics.End.Unknown)
        val token=UUID.randomUUID().toString()
        pending[token]=ticket
        return intent.putExtra(TOKEN,token)
    }
    fun token(intent:Intent?)=intent?.getStringExtra(TOKEN)?.takeIf{it.length==36}
    /** No text, recording path, transcript id, editor or audio ever crosses this internal receiver. */
    fun send(context:Context,token:String?,stage:SpeechOutcomeMetrics.Stage?=null,end:SpeechOutcomeMetrics.End?=null,
             model:String="",language:String="",details:Map<String,Long> = emptyMap()) {
        if(token==null||(stage==null)==(end==null))return
        val values=android.os.Bundle()
        val runtime=Runtime.getRuntime()
        values.putLong("captureProcessHeapMiB",(runtime.totalMemory()-runtime.freeMemory())/1048576L)
        for((key,value)in details)if(key in keys&&value>=0)values.putLong(key,value)
        runCatching { context.sendBroadcast(Intent(context,MeetingOutcomeReceiver::class.java).putExtra(TOKEN,token)
            .putExtra(EVENT,(stage?.name?:end!!.name)).putExtra(TERMINAL,end!=null)
            .putExtra(MODEL,model).putExtra(LANGUAGE,language).putExtra(METRICS,values)) }
    }
    @Synchronized fun receive(context:Context,intent:Intent){
        val token=token(intent)?:return
        val ticket=pending[token]?:return
        if(PrivateTyping.on(context)||!ticket.active){pending.remove(token);ticket.finish(SpeechOutcomeMetrics.End.Protected);return}
        val event=intent.getStringExtra(EVENT)?:return
        val values=intent.getBundleExtra(METRICS)
        val details=keys.mapNotNull{key->values?.takeIf{it.containsKey(key)}?.getLong(key)?.takeIf{it>=0}?.let{key to it}}.toMap()
        val model=intent.getStringExtra(MODEL).orEmpty()
        if(model.isNotEmpty())ticket.model(model,intent.getStringExtra(LANGUAGE).orEmpty())
        if(intent.getBooleanExtra(TERMINAL,false)){
            val end=SpeechOutcomeMetrics.End.entries.firstOrNull{it.name==event}?:return
            pending.remove(token);ticket.finish(end,details)
        }else SpeechOutcomeMetrics.Stage.entries.firstOrNull{it.name==event}?.let{ticket.stage(it,details)}
    }
    /** Sharing is an observed chooser launch, not delivery to a recipient. No recording identifier is persisted.
     * A prior recording may have been made before analytics were enabled; share has its own episode. */
    fun shared(context:Context,route:SpeechOutcomeMetrics.Route,details:Map<String,Long>){
        if(!PrivateTyping.on(context))SpeechOutcomeMetrics.start(route)?.apply{
            stage(SpeechOutcomeMetrics.Stage.SharedChooser,details)
            finish(SpeechOutcomeMetrics.End.ShareChooser)
        }
    }
}

/** App-private only, accepting an in-memory capability for the exact originally opted-in meeting. */
class MeetingOutcomeReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){RecordingOutcomes.receive(context,intent)}
}
