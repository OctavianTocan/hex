package ly.anoma.hex

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import ly.anoma.hex.own.LeanCues
import ly.anoma.hex.own.LeanData
import ly.anoma.hex.own.V3AssetTransfer
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.SoundCue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.speech.DictationSounds
import ly.anoma.hex.speech.SoundSet

/** A sound set's name, desktop Hex's English names. */
internal val SoundSet.label get() = when (this) {
    SoundSet.Classic -> R.string.sound_set_classic
    SoundSet.Signature -> R.string.sound_set_signature
    SoundSet.Click -> R.string.sound_set_click
    SoundSet.Soft -> R.string.sound_set_soft
    SoundSet.Wood -> R.string.sound_set_wood
    SoundSet.Analog -> R.string.sound_set_analog
    SoundSet.Thock -> R.string.sound_set_thock
    SoundSet.Chip -> R.string.sfx_chip
    SoundSet.Laser -> R.string.sfx_laser
    SoundSet.Switch -> R.string.sfx_switch
    SoundSet.Forge -> R.string.sfx_forge
    SoundSet.Mana -> R.string.sfx_mana
    SoundSet.BubbleJet -> R.string.sfx_bubblejet
    SoundSet.Glitch -> R.string.sfx_glitch
    SoundSet.Radar -> R.string.sfx_radar
    SoundSet.Astro -> R.string.sfx_astro
    SoundSet.Rune -> R.string.sfx_rune
}

/** What a set sounds like, as desktop Hex's sound picker says. */
private val SoundSet.character get() = when (this) {
    SoundSet.Classic -> R.string.sound_set_classic_detail
    SoundSet.Signature -> R.string.sound_set_signature_detail
    SoundSet.Click -> R.string.sound_set_click_detail
    SoundSet.Soft -> R.string.sound_set_soft_detail
    SoundSet.Wood -> R.string.sound_set_wood_detail
    SoundSet.Analog -> R.string.sound_set_analog_detail
    SoundSet.Thock -> R.string.sound_set_thock_detail
    SoundSet.Chip -> R.string.sfx_chip_detail
    SoundSet.Laser -> R.string.sfx_laser_detail
    SoundSet.Switch -> R.string.sfx_switch_detail
    SoundSet.Forge -> R.string.sfx_forge_detail
    SoundSet.Mana -> R.string.sfx_mana_detail
    SoundSet.BubbleJet -> R.string.sfx_bubblejet_detail
    SoundSet.Glitch -> R.string.sfx_glitch_detail
    SoundSet.Radar -> R.string.sfx_radar_detail
    SoundSet.Astro -> R.string.sfx_astro_detail
    SoundSet.Rune -> R.string.sfx_rune_detail
}

/** Labs › Dictation sounds and, while it is on, its Sound row. Off frees the loaded sounds. */
@Composable internal fun DictationSoundRows(on: Boolean, set: SoundSet, turn: (Boolean) -> Unit, pick: () -> Unit) {
    Toggle(stringResource(R.string.dictation_sounds), stringResource(R.string.dictation_sounds_detail), on,
        noteLines = Int.MAX_VALUE) {
        turn(it)
        if (!it) DictationSounds.release()
    }
    run {
        Rule()
        Entry(stringResource(R.string.dictation_sound), value = stringResource(set.label), action = pick)
    }
}

/** Existing sound families, with an explicit listen action separate from
 * choosing. A missing optional family may play one exact temporary start cue;
 * selecting it installs only that complete family before changing the setting. */
private data class CueRequest(val set:SoundSet,val prior:SoundSet,val preview:Boolean,val ticket:Long)
@Composable internal fun SoundSetPage(chosen: SoundSet, revision: Int, choose: (SoundSet) -> Unit) {
    val context = LocalContext.current
    var request by remember{mutableStateOf<CueRequest?>(null)}
    var failed by remember{mutableStateOf<SoundSet?>(null)}
    var availabilityRevision by remember{mutableIntStateOf(0)}
    val chooseNow by rememberUpdatedState(choose)
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP){request=null;DictationSounds.endPreview()}}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer);DictationSounds.endPreview()}
    }
    val remaining by produceState<Map<SoundSet,Long>>(emptyMap(),context,availabilityRevision){
        if(V3AssetTransfer.available)value=withContext(Dispatchers.IO){SoundSet.entries.filter{!LeanCues.available(context,it)}.associateWith{LeanData.missingBytes(context,"cue-${it.folder}")}}
    }
    LaunchedEffect(request,chosen){
        val mine=request?:return@LaunchedEffect
        if(chosen!=mine.prior){request=null;return@LaunchedEffect}
        var disposable:LeanCues.Preview?=null
        try{
            val success=withContext(Dispatchers.IO){
                val job=currentCoroutineContext()[Job]?:return@withContext false
                val wanted={job.isActive&&SpeechPreferences(context).soundSet==mine.prior}
                if(mine.preview){disposable=LeanCues.previewStart(context,mine.set,wanted);disposable!=null}
                else V3AssetTransfer.installGroup(context,"cue-${mine.set.folder}",wanted){}
            }
            if(request!=mine||chosen!=mine.prior)return@LaunchedEffect
            request=null;availabilityRevision++
            if(success){
                if(mine.preview){disposable?.let{DictationSounds.auditionPreview(context,it,mine.ticket);disposable=null}}
                else if(LeanCues.available(context,mine.set)&&chosen!=mine.set)chooseNow(mine.set)
            }else failed=mine.set
        }finally{disposable?.close()}
    }
    ly.anoma.hex.own.SoundFamilyTitle(R.string.dictation_sound, chosen, SoundSet.Classic, ly.anoma.hex.own.Tonette.cues.keys, revision){
        request=null;DictationSounds.endPreview();chooseNow(it)
    }
    Card {
        SoundSet.entries.forEachIndexed { i, it ->
            if (i != 0) Rule()
            val available=LeanCues.available(context,it)
            val bytes=remaining[it]?:0L
            val note=if(available)stringResource(it.character)
                else if(V3AssetTransfer.available&&bytes>0L)stringResource(R.string.lean_data_download_size,android.text.format.Formatter.formatShortFileSize(context,bytes))
                else stringResource(R.string.lean_cue_missing)
            ChoiceRow(stringResource(it.label),note,it==chosen,it==SoundSet.Classic,action={
                if(available){request=null;failed=null;DictationSounds.endPreview();if(chosen!=it)chooseNow(it)}
                else if(V3AssetTransfer.available){failed=null;request=CueRequest(it,chosen,false,DictationSounds.beginPreviewRequest())}
            })
            if(available||V3AssetTransfer.available){
                val mine=request
                if(mine!=null&&mine.set==it){
                    Label(stringResource(if(mine.preview)R.string.lean_cue_preparing_preview else R.string.lean_cue_installing),size=14,muted=true)
                    Action(stringResource(R.string.home_cancel)){request=null;DictationSounds.endPreview()}
                }else {
                    Action(stringResource(if(available)R.string.lean_cue_listen else R.string.lean_cue_listen_start)){
                        failed=null;request=null
                        if(available)DictationSounds.audition(context,it)
                        else if(SpeechPreferences(context).dictationSounds)request=CueRequest(it,chosen,true,DictationSounds.beginPreviewRequest())
                        else DictationSounds.audition(context,it,SoundCue.Start)
                    }
                }
                if(failed==it)Label(stringResource(R.string.lean_typing_download_failed),size=14,muted=true)
            }
        }
    }
}
