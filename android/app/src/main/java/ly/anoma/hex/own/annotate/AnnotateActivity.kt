package ly.anoma.hex.own

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
    private var explain by mutableStateOf(false)
    /** Waits for the switch in Android's settings. */
    private var over by mutableStateOf(false)
    private var refused by mutableIntStateOf(0)
    private var app: String? = null
    private var anywhere=false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ask(again = true) }
    private val screen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        val consent = answer.data
        if (answer.resultCode != RESULT_OK || consent == null) { refused = R.string.annotate_no_screen; return@registerForActivityResult }
        if(anywhere){AnywhereDock.mark(this,AnywhereAction.Annotate);AnywhereLink.pending()}
        runCatching {
            startForegroundService(Intent(this, AnnotateService::class.java).setAction(AnnotateService.START).putExtra(AnnotateService.CONSENT, consent).putExtra(AnnotateService.APP, app))
        }.onSuccess { if(anywhere){anywhere=false;AnywhereLink.panel(this,false)};moveTaskToBack(true) }.onFailure { refused = R.string.meeting_not_started }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        shown = savedInstanceState?.getString("shown")
        over = savedInstanceState?.getBoolean("over") == true
        app = savedInstanceState?.getString("app")
        anywhere=savedInstanceState?.getBoolean("anywhere")==true
        setContent { HexTheme { Screen() } }
        if (savedInstanceState == null) act(intent)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); act(intent) }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("shown", shown); out.putBoolean("over", over); out.putString("app", app);out.putBoolean("anywhere",anywhere) }
    override fun onStart(){super.onStart();if(anywhere)AnywhereLink.panel(this,true)}
    override fun onStop(){AnywhereLink.panel(this,false);super.onStop()}
    override fun onDestroy(){AnywhereLink.panel(this,false);super.onDestroy()}
    override fun onResume() { super.onResume(); if (over && Settings.canDrawOverlays(this)) { over = false; ask() } }

    private fun act(intent: Intent) {
        when (intent.action) {
            // Coming back to this screen from the recent apps brings the old intent along: that is no tap.
            START -> if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
                anywhere=intent.getBooleanExtra(AnywhereService.FROM,false);if(anywhere)AnywhereLink.panel(this,true)
                app = intent.getStringExtra(APP)?.let { name -> runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString() }.getOrNull() }
                ask()
            }
            STOP -> stop()
            LOOK -> shown = intent.getStringExtra(AnnotateService.ID)
        }
        intent.action = null
    }
    private fun stop() { shown = AnnotateLink.live?.id; runCatching { startService(Intent(this, AnnotateService::class.java).setAction(AnnotateService.STOP)) } }

    /** Says once what is kept, then asks for what is missing, one after the other, and last for the screen. */
    private fun ask(again: Boolean = false) {
        refused = 0
        if (AnnotateLink.live != null) return
        shown = null
        if (!store.told) { explain = true; return }
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty() && !again) return permission.launch(wanted.toTypedArray())
        refused = when {
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> R.string.annotate_no_microphone
            !AnnotateService.visible(this) -> R.string.annotate_no_notification
            filesDir.usableSpace < MeetingRules.START_ROOM -> R.string.meeting_no_room
            else -> 0
        }
        if (refused != 0) return
        if (!Settings.canDrawOverlays(this)) { over = true; return }
        val manager = getSystemService(MediaProjectionManager::class.java)
        runCatching {
            // The pen draws over whatever is in front, so it has to be the whole screen and not one app.
            screen.launch(if (Build.VERSION.SDK_INT >= 34) manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else manager.createScreenCaptureIntent())
        }.onFailure { refused = R.string.annotate_no_screen }
    }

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
        BackHandler(open != null || explain) { if (explain) explain = false else shown = null }
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (open != null) return@Column Detail(open) { shown = null; again++ }
            Label(stringResource(R.string.annotations), size = 26, weight = FontWeight.SemiBold)
            if (explain) Card {
                Entry(stringResource(R.string.annotate_tell), stringResource(R.string.annotate_tell_note))
                Rule()
                Action(stringResource(R.string.annotate_told)) { store.told = true; explain = false; ask() }
            }
            Card {
                when {
                    live == null -> Entry(stringResource(R.string.annotate_start), stringResource(R.string.annotate_start_note), action = { app = null; ask() })
                    live.writing -> Entry(stringResource(R.string.annotate_writing), stringResource(R.string.annotate_writing_note), value = "")
                    else -> {
                        Entry(stringResource(R.string.annotate_recording), stringResource(R.string.annotate_recording_note), value = "")
                        Action(stringResource(R.string.annotate_stop), ::stop)
                    }
                }
            }
            if (over) Card {
                Entry(stringResource(R.string.annotate_over), stringResource(R.string.annotate_over_note), value = "")
                Action(stringResource(R.string.annotate_over_open)) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
            }
            if (refused != 0) Card {
                Entry(stringResource(refused))
                if (refused == R.string.annotate_no_microphone || refused == R.string.annotate_no_notification)
                    Action(stringResource(R.string.setup_settings)) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            }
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
        LaunchedEffect(one.id) { sheet = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(one.sheet.path)?.asImageBitmap() } }
        // The line about the folder only helps whoever gets the folder.
        val words = remember(one.id) { one.summary.orEmpty().lines().filterNot { it.startsWith("Open contact-sheet") }.joinToString("\n").trim() }
        Label(store.date(one), size = 24, weight = FontWeight.SemiBold)
        Label(MeetingRules.clock(one.durationMs) + " · " + resources.getQuantityString(R.plurals.annotate_pictures, one.pictures.size, one.pictures.size), muted = true, size = 14)
        sheet?.let { Image(it, stringResource(R.string.annotate_sheet), Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.FillWidth) }
        Card {
            Entry(stringResource(R.string.annotate_share), stringResource(R.string.annotate_share_note), action = { scope.launch {
                val files = withContext(Dispatchers.IO) { store.copies(one) }
                offer(Intent(if (files.isEmpty()) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(if (files.isEmpty()) "text/plain" else "image/png").putExtra(Intent.EXTRA_TEXT, words), files)
            } })
            Rule()
            Entry(stringResource(R.string.annotate_share_zip), stringResource(R.string.annotate_share_zip_note), action = { scope.launch {
                offer(Intent(Intent.ACTION_SEND).setType("application/zip"), listOf(withContext(Dispatchers.IO) { store.light(one) }))
            } })
            Rule()
            Entry(stringResource(R.string.annotate_copy), action = { getSystemService(ClipboardManager::class.java)?.setPrimaryClip(hexClip(getString(R.string.annotate), words)) })
            Rule()
            Entry(stringResource(if (sure) R.string.meeting_delete_sure else R.string.annotate_delete), value = "", action = { if (!sure) sure = true else { store.delete(one.id); gone() } })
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
    }

    companion object {
        internal const val START = "ly.anoma.hex.annotate.ASK"
        internal const val STOP = "ly.anoma.hex.annotate.STOP_AND_SHOW"
        internal const val LOOK = "ly.anoma.hex.annotate.LOOK"
        internal const val APP = "from"
    }
}
