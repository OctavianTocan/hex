package ly.anoma.hex.own

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Fold
import ly.anoma.hex.Label
import ly.anoma.hex.LocalAvailable
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechPreferences

/** An independent user-selected fallback, not another primary or an automatic download.
 * Selection and pending downloads use the normal one-model lifecycle. */
@Composable
internal fun BackupModelPicker(speech:SpeechPreferences,primary:String,all:List<Model>){
    val context=LocalContext.current
    val available=LocalAvailable.current
    val chosen=Models.backupChosen(context)
    val next=remember(OneModel.changes){OneModel.next(context,Task.BackupDictation)}
    val options=remember(primary,speech.language,speech.spoken,speech.candidates,speech.translation,speech.fastEnglish){speech.options(null)}
    val summary=if(chosen.isEmpty())stringResource(R.string.backup_none) else Models.nameFor(context,Models.backupModelId(chosen).orEmpty())
    val same=Models.backupModelId(chosen)==primary&&chosen.isNotEmpty()
    val current=Models.backupModelId(chosen)?.let{options.copy(modelId=it,backupModelId="")}
    val currentProblem=current?.let{Models.problem(context,it)}
    Fold(R.string.backup_title,if(same)stringResource(R.string.backup_same_primary)else summary){
        Label(stringResource(R.string.backup_detail),muted=true,size=14,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=16.dp))
        if(same)Label(stringResource(R.string.backup_same_primary),muted=true,lines=2,mod=Modifier.padding(horizontal=16.dp))
        else if(currentProblem!=null)Label(currentProblem,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=16.dp))
        val choose={id:String->OneModel.take(context,Task.BackupDictation,id)}
        Card(Modifier.selectableGroup()){
            ChoiceRow(stringResource(R.string.backup_none),stringResource(R.string.backup_none_detail),chosen.isEmpty(),factory=true){choose("")}
            Rule()
            CompositionLocalProvider(LocalAvailable provides (available&&primary.isNotEmpty())){
                ChoiceRow(stringResource(R.string.backup_automatic),if(primary.isEmpty())stringResource(R.string.backup_same_primary)else stringResource(R.string.backup_automatic_detail),
                    chosen==Models.AUTOMATIC_BACKUP){choose(Models.AUTOMATIC_BACKUP)}
            }
        }
        // Explicitly selected/pending dependencies, never every model or a startup download.
        val wanted=next?:chosen
        val wantedModel=Models.backupModelId(wanted)
        if(wantedModel!=null&&wantedModel!=primary){
            val stores=Task.BackupDictation.needs(context,wanted)
            if(stores.isNotEmpty()){
                LaunchedEffect(wanted,stores){stores.forEach{it.refresh(context)}}
                Card{
                    if(next!=null)Label(stringResource(R.string.backup_pending,Models.nameFor(context,wantedModel)),muted=true,mod=Modifier.padding(16.dp))
                    for(store in stores)key(store){
                        val state by store.state.collectAsState()
                        val model=all.firstOrNull{it.store===store}
                        val asset=LeanSpeechAssets.all.firstOrNull{it.store===store}
                        val name=model?.name?:asset?.let{stringResource(it.name)}?:Models.nameFor(context,wantedModel)
                        ly.anoma.hex.Entry(name+" · "+size(store.size),FileStatus(state),noteLines=2)
                        if(store.installed(context)==null&&state==ModelStore.State.Available)Action(stringResource(R.string.model_download)){store.download(context)}
                        if(OneModel.usedByOther(context,Task.BackupDictation,store)){
                            Label(stringResource(R.string.backup_shared),muted=true,mod=Modifier.padding(horizontal=16.dp))
                            if(state is ModelStore.State.Loading)ProgressMeter((state as ModelStore.State.Loading).received,store.size)
                            if(state is ModelStore.State.WaitingForWifi)Action(stringResource(R.string.own_model_mobile)){store.useMobileData(context)}
                            if(state is ModelStore.State.Retry)Action(stringResource(R.string.own_model_again)){store.download(context)}
                        }else Downloading(store,state,name){if(next!=null)OneModel.leave(context,Task.BackupDictation)else OneModel.stopBackupDownload(context,store)}
                    }
                }
            }
        }
        var query by rememberSaveable{mutableStateOf("")}
        OutlinedTextField(query,{query=it},singleLine=true,label={Label(stringResource(R.string.model_facts_search))},modifier=Modifier.fillMaxWidth().padding(horizontal=8.dp))
        fun listed(model:Model)=model.name.contains(query,true)||model.id.contains(query,true)
        val matches=all.filter(::listed).sortedWith(compareByDescending<Model>{it.store.installed(context)!=null}.thenBy{it.bytes}.thenBy{it.name})
        // Compose available models in this deliberate fold only, using the existing catalog.
        if(matches.isEmpty())Label(stringResource(R.string.model_facts_no_matches),muted=true,mod=Modifier.padding(16.dp))
        else Card(Modifier.selectableGroup()){
            for((i,model) in matches.withIndex())key(model.id){
                if(i>0)Rule()
                val state by model.store.state.collectAsState()
                val compatible=model.forSpeech(options)!=null
                val samePrimary=model.id==primary
                val nativeProblem=NativeFeatures.speechProblem(context,options.copy(modelId=model.id,backupModelId=""))
                val name=model.name
                val note=listOfNotNull(size(model.bytes)+" · "+stringResource(R.string.model_facts_ram,size(OwnSpeech.needs(model))),FileStatus(state),
                    if(samePrimary)stringResource(R.string.backup_same_primary)else if(!compatible)stringResource(R.string.backup_language)else nativeProblem,
                    if(next==model.id)stringResource(R.string.backup_pending,name)else null).joinToString("\n")
                CompositionLocalProvider(LocalAvailable provides (available&&!samePrimary&&compatible&&nativeProblem==null)){
                    ChoiceRow(name,note,chosen==model.id){choose(model.id)}
                }
            }
        }
    }
}
