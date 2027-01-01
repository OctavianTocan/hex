package ly.anoma.hex.own

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.hexClip

/** Starts, stops and shows meetings. A microphone may only stay on in the background when h4x was in sight as it started, so every way
 * to record comes through here or [MeetingStart], and only after a tap. */
class MeetingActivity : ComponentActivity() {
    private val store by lazy { MeetingStore(this) }
    private var shown by mutableStateOf<String?>(null)
    private var explain by mutableStateOf(false)
    private var refused by mutableIntStateOf(0)
    private var live by mutableStateOf<LiveMeeting?>(null)
    private var anywhere=false
    private var meetings by mutableStateOf<List<Meeting>>(emptyList())
    private val heard: () -> Unit = { live = MeetingLink.live; live?.let { if (!it.stopping) { shown = null; if(anywhere){anywhere=false;AnywhereLink.panel(this,false);moveTaskToBack(true)} } } }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { record() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        shown = savedInstanceState?.getString("shown")
        anywhere=savedInstanceState?.getBoolean("anywhere")==true
        MeetingLink.heard += heard
        heard()
        setContent { HexTheme { Screen() } }
        if (savedInstanceState == null) act(intent)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); act(intent) }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("shown", shown);out.putBoolean("anywhere",anywhere) }
    override fun onStart(){super.onStart();if(anywhere)AnywhereLink.panel(this,true)}
    override fun onStop(){AnywhereLink.panel(this,false);super.onStop()}
    override fun onDestroy() { AnywhereLink.panel(this,false);MeetingLink.heard -= heard; super.onDestroy() }

    private fun act(intent: Intent) {
        when (intent.action) {
            // Coming back to this screen from the recent apps brings the old intent along: that is no tap.
            RECORD -> if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {anywhere=intent.getBooleanExtra(AnywhereService.FROM,false);if(anywhere)AnywhereLink.panel(this,true);ask()}
            STOP -> stop()
        }
        intent.action = null
    }
    private fun stop() { shown = live?.id; MeetingService.send(this, MeetingService.STOP) }

    /** Says once what is kept and that the others have to know, then asks Android's questions, then records. */
    private fun ask() {
        refused = 0
        if (live != null) return
        if (!store.told) { explain = true; return }
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isEmpty()) record() else permission.launch(wanted.toTypedArray())
    }
    private fun record() {
        refused = when {
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> R.string.meeting_no_microphone
            !MeetingService.visible(this) -> R.string.meeting_no_notification
            filesDir.usableSpace < MeetingRules.START_ROOM -> R.string.meeting_no_room
            else -> 0
        }
        if (refused != 0 || live != null) return
        shown = null
        if(anywhere){AnywhereDock.mark(this,AnywhereAction.Meeting);AnywhereLink.pending()}
        runCatching { startForegroundService(Intent(this, MeetingService::class.java).setAction(MeetingService.START)) }
            .onFailure { refused = R.string.meeting_not_started }
    }
    private fun finishWords(id: String) {
        runCatching { startForegroundService(Intent(this, MeetingService::class.java).setAction(MeetingService.FINISH).putExtra(MeetingService.ID, id)) }
    }

    @Composable private fun Screen() {
        val scope = rememberCoroutineScope()
        var again by remember { mutableIntStateOf(0) }
        LaunchedEffect(live, again) {
            meetings = withContext(Dispatchers.IO) {
                if (live == null && !store.running()) store.sweep(System.currentTimeMillis())
                store.all()
            }
            // Words that were not finished: a crash, or Android's time limit for work without a microphone.
            if (live == null) meetings.firstOrNull { it.state == MeetingState.Recording || it.state == MeetingState.Transcribing }
                ?.takeIf { withContext(Dispatchers.IO) { !store.running() } }?.let { finishWords(it.id) }
        }
        val open = meetings.firstOrNull { it.id == shown }
        BackHandler(open != null || explain) { if (explain) explain = false else shown = null }
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (open != null) return@Column Detail(open) { again++ }
            Label(stringResource(R.string.meetings), size = 26, weight = FontWeight.SemiBold)
            if (explain) Card {
                Entry(stringResource(R.string.meeting_tell), stringResource(R.string.meeting_tell_note))
                Rule()
                Action(stringResource(R.string.meeting_told)) { store.told = true; explain = false; ask() }
            }
            Recorder()
            if(!Settings.canDrawOverlays(this@MeetingActivity))Card {
                Entry(stringResource(R.string.recording_overlay_title),stringResource(R.string.recording_overlay_note),action={startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))})
            }
            if (refused != 0) Card {
                Entry(stringResource(refused))
                if (refused == R.string.meeting_no_microphone || refused == R.string.meeting_no_notification)
                    Action(stringResource(R.string.setup_settings)) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            }
            if (meetings.any { it.id != live?.id }) Card {
                meetings.filter { it.id != live?.id }.forEachIndexed { i, one ->
                    if (i > 0) Rule()
                    Entry(store.title(one), MeetingRules.clock(one.durationMs) + " · " + stringResource(when (one.state) {
                        MeetingState.Complete -> R.string.meeting_ready
                        MeetingState.Failed -> R.string.meeting_failed
                        else -> R.string.meeting_writing
                    }), action = { shown = one.id })
                }
            }
            KeptFor(R.string.meeting_keep, store.days) { store.days = it; scope.launch { again++ } }
            Voices()
            Label(stringResource(R.string.meeting_private), size = 14, muted = true)
        }
    }

    @Composable private fun Recorder() = Card {
        val now = live
        if (now == null) { Entry(stringResource(R.string.meeting_start), stringResource(R.string.meeting_start_note), action = ::ask); return@Card }
        var time by remember { mutableLongStateOf(0L) }
        LaunchedEffect(now.began) { while (true) { time = SystemClock.elapsedRealtime() - now.began; delay(500) } }
        Entry(stringResource(if (now.stopping) R.string.meeting_writing else meetingTitle(now.holds)),
            if (now.stopping) stringResource(R.string.meeting_writing_note) else if (now.silenced) stringResource(R.string.meeting_taken) else null,
            value = if (now.stopping) "" else MeetingRules.clock(time))
        // Told again and again, so that a screen that is gone stops counting by itself.
        var words by remember(now.id) { mutableStateOf<List<MeetingRules.Line>>(emptyList()) }
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        LaunchedEffect(now.id, now.stopping, owner) {
            owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                var round = 0
                while (true) {
                    if (!now.stopping && round++ % 5 == 0) MeetingService.send(this@MeetingActivity, MeetingService.WATCH)
                    words = withContext(Dispatchers.IO) { store.transcript(now.id) }.filter { it.text.isNotBlank() }
                    delay(1_000)
                }
            }
        }
        if (!now.stopping) Row {
            if (!now.unknown) Action(stringResource(if (now.manual) R.string.meeting_resume else R.string.meeting_pause)) {
                MeetingService.send(this@MeetingActivity, if (now.manual) MeetingService.RESUME else MeetingService.PAUSE)
            }
            Action(stringResource(R.string.meeting_stop), ::stop)
        }
        Rule()
        // The newest lines, so that what is said now is always in sight.
        if (words.isEmpty()) Entry(stringResource(R.string.meeting_live), stringResource(R.string.meeting_live_note), value = "")
        else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (line in words.takeLast(12)) Column {
                Label(MeetingRules.clock(line.from * 1000 / MeetingRules.RATE), size = 12, muted = true)
                Label(line.text.trim())
            }
        }
    }

    @Composable private fun Detail(meeting: Meeting, changed: () -> Unit) {
        val scope = rememberCoroutineScope()
        var words by remember(meeting.id) { mutableStateOf<List<MeetingRules.Line>>(emptyList()) }
        var title by remember(meeting.id) { mutableStateOf(store.title(meeting)) }
        var sound by remember(meeting) { mutableStateOf(store.sound(meeting.id) != null) }
        var sure by remember(meeting.id) { mutableStateOf(false) }
        LaunchedEffect(meeting) { words = withContext(Dispatchers.IO) { store.transcript(meeting.id) } }
        val name = stringResource(R.string.meeting_name)
        BasicTextField(title, { title = it; store.rename(meeting.id, it) }, Modifier.fillMaxWidth().semantics { contentDescription = name },
            textStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = colorResource(R.color.ink)),
            cursorBrush = SolidColor(colorResource(R.color.ink)))
        val busy = meeting.state == MeetingState.Recording || meeting.state == MeetingState.Transcribing
        Label(MeetingRules.clock(meeting.durationMs) + if (busy) " · " + stringResource(R.string.meeting_writing) else "", muted = true, size = 14)
        meeting.error?.let { Card { Entry(it); if (sound && meeting.state == MeetingState.Failed) Action(stringResource(R.string.meeting_again)) { finishWords(meeting.id) } } }
        if (meeting.gaps.isNotEmpty()) Label(stringResource(R.string.meeting_gaps, meeting.gaps.joinToString { gap -> MeetingRules.clock(gap.startMs) + " (" + MeetingRules.clock(gap.durationMs) + " · " +
            gap.causes.joinToString(" + ") { getString(when (it) {
                GapCause.Start -> R.string.meeting_gap_start; GapCause.Manual -> R.string.meeting_gap_manual
                GapCause.Dictation -> R.string.meeting_gap_dictation; GapCause.Microphone -> R.string.meeting_gap_microphone
                GapCause.Taken -> R.string.meeting_gap_taken; GapCause.Unknown -> R.string.meeting_gap_unknown
            }) } + ")" }),
            muted = true, size = 14)
        val said = words.filter { it.text.isNotBlank() }
        if (!busy && said.isNotEmpty()) Summary(meeting, said.map { it.text }) { title = store.title(meeting) }
        var turns by remember(meeting.id) { mutableStateOf(store.turns(meeting.id)) }
        var names by remember(meeting.id) { mutableStateOf(store.people(meeting.id)) }
        if (!busy && said.isNotEmpty()) People(meeting, turns, names, sound, { names = it; store.speakers(meeting.id, turns, it) }) { said ->
            // What somebody typed stays.
            names = said.names.filterValues { new -> names.values.none { MeetingVoices.same(it, new) } } + names.filterValues { it.isNotBlank() }
            turns = said.turns; store.speakers(meeting.id, turns, names)
        }
        if (turns.isNotEmpty()) SelectionContainer { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (turn in turns) Column {
                Label((names[turn.who] ?: store.speaker(turn.who)) + " · " + MeetingRules.clock(turn.from), size = 13, weight = FontWeight.SemiBold)
                Label(turn.text.orEmpty().trim())
            }
        } }
        else SelectionContainer { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (line in said) Column {
                Label(MeetingRules.clock(line.from * 1000 / MeetingRules.RATE), size = 12, muted = true)
                Label(line.text.trim())
            }
        } }
        if (said.isEmpty() && !busy) Label(stringResource(R.string.meeting_nothing), muted = true)
        if (busy) return
        Card {
            Entry(stringResource(R.string.meeting_copy), stringResource(R.string.meeting_copy_note), action = {
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(hexClip(getString(R.string.meeting), if (turns.isEmpty()) said.joinToString("\n\n") { it.text.trim() }
                    else turns.joinToString("\n\n") { (names[it.who] ?: store.speaker(it.who)) + ": " + it.text.orEmpty().trim() }))
            })
            Rule()
            Entry(stringResource(R.string.meeting_share_words), action = { scope.launch { offer(meeting, words = true) } })
            if (sound) {
                Rule(); Entry(stringResource(R.string.meeting_share_sound), action = { scope.launch { offer(meeting, words = false) } })
                if (meeting.state == MeetingState.Complete) { Rule(); Entry(stringResource(R.string.meeting_drop_sound), stringResource(R.string.meeting_drop_sound_note), value = "",
                    action = { store.deleteAudio(meeting.id); sound = store.sound(meeting.id) != null }) }
            }
            Rule()
            Entry(stringResource(if (sure) R.string.meeting_delete_sure else R.string.meeting_delete), value = "", action = {
                if (!sure) sure = true else { store.delete(meeting.id); shown = null; changed() }
            })
        }
    }

    /** Who spoke. Only when somebody asks: it takes a model of its own and reads the recording again. */
    @Composable private fun People(meeting: Meeting, turns: List<MeetingRules.Turn>, names: Map<Int, String>, sound: Boolean, rename: (Map<Int, String>) -> Unit,
                                   found: (MeetingSpeakers.Said) -> Unit) {
        val state by MeetingSpeakers.store.state.collectAsState()
        val here = remember(state) { MeetingSpeakers.store.installed(this) != null }
        var asked by remember(meeting.id) { mutableIntStateOf(0) }
        var step by remember(meeting.id) { mutableStateOf<Float?>(null) }
        var failed by remember(meeting.id) { mutableStateOf(false) }
        var heard by remember(meeting.id) { mutableStateOf(emptySet<String>()) }
        LaunchedEffect(meeting.id, asked) {
            if (asked == 0) return@LaunchedEffect
            val from = store.sound(meeting.id) ?: return@LaunchedEffect
            failed = false; step = 0f
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val made = try { MeetingSpeakers.label(this@MeetingActivity, from) { step = it } } finally {
                step = null; window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            if (made == null || made.turns.isEmpty()) failed = true else if (store.folder(meeting.id).exists()) { heard = made.names.values.toSet(); found(made) }
        }
        Card {
            val now = step
            val loading = state as? ly.anoma.hex.speech.ModelStore.State.Loading
            Entry(stringResource(R.string.meeting_people), when {
                now != null -> stringResource(R.string.meeting_people_working, (now * 100).toInt())
                loading != null -> stringResource(R.string.meeting_people_loading, loading.percent)
                state == ly.anoma.hex.speech.ModelStore.State.WaitingForWifi -> stringResource(R.string.meeting_people_wifi)
                failed -> stringResource(R.string.meeting_people_failed)
                turns.isNotEmpty() -> stringResource(R.string.meeting_people_check)
                !sound -> stringResource(R.string.meeting_people_no_sound)
                else -> stringResource(R.string.meeting_people_note)
            }, value = "")
            val still = heard.filter { name -> names.values.any { MeetingVoices.same(it, name) } }
            if (now == null && still.isNotEmpty())
                Label(stringResource(R.string.meeting_voice_found, still.joinToString()), size = 13, muted = true, mod = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp))
            for (who in turns.map { it.who }.distinct().sorted()) {
                Rule()
                val plain = store.speaker(who)
                BasicTextField(names[who].orEmpty(), { rename(names + (who to it)) }, Modifier.fillMaxWidth().semantics { contentDescription = plain }.padding(16.dp), singleLine = true,
                    textStyle = TextStyle(fontSize = 16.sp, color = colorResource(R.color.ink)), cursorBrush = SolidColor(colorResource(R.color.ink)),
                    decorationBox = { field -> androidx.compose.foundation.layout.Box { if (names[who].isNullOrEmpty()) Label(plain, muted = true); field() } })
                val name = names[who]?.trim().orEmpty()
                if (name.isNotEmpty() && sound && now == null && MeetingVoices.able) Voice(meeting, turns, who, name)
            }
            if (now == null && loading == null && sound) {
                if (!here) Action(stringResource(R.string.meeting_people_download)) { MeetingSpeakers.store.download(this@MeetingActivity) }
                else Action(stringResource(if (turns.isEmpty()) R.string.meeting_people_do else R.string.meeting_people_again)) { asked++ }
            }
        }
    }

    /** Has this person's voice remembered under their name, once somebody said that they agreed. */
    @Composable private fun Voice(meeting: Meeting, turns: List<MeetingRules.Turn>, who: Int, name: String) {
        val scope = rememberCoroutineScope()
        val state by MeetingVoices.store.state.collectAsState()
        val here = remember(state) { MeetingVoices.store.installed(this) != null }
        var known by remember(name) { mutableStateOf(MeetingVoices.known(this).any { MeetingVoices.same(it.name, name) }) }
        var asking by remember(meeting.id, who) { mutableStateOf(false) }
        var listening by remember(meeting.id, who) { mutableStateOf(false) }
        var failed by remember(meeting.id, who, name) { mutableStateOf(false) }
        if (known) return
        val loading = state as? ly.anoma.hex.speech.ModelStore.State.Loading
        when {
            listening -> Label(stringResource(R.string.meeting_voice_listening, name), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp))
            !asking -> {
                if (failed) Label(stringResource(R.string.meeting_voice_failed, name), size = 14, muted = true, mod = Modifier.padding(horizontal = 16.dp))
                Action(stringResource(R.string.meeting_voice_remember, name)) { asking = true; failed = false }
            }
            else -> {
                Entry(stringResource(R.string.meeting_voice_ask, name), stringResource(R.string.meeting_voice_ask_note, name), value = "")
                Row {
                    if (here) Action(stringResource(R.string.meeting_voice_agreed, name)) {
                        listening = true
                        scope.launch {
                            val done = withContext(Dispatchers.IO) {
                                store.sound(meeting.id)?.let { from -> MeetingSound.plain(this@MeetingActivity, from, { true }) { MeetingVoices.remember(this@MeetingActivity, it, turns, who, name) } }
                            } == true
                            listening = false; asking = false; known = done; failed = !done
                        }
                    }
                    else if (loading != null) Label(stringResource(R.string.meeting_people_loading, loading.percent), size = 14, muted = true, mod = Modifier.padding(16.dp))
                    else if (state == ly.anoma.hex.speech.ModelStore.State.WaitingForWifi) Label(stringResource(R.string.meeting_people_wifi), size = 14, muted = true, mod = Modifier.padding(16.dp))
                    else Action(stringResource(R.string.meeting_voice_download)) { MeetingVoices.store.download(this@MeetingActivity) }
                    Action(stringResource(R.string.meeting_voice_no)) { asking = false }
                }
            }
        }
    }

    /** Everybody whose voice is remembered, and the way to forget each. */
    @Composable private fun Voices() {
        var known by remember { mutableStateOf(MeetingVoices.known(this)) }
        var sure by remember { mutableStateOf<String?>(null) }
        if (known.isEmpty()) return
        Label(stringResource(R.string.meeting_voices), weight = FontWeight.Medium)
        Card {
            known.forEachIndexed { i, one ->
                if (i > 0) Rule()
                Entry(one.name, if (sure == one.name) stringResource(R.string.meeting_voice_forget_sure) else null, value = "", action = {
                    if (sure != one.name) sure = one.name else { MeetingVoices.forget(this@MeetingActivity, one.name); sure = null; known = MeetingVoices.known(this@MeetingActivity) }
                })
            }
        }
        Label(stringResource(R.string.meeting_voices_note), size = 14, muted = true)
    }

    /** Written the first time a finished meeting is opened, if there is a model for it; again only when somebody asks. */
    @Composable private fun Summary(meeting: Meeting, lines: List<String>, named: () -> Unit) {
        var notes by remember(meeting.id) { mutableStateOf(store.notes(meeting.id)) }
        var asked by remember(meeting.id) { mutableIntStateOf(if (notes == null) 1 else 0) }
        var step by remember(meeting.id) { mutableStateOf<Float?>(null) }
        var failed by remember(meeting.id) { mutableStateOf(false) }
        val able = remember(meeting.id) { PhoneWriter.reachable(this) }
        LaunchedEffect(meeting.id, asked) {
            if (asked == 0 || !able) return@LaunchedEffect
            failed = false; step = 0f
            val made = try { MeetingNotes.write(this@MeetingActivity, lines) { step = it } } finally { step = null }
            if (made == null) failed = true else {
                withContext(Dispatchers.IO) { if (store.folder(meeting.id).exists()) store.note(meeting.id, made) }
                notes = made; named()
            }
        }
        Card {
            val now = step
            val made = notes
            when {
                now != null -> Entry(stringResource(R.string.meeting_summary), stringResource(R.string.meeting_summary_writing, (now * 100).toInt()), value = "")
                made != null -> {
                    Entry(stringResource(R.string.meeting_summary), made.summary, value = "")
                    Label(stringResource(if (made.partly) R.string.meeting_summary_partly else R.string.meeting_summary_check), size = 13, muted = true, mod = Modifier.padding(horizontal = 16.dp))
                }
                !able -> Entry(stringResource(R.string.meeting_summary), stringResource(R.string.meeting_summary_none), value = "")
                failed -> Entry(stringResource(R.string.meeting_summary), stringResource(R.string.meeting_summary_failed), value = "")
            }
            if (able && now == null) Action(stringResource(if (made == null) R.string.meeting_again else R.string.meeting_summary_again)) { asked++ }
        }
    }

    /** A copy of its own for the app that is chosen, gone the next time something is shared. */
    private suspend fun offer(meeting: Meeting, words: Boolean) {
        val file = withContext(Dispatchers.IO) {
            val folder = File(cacheDir, "meetings-out").apply { deleteRecursively(); mkdirs() }
            val name = store.title(meeting).replace(Regex("[^\\p{L}\\p{N} ._-]"), "-").take(60)
            if (words) File(folder, "$name.md").apply { writeText(store.document(meeting)) }
            else store.sound(meeting.id)?.let { from -> File(folder, name + "." + from.extension).also { from.copyTo(it) } }
        }
        if (file == null) return
        val uri = FileProvider.getUriForFile(this, "$packageName.words", file)
        val send = Intent(Intent.ACTION_SEND).setType(if (words) "text/markdown" else if (file.extension == "m4a") "audio/mp4" else "audio/wav").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        startActivity(Intent.createChooser(send, null))
    }

    companion object {
        internal const val RECORD = "ly.anoma.hex.meeting.RECORD"
        internal const val STOP = "ly.anoma.hex.meeting.STOP_AND_SHOW"
    }
}

/** For how many days what was recorded stays; 0 is for good. */
@Composable internal fun KeptFor(title: Int, now: Int, choose: (Int) -> Unit) {
    var days by remember { mutableIntStateOf(now) }
    Label(stringResource(title), weight = FontWeight.Medium)
    Card {
        listOf(1 to R.string.meeting_day, 7 to R.string.meeting_week, 30 to R.string.meeting_month, 0 to R.string.meeting_always).forEachIndexed { i, (n, name) ->
            if (i > 0) Rule()
            ChoiceRow(stringResource(name), selected = days == n, factory = n == 7) { days = n; choose(n) }
        }
    }
}
