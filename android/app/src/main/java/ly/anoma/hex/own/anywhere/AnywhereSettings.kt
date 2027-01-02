package ly.anoma.hex.own

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.IdleBubbleLook

/** Only an explicit tile or Settings action summons the bubble. This visible Activity obtains Android permissions. */
class AnywherePermissionActivity:ComponentActivity(){
    private var revision by mutableIntStateOf(0)
    private var requested=false
    private val notifications=registerForActivityResult(ActivityResultContracts.RequestPermission()){revision++;resumeShow()}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge()
        requested=savedInstanceState?.getBoolean("asked")==true||savedInstanceState==null&&intent.action==SHOW&&intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY==0
        intent.action=null
        setContent{HexTheme{Column(Modifier.fillMaxSize().background(hexColorResource(R.color.page)).safeDrawingPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            revision
            Label(stringResource(R.string.anywhere_title),size=26)
            Label(stringResource(R.string.anywhere_permissions_note),muted=true,lines=Int.MAX_VALUE)
            Card{
                if(!Settings.canDrawOverlays(this@AnywherePermissionActivity))Entry(stringResource(R.string.anywhere_overlay),stringResource(R.string.anywhere_overlay_note),action={requested=true;startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))})
                else if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)Entry(stringResource(R.string.anywhere_notifications),stringResource(R.string.anywhere_notifications_note),action={requested=true;notifications.launch(Manifest.permission.POST_NOTIFICATIONS)})
                else if(!AnywhereService.canShow(this@AnywherePermissionActivity))Entry(stringResource(R.string.anywhere_notifications),stringResource(R.string.anywhere_notifications_note),action={requested=true;startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))})
                else Entry(stringResource(R.string.anywhere_show),action={requested=true;resumeShow()})
            }
            Action(stringResource(R.string.quick_close)){finish()}
        }}}
    }
    override fun onResume(){super.onResume();revision++;resumeShow()}
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putBoolean("asked",requested)}
    private fun resumeShow(){if(requested&&AnywhereService.canShow(this)){requested=false;if(AnywhereService.show(this))finish()else {revision++;android.widget.Toast.makeText(this,R.string.anywhere_window_failed,android.widget.Toast.LENGTH_LONG).show()}}}
    companion object{const val SHOW="ly.anoma.hex.anywhere.REQUEST"}
}

@Composable internal fun AnywhereSettings(){
    val context=LocalContext.current;val look=remember{AnywhereLook(context)}
    var on by remember{mutableStateOf(AnywhereLink.enabled)};var size by remember{mutableIntStateOf(look.size)};var opacity by remember{mutableIntStateOf(look.opacity)}
    var actions by remember{mutableStateOf(look.shortcuts)}
    var style by remember{mutableStateOf(look.menuStyle)};var motion by remember{mutableStateOf(look.motionStyle)}
    var hold by remember{mutableStateOf(look.holdStyle)};var close by remember{mutableStateOf(look.closeMotion)}
    var select by remember{mutableStateOf(look.selectMotion)};var morph by remember{mutableStateOf(look.morphStyle)}
    var overridesOpen by remember{mutableStateOf(false)};var closeOpen by remember{mutableStateOf(false)};var selectOpen by remember{mutableStateOf(false)};var morphOpen by remember{mutableStateOf(false)}
    var example by remember{mutableStateOf<AnywhereAction?>(null)}
    val preview=remember(context){AnywherePreviewHost(context){example=it}}
    DisposableEffect(preview){onDispose{preview.close()}}
    fun changed(){AnywhereLink.tell();preview.refresh()}
    var styleOpen by remember{mutableStateOf(false)};var motionOpen by remember{mutableStateOf(false)};var holdOpen by remember{mutableStateOf(false)}
    var tiny by remember{mutableStateOf(look.tinyIdle)};var idleSize by remember{mutableIntStateOf(look.idleSize)};var idleSeconds by remember{mutableIntStateOf(look.idleSeconds)}
    DisposableEffect(Unit){val update:()->Unit={on=AnywhereLink.enabled};AnywhereLink.heard+=update;onDispose{AnywhereLink.heard-=update}}
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
        Label(stringResource(R.string.anywhere_permissions_note),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=7.dp))
        Card{
            Entry(stringResource(if(on)R.string.anywhere_hide else R.string.anywhere_show),action={if(on)AnywhereService.hide(context)else context.startActivity(Intent(context,AnywherePermissionActivity::class.java).setAction(AnywherePermissionActivity.SHOW))})
            Rule();Entry(stringResource(R.string.anywhere_tile),stringResource(R.string.anywhere_tile_note),action={
                if(Build.VERSION.SDK_INT>=33)runCatching{context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(ComponentName(context,AnywhereTile::class.java),context.getString(R.string.anywhere_title),Icon.createWithResource(context,R.drawable.ic_tile_anywhere),context.mainExecutor){}}
                else android.widget.Toast.makeText(context,R.string.anywhere_tile_note,android.widget.Toast.LENGTH_LONG).show()
            })
        }
        Label(stringResource(R.string.anywhere_preview_title),size=17,mod=Modifier.padding(horizontal=7.dp))
        Card{
            AndroidView(factory={preview},update={it.refresh()},modifier=Modifier.fillMaxWidth().height(310.dp).background(hexColorResource(R.color.keyboard)))
            Rule();Entry(stringResource(R.string.anywhere_replay),stringResource(R.string.anywhere_preview_note),action={example=null;preview.replay()})
            example?.let{chosen->Label(stringResource(R.string.anywhere_preview_selected,stringResource(chosen.title)),size=13,muted=true,mod=Modifier.padding(12.dp))}
        }
        Card{
            Entry(stringResource(R.string.anywhere_menu_style),stringResource(style.note),value=stringResource(style.title),action={styleOpen=!styleOpen},dropdown=true,expanded=styleOpen)
            if(styleOpen)AnywhereMenuStyle.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),stringResource(item.note),selected=style==item,factory=item==AnywhereMenuStyle.Bloom){style=item;look.menuStyle=item;changed();preview.replay()}}
            Rule();Entry(stringResource(R.string.anywhere_motion_style),stringResource(motion.note),value=stringResource(motion.title),action={motionOpen=!motionOpen},dropdown=true,expanded=motionOpen)
            if(motionOpen)AnywhereMotionStyle.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),stringResource(item.note),selected=motion==item,factory=item==AnywhereMotionStyle.Expressive){motion=item;look.motionStyle=item;changed();preview.replay()}}
            Rule();Entry(stringResource(R.string.anywhere_motion_detail),stringResource(R.string.anywhere_motion_detail_note),action={overridesOpen=!overridesOpen},dropdown=true,expanded=overridesOpen)
            if(overridesOpen){
                Rule();Entry(stringResource(R.string.anywhere_close_motion),value=stringResource(close.title),action={closeOpen=!closeOpen},dropdown=true,expanded=closeOpen)
                if(closeOpen)AnywhereMotionOverride.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),selected=close==item,factory=item==AnywhereMotionOverride.Follow){close=item;look.closeMotion=item;changed();preview.replay()}}
                Rule();Entry(stringResource(R.string.anywhere_select_motion),value=stringResource(select.title),action={selectOpen=!selectOpen},dropdown=true,expanded=selectOpen)
                if(selectOpen)AnywhereMotionOverride.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),selected=select==item,factory=item==AnywhereMotionOverride.Follow){select=item;look.selectMotion=item;changed();preview.replay()}}
                Rule();Entry(stringResource(R.string.anywhere_morph_style),value=stringResource(morph.title),action={morphOpen=!morphOpen},dropdown=true,expanded=morphOpen)
                if(morphOpen)AnywhereMorphStyle.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),selected=morph==item,factory=item==AnywhereMorphStyle.Follow){morph=item;look.morphStyle=item;changed();preview.replay()}}
            }
            Rule();Entry(stringResource(R.string.anywhere_hold_style),stringResource(hold.note),value=stringResource(hold.title),action={holdOpen=!holdOpen},dropdown=true,expanded=holdOpen)
            if(holdOpen)AnywhereHoldStyle.entries.forEach{item->Rule();ChoiceRow(stringResource(item.title),stringResource(item.note),selected=hold==item,factory=item==AnywhereHoldStyle.Move){hold=item;look.holdStyle=item;changed()}}
        }
        Card{
            Percent(R.string.anywhere_size,size,AnywhereLook.SIZE,{size=it},default=AnywhereLook.DEFAULT){look.size=size;changed()}
            Rule();Percent(R.string.floating_opacity,opacity,AnywhereLook.OPACITY,{opacity=it},default=100){look.opacity=opacity;changed()}
            Rule();Toggle(stringResource(R.string.idle_floaty),stringResource(R.string.idle_floaty_note),tiny,default=false){tiny=it;look.tinyIdle=it;changed()}
            Needs(tiny,R.string.idle_floaty){
                Rule();Percent(R.string.idle_floaty_size,idleSize,IdleBubbleLook.SIZE,{idleSize=it},default=IdleBubbleLook.DEFAULT_SIZE){look.idleSize=idleSize;changed()}
                Rule();Percent(R.string.idle_floaty_delay,idleSeconds,IdleBubbleLook.SECONDS,{idleSeconds=it},unit=R.string.idle_floaty_seconds,default=IdleBubbleLook.DEFAULT_SECONDS){look.idleSeconds=idleSeconds;changed()}
            }
            Rule();Entry(stringResource(R.string.anywhere_reset_position),action={look.reset();AnywhereLink.tell()})
        }
        Fold(R.string.recorder_style){RecorderStyleControls()}
        FloatingGestureControls()
        Label(stringResource(R.string.anywhere_shortcuts),size=17,mod=Modifier.padding(horizontal=7.dp))
        Card { AnywhereAction.recorders.forEachIndexed{i,action->
            if(i>0)Rule()
            Toggle(stringResource(action.title),null,action in actions,default=true){enabled->
                val next=if(enabled)AnywhereAction.recorders.filter{it in actions||it==action}else actions.filterNot{it==action}
                if(next.isNotEmpty()){actions=next;look.shortcuts=next;changed()}
            }
        }}
        Label(stringResource(R.string.anywhere_settings_always),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=7.dp))
        Label(stringResource(hold.note),size=14,muted=true,lines=Int.MAX_VALUE,mod=Modifier.padding(horizontal=7.dp))
    }
}
