package ly.anoma.hex.own

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.hexClip

/** Starts, stops and shows annotations. Android hands out the screen and the microphone only to a screen in sight, so every way to
 * begin comes through here, after a tap, and then this goes away to show what was there before. */
class AnnotateActivity : ComponentActivity() {
    private val store by lazy { AnnotateStore(this) }
    private var shown by mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(savedInstanceState==null&&redirectStart(intent))return
        enableEdgeToEdge();shown=savedInstanceState?.getString("shown")
        setContent { HexTheme { Screen() } }
        if (savedInstanceState == null) act(intent)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); if(!redirectStart(intent))act(intent) }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out);out.putString("shown",shown) }
    private fun redirectStart(intent:Intent):Boolean {
        if(intent.action!=START||intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY!=0)return false
        intent.action=null;RecorderLauncher.open(this,RecorderLauncher.Kind.Annotate,intent.getBooleanExtra(AnywhereService.FROM,false),intent.getStringExtra(APP));finish();return true
    }
    private fun act(intent:Intent){when(intent.action){STOP->stop();LOOK->shown=intent.getStringExtra(AnnotateService.ID)};intent.action=null}
    private fun stop(){shown=AnnotateLink.live?.id;runCatching{startService(Intent(this,AnnotateService::class.java).setAction(AnnotateService.STOP))}}

    @Composable private fun Screen() {
        val live = AnnotateLink.live
        var again by remember { mutableIntStateOf(0) }
        var all by remember { mutableStateOf<List<Annotation>>(emptyList()) }
        // Which one was made while the list was read: it is no unfinished one.
        var during by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(live, again) {
            all = withContext(Dispatchers.IO) { if (live == null) store.sweep(System.currentTimeMillis()); store.all() }
            during = live?.id
        }
        val open = all.firstOrNull { it.id == shown && it.summary != null }
        BackHandler(open != null) { shown = null }
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (open != null) return@Column Detail(open) { shown = null; again++ }
            Label(stringResource(R.string.annotations), size = 26, weight = FontWeight.SemiBold)
            Card {
                when {
                    live == null -> {
                        AnnotationMicSetting()
                        Rule();AnnotationVideoSetting()
                        Rule()
                        Entry(stringResource(R.string.annotate_start),stringResource(R.string.annotate_start_note), action = { RecorderLauncher.open(this@AnnotateActivity,RecorderLauncher.Kind.Annotate) })
                    }
                    live.writing -> Entry(stringResource(R.string.annotate_writing), stringResource(R.string.annotate_writing_note), value = "")
                    else -> {
                        Entry(stringResource(if(live.micMuted)R.string.annotate_screen_only else R.string.annotate_recording),
                            stringResource(if(live.micMuted)R.string.annotate_screen_only_note else R.string.annotate_recording_note),value="")
                        Row {
                            Action(stringResource(if(live.micMuted)R.string.annotate_unmute else R.string.annotate_mute)){
                                if(live.micMuted)AnnotateLink.requestMic(this@AnnotateActivity,live.id)
                                else runCatching{startService(Intent(this@AnnotateActivity,AnnotateService::class.java).setAction(AnnotateService.MUTE).putExtra(AnnotateService.ID,live.id))}
                            }
                            Action(stringResource(R.string.annotate_stop),::stop)
                        }
                    }
                }
            }
            if(live==null)AnnotationShareSettings()
            val rest = all.filter { it.id != live?.id && it.id != during }
            if (rest.isNotEmpty()) Card {
                rest.forEachIndexed { i, one ->
                    if (i > 0) Rule()
                    if (one.summary != null) Entry(store.title(one), store.date(one) + " · " + MeetingRules.clock(one.durationMs), titleLines = 2, action = { shown = one.id })
                    else Unfinished(one) { again++ }
                }
            }
            KeptFor(R.string.annotate_keep, store.days) { store.days = it; again++ }
            Label(stringResource(R.string.annotate_private), size = 14, muted = true)
        }
    }

    @Composable private fun Unfinished(one: Annotation, changed: () -> Unit) {
        Entry(store.date(one), stringResource(R.string.annotate_cut_off), value = "")
        one.capture?.reason?.takeIf{it.unexpected}?.let{Label(stringResource(it.label),muted=true,lines=Int.MAX_VALUE)}
        one.capture?.finalizationIssue?.let{if(it!=one.capture?.reason)Label(stringResource(it.label),muted=true,lines=Int.MAX_VALUE)}
        Row {
            Action(stringResource(R.string.annotate_finish)) {
                runCatching { startForegroundService(Intent(this@AnnotateActivity, AnnotateService::class.java).setAction(AnnotateService.FINISH).putExtra(AnnotateService.ID, one.id)) }
                shown = one.id
            }
            Action(stringResource(R.string.annotate_delete)) { store.delete(one.id); changed() }
        }
    }

    @Composable private fun Detail(one: Annotation, gone: () -> Unit) {
        val scope = rememberCoroutineScope()
        var sheet by remember(one.id) { mutableStateOf<ImageBitmap?>(null) }
        var sure by remember(one.id) { mutableStateOf(false) }
        val linkStates by AnnotateShare.states.collectAsState()
        val delivery=linkStates[one.id]?:AnnotateShare.State()
        var linkClock by remember(one.id){mutableLongStateOf(System.currentTimeMillis())}
        var localPacking by remember(one.id){mutableStateOf(false)}
        LaunchedEffect(one.id) {
            sheet=withContext(Dispatchers.IO){BitmapFactory.decodeFile(one.sheet.path)?.asImageBitmap()}
            withContext(Dispatchers.IO){AnnotateShare.load(this@AnnotateActivity,one.id)}
        }
        LaunchedEffect(delivery.expiresAt){
            linkClock=System.currentTimeMillis()
            if(delivery.expiresAt>linkClock){kotlinx.coroutines.delay(delivery.expiresAt-linkClock);linkClock=System.currentTimeMillis()}
        }
        val linkLive=AnnotateShare.available&&delivery.phase==AnnotateShare.Phase.Ready&&delivery.expiresAt>linkClock
        // The line about the folder only helps whoever gets the folder.
        val words = remember(one.id) { one.summary.orEmpty().lines().filterNot { it.startsWith("Open contact-sheet") }.joinToString("\n").trim() }
        Label(store.date(one), size = 24, weight = FontWeight.SemiBold)
        one.capture?.let{capture->
            if(capture.interrupted||capture.micUnavailable||capture.finalizationIssue!=null)Card{
                capture.reason?.takeIf{it.unexpected}?.let{Entry(stringResource(R.string.annotate_interrupted),stringResource(it.label),noteLines=Int.MAX_VALUE)}
                if(capture.micUnavailable)Entry(stringResource(R.string.annotate_mic_interrupted),stringResource(R.string.annotate_mic_history),noteLines=Int.MAX_VALUE)
                capture.finalizationIssue?.let{Entry(stringResource(R.string.annotate_recovered),stringResource(it.label),noteLines=Int.MAX_VALUE)}
            }
        }
        if(one.video||one.videoIncomplete)Card{
            Entry(stringResource(if(one.videoIncomplete)R.string.annotate_video_interrupted else R.string.annotate_video_saved),
                stringResource(if(one.videoIncomplete)R.string.annotate_video_fallback else R.string.annotate_video_saved_note),noteLines=Int.MAX_VALUE)
        }
        Label(MeetingRules.clock(one.durationMs) + " · " + resources.getQuantityString(R.plurals.annotate_pictures, one.pictures.size, one.pictures.size), muted = true, size = 14)
        sheet?.let { Image(it, stringResource(R.string.annotate_sheet), Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.FillWidth) }
        Card {
            Entry(stringResource(R.string.annotate_share), stringResource(R.string.annotate_share_note), action = { scope.launch {
                val files = withContext(Dispatchers.IO) { store.copies(one) }
                offer(Intent(if (files.isEmpty()) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(if (files.isEmpty()) "text/plain" else "image/png").putExtra(Intent.EXTRA_TEXT, words), files)
            } })
            Rule()
            val linkNote=when{
                !AnnotateShare.available->stringResource(R.string.annotate_link_unavailable)
                linkLive->stringResource(R.string.annotate_link_expires_at,java.text.DateFormat.getDateTimeInstance().format(java.util.Date(delivery.expiresAt)))
                delivery.phase==AnnotateShare.Phase.Queued->stringResource(R.string.annotate_link_queued)
                delivery.phase==AnnotateShare.Phase.Uploading->stringResource(R.string.annotate_link_uploading,delivery.progress)
                delivery.phase==AnnotateShare.Phase.Ready->stringResource(R.string.annotate_link_expired)
                delivery.phase==AnnotateShare.Phase.Failed->stringResource(when(delivery.failure){
                    AnnotateShare.Failure.Busy->R.string.annotate_link_busy
                    AnnotateShare.Failure.Space->R.string.annotate_link_space
                    AnnotateShare.Failure.Size->R.string.annotate_link_size
                    AnnotateShare.Failure.Package->R.string.annotate_zip_failed
                    AnnotateShare.Failure.Paused->R.string.annotate_link_paused
                    AnnotateShare.Failure.Credential->R.string.annotate_link_credential
                    AnnotateShare.Failure.SessionExpired->R.string.annotate_link_session_expired
                    else->R.string.annotate_link_failed
                })
                else->stringResource(R.string.annotate_link_not_ready)
            }
            val copyAction:(()->Unit)?=if(linkLive){
                {
                    scope.launch{
                        val url=withContext(Dispatchers.IO){AnnotateShare.readyLink(this@AnnotateActivity,one.id)}
                        if(url==null)android.widget.Toast.makeText(this@AnnotateActivity,R.string.annotate_link_expired,android.widget.Toast.LENGTH_LONG).show()
                        else getSystemService(ClipboardManager::class.java)?.setPrimaryClip(hexClip(getString(R.string.annotate),getString(R.string.annotate_agent_message,url)))
                    }
                }
            }else null
            Entry(stringResource(R.string.annotate_copy_link),linkNote,value=if(linkLive)"›"else"",action=copyAction)
            if(AnnotateShare.available&&!linkLive&&delivery.phase !in setOf(AnnotateShare.Phase.Queued,AnnotateShare.Phase.Uploading)){
                Action(stringResource(if(delivery.phase==AnnotateShare.Phase.Failed)R.string.annotate_link_retry else R.string.annotate_link_create)){
                    scope.launch{
                        val queued=runCatching{withContext(Dispatchers.IO){AnnotateShare.enqueue(this@AnnotateActivity,one.id,explicit=true)}}.isSuccess
                        if(!queued)android.widget.Toast.makeText(this@AnnotateActivity,R.string.annotate_link_failed,android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
            Rule()
            val localShareAction:(()->Unit)?=if(localPacking)null else {
                {
                    scope.launch{
                        localPacking=true
                        val archive=runCatching{withContext(Dispatchers.IO){store.organized(one)}}.getOrNull()
                        localPacking=false
                        if(archive!=null)offer(Intent(Intent.ACTION_SEND).setType("application/zip"),listOf(archive.file))
                        else android.widget.Toast.makeText(this@AnnotateActivity,R.string.annotate_zip_failed,android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
            Entry(stringResource(R.string.annotate_share_local_zip),stringResource(if(localPacking)R.string.annotate_zip_preparing else R.string.annotate_share_local_zip_note),action=localShareAction)
            Rule()
            Entry(stringResource(if (sure) R.string.meeting_delete_sure else R.string.annotate_delete), value = "", action = { if (!sure) sure = true else scope.launch{withContext(Dispatchers.IO){store.delete(one.id)};gone()} })
        }
        SelectionContainer { Label(words, size = 14) }
    }

    private fun offer(send: Intent, files: List<File>) {
        val uris = ArrayList(files.map { FileProvider.getUriForFile(this, "$packageName.words", it) })
        if (uris.isNotEmpty()) {
            if (send.action == Intent.ACTION_SEND) send.putExtra(Intent.EXTRA_STREAM, uris[0]) else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        }
        startActivity(Intent.createChooser(send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
        RecordingOutcomes.shared(this,ly.anoma.hex.speech.SpeechOutcomeMetrics.Route.Annotate,mapOf((if(send.type=="application/zip")"shareZip" else "shareStills") to 1L))
    }

    companion object {
        internal const val START = "ly.anoma.hex.annotate.ASK"
        internal const val STOP = "ly.anoma.hex.annotate.STOP_AND_SHOW"
        internal const val LOOK = "ly.anoma.hex.annotate.LOOK"
        internal const val APP = "from"
    }
}
