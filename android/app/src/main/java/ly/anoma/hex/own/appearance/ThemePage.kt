package ly.anoma.hex.own

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Fold
import ly.anoma.hex.Label
import ly.anoma.hex.LocalSearchTarget
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.SettingsMetrics
import ly.anoma.hex.settingsSearchFold
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.own.hexColorResource as colorResource

/** Actual selected keyboard above a compact searchable list. No separate
 * pretend theme keyboard, no automatic input focus or personal content. */
@Composable
internal fun ThemePage(typing: TypingPreferences, revision: Int, customize: () -> Unit,
                       appearance: (LookPart) -> Unit, controls: @Composable () -> Unit) {
    val activity = LocalContext.current as? Activity ?: return
    val change = Themes.changes
    val look = remember(activity) { KeyLook(activity) }
    val chosen = Themes.chosen(activity)
    val shade = Themes.shade(activity)
    val dark = shade == Shade.Dark || shade == Shade.Automatic && isSystemInDarkTheme()
    val all = remember(activity,change,dark) { Themes.all(activity) }
    val sample = remember(revision,change) { appearanceSample(activity,typing,look) }
    var sought by rememberSaveable { mutableStateOf("") }
    val query = settingsSearchFold(sought.trim())
    val gameQuery = settingsSearchFold(stringResource(R.string.theme_search_games))
    val found = remember(all,query,gameQuery) {
        if(query.isBlank()) all else all.filter { theme ->
            settingsSearchFold(theme.name).contains(query,true) || theme.game?.let {
                settingsSearchFold(it).contains(query,true) || query.equals("games",true) || query.equals("game",true) || query.equals(gameQuery,true)
            } == true
        }
    }
    val list = rememberLazyListState()
    val target = LocalSearchTarget.current
    LaunchedEffect(query) { if(query.isNotBlank()) list.scrollToItem(0) }
    LaunchedEffect(target,found) {
        val index = found.indexOfFirst { it.name == target }
        if(index >= 0) list.scrollToItem(index + if(query.isBlank()) 1 else 0)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 320.dp
        val previewWidth = minOf(maxWidth,maxHeight * .52f)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if(!compact) ThemePreview(activity,typing,look,sample,previewWidth,appearance)
            if(look.knobPalette!=KnobPalette.Off||look.phonePalette!=PhonePalette.Off)
                Label(stringResource(if(look.knobPalette!=KnobPalette.Off)R.string.knob_saved_colors else R.string.phone_palette_overrides_theme),
                    size=13,muted=true,mod=Modifier.padding(horizontal=7.dp))
            ThemeSearch(sought) { sought = it }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().selectableGroup(), state=list,contentPadding=PaddingValues(bottom=24.dp)) {
                    if(query.isBlank()) item(key="theme-options") {
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Fold(R.string.theme_options,stringResource(when(shade) {
                                Shade.Automatic -> R.string.own_theme_automatic
                                Shade.Light -> R.string.own_theme_light
                                Shade.Dark -> R.string.own_theme_dark
                            })) {
                                SettingTitle(R.string.own_theme,chosen,GoogleThemes.PHONE) { Themes.choose(activity,id=it) }
                                Choice(listOf(R.string.own_theme_automatic,R.string.own_theme_light,R.string.own_theme_dark),shade.ordinal) {
                                    Themes.choose(activity,shade=Shade.entries[it])
                                }
                                controls()
                                Card { Entry(stringResource(R.string.own_paint),value=all.firstOrNull{it.id==chosen}?.name.orEmpty()+"  ›",action=customize) }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    if(found.isEmpty()) item { Label(stringResource(R.string.own_theme_none),muted=true,mod=Modifier.padding(12.dp)) }
                    itemsIndexed(found,key={_,theme->theme.id}) { index, theme ->
                        val radius=SettingsMetrics.CARD_RADIUS.dp
                        val top=if(index==0)radius else 3.dp
                        val bottom=if(index==found.lastIndex)radius else 3.dp
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top,top,bottom,bottom)).background(colorResource(R.color.sheet))) {
                            ThemeRow(theme,if(dark)theme.night else theme.day,theme.id==chosen) { Themes.choose(activity,id=theme.id) }
                            if(index!=found.lastIndex) Rule()
                        }
                    }
                }
                val page=colorResource(R.color.page)
                if(list.canScrollBackward) Spacer(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(10.dp)
                    .background(Brush.verticalGradient(listOf(page,Color.Transparent))))
                if(list.canScrollForward) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(14.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent,page))))
            }
        }
    }
}

@Composable
private fun ThemePreview(activity: Activity, typing: TypingPreferences,look:KeyLook,sample:KeySample,
                         previewWidth: androidx.compose.ui.unit.Dp, appearance: (LookPart)->Unit) {
    var replay by remember { mutableIntStateOf(0) }
    var editor by remember { mutableStateOf(PreviewEditor()) }
    var pressed by remember { mutableStateOf<Char?>(null) }
    LaunchedEffect(replay) {
        if(replay==0) return@LaunchedEffect
        editor=PreviewEditor()
        pressed=null
        val buddy=sample.buddy!=TypingBuddy.Off
        if(buddy&&SceneMotionSetting.enabled(activity)) delay(BuddyHabitat.FIRST_TOUCH_MS)
        try {
            for(c in previewSequence(activity,typing,buddy)) {
                editor=editor.key(c,typing,sampleLanguage(activity,typing));pressed=c
                delay(if(buddy&&c=='\b'&&!typing.slideDelete)BuddyHabitat.PREVIEW_DELETE_HOLD_MS else 145L)
                pressed=null;delay(60L)
            }
        } finally { pressed=null }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(SettingsMetrics.CARD_RADIUS.dp)).background(colorResource(R.color.sheet)),
        horizontalAlignment=Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(start=12.dp,end=2.dp),verticalAlignment=Alignment.CenterVertically) {
            Label(editor.text.ifEmpty { stringResource(R.string.theme_preview_sample) },muted=editor.text.isEmpty(),size=15,
                lines=2,mod=Modifier.weight(1f))
            Action(stringResource(R.string.own_replay)) { replay++ }
            if(editor.text.isNotEmpty()) Action(stringResource(R.string.home_clear)) { replay=0;editor=PreviewEditor();pressed=null }
        }
        Box(Modifier.width(previewWidth).padding(start=6.dp,end=6.dp,bottom=8.dp)) {
            KeyPicture(look,sample,look.sideKey,look.voiceKey,typing.numberRow,look.hand,typing,pressed,replay,
                appearance,editor=editor)
        }
    }
}

@Composable
private fun ThemeSearch(sought:String,change:(String)->Unit) {
    val ink=colorResource(R.color.ink)
    val quiet=colorResource(R.color.quiet)
    val label=stringResource(R.string.own_theme_search)
    Card {
        Row(Modifier.fillMaxWidth().heightIn(min=50.dp).padding(start=SettingsMetrics.INSET.dp,end=4.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Image(painterResource(KeyLook(LocalContext.current).phoneIcon(R.drawable.ic_action_search)),null,
                Modifier.size(20.dp),colorFilter=ColorFilter.tint(quiet))
            BasicTextField(sought,{change(it.take(100))},Modifier.weight(1f).semantics{contentDescription=label}.padding(vertical=11.dp),
                singleLine=true,textStyle=TextStyle(color=ink,fontSize=16.sp,fontFamily=ly.anoma.hex.inter),cursorBrush=SolidColor(ink),
                decorationBox={field->Box {if(sought.isEmpty())Label(label,muted=true);field()}})
            if(sought.isNotEmpty()) Action(stringResource(R.string.home_clear)) {change("")}
        }
    }
}

@Composable
private fun ThemeRow(theme:Theme,colours:Palette,on:Boolean,choose:()->Unit) {
    Row(Modifier.fillMaxWidth().selectable(on,role=Role.RadioButton,onClick=choose).heightIn(min=58.dp)
        .padding(horizontal=SettingsMetrics.INSET.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(13.dp)) {
        Canvas(Modifier.size(48.dp,30.dp)) {
            val radius=size.height*.31f
            val spacing=(size.width-radius*2)/2
            val edge=Color(colours.ink).copy(alpha=.35f)
            listOf(colours.page,colours.key,colours.accent).forEachIndexed{i,c ->
                val at=Offset(radius+i*spacing,size.height/2)
                drawCircle(Color(c),radius,at)
                drawCircle(edge,radius,at,style=Stroke(1.dp.toPx()))
            }
        }
        Column(Modifier.weight(1f)) {
            Label(theme.name,size=17,weight=if(on)FontWeight.SemiBold else FontWeight.Medium)
            if(theme.id==GoogleThemes.PHONE) Label(stringResource(R.string.choice_default),size=12,muted=true)
            if(theme.game!=null) Label(stringResource(R.string.own_inspired,theme.game),size=12,muted=true,lines=2)
        }
        val ink=colorResource(if(on)R.color.accent else R.color.rule)
        Box(Modifier.size(24.dp).background(if(on)ink else Color.Transparent,CircleShape),contentAlignment=Alignment.Center) {
            if(on) Image(painterResource(KeyLook(LocalContext.current).phoneIcon(R.drawable.ic_check)),null,
                Modifier.size(16.dp),colorFilter=ColorFilter.tint(colorResource(R.color.accent_ink)))
            else Canvas(Modifier.size(22.dp)){drawCircle(ink,size.width/2-1.dp.toPx(),style=Stroke(1.5.dp.toPx()))}
        }
    }
}

/** A line somebody has written above a keyboard whose Enter key sends it. */
@Composable
internal fun Keys(colours: Palette, mod: Modifier) = Canvas(mod) {
    val unit = size.width / 100f
    fun bar(x: Float, y: Float, wide: Float, high: Float, colour: Int, round: Float = 1.7f) =
        drawRoundRect(Color(colour), Offset(x * unit, y * unit), Size(wide * unit, high * unit), CornerRadius(round * unit))
    val rows = size.height / unit
    drawRect(Color(colours.page))
    bar(8f, 7f, 46f, 3.4f, colours.ink)
    bar(8f, 13.5f, 30f, 3.4f, colours.quiet)
    val top = 22f
    drawRect(Color(colours.keyboard), Offset(0f, top * unit), Size(size.width, size.height - top * unit))
    val step = (rows - top - 5f) / 4
    val high = step - 1.8f
    fun y(row: Int) = top + 3.4f + row * step
    for (key in 0 until 10) bar(3f + key * 9.45f, y(0), 7.9f, high, colours.key)
    for (key in 0 until 9) bar(7.7f + key * 9.45f, y(1), 7.9f, high, colours.key)
    bar(3f, y(2), 12.3f, high, colours.modifier)
    for (key in 1 until 8) bar(7.7f + key * 9.45f, y(2), 7.9f, high, colours.key)
    bar(84.7f, y(2), 12.3f, high, colours.modifier)
    bar(3f, y(3), 17f, high, colours.modifier)
    bar(21.9f, y(3), 53.4f, high, colours.key)
    bar(77.2f, y(3), 19.8f, high, colours.accent)
}
