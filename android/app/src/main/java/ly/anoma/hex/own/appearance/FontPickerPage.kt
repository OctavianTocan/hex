package ly.anoma.hex.own

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import ly.anoma.hex.Label
import ly.anoma.hex.LocalSearchTarget
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.SettingsMetrics
import ly.anoma.hex.SettingsSection
import ly.anoma.hex.speech.ModelStore

private sealed interface FontStatus {
    data object Available : FontStatus
    data object Checking : FontStatus
    data object Installed : FontStatus
    data object Unreadable : FontStatus
    data object Unavailable : FontStatus
    data class PackagedAvailable(val bytes:Long):FontStatus
    data class PackagedRetry(val bytes:Long):FontStatus
    data class Retry(val problem: ModelStore.Problem) : FontStatus
    data class Loading(val percent: Int) : FontStatus
}

@Composable
private fun fontStatus(download: FontDownload): FontStatus {
    val context = LocalContext.current.applicationContext
    val states = download.files.map { it.store.state.collectAsState().value }
    var verified by remember(download) { mutableStateOf<FontStatus>(FontStatus.Checking) }
    LaunchedEffect(download) { download.refresh(context) }
    LaunchedEffect(download, states) {
        verified = FontStatus.Checking
        if (states.all { it == ModelStore.State.Ready }) {
            verified = if (withContext(Dispatchers.IO) { download.validates(context) }) FontStatus.Installed else FontStatus.Unreadable
        }
    }
    val retry = states.filterIsInstance<ModelStore.State.Retry>().firstOrNull()
    return when {
        states.all { it == ModelStore.State.Ready } -> verified
        states.any { it is ModelStore.State.Loading } -> {
            val received = download.files.zip(states).sumOf { (file, state) ->
                when (state) {
                    ModelStore.State.Ready -> file.store.size
                    is ModelStore.State.Loading -> state.received.coerceIn(0L, file.store.size)
                    else -> 0L
                }
            }
            FontStatus.Loading((100L * received / download.bytes).toInt().coerceIn(0,99))
        }
        retry != null -> FontStatus.Retry(retry.problem)
        else -> FontStatus.Available
    }
}

/** A real type specimen, never a fallback masquerading as an uninstalled font.
 * Selection and download are distinct states. A late download cannot overwrite
 * another choice, and leaving this page cancels only the pending selection. */
private data class PackagedRequest(val font:KeyFont,val prior:KeyFont,val bytes:Long,val serial:Int)

@Composable
internal fun FontPickerPage(modifier: Modifier, chosen: KeyFont, choose: (KeyFont) -> Unit) {
    val context = LocalContext.current
    // Observe at the screen, not at a lazy row that can disappear during a transfer.
    val states = FontDownload.entries.associateWith { fontStatus(it) }
    var packagedRevision by remember { mutableIntStateOf(0) }
    var packagedRequest by remember { mutableStateOf<PackagedRequest?>(null) }
    var packagedFailure by remember { mutableStateOf<Pair<KeyFont,Long>?>(null) }
    val progress=remember(packagedRequest){MutableStateFlow(0L)}
    val bytesReceived by progress.collectAsState()
    val packaged by produceState<Map<KeyFont,FontStatus>>(emptyMap(),context,packagedRevision) {
        value=withContext(Dispatchers.IO){
            KeyFont.entries.filter{it.download==null}.associateWith{font->
                if(PackagedFonts.available(context,font))FontStatus.Installed
                else if(V3AssetTransfer.available)PackagedFonts.missingBytes(context,font).takeIf{it>0L}
                    ?.let{FontStatus.PackagedAvailable(it)}?:FontStatus.Unavailable
                else FontStatus.Unavailable
            }
        }
    }
    fun status(font:KeyFont):FontStatus {
        val pending=packagedRequest
        if(pending!=null&&pending.font==font)return FontStatus.Loading((100L*bytesReceived/pending.bytes).toInt().coerceIn(0,99))
        val failure=packagedFailure
        if(failure!=null&&failure.first==font)return FontStatus.PackagedRetry(failure.second)
        return font.download?.let(states::get)?:packaged[font]?:FontStatus.Checking
    }
    var requested by remember { mutableStateOf<Pair<KeyFont, KeyFont>?>(null) }
    val pending = requested
    val pendingState = pending?.first?.download?.let(states::get)
    LaunchedEffect(pending, pendingState, chosen) {
        if (pending != null) {
            if (chosen != pending.second) requested = null
            else if (pendingState == FontStatus.Installed) {
                requested = null
                packagedRequest=null
                choose(pending.first)
            }
        }
    }
    LaunchedEffect(packagedRequest,chosen){
        val mine=packagedRequest?:return@LaunchedEffect
        if(mine.prior!=chosen){packagedRequest=null;return@LaunchedEffect}
        val (ok,remaining)=withContext(Dispatchers.IO){
            val job=currentCoroutineContext()[Job]?:return@withContext false to mine.bytes
            val done=PackagedFonts.installChosen(context,mine.font,{job.isActive&&KeyLook(context).font==mine.prior}){n->progress.value+=n}
            done to (if(done)0L else PackagedFonts.missingBytes(context,mine.font).takeIf{it>0L}?:mine.bytes)
        }
        if(packagedRequest!=mine||chosen!=mine.prior)return@LaunchedEffect
        packagedRequest=null;packagedRevision++
        if(ok){packagedFailure=null;if(mine.font!=mine.prior)choose(mine.font)}else packagedFailure=mine.font to remaining
    }
    val select: (KeyFont) -> Unit = { font ->
        val found=status(font)
        if (found == FontStatus.Installed) {
            requested = null;packagedRequest=null;packagedFailure=null
            choose(font)
        } else if (font.download!=null&&(states[font.download] == FontStatus.Available || states[font.download] is FontStatus.Retry)) {
            packagedRequest=null;packagedFailure=null
            requested = font to chosen
            font.download.download(context)
        }else if(V3AssetTransfer.available&&(found is FontStatus.PackagedAvailable||found is FontStatus.PackagedRetry)){
            requested=null;packagedFailure=null
            val bytes=when(found){is FontStatus.PackagedAvailable->found.bytes;is FontStatus.PackagedRetry->found.bytes;else->0L}
            if(bytes>0L){packagedRevision++;packagedRequest=PackagedRequest(font,chosen,bytes,packagedRevision)}
        }
    }
    val groups = listOf(
        R.string.phone_fonts_title to KeyFont.phoneChoices,
        R.string.fonts_standard to KeyFont.entries.filter { it.smart == null && it.download == null },
        R.string.fonts_smart to KeyFont.entries.filter { it.smart != null },
    )
    val list = rememberLazyListState()
    val search = LocalSearchTarget.current
    LaunchedEffect(search) {
        // Header, then each section title and its actual ordered rows.
        var index = 1
        for ((_, fonts) in groups) {
            index++
            val hit = fonts.indexOfFirst { (it.title ?: context.getString(R.string.own_phone_font)) == search }
            if (hit >= 0) { list.scrollToItem(index + hit); break }
            index += fonts.size
        }
    }
    LazyColumn(modifier.selectableGroup(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingTitle(R.string.own_font, chosen, KeyFont.Google) { requested = null; packagedRequest=null;packagedFailure=null;choose(it) }
                if(packagedRequest!=null)androidx.compose.material3.TextButton(onClick={packagedRequest=null;packagedRevision++}){Text(stringResource(R.string.home_cancel))}
                Label(stringResource(R.string.phone_fonts_note), size = 14, muted = true, mod = Modifier.padding(horizontal = 8.dp))
                if (status(chosen)==FontStatus.Unavailable || chosen.download != null && states[chosen.download] != FontStatus.Installed)
                    Label(stringResource(R.string.fonts_saved_missing), size = 14, muted = true, mod = Modifier.padding(horizontal = 8.dp))
                Spacer(Modifier.height(6.dp))
            }
        }
        groups.forEach { (title, fonts) ->
            item { SettingsSection(stringResource(title)); Spacer(Modifier.height(6.dp)) }
            itemsIndexed(fonts, key = { _, font -> font.name }) { index, font ->
                val radius = SettingsMetrics.CARD_RADIUS.dp
                val top = if (index == 0) radius else 3.dp
                val bottom = if (index == fonts.lastIndex) radius else 3.dp
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top,top,bottom,bottom))
                    .background(hexColorResource(R.color.sheet))) {
                    FontRow(font, font == chosen, status(font)) { select(font) }
                    if (index != fonts.lastIndex) Rule()
                }
                if (index == fonts.lastIndex) Spacer(Modifier.height(12.dp))
            }
        }
        item {
            Label(stringResource(R.string.smart_about), size = 14, muted = true, mod = Modifier.padding(horizontal = 8.dp))
            SmartFont.earlier(context)?.takeIf { chosen.smart == null }?.let { one ->
                Label(stringResource(R.string.smart_earlier,KeyFont.entries.first { it.smart == one }.title!!),size = 14,mod = Modifier.padding(horizontal = 8.dp))
                LegacySmartInstall(one)
            }
            chosen.smart?.let { SmartTry(it) }
        }
    }
}

/** Recover the independently saved earlier smart face, not a new key
 * font selection. No automatic download, no preference rewrite. */
@Composable
private fun LegacySmartInstall(smart:SmartFont){
    if(!V3AssetTransfer.available)return
    val context=LocalContext.current
    var bytes by remember(smart){mutableLongStateOf(-1L)}
    var failed by remember(smart){mutableStateOf(false)}
    var running by remember(smart){mutableStateOf(false)}
    var attempt by remember(smart){mutableIntStateOf(0)}
    val count=remember(smart,attempt){MutableStateFlow(0L)}
    val received by count.collectAsState()
    LaunchedEffect(smart,running,attempt){
        bytes=withContext(Dispatchers.IO){PackagedFonts.missingLegacySmartBytes(context,smart)}
        if(!running)return@LaunchedEffect
        val ok=withContext(Dispatchers.IO){
            val job=currentCoroutineContext()[Job]?:return@withContext false
            PackagedFonts.installLegacySmart(context,smart,{job.isActive}){n->count.value+=n}
        }
        failed=!ok;running=false
    }
    if(bytes<0L)return
    if(running){
        Label(stringResource(R.string.fonts_progress,if(bytes>0L)(100L*received/bytes).toInt().coerceIn(0,99)else 0),size=14,muted=true)
        androidx.compose.material3.TextButton(onClick={running=false}){Text(stringResource(R.string.home_cancel))}
    }else if(bytes>0L){
        if(failed)Label(stringResource(R.string.lean_typing_download_failed),size=14,muted=true)
        androidx.compose.material3.TextButton(onClick={failed=false;attempt++;running=true}){
            Text(stringResource(R.string.lean_data_download_size,Formatter.formatShortFileSize(context,bytes)))
        }
    }
}

@Composable
private fun FontRow(font: KeyFont, selected: Boolean, status: FontStatus, choose: () -> Unit) {
    val context = LocalContext.current
    val paper = hexColorResource(if (selected && status == FontStatus.Installed) R.color.accent else R.color.modifier)
    val glyph = hexColorResource(if (selected && status == FontStatus.Installed) R.color.accent_ink else R.color.ink)
    val label = font.title ?: stringResource(R.string.own_phone_font)
    val metadata = when (font) {
        KeyFont.PublicSans -> stringResource(R.string.fonts_public_sans)
        KeyFont.OpenRunde -> stringResource(R.string.fonts_open_runde)
        KeyFont.CalSansTextUI -> stringResource(R.string.fonts_cal_sans)
        else -> font.smart?.let { stringResource(it.note) } ?: stringResource(R.string.fonts_weight_count, font.choices.size)
    }
    val state = when (status) {
        FontStatus.Installed -> stringResource(R.string.fonts_installed)
        FontStatus.Available -> stringResource(R.string.fonts_download_size, Formatter.formatShortFileSize(context,font.download!!.bytes))
        is FontStatus.PackagedAvailable -> stringResource(R.string.fonts_download_size,Formatter.formatShortFileSize(context,status.bytes))
        is FontStatus.PackagedRetry -> stringResource(R.string.lean_typing_download_failed)
        FontStatus.Checking -> stringResource(R.string.fonts_checking)
        FontStatus.Unreadable -> stringResource(R.string.fonts_unreadable)
        FontStatus.Unavailable -> stringResource(R.string.fonts_optional_unavailable)
        is FontStatus.Loading -> stringResource(R.string.fonts_progress,status.percent)
        is FontStatus.Retry -> stringResource(when(status.problem) {
            ModelStore.Problem.Connection -> R.string.fonts_retry_connection
            ModelStore.Problem.Server -> R.string.fonts_retry_server
            ModelStore.Problem.Space -> R.string.fonts_retry_space
        })
    }
    val click = when (status) {
        FontStatus.Installed -> Modifier.selectable(selected, role = Role.RadioButton, onClick = choose)
        FontStatus.Available, is FontStatus.Retry, is FontStatus.PackagedAvailable, is FontStatus.PackagedRetry -> Modifier.clickable(role = Role.Button, onClickLabel = state, onClick = choose)
        else -> Modifier
    }
    Row(Modifier.fillMaxWidth().then(click).semantics { stateDescription = state }
        .heightIn(min = 70.dp).padding(horizontal = SettingsMetrics.INSET.dp,vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.size(52.dp).background(paper, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            if (status == FontStatus.Installed) {
                val family = remember(font, context) { font.family(context,KeyLook.REGULAR) }
                Text("Aa",fontFamily = family,fontSize = 23.sp,color = glyph)
            } else if (status is FontStatus.Loading) {
                CircularProgressIndicator(progress = {status.percent / 100f},modifier = Modifier.size(26.dp),color = glyph,strokeWidth = 3.dp)
            } else if (status == FontStatus.Available || status is FontStatus.Retry || status is FontStatus.PackagedAvailable || status is FontStatus.PackagedRetry) {
                Image(painterResource(KeyLook(context).phoneIcon(R.drawable.ic_own_down)),null,Modifier.size(24.dp),colorFilter = ColorFilter.tint(glyph))
            } else Text("…",color = glyph,fontSize = 20.sp)
        }
        Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(label,size = 17,weight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
            Label(metadata,size = 13,muted = true,lines = 2)
            if (font.download != null || selected || status!=FontStatus.Installed)
                Label(state,size = 12,muted = true)
        }
        if (selected) Image(painterResource(KeyLook(context).phoneIcon(R.drawable.ic_check)),null,Modifier.size(22.dp),colorFilter = ColorFilter.tint(hexColorResource(R.color.accent)))
        else Spacer(Modifier.size(22.dp))
    }
}
