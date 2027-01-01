package ly.anoma.hex.own

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ly.anoma.hex.*
import ly.anoma.hex.R

/** An explicit visible retry or local review after the source editor is gone. Opening from a notification or recent
 * task never starts recording; sharing is always a separate person's tap and never inserts into another editor. */
class AudioAttachmentActivity : ComponentActivity() {
    private var take by mutableStateOf<AudioAttachmentLink.Take?>(null)
    private var problem by mutableIntStateOf(0)
    private var playing by mutableIntStateOf(-1)
    private val playback: AudioPreview by lazy { AudioPreview(this, ::previewChanged) { problem = R.string.audio_preview_failed } }
    private fun previewChanged() {
        playing = if (playback.state in setOf(AudioPreview.State.Starting, AudioPreview.State.Playing)) playback.file?.let { take?.files?.indexOf(it) } ?: -1 else -1
    }
    private var confirm by mutableStateOf(false)
    private var visibleScreen = false
    private var anywhere=false
    private var startNow=false
    private fun showControls() { AudioAttachmentLink.controlsVisible(this, take?.id?.takeIf { visibleScreen }) }
    private val updated: () -> Unit = { take = AudioAttachmentLink.current; confirm = false; showControls();if(anywhere&&take?.phase==AudioAttachmentLink.Phase.Recording){anywhere=false;AnywhereLink.panel(this,false);moveTaskToBack(true)} }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || !AudioAttachmentService.visible(this))
            problem = R.string.audio_permission
        // The visible Start control is still needed. Permission approval alone never activates a microphone.
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        anywhere=savedInstanceState?.getBoolean("anywhere")==true
        if(savedInstanceState==null)from(intent)
        AudioAttachmentLink.heard += updated; AudioAttachmentLink.recover(this); updated()
        setContent { HexTheme { Screen() } }
    }
    override fun onStart() { super.onStart(); visibleScreen = true; showControls();if(anywhere)AnywhereLink.panel(this,true) }
    override fun onResume(){super.onResume();if(startNow){startNow=false;window.decorView.post{if(visibleScreen&&(take==null||take?.phase==AudioAttachmentLink.Phase.Failed))begin()}}}
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);from(intent)}
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);out.putBoolean("anywhere",anywhere)}
    private fun from(intent:Intent){if(intent.action==START_ANYWHERE&&intent.getBooleanExtra(AnywhereService.FROM,false)&&intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY==0){anywhere=true;startNow=true;AnywhereLink.panel(this,true)};intent.action=null}
    override fun onDestroy() { AnywhereLink.panel(this,false);AudioAttachmentLink.controlsVisible(this, null); AudioAttachmentLink.heard -= updated; stopPreview(); super.onDestroy() }
    override fun onStop() { AnywhereLink.panel(this,false);visibleScreen = false; showControls(); stopPreview(); super.onStop() }
    private fun begin() {
        problem = 0
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) { permissions.launch(wanted.toTypedArray()); return }
        if (!AudioAttachmentService.visible(this)) { problem = R.string.meeting_no_notification; return }
        if (AnywhereLink.detachedRecording || MeetingLink.live != null || AnnotateLink.live != null || AudioAttachmentLink.busy) { problem = R.string.audio_busy; return }
        if(anywhere){AnywhereDock.mark(this,AnywhereAction.Audio);AnywhereLink.pending()}
        if (AudioAttachmentLink.begin(this) == null) problem = R.string.audio_foreground_failed
    }
    private fun command(action: String) { take?.id?.let { AudioAttachmentLink.command(this, it, action) } }
    private fun discard() {
        if (!confirm) { confirm = true; return }
        stopPreview(); take?.id?.let { AudioAttachmentLink.discard(this, it) }; confirm = false; AudioAttachmentLink.recover(this)
    }
    private fun share() {
        val id = take?.id ?: return; val ready = AudioAttachmentLink.claimDelivery(id) ?: return
        stopPreview()
        val exported = AudioAttachmentFiles.export(this, ready)
        val shown = exported != null && runCatching { startActivity(Intent.createChooser(exported.shareIntent(this), getString(R.string.audio_share))); true }.getOrDefault(false)
        if (!shown) { exported?.drop(); problem = R.string.audio_share_failed }
        // Chooser cancellation has no reliable attachment acknowledgement. Preserve the private recording.
        AudioAttachmentLink.endDelivery(this, id, false)
    }
    private fun preview(index: Int) { take?.files?.getOrNull(index)?.let(playback::toggle) }
    private fun stopPreview() = playback.stop()
    companion object{const val START_ANYWHERE="ly.anoma.hex.anywhere.AUDIO"}
    @Composable private fun Screen() {
        val now = take
        var elapsed by remember(now?.id, now?.phase) { mutableLongStateOf(now?.elapsedNow() ?: 0L) }
        LaunchedEffect(now?.id, now?.phase) { while (now?.active == true) { elapsed = now.elapsedNow(); delay(250) } }
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Label(stringResource(R.string.audio_attachment), size = 26, weight = FontWeight.SemiBold)
            Label(stringResource(R.string.audio_background_note), size = 14, muted = true)
            Card {
                when {
                    now == null || now.phase == AudioAttachmentLink.Phase.Failed -> {
                        if (now?.problem != null && now.problem != 0) { Entry(stringResource(now.problem)); Rule() }
                        Entry(stringResource(R.string.audio_start), stringResource(R.string.audio_start_note), action = ::begin)
                    }
                    now.phase in setOf(AudioAttachmentLink.Phase.Starting, AudioAttachmentLink.Phase.Finishing) -> Entry(stringResource(if (now.phase == AudioAttachmentLink.Phase.Starting) R.string.audio_starting else R.string.audio_finishing))
                    now.phase in setOf(AudioAttachmentLink.Phase.Recording, AudioAttachmentLink.Phase.Paused) -> {
                        Entry(stringResource(if (now.phase == AudioAttachmentLink.Phase.Paused) R.string.recording_paused else R.string.audio_recording), value = MeetingRules.clock(elapsed))
                        Row {
                            Action(stringResource(if (now.phase == AudioAttachmentLink.Phase.Paused) R.string.recording_resume else R.string.recording_pause)) { command(if (now.phase == AudioAttachmentLink.Phase.Paused) AudioAttachmentService.RESUME else AudioAttachmentService.PAUSE) }
                            Action(stringResource(R.string.audio_stop)) { command(AudioAttachmentService.STOP) }
                        }
                        Rule(); Action(stringResource(if (confirm) R.string.recording_discard_confirm else R.string.audio_discard), ::discard)
                    }
                    now.phase == AudioAttachmentLink.Phase.Ready -> {
                        Entry(stringResource(R.string.audio_ready), if (now.files.size > 1) stringResource(R.string.audio_parts_kept) else stringResource(R.string.audio_review_note))
                        now.files.forEachIndexed { index, _ -> Rule(); Entry(stringResource(if (playing == index) R.string.audio_pause_preview else R.string.audio_preview),
                            if (now.files.size > 1) stringResource(R.string.audio_part, index + 1) else null, action = { preview(index) }) }
                        Rule(); Action(stringResource(R.string.audio_share), ::share)
                        Rule(); Action(stringResource(if (confirm) R.string.recording_discard_confirm else R.string.audio_discard), ::discard)
                    }
                    else -> Unit
                }
            }
            if (problem != 0) Card { Entry(stringResource(problem)); Rule(); Action(stringResource(R.string.setup_settings)) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } }
            if (!Settings.canDrawOverlays(this@AudioAttachmentActivity)) Card {
                Entry(stringResource(R.string.recording_overlay_title), stringResource(R.string.recording_overlay_note), action = { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) })
            }
        }
    }
}
