package ly.anoma.hex.updates

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.own.NativeFeature
import ly.anoma.hex.own.NativeFeatures

@Composable internal fun FeatureComponentsCard(){
    if(!NativeFeatures.starter)return
    val context=LocalContext.current
    val activity=LocalLifecycleOwner.current
    val status by FeatureDelivery.state.collectAsState()
    val manifest by FeatureDelivery.manifest.collectAsState()
    DisposableEffect(activity){
        val watcher=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_RESUME){FeatureDelivery.visible=true;FeatureDelivery.reconcile(context)}
            if(event==Lifecycle.Event.ON_PAUSE)FeatureDelivery.visible=false
        }
        activity.lifecycle.addObserver(watcher)
        FeatureDelivery.visible=activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        FeatureDelivery.reconcile(context)
        onDispose{FeatureDelivery.visible=false;activity.lifecycle.removeObserver(watcher)}
    }
    val installed=NativeFeatures.installed(context)
    val busy=status.phase in setOf(FeatureDelivery.Phase.Checking,FeatureDelivery.Phase.Preserving,FeatureDelivery.Phase.Downloading,FeatureDelivery.Phase.Installing)
    Card{
        Entry(stringResource(R.string.feature_components),stringResource(R.string.feature_components_detail),noteLines=Int.MAX_VALUE)
        if(!busy&&status.phase!=FeatureDelivery.Phase.Confirm){
            Action(stringResource(R.string.feature_check)){FeatureDelivery.check(context)}
            val missing=NativeFeature.entries.toSet()-installed
            if(missing.isNotEmpty())Action(stringResource(R.string.feature_install_all)){
                FeatureDelivery.requestAddition(context,missing)
            }
        }
        for(feature in NativeFeature.entries){
            Rule();val ready=feature in installed;val data=manifest?.features?.get(feature)
            val name=stringResource(feature.label)
            val size=data?.let{android.text.format.Formatter.formatShortFileSize(context,it.bytes)}
            Entry(name,listOfNotNull(stringResource(if(ready)R.string.feature_installed else R.string.feature_not_installed),size).joinToString(" · "),noteLines=Int.MAX_VALUE)
            if(!ready&&!busy&&status.phase!=FeatureDelivery.Phase.Confirm)Action(stringResource(R.string.feature_install)){
                FeatureDelivery.requestAddition(context,setOf(feature))
            }
        }
        when(status.phase){
            FeatureDelivery.Phase.Checking->Entry(stringResource(R.string.feature_checking))
            FeatureDelivery.Phase.Preserving->Entry(stringResource(R.string.feature_migration_preserving,status.percent))
            FeatureDelivery.Phase.Downloading->Entry(stringResource(R.string.feature_downloading,status.percent))
            FeatureDelivery.Phase.Installing->Entry(stringResource(R.string.feature_installing))
            FeatureDelivery.Phase.Confirm->Action(stringResource(R.string.feature_confirm)){FeatureDelivery.continueConfirmation(context)}
            FeatureDelivery.Phase.Failed->Entry(stringResource(R.string.feature_failed),status.error,noteLines=Int.MAX_VALUE)
            FeatureDelivery.Phase.Idle->Unit
        }
        if(status.phase!=FeatureDelivery.Phase.Idle)Action(stringResource(R.string.home_cancel)){FeatureDelivery.cancel(context)}
    }
}


/** A deliberate same-package migration, shown only in Updates (not every
 * keyboard/settings surface). The full fallback is the ordinary update. */
internal fun requestCompactMigration(context:android.content.Context,release:Release)=FeatureDelivery.requestMigration(context,release)

@Composable internal fun CompactMigrationCard(){
    if(NativeFeatures.starter)return
    val context=LocalContext.current
    val release by Updates.compactOffer.collectAsState()
    val status by FeatureDelivery.state.collectAsState()
    val updatePhase by Updates.phase.collectAsState()
    val current=release
    if(current==null&&status.phase==FeatureDelivery.Phase.Idle)return
    val activity=LocalLifecycleOwner.current
    DisposableEffect(activity){
        val watcher=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_RESUME){FeatureDelivery.visible=true;FeatureDelivery.reconcile(context)}
            if(event==Lifecycle.Event.ON_PAUSE)FeatureDelivery.visible=false
        }
        activity.lifecycle.addObserver(watcher)
        FeatureDelivery.visible=activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        FeatureDelivery.reconcile(context)
        onDispose{FeatureDelivery.visible=false;activity.lifecycle.removeObserver(watcher)}
    }
    Card{
        Entry(stringResource(R.string.feature_migration_title),stringResource(R.string.feature_migration_detail),noteLines=Int.MAX_VALUE)
        when(status.phase){
            FeatureDelivery.Phase.Idle,FeatureDelivery.Phase.Failed->{
                if(status.phase==FeatureDelivery.Phase.Failed)Entry(stringResource(R.string.feature_failed),status.error,noteLines=Int.MAX_VALUE)
                if(current!=null&&!FeatureDelivery.active(context)){
                    if(updatePhase in listOf(Updates.Phase.Ready,Updates.Phase.Offline,Updates.Phase.Failed)&&Updates.componentActionAllowed(context))
                        Action(stringResource(R.string.feature_migration_action)){requestCompactMigration(context,current)}
                    else Entry(stringResource(R.string.feature_migration_wait))
                }
            }
            FeatureDelivery.Phase.Checking->Entry(stringResource(R.string.feature_checking))
            FeatureDelivery.Phase.Preserving->Entry(stringResource(R.string.feature_migration_preserving,status.percent))
            FeatureDelivery.Phase.Downloading->Entry(stringResource(R.string.feature_downloading,status.percent))
            FeatureDelivery.Phase.Installing->Entry(stringResource(R.string.feature_installing))
            FeatureDelivery.Phase.Confirm->Action(stringResource(R.string.feature_confirm)){FeatureDelivery.continueConfirmation(context)}
        }
        if(status.phase!=FeatureDelivery.Phase.Idle)Action(stringResource(R.string.home_cancel)){FeatureDelivery.cancel(context)}
    }
}
