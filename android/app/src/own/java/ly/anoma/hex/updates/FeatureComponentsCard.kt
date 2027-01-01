package ly.anoma.hex.updates

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
    val busy=status.phase in setOf(FeatureDelivery.Phase.Checking,FeatureDelivery.Phase.Downloading,FeatureDelivery.Phase.Installing)
    Card{
        Entry(stringResource(R.string.feature_components),stringResource(R.string.feature_components_detail),noteLines=Int.MAX_VALUE)
        if(!busy&&status.phase!=FeatureDelivery.Phase.Confirm)Action(stringResource(R.string.feature_check)){FeatureDelivery.check(context)}
        for(feature in NativeFeature.entries){
            Rule();val ready=feature in installed;val data=manifest?.features?.get(feature)
            val name=stringResource(feature.label)
            val size=data?.let{android.text.format.Formatter.formatShortFileSize(context,it.bytes)}
            Entry(name,listOfNotNull(stringResource(if(ready)R.string.feature_installed else R.string.feature_not_installed),size).joinToString(" · "),noteLines=Int.MAX_VALUE)
            if(!ready&&!busy&&status.phase!=FeatureDelivery.Phase.Confirm)Action(stringResource(R.string.feature_install)){
                if(!context.packageManager.canRequestPackageInstalls())context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.fromParts("package",context.packageName,null)))
                else FeatureDelivery.add(context,setOf(feature))
            }
        }
        when(status.phase){
            FeatureDelivery.Phase.Checking->Entry(stringResource(R.string.feature_checking))
            FeatureDelivery.Phase.Downloading->Entry(stringResource(R.string.feature_downloading,status.percent))
            FeatureDelivery.Phase.Installing->Entry(stringResource(R.string.feature_installing))
            FeatureDelivery.Phase.Confirm->Action(stringResource(R.string.feature_confirm)){FeatureDelivery.continueConfirmation(context)}
            FeatureDelivery.Phase.Failed->Entry(stringResource(R.string.feature_failed),status.error,noteLines=Int.MAX_VALUE)
            FeatureDelivery.Phase.Idle->Unit
        }
        if(status.phase!=FeatureDelivery.Phase.Idle)Action(stringResource(R.string.home_cancel)){FeatureDelivery.cancel(context)}
    }
}
